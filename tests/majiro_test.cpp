#include "engine.hpp"
#include "image.hpp"
#include "script.hpp"
#include "sound.hpp"
#include <cassert>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <set>
#ifdef __ANDROID__
#include <media/NdkImageReader.h>
#include <unistd.h>
#endif
using namespace ocha::majiro;
namespace fs = std::filesystem;

static void write(const fs::path &p, const string &bytes) {
    fs::create_directories(p.parent_path());
    ofstream(p, ios::binary) << bytes;
}
static string field(u32 n, int len = 4) {
    string s;
    for (int i = 0; i < len; ++i)
        s += char(n >> (8 * i));
    return s;
}
static string op(u32 n) { return field(n, 2); }
static string str(u32 n, const string &v) { return op(n) + op(v.size() + 1) + v + char(0); }
static string line(const string &v) {
    return str(0x840, v) + op(0x841) + str(0x842, "p") + str(0x842, "w");
}
static string mjo(const string &code) {
    return string("MajiroObjV1.000", 16) + field(0) + field(0) + field(1) + field(0) + field(0) +
           field(code.size()) + code;
}
static string archive(int version, const string &name, const string &data) {
    u32 offset = 28 + (version == 2 ? 12 : 16);
    u32 start = offset + name.size() + 1;
    string a = "MajiroArcV" + to_string(version) + ".000" + char(0) + field(1) + field(offset) +
               field(start);
    a += field(0);
    if (version == 3)
        a += field(0);
    a += field(start);
    if (version == 1)
        a += field(0) + field(start + data.size());
    else
        a += field(data.size());
    return a + name + char(0) + data;
}

static void variants(const string &dll, const fs::path &root) {
    auto dir = root / "data/nested/novel";
    write(root / "title.txt", "Fixture");
    write(root / "index.tsv", "1\tnested/novel/STORY.MJO\n");
    auto book = [](string s) { return mjo(line(s) + op(0x82b)); };
    write(dir / "data10.arc", archive(2, "main.mjo", book("data10")));
    write(dir / "data2.arc", archive(1, "main.mjo", book("data2")));
    write(dir / "bad.arc", archive(3, "main.mjo", "bad"));
    write(dir / "noise.mjo", string("MajiroObjV1.000", 16) + field(0));
    Archive arc;
    Player p;
    auto scan = [&]() { return arc.scan((root / "data").string().c_str()); };
    assert(scan() && arc.scripts.size() == 1 && p.start(arc, "MAIN") && p.text == "data10");
    write(dir / "SCENARIO.ARC", archive(3, "main.mjo", book("scenario")));
    assert(scan() && p.start(arc, "main") && p.text == "scenario");
    write(dir / "fastdata.arc", archive(1, "Main.mjo", book("fastdata")));
    assert(scan() && p.start(arc, "main") && p.text == "fastdata");
    write(dir / "main.mjo", book("loose"));
    write(dir / "STORY.MJO", string("MjPlainBytecode", 16) + book("custom").substr(16));
    write(dir / "Majiro.env", "\xef\xbb\xbf appname = \"Book One\"\rStartup = STORY.MJO\r");
    string palette = string("\x98\x5a\x92\x9a"
                            "8_00",
                            8) +
                     field(1) + field(1) + field(1) + string(3, 0) + "ABC" + string(762, 0) +
                     char(1);
    write(dir / "pic.rc8", palette);
    string bitmap = "BM" + field(62) + field(0) + field(54) + field(40) + field(1) + field(2) +
                    op(1) + op(24) + string(24, 0) + "ABC DEF ";
    write(dir / "pic2.bmp", bitmap);
    assert(scan() && p.start(arc, "main") && p.text == "loose");
    Image img;
    assert(loadImage(arc, "pic", img) && img.rgba[0] == 0xff414243);
    assert(loadImage(arc, "pic2", img) && img.rgba[0] == 0xff444546 && img.rgba[1] == 0xff414243);
    ocha::Engine e("", &dll);
    auto report = e.analyze(root.string(), false);
    assert(report.find("title\tBook One\n") != string::npos &&
           report.find("metadata\tstory.mjo\n") != string::npos &&
           report.find("format\tMjPlainBytecode\n") != string::npos &&
           report.find("playable\tyes\n") != string::npos);
    write(root / "data/other/game.mjo", book("other"));
    assert(scan() && arc.multiple);
    report = e.analyze(root.string(), false);
    assert(report.find("playable\tno\n") != string::npos &&
           report.find("reason\t发现多个") != string::npos);
    auto separate = root.parent_path() / "separate";
    write(separate / "title.txt", "Folder");
    write(separate / "index.tsv", "1\tGame/Story.env\n1\tGame/Scripts/chapter.mjo\n");
    write(separate / "data/Game/Story.env", "TITLEBAR Book|Two\nSTARTUP chapter");
    write(separate / "data/Game/Scripts/chapter.mjo", book("nested"));
    write(separate / "data/Game/Scripts/main.mjo", book("unused"));
    write(separate / "data/Game/Data/voice.arc", archive(3, "sample.wav", "wave"));
    report = e.analyze(separate.string(), false);
    assert(report.find("title\tBook Two\n") != string::npos &&
           report.find("metadata\tscripts/chapter.mjo\n") != string::npos &&
           report.find("playable\tyes\n") != string::npos);
    assert(arc.scan((separate / "data").string().c_str()) && arc.find("sample.wav") &&
           p.start(arc, "chapter") && p.text == "nested");
    cout
        << "Loose scripts, startup, archive overlays, palettes, bitmap and independent roots passed"
        << endl;
}

static void commands(const fs::path &root) {
    auto integer = [](int n) { return op(0x800) + field(n); };
    auto audio = [](u32 id, string key) { return str(0x801, key) + op(0x835) + field(id) + op(1); };
    auto element = [](u32 cmd) { return op(cmd) + op(0x800) + field(12) + op(0); };
    string code = audio(0x4980f82c, "track") + audio(0x32d0236c, "speaker") +
                  audio(0x884949e0, "effect") + integer(7) + integer(3) + element(0x2d0) +
                  integer(3) + element(0x837) + op(0x83f) + op(0x803) + field(0x40000000) +
                  op(0x101) + op(0x83e) + op(0x80f) + field(0x11223344) + field(0) + op(1) +
                  op(0x834) + field(0x6f769889) + op(1) + op(0x835) + field(0x3198fd01) + op(1) +
                  line("!") + op(0x82b);
    string function =
        op(0x802) + op(0x60) + field(15) + op(0xfffe) + integer(1) + op(0x118) + op(0x82b);
    auto script = mjo(code + function);
    script.replace(28, 8, field(0x11223344) + field(code.size()));
    write(root / "main.mjo", script);
    write(root / "invalid.mjo", mjo(op(0x208) + string(8, 0) + line("bad")));
    Archive arc;
    Player p;
    assert(arc.scan(root.string().c_str()));
    assert(p.start(arc, "main") && p.text == "15!" && p.scene.music == "track" &&
           p.scene.voice == "speaker" && p.scene.effect == "effect");
    assert(!p.start(arc, "invalid"));
    cout << "Local calls, arrays, real arithmetic, conversions and sound commands passed" << endl;
}

static void fixture(const fs::path &root) {
    write(root / "index.tsv", "1\tnested/scenario.arc\n");
    write(root / "title.txt", "Fixture\n");
    auto dir = root / "data/nested";
    write(dir / "scenario.arc", archive(3, "game.mjo", mjo(line("base") + op(0x82b))));
    write(dir / "update.arc", archive(2, "game.mjo", mjo(line("older") + op(0x82b))));
    string branch = line("left") + op(0x82b);
    string code = str(0x801, "sky") + op(0x810) + field(0xa4eb1e4c) + field(0) + op(1) +
                  line("first") + line("second") + str(0x801, "B") + str(0x801, "A") + op(0x80f) +
                  field(0x0a7a489c) + field(0) + op(2) + op(0x830) + field(0) + op(0x800) +
                  field(1) + op(0x831) + field(branch.size()) + branch + line("right") + op(0x82b);
    write(dir / "update10.arc", archive(1, "GAME.MJO", mjo(code)));
    write(dir / "update2.arc", archive(1, "game.mjo", mjo(line("old") + op(0x82b))));
    string rgb = string("\x98\x5a\x92\x9a"
                        "TC00",
                        8) +
                 field(2) + field(1) + field(4) + string("\x27\x54\x97\x80", 4);
    write(dir / "data.arc", archive(3, "sky.rct", rgb));
    write(dir / "broken.arc", archive(1, "broken.mjo", "bad").substr(0, 39));
    Archive arc;
    assert(arc.scan((root / "data").string().c_str()));
    assert(!arc.find("broken.mjo"));
    Image img;
    assert(loadImage(arc, "sky", img));
    assert(img.rgba.size() == 2 && img.rgba[0] == 0xff275497 && img.rgba[0] == img.rgba[1]);
    Bytes tmp;
    u8 bad[] = {0, 0, 0, 0x84};
    assert(!unpack(bad, bad + 4, 2, 1, false, tmp));
    Player p;
    assert(p.start(arc, "game") && p.text == "first");
    assert(p.step() && p.text == "second");
    assert(p.step() && p.choices.size() == 2);
    assert(p.step(0) && p.text == "left");
    Bookmark b = p.mark;
    assert(p.restore(arc, "game", b) && p.text == "left");
    b.answers[0] = 1;
    assert(p.restore(arc, "game", b) && p.text == "right");
    b.answers[0] = 12;
    assert(!p.restore(arc, "game", b));
    write(dir / "update11.arc", archive(1, "game.mjo", mjo(op(0x82c) + field(0xfffffffa))));
    assert(arc.scan((root / "data").string().c_str()) && !p.start(arc, "game"));
    fs::remove(dir / "update11.arc");
}

#ifdef _WIN32
static void pipeline(const string &dll, const fs::path &root) {
    const string pipeline = (root.parent_path() / "pipeline.dll").string();
    auto run = [&](string title, string order, bool rescan = false) {
        write(root / "title.txt", title);
        ocha::Engine host("", &order);
        return host.analyze(root.string(), rescan);
    };
    const string before = pipeline + "," + dll, after = dll + "," + pipeline;
    auto report = run("first", before);
    assert(report.find("engine_id\tpipeline\n") != string::npos &&
           report.find("cover\timages/pipeline.png\n") != string::npos &&
           report.find("tools\tprepared\n") != string::npos);
    assert(run("first", before, true).find("tools\tprepared\n") == string::npos);
    assert(run("first", after).find("engine_id\tmajiro\n") != string::npos);
    assert(run("stop", after).find("engine_id\tmajiro\n") != string::npos);
    report = run("index", before);
    assert(report.find("engine_id\tpipeline\n") != string::npos &&
           report.find("playable\tno\n") != string::npos &&
           report.find("tools\tprepared\n") != string::npos);
    report = run("pass", before);
    assert(report.find("engine_id\tmajiro\n") != string::npos &&
           report.find("pipeline.exe") == string::npos &&
           report.find("images/pipeline.png") == string::npos &&
           report.find("tools\tprepared\n") == string::npos);
    for (auto title : {"bad-parse", "negative-parse"}) {
        try {
            run(title, before);
            assert(false && "invalid stage result accepted");
        } catch (const runtime_error &error) {
            assert(string(error.what()).find("pipeline") != string::npos);
        }
    }
    assert(run("none", "").find("engine_id\t\n") != string::npos);
    write(root / "title.txt", "Fixture");
    ocha::Engine a("", &before), b("", &before);
    a.open(root.string());
    b.open(root.string());
    const auto first = a.frameResponseJson(1);
    assert(first.find(R"("revision":1)") != string::npos && first.find("MouseRight") != string::npos);
    assert(a.frameResponseJson(1).find("panel") == string::npos);
    ocha::FrameBuffer out{};
    assert(a.framePacket(out, .016f) == ocha::Animating && out.length == 0 && !out.data);
    assert(!a.dispatchControl(103, 0, 3, 1, OCHA_DEV_POINTER) && !a.dispatchControl(103, 0, 12, 1, OCHA_DEV_POINTER));
    assert(!a.dispatchControl(104, 0, 2, 1, OCHA_DEV_POINTER) && !a.dispatchControl(102, 0, -1, 1, OCHA_DEV_POINTER));
    assert(!a.dispatchControl(101, OCHA_PHASE_UP, 0, 1, OCHA_DEV_POINTER));
    assert(!a.dispatchControl(100, OCHA_PHASE_UP, 0, 1, OCHA_DEV_POINTER));
    assert(a.dispatchControl(100, OCHA_PHASE_DOWN, 0, 1, OCHA_DEV_POINTER));
    assert(!a.dispatchControl(100, OCHA_PHASE_UP, 0, 1, OCHA_DEV_KEY));
    assert(a.frameResponseJson(1).find("panel") == string::npos);
    assert(a.dispatchControl(100, OCHA_PHASE_UP, 0, 1, OCHA_DEV_POINTER));
    const auto changed = a.frameResponseJson(1, .016f);
    assert(changed.find(R"("id":101)") != string::npos);
    assert(!a.dispatchControl(100, OCHA_PHASE_UP, 0, 1, OCHA_DEV_POINTER) && !a.dispatchControl(103, 0, 2, 1, OCHA_DEV_POINTER));
    assert(a.dispatchControl(103, 0, 4, 2, OCHA_DEV_POINTER));
    assert(a.frameResponseJson(1).find(R"("label":"Volume","value":4)") != string::npos);
    assert(a.dispatchControl(104, 0, 1, 3, OCHA_DEV_POINTER));
    assert(a.frameResponseJson(1).find(R"("label":"Speed","value":1)") != string::npos);
    assert(a.dispatchControl(101, OCHA_PHASE_DOWN, 0, 4, OCHA_DEV_POINTER));
    assert(a.dispatchControl(102, 0, 0, 4, OCHA_DEV_POINTER));
    const auto retired = a.frameResponseJson(1);
    assert(retired.find(R"("id":100)") != string::npos && retired.find("released") != string::npos);
    assert(!a.dispatchControl(101, OCHA_PHASE_UP, 0, 4, OCHA_DEV_POINTER));
    assert(b.frameResponseJson(1) == first);
    OchaEvent life{};
    life.type = OCHA_PAUSE;
    assert(b.dispatch(life));
    assert(b.frameResponseJson(1).find("Paused") != string::npos);
    life.type = OCHA_RESUME;
    assert(b.dispatch(life));
    assert(b.frameResponseJson(1).find("Play") != string::npos);
    life.type = OCHA_STOP;
    a.dispatch(life);
    assert(a.resolveAction("MouseRight", OCHA_DEV_POINTER) == OCHA_ACT_NONE);
    a.open(root.string());
    assert(a.frameResponseJson(1).find(R"("label":"Volume","value":0)") != string::npos);
    cout << "Independent instances, lifecycle, UI deltas, config validation and GPU-only frame passed" << endl;
    cout << "Ordered stages, metadata isolation, stage results and early exit passed" << endl;
}
#endif

struct Surface {
#ifdef __ANDROID__
    AImageReader *reader = nullptr;
    ANativeWindow *window = nullptr;
    Surface() {
        assert(AImageReader_new(640, 360, AIMAGE_FORMAT_RGBA_8888, 3, &reader) == AMEDIA_OK);
        assert(AImageReader_getWindow(reader, &window) == AMEDIA_OK);
    }
    ~Surface() { AImageReader_delete(reader); }
    u32 pixel() {
        AImage *image = nullptr;
        for (int i = 0; i < 100 && !image; ++i) {
            AImageReader_acquireLatestImage(reader, &image);
            if (!image)
                usleep(5000);
        }
        assert(image);
        uint8_t *data = nullptr;
        int len = 0;
        assert(AImage_getPlaneData(image, 0, &data, &len) == AMEDIA_OK && len > 4);
        u32 color = le(data);
        AImage_delete(image);
        return color;
    }
#else
    void *window = this;
    u32 pixel() { return 0; }
#endif
};

static void hostTest(const string &dll, const fs::path &root, bool real) {
    Surface output;
    ocha::Engine e("", &dll);
    auto report = e.analyze(root.string(), true);
    assert(report.find("engine_id\tmajiro\n") != string::npos &&
           report.find("playable\tyes\n") != string::npos);
    e.open(root.string());
    assert(e.frameResponseJson(7).find("开始游戏") != string::npos);
    e.setSurface(output.window, 640, 360);
    auto title = output.pixel();
    auto frame = [&]() {
        auto j = e.frameResponseJson(7);
        output.pixel();
        return j;
    };
    auto key = [&](const char *code) {
        e.dispatchInput(code, OCHA_PHASE_UP, 0, 0, OCHA_DEV_KEY);
        return frame();
    };
    auto touch = [&](float x, float y) {
        OchaEvent ev{};
        ev.type = OCHA_TOUCH;
        ev.device = OCHA_DEV_POINTER;
        ev.phase = OCHA_PHASE_UP;
        ev.x = x;
        ev.y = y;
        e.dispatch(ev);
    };
    auto menu = frame();
    assert(menu.find("开始游戏") != string::npos);
    if (real)
        assert(menu.find(".ttf") != string::npos);
    touch(715, 184);
    string first = e.frameResponseJson(7);
    auto start = output.pixel();
#ifdef __ANDROID__
    assert(start != title && (start & 0xffffff) == 0x275497);
#else
    (void)start;
    (void)title;
#endif
    assert(first.find(real ? "春。" : "first") != string::npos);
    key("F5");
    auto second = key("Enter");
    assert(second.find(real ? "４月。" : "second") != string::npos);
    assert(key("F9").find(real ? "春。" : "first") != string::npos);
    key("KeyH");
    assert(frame().find("\"texts\":[]") != string::npos);
    key("Enter");
    key("Enter");
    if (!real) {
        assert(key("Enter").find("\"A\"") != string::npos);
        key("ArrowDown");
        assert(key("Enter").find("right") != string::npos);
    } else
        for (int i = 0; i < 65; ++i)
            key("Space");
    assert(key("KeyS").find("保存进度") != string::npos);
    touch(594, 260);
    frame();
    key("KeyL");
    touch(594, 260);
    frame();
    e.setSurface(nullptr, 0, 0);
    e.setSurface(output.window, 640, 360);
    output.pixel();
    OchaEvent ev{};
    ev.type = OCHA_PAUSE;
    e.dispatch(ev);
    ev.type = OCHA_RESUME;
    e.dispatch(ev);
    ev.type = OCHA_STOP;
    e.dispatch(ev);
    e.open(root.string());
    e.setSurface(output.window, 640, 360);
    output.pixel();
    assert(frame().find("继续游戏") != string::npos);
    assert(key("F9").find(real ? "春。" : "first") != string::npos);
    e.dispatch(ev);
    cout << "Majiro host, input, surface and save/load passed" << endl;
}

static void regression(const fs::path &root) {
    Archive arc;
    assert(arc.scan((root / "data").string().c_str()));
    assert(arc.fontSize && arc.find("game.mjo") && arc.find("majiro.env"));
    assert(arc.find("01冒頭.mjo")->path.ends_with("update2.arc"));
    assert(setting(arc.config("majiro.env"), "APPNAME") == "すみれ");
    Image image;
    for (auto name : {"title_base", "01bg0013", "sin_s_01", "pink_a_g", "pink_39",
                      "ログイン_キャラ", "ログイン_キャラ2"}) {
        assert(loadImage(arc, name, image));
        assert(image.w * image.h == image.rgba.size());
        if (string(name) == "sin_s_01") {
            auto solid = count_if(image.rgba.begin(), image.rgba.end(),
                                  [](u32 c) { return (c >> 24) == 255; });
            assert(solid > 0 && size_t(solid) < image.rgba.size());
        }
    }
    ocha::Engine engine("");
    OchaHost h{};
    h.abi = OCHA_ABI;
    h.size = sizeof h;
    h.context = &engine;
    h.lib_open = [](void *p, const char *lib) {
        return static_cast<ocha::Engine *>(p)->openLib(lib);
    };
    h.lib_sym = [](void *p, void *handle, const char *s) {
        return static_cast<ocha::Engine *>(p)->libSymbol(handle, s);
    };
    h.lib_close = [](void *p, void *handle) { static_cast<ocha::Engine *>(p)->closeLib(handle); };
    Vorbis lib;
    lib.load(&h);
    assert(lib.open);
    for (auto name : {"pl_v", "pl115", "shin_0002", "gaya1", "c86tae_0038"}) {
        Track t(lib);
        assert(t.open(arc, name, true));
        bool signal = false;
        for (int j = 0; j < 120; ++j) {
            float pcm[1920]{};
            assert(t.mix(pcm, 960, 1));
            for (float v : pcm)
                if (v > 0.0001f || v < -0.0001f)
                    signal = true;
        }
        assert(signal);
    }
    engine.closeLib(lib.handle);
    cout << "SUMIRE image, font selection, OGG and WAV tests passed" << endl;
    set<string> paths;
    for (int route = 0; route < 15; ++route) {
        Player p;
        assert(p.start(arc, "game"));
        int visits = 0;
        do {
            assert(!p.frames.empty() && p.mark.page < 32000);
            paths.insert(p.frames.back().file);
            assert(arc.find(p.scene.background + ".rct"));
            if (p.choices.empty()) {
                assert(!p.text.empty());
                if (!p.step())
                    break;
            } else {
                assert(p.choices.size() >= 2);
                int answer = route % p.choices.size();
                // This map returns to itself after a short story. The last
                // region closes it. Cover each optional story once.
                if (p.choices.size() == 9)
                    answer = 8;
                if (route >= 6) {
                    answer = route % 2;
                    if (!p.mark.count)
                        answer = 1;
                    if (p.choices.size() == 9)
                        answer = visits++ ? 8 : route - 6;
                }
                if (!p.mark.count) {
                    assert(p.choices.size() == 3);
                    assert(p.choices.front().label == "前往其他教室");
                    Player replay;
                    assert(replay.restore(arc, "game", p.mark));
                    assert(replay.choices.size() == p.choices.size());
                }
                assert(p.step(answer));
            }
        } while (!p.ended);
        assert(p.ended && !p.failed && p.mark.page > 15000);
        cout << "SUMIRE route " << route + 1 << " completed, " << p.mark.page << " pages, "
             << p.mark.count << " choices" << endl;
    }
    cout << "Visited " << paths.size() << " scripts with user input" << endl;
}

int main(int argc, char **argv) {
    assert(argc >= 3);
    try {
        string dll = argv[1];
        fs::path root = fs::path(argv[2]) / "synthetic";
        assert(ocha::Engine::inspectPlugin(dll).starts_with("engines\tmajiro\t"));
        variants(dll, root.parent_path() / "variants");
        commands(root.parent_path() / "commands");
        fixture(root);
#ifdef _WIN32
        pipeline(dll, root);
#endif
        write(root / "majiro.save", "existing");
        hostTest(dll, root, false);
        assert(fs::file_size(root / "majiro.save") == 8 && fs::exists(root / "majiro-v2.save"));
        if (argc > 3) {
            hostTest(dll, argv[3], true);
            regression(argv[3]);
        }
    } catch (const exception &e) {
        cerr << e.what() << endl;
        return 1;
    }
}
