#pragma once
#include "images.hpp"
#include "runtime/reader.hpp"
#include <bit>

namespace ocha::mages {
struct Player {
    static constexpr int width = 1280, height = 720;
    static constexpr u32 empty = UINT32_MAX;
    struct Actor {
        u32 id = empty, face = 1;
        int x = 640, y = 360;
        bool visible = false;
    };
    struct Plane {
        u32 id = empty;
        bool visible = false;
    };
    const Book *book = nullptr;
    const Chapter *chapter = nullptr;
    u32 script = 0, pc = 0, next = 0;
    array<Actor, 4> actors{};
    array<Plane, 8> planes{};
    Scene scene;
    Bookmark mark;
    string text;
    vector<Choice> choices;
    bool ended = false;
    enum class Menu { None, Phone, Chapter, Return } menu{};
    u32 target = 0;

    bool enter(u32 id) {
        if (!id) {
            ended = true;
            return false;
        }
        auto part = book->story.find(id);
        if (part == book->story.end()) return false;
        script = id;
        chapter = &part->second;
        pc = 0;
        next = chapter->next;
        actors = {};
        planes = {};
        scene = {};
        return true;
    }
    static int slot(u32 mask) {
        return has_single_bit(mask) && mask <= 128 ? countr_zero(mask) : -1;
    }
    void compose() {
        string background;
        for (auto plane : planes) {
            if (!plane.visible || plane.id == empty) continue;
            auto path = "bg/" + to_string(plane.id);
            if (book->find(path)) background = std::move(path);
        }
        scene.fadeMs = scene.background == background ? 0 : 180;
        scene.setBackground(background);
        for (int i = 0; i < 4; ++i) {
            auto &a = actors[i];
            if (!a.visible || a.id == empty) continue;
            auto &sprite = scene.sprites[i];
            sprite.file = "actor/" + to_string(a.id) + "/" + to_string(a.face);
            sprite.width = width;
            sprite.height = height;
            sprite.x = float(a.x - width / 2);
            sprite.y = float(a.y - height / 2);
        }
    }
    void apply(Cue cue) {
        const auto [op, a, b] = cue;
        int i = slot(a);
        switch (op) {
        case Op::Background:
            if (i >= 0) planes[i] = {b, true};
            break;
        case Op::Swap:
            if (i >= 0 && slot(b) >= 0) swap(planes[i].id, planes[slot(b)].id);
            break;
        case Op::Visibility:
            if (a < planes.size()) planes[a].visible = b;
            if (a >= 10 && a < 14) actors[a - 10].visible = b;
            break;
        case Op::LoadActor:
            if (i >= 0 && b < 32768) {
                auto &actor = actors[i % 4];
                actor.visible = true;
                actor.id = b;
                actor.face = 1;
            }
            break;
        case Op::ActorField: {
            auto &actor = actors[a / 40 % 4];
            if (a % 40 == 0 && b <= 1920) actor.x = int(b);
            if (a % 40 == 1 && b <= 1080) actor.y = int(b);
            if (a % 40 == 12 && b && b < 256) actor.face = b;
            break;
        }
        case Op::HideActors:
            for (int j = 0; j < 4; ++j)
                if (a & (1u << j)) actors[j].visible = false;
            break;
        case Op::Music: scene.music = a == empty ? "" : "bgm/" + to_string(a); break;
        case Op::Effect: scene.effect = "se/" + to_string(a); break;
        case Op::StopEffect: scene.effect.clear(); scene.stopEffect = true; break;
        default: break;
        }
    }
    bool ask(Menu type, u32 dest) {
        target = dest;
        menu = type;
        // The original checks phone and mail flags. Surface those decisions
        // directly and record them in Reader's normal replayable bookmarks.
        if (type == Menu::Phone) {
            choices = {{"查看手机", 0}, {"暂不查看", 1}};
        } else if (type == Menu::Return) {
            choices = {{"发送 D-Mail", 0}, {"不发送", 1}};
        } else if (!chapter->next) {
            choices = {{"结束本线", 0}, {"继续进入第 11 章", 1}};
        } else if (book->scripts.at(chapter->next).ends_with("m.scx")) {
            choices = {{"真由理线", 0}, {"红莉栖线", 1}};
        } else {
            choices = {{"手机分支 A", 0}, {"手机分支 B", 1}};
        }
        ++mark.page;
        return true;
    }
    bool step(int pick = -1) {
        text.clear();
        scene.effect.clear();
        scene.stopEffect = false;
        scene.voice.clear();
        scene.fadeMs = 0;
        if (!choices.empty()) {
            if (size_t(pick) >= choices.size() || mark.count >= mark.answers.size()) return false;
            mark.answers[mark.count++] = u8(pick);
            choices.clear();
            if (menu == Menu::Phone) {
                if (pick == 1) pc = target;
            } else if (menu == Menu::Return && pick == 1) {
                next = target == chapter->next ? chapter->alternate : chapter->next;
            } else if (!enter(pick ? chapter->alternate : target)) return false;
            menu = Menu::None;
        }
        // Every jump and chapter edge is forward. A zero-line transition
        // script can be crossed without presenting a blank page.
        while (chapter) {
            if (pc >= chapter->cues.size()) {
                if (chapter->alternate && next == chapter->next)
                    return ask(Menu::Chapter, next);
                if (!enter(next)) return false;
                continue;
            }
            auto cue = chapter->cues[pc++];
            switch (cue.op) {
            case Op::Say:
                text = chapter->lines[cue.a];
                if (cue.b) scene.voice = "voice/" + to_string(cue.b);
                compose();
                ++mark.page;
                return true;
            case Op::Phone:
                if (chapter->alternate && cue.a < chapter->cues.size() &&
                    pc < chapter->cues.size() &&
                    any_of(chapter->cues.begin() + pc, chapter->cues.begin() + cue.a,
                           [](const Cue &c) { return c.op == Op::Route; })) {
                    // Both blocks lead to different script files.
                    return ask(Menu::Return, chapter->next);
                }
                return ask(Menu::Phone, cue.a);
            case Op::Jump: pc = cue.a; break;
            case Op::Route:
                if (next == chapter->next) return ask(Menu::Return, cue.a);
                break;
            default: apply(cue); break;
            }
        }
        return false;
    }
    bool restore(const Book &source, const string &, const Bookmark &saved) {
        if (!saved.page || saved.page > source.messages + saved.answers.size() ||
            saved.count > saved.answers.size()) return false;
        book = &source;
        if (!enter(book->initial)) return false;
        while (mark.page < saved.page) {
            int pick = -1;
            if (!choices.empty()) {
                if (mark.count >= saved.count) return false;
                pick = saved.answers[mark.count];
            }
            if (!step(pick)) return false;
        }
        return mark.count == saved.count;
    }
};
} // namespace ocha::mages
