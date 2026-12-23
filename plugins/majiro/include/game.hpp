#pragma once
#include "script.hpp"
#include "reader.hpp"
#include "movie.hpp"
#include "audio.hpp"
namespace ocha::majiro {
namespace {
struct Game : Reader<Player, Archive, Game, Saves, Mixer> {
    using Base = Reader<Player, Archive, Game, Saves, Mixer>;
    using Menu = Player::Menu;
    Game() : Base("majiro-v2") {}
    ~Game() { film.stop(stage); }
    Movie film;
    bool paused = false, movieError = false;
    double partial = 0;
    Player opening, intro;
    vector<string> captions;
    Bookmark latest;
    int previousStory = -1;

    // An explicit STARTUP owns the import. A missing or broken entry is not
    // replaced by some other script that happens to display text.
    string resolve(string key) const {
        if (key.empty())
            return {};
        key = resourceName(std::move(key));
        if (!key.ends_with(".mjo"))
            key += ".mjo";
        if (!arc.files.contains(key)) {
            auto alias = arc.aliases.find(key);
            if (alias != arc.aliases.end())
                key = alias->second;
        }
        return binary_search(arc.scripts.begin(), arc.scripts.end(), key) ? key : string{};
    }
    string startup(const string &setting) const {
        if (!setting.empty())
            return resolve(setting);
        if (arc.scripts.size() == 1)
            return arc.scripts.front();
        for (string key : {"start", "game", "main", "scenario", "opening", "prologue", "first"}) {
            auto path = resolve(key);
            if (!path.empty())
                return path;
            if (arc.find(key + ".mjo"))
                return {};
        }
        return {};
    }

    // Derive accessible actions by following the actual branch on a private
    // copy of the VM. No pictures, audio or game saves are produced here.
    void describeMenu() {
        for (size_t i = 0; i < opening.choices.size(); ++i) {
            Player state = opening;
            bool ok = state.step(int(i));
            for (unsigned j = 0; ok && state.waitMs && j < 64; ++j)
                ok = state.step();
            string caption;
            switch (state.request) {
            case Menu::Load:
                caption = "读取存档";
                break;
            case Menu::Save:
                caption = "保存进度";
                break;
            case Menu::Config:
                caption = "设置";
                break;
            case Menu::Exit:
                caption = "退出游戏";
                break;
            case Menu::Confirm:
                caption = "确认操作";
                break;
            default:
                if (ok && (!state.text.empty() || state.movie.waiting)) {
                    caption = "开始游戏";
                    // The old save format stored progress from game.mjo,
                    // without the choice in the authored opening script.
                    if (state.transfer == "game.mjo" && entry == "start.mjo")
                        previousStory = previousStory == -1 ? int(i) : -2;
                }
                break;
            }
            if (caption.empty())
                caption = "选项 " + to_string(i + 1);
            captions.push_back(std::move(caption));
        }
    }
    int onParse(ocha_session h) {
        film.stop(stage);
        stop();
        opening = {};
        intro = {};
        previousStory = -1;
        captions.clear();
        cover.clear();
        theme.clear();
        saveName = "majiro-v2";
        if (!arc.scan(ocha_data_dir(h)))
            return ocha_index_only(h, "Majiro 没有有效的 MJO 剧本");
        path = ocha_data_dir(h);
        ocha_set(h, OCHA_FIELD_RUNTIME, "Majiro");
        if (arc.multiple)
            return ocha_index_only(h, "发现多个独立的 Majiro 游戏目录，请分别导入");
        const auto &env = arc.environment;
        title = setting(env, "APPNAME");
        if (title.empty())
            title = setting(env, "TITLEBAR");
        if (title.empty())
            title = ocha_get(h, OCHA_FIELD_TITLE);
        ocha_set(h, OCHA_FIELD_TITLE, title.c_str());
        ocha_set(h, OCHA_FIELD_ENTRY, arc.entry.c_str());
        ocha_set(h, OCHA_FIELD_VERSION, setting(env, "VERSION").c_str());
        auto exe = setting(env, "EXENAME");
        if (!exe.empty() && ocha_valid_path(exe.c_str()))
            ocha_set(h, OCHA_FIELD_BINARY, (arc.root + exe).c_str());

        auto key = setting(env, "STARTUP");
        entry = startup(key);
        if (entry.empty())
            return ocha_index_only(h, key.empty() ? "无法确定 Majiro 启动入口"
                                                  : "Majiro 配置指定的启动剧本不存在或损坏");
        const auto &source = *arc.find(entry);
        string format =
            (source.archiveVersion ? "ARC V" + to_string(source.archiveVersion) + " / " : "") +
            scriptFormat(source);
        ocha_set(h, OCHA_FIELD_FORMAT, format.c_str());
        ocha_set(h, OCHA_FIELD_ENTRY, source.path.substr(path.size() + 1).c_str());
        ocha_set(h, OCHA_FIELD_METADATA, entry.c_str());
        if (!opening.start(arc, entry))
            return ocha_index_only(h, "Majiro 启动剧本未能到达首段对白或选项");
        if (opening.waiting()) {
            intro = opening;
            for (unsigned i = 0; opening.waiting(); ++i)
                if (i >= 256 || !opening.step())
                    return ocha_index_only(h, "Majiro 片头后未能到达对白或菜单");
        }
        if (opening.graphicMenu()) {
            if (!arc.hasImage(opening.scene.background) && !arc.hasImage(opening.scene.overlay))
                return ocha_index_only(h, "Majiro 图形菜单缺少可显示的图像");
            theme = opening.scene.music;
            cover = opening.scene.background;
            saveName = "majiro-menu-v1";
            describeMenu();
        } else
            opening = {};
        return OCHA_READY;
    }
    void migrate() {
        if (previousStory < 0)
            return;
        Saves old{};
        auto dir = ocha_save_dir(host);
        if (runtime::loadSaveFile(dir, saveName, &old, sizeof(old)) ||
            !runtime::loadSaveFile(dir, "majiro-v2", &old, sizeof(old)) || old.format != 2 ||
            old.fingerprint != arc.fingerprint || old.speed > 4 ||
            *max_element(begin(old.volume), end(old.volume)) > 5)
            return;
        for (auto ptr : {&old.latest, &old.quick, &old.slots[0], &old.slots[1], &old.slots[2]}) {
            auto &mark = *ptr;
            if (!mark.page)
                continue;
            if (mark.page >= 100000 || mark.count >= mark.answers.size())
                return;
            copy_backward(mark.answers.begin(), mark.answers.begin() + mark.count,
                          mark.answers.begin() + mark.count + 1);
            mark.answers[0] = u8(previousStory);
            ++mark.count;
            ++mark.page;
        }
        saves = old;
        volumes();
    }
    int onStart(ocha_session h, ocha_event e) {
        int result = Base::onStart(h, e);
        if (!result) {
            paused = movieError = false;
            partial = 0;
            migrate();
            latest = saves.latest;
            if (intro.waiting()) {
                player = intro;
                atTitle = false;
                present();
            }
        }
        return result;
    }
    int onStop(ocha_session, ocha_event) {
        film.stop(stage);
        stop();
        return 0;
    }
    bool holding() const { return !atTitle && player.waitMs > 0; }
    bool watching() const { return !atTitle && player.movie.waiting; }
    int onPause(ocha_session h, ocha_event e) {
        paused = true;
        film.suspend();
        return Base::onPause(h, e);
    }
    int onResume(ocha_session h, ocha_event e) {
        paused = false;
        return Base::onResume(h, e);
    }
    int onSurface(ocha_session h, ocha_event e) {
        if (stage.window != e->window || !e->window) {
            film.release(stage);
            film.suspend();
        }
        return Base::onSurface(h, e);
    }
    int onTimer(ocha_session h, ocha_event e) {
        return watching() || holding() ? 0 : Base::onTimer(h, e);
    }

    bool onTitle() const { return atTitle && panel == Panel::None && !captions.empty(); }
    bool originalMenu() const {
        return onTitle() || (!atTitle && panel == Panel::None && !hidden && player.graphicMenu());
    }
    bool returned() const {
        return !captions.empty() && player.graphicMenu() && !player.frames.empty() &&
               player.frames.back().file == opening.frames.back().file &&
               player.frames.back().code.pos == opening.frames.back().code.pos;
    }
    void playPageAudio() {
        if (!sound.apply(arc, player.audio, player.restored))
            message("当前页面的音频资源缺失或无法解码");
    }
    void onPage() {
        if (player.request == Menu::Exit) {
            tell(OCHA_NOTICE_CLOSE_GAME, "1");
            return;
        }
        if (player.ended || player.failed)
            return;
        if (watching() || holding()) {
            // Preserve the last completed page while a cue is playing.
            saves.latest = latest;
            movieError = false;
            return;
        }
        if (returned()) {
            saves.latest = latest;
            titleScreen();
        } else if (player.request == Menu::Confirm)
            saves.latest = latest;
        else
            latest = player.mark;
        switch (player.request) {
        case Menu::Load:
            show(Panel::Load);
            break;
        case Menu::Save:
            if (!atTitle)
                show(Panel::Save);
            break;
        case Menu::Config:
            show(Panel::Settings);
            break;
        default:
            break;
        }
    }
    void extraButtons(vector<Button> &buttons) const {
        if (holding()) {
            buttons = {{OCHA_ACT_SKIP, "跳过等待", 0, 0, 1280, 720}};
            return;
        }
        if (watching()) {
            buttons.clear();
            if (movieError) {
                buttons.push_back({OCHA_ACT_CONFIRM, "重试", 365, 410, 240, 54});
                buttons.push_back({ToTitle, "返回标题", 675, 410, 240, 54});
            } else
                buttons.push_back({OCHA_ACT_SKIP, "跳过影片", 0, 0, 1280, 720});
            return;
        }
        if (!onTitle())
            return;
        buttons.clear();
        for (size_t i = 0; i < opening.choices.size(); ++i) {
            auto &c = opening.choices[i];
            buttons.push_back({Option + int(i), captions[i], c.x, c.y, c.w, c.h});
        }
        if (saves.latest.page)
            buttons.push_back({Resume, "继续游戏", 1000, 655, 240, 50});
    }
    bool extraAction(int command) {
        if (holding()) {
            if (command == OCHA_ACT_CONFIRM || command == OCHA_ACT_SKIP || command == OCHA_ACT_BACK)
                next();
            return true;
        }
        if (watching()) {
            if (movieError) {
                if (command == OCHA_ACT_CONFIRM)
                    movieError = false;
                else if (command == OCHA_ACT_BACK || command == ToTitle)
                    titleScreen();
            } else if (command == OCHA_ACT_CONFIRM || command == OCHA_ACT_SKIP ||
                       command == OCHA_ACT_BACK) {
                film.stop(stage);
                next();
            }
            return true;
        }
        if (!onTitle())
            return false;
        if (command == OCHA_ACT_CONFIRM)
            command = size_t(focus) < captions.size() ? Option + focus : Resume;
        if (command < Option)
            return false;
        auto index = command - Option;
        if (size_t(index) >= captions.size())
            return true;
        history.clear();
        player = opening;
        atTitle = false;
        show(Panel::None);
        next(index);
        return true;
    }
    bool customFrame(float dt, bool &playing) {
        if (!atTitle && panel == Panel::None && !paused && isfinite(dt) && dt > 0) {
            partial += min(dt, 1.f) * 1000.;
            player.animate(int(partial));
            partial -= int(partial);
        }
        if (holding() && (player.waitElapsed >= player.waitMs || automatic == 2)) {
            next();
            dt = 0;
        }
        if (holding()) {
            if (stage.ready && stage.beginFrame()) {
                stage.scene(arc, player, previous, fade, u64(elapsed), u64(previousTime));
                stage.endFrame();
            }
            ocha_request_frames(host, !paused);
            OchaControl button = ocha_button(OCHA_ACT_SKIP, "跳过等待");
            ocha_ui(host, &button, 1);
            sound.update(host, stage.ready);
            return true;
        }
        playing |= !paused && !atTitle && panel == Panel::None && player.sprites.remaining() > 0;
        if (!watching() || movieError)
            return false;
        auto fail = [&] {
            film.stop(stage);
            movieError = true;
            automatic = 0;
            return false;
        };
        if (!film.stream && !film.start(host, arc, player.movie, saves.volume[0] / 5.f))
            return fail();
        if (!paused && !film.advance(stage, dt))
            return fail();
        if (film.done()) {
            film.stop(stage);
            next();
            if (!watching())
                return customFrame(0, playing);
        }
        ocha_request_frames(host, !paused);
        OchaControl button = ocha_button(OCHA_ACT_SKIP, "跳过影片");
        ocha_ui(host, &button, 1);
        sound.update(host, stage.ready);
        if (!film.output.update(film, stage.ready && !paused))
            message("无法打开或写入影片音频设备");
        if (stage.ready && stage.beginFrame()) {
            stage.compose(arc, player, player.scene, previous, player.scene.duration());
            if (!film.draw(stage, player))
                return fail();
            stage.endFrame();
        }
        return true;
    }
    bool customScreen() {
        if (watching() && movieError) {
            stage.drawColorRect(0, 0, 1280, 720, 0xff171629);
            label("无法解码影片，请检查原始影片和插件解码库", 140, 294, 30, 1000, white, true);
            return true;
        }
        if (!onTitle())
            return false;
        if (stage.ready)
            stage.scene(arc, opening, {}, 1);
        return true;
    }
    void extraDisplay() {
        if (!atTitle && panel == Panel::None && !hidden && !player.prompt.empty())
            label(player.prompt, 135, 170, 30, 1010, white, true);
    }
    bool drawHotspot(const Button &button, bool selected) {
        if (button.command < Option || !originalMenu())
            return false;
        if (!selected || !stage.ready || (pressed && pressed != button.command))
            return true;
        auto &menu = onTitle() ? opening : player;
        auto &name = pressed && !menu.pushed.empty() ? menu.pushed : menu.highlight;
        if (name.empty()) {
            stage.drawColorRect(button.x, button.y, button.w, button.h, 0x45c8bdff);
            return true;
        }
#if defined(__ANDROID__) || defined(OCHA_TEST_PBUFFER)
        int w = stage.surfaceW, h = stage.surfaceH;
        auto x = [&](float v) { return int(roundf(clamp(v, 0.f, 1280.f) * w / 1280.f)); };
        auto y = [&](float v) { return int(roundf(clamp(v, 0.f, 720.f) * h / 720.f)); };
        int l = x(button.x), r = x(button.x + button.w);
        int top = y(button.y), bottom = y(button.y + button.h);
        glEnable(GL_SCISSOR_TEST);
        glScissor(l, h - bottom, r - l, bottom - top);
        stage.picture(arc, name);
        glDisable(GL_SCISSOR_TEST);
#endif
        return true;
    }
};
} // namespace
} // namespace ocha::majiro
