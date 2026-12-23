#include "engine.hpp"
#include "image.hpp"
#include "script.hpp"
#include "sound.hpp"
#include "reader.hpp"
#include "movie.hpp"
#include "audio.hpp"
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

static void authoredMenu(const string &dll, const fs::path &root) {
    auto integer = [](int n) { return op(0x800) + field(u32(n)); };
    auto function = [](u32 id, int argc, bool result = false) {
        return op(result ? 0x80f : 0x810) + field(id) + field(0) + op(argc);
    };
    auto add = [&](int action, int x, int y) {
        return integer(35) + integer(90) + integer(y) + integer(x) + integer(action) +
               function(0xffc5bc91, 5);
    };
    // Deliberately different order, coordinates and result IDs. The
    // highlighted button is the one identified by the active script.
    string code = str(0x801, "lake") + function(0xa4eb1e4c, 1) + str(0x801, "focus") +
                  function(0x1fbc7927, 1) + add(99, 20, 30) + add(37, 370, 110) + add(5, 64, 265) +
                  integer(0) + function(0x8b171887, 1, true) + op(0x830) + field(0);
    string jump = str(0x801, "game") + op(0x835) + field(0x718ef651) + op(1);
    code += integer(37) + op(0x831) + field(jump.size()) + jump;
    string config = function(0xc609adb6, 0);
    code += integer(99) + op(0x831) + field(config.size() + 6) + config;
    code += op(0x82c) + field(0u - u32(code.size() + 6));
    code += integer(0) + str(0x801, "Leave?") + function(0xefa43bbd, 2, true);
    code += op(0x82e) + field(0u - u32(code.size() + 6));
    code += op(0x835) + field(0x3704c919) + op(0);

    auto dir = root / "data" / "novel";
    write(root / "title.txt", "Menu");
    write(root / "index.tsv", "1\tnovel/start.mjo\n1\tnovel/game.mjo\n");
    write(dir / "Majiro.env", "STARTUP=start.mjo\nCLIENT_WIDTH=640\nCLIENT_HEIGHT=360\n");
    write(dir / "start.mjo", mjo(code));
    write(dir / "game.mjo", mjo(line("Harbor") + line("Bay") + op(0x82b)));
    string bmp = "BM" + field(58) + field(0) + field(54) + field(40) + field(1) + field(1) + op(1) +
                 op(24) + string(24, 0);
    write(dir / "lake.bmp", bmp + "ABC ");
    write(dir / "focus.bmp", bmp + "XYZ ");
    Archive arc;
    assert(arc.scan((root / "data").string().c_str()));
    Player vm;
    assert(vm.start(arc, "start") && vm.graphicMenu() && vm.choices.size() == 3);
    assert(vm.choices[1].result == 37 && vm.choices[1].x == 740 && vm.choices[1].y == 220);
    assert(vm.step(1) && vm.text == "Harbor");
    Saves old{};
    old.fingerprint = arc.fingerprint;
    old.quick.page = 2;
    old.latest.page = 1;
    auto bytes = string(reinterpret_cast<const char *>(&old), sizeof(old));
    write(root / "majiro-v2.save", bytes);
    ocha::Engine e("", &dll);
    auto report = e.analyze(root.string(), false);
    assert(report.find("metadata\tstart.mjo\n") != report.npos);
    e.open(root.string());
    auto key = [&](const char *name) {
        e.dispatchInput(name, OCHA_PHASE_UP, 0, 0, OCHA_DEV_KEY);
        return e.frameResponseJson(1, .1f);
    };
    auto title = e.frameResponseJson(1);
    assert(title.find("设置") < title.find("开始游戏") && title.find("继续游戏") != title.npos);
    assert(key("Enter").find("自动间隔") != string::npos);
    key("Escape");
    assert(key("F9").find("Bay") != string::npos);
    assert(key("Enter").find("剧本已结束") != string::npos);
    OchaEvent tap{};
    tap.type = OCHA_TOUCH;
    tap.device = OCHA_DEV_POINTER;
    tap.phase = OCHA_PHASE_UP;
    tap.x = 810;
    tap.y = 250;
    e.dispatch(tap);
    assert(e.frameResponseJson(2).find("Harbor") != string::npos);
    key("F5");
    key("Enter");
    assert(key("F9").find("Harbor") != string::npos);
    key("Enter");
    key("Enter");
    key("ArrowDown");
    key("ArrowDown");
    assert(key("Enter").find("Leave?") != string::npos);
    auto closing = key("Enter");
    assert(closing.find("[\"close_game\",\"1\"]") != string::npos);
    OchaEvent stop{};
    stop.type = OCHA_STOP;
    e.dispatch(stop);
    ifstream input(root / "majiro-v2.save", ios::binary);
    string previous(istreambuf_iterator<char>(input), {});
    assert(previous == bytes);
    assert(fs::is_regular_file(root / "majiro-menu-v1.save"));
    cout << "PASS Majiro authored layout, menu commands, transfer, old bookmarks and close" << endl;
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
    // An explicit STARTUP takes priority even if a different main script
    // could reach a valid first page.
    for (auto missing : {"missing", "noise", "invalid"}) {
        write(dir / "Majiro.env", "STARTUP "s + missing);
        write(dir / "invalid.mjo", mjo(op(0xfffe)));
        auto invalid = e.analyze(root.string(), false);
        assert(invalid.find("engine_id\tmajiro\n") != string::npos &&
               invalid.find("playable\tno\n") != string::npos);
    }
    write(dir / "Majiro.env", "STARTUP story");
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

static void soundChannels(const fs::path &root) {
    auto wave = [](unsigned amp) {
        string pcm;
        for (unsigned i = 0; i < 1000; ++i)
            pcm += op(amp);
        return "RIFF"s + field(36 + pcm.size()) + "WAVEfmt " + field(16) + op(1) + op(1) +
               field(48000) + field(96000) + op(2) + op(16) + "data" + field(pcm.size()) + pcm;
    };
    auto integer = [](int n) { return op(0x800) + field(u32(n)); };
    auto invoke = [](u32 id, u32 n) { return op(0x835) + field(id) + op(n); };
    string play = integer(1) + str(0x801, "bass.wav") + invoke(0xf62e3ca7, 2) + integer(-1000) +
                  invoke(0x7f918815, 1) + str(0x801, "bell") + invoke(0x708b0256, 1) +
                  integer(1000) + invoke(0xb8155ff4, 1) + integer(500) + invoke(0xe799eac8, 1) +
                  str(0x801, "clap") + integer(6) + invoke(0x8424cf12, 2);
    string stop = integer(6) + invoke(0xdfcf9f75, 1) + integer(10) + invoke(0x926c13e5, 1);
    write(root / "main.mjo", mjo(play + line("Chord") + stop + line("Fade") +
                                 invoke(0x546f69c3, 0) + line("Quiet") + op(0x82b)));
    write(root / "bad.mjo", mjo(integer(1000) + invoke(0xdfcf9f75, 1) + line("bad")));
    write(root / "bass.wav", wave(8192));
    write(root / "bass.ogg", "corrupt alternate");
    write(root / "bell.wav", wave(4096));
    write(root / "clap.wav", wave(2048));
    Archive a;
    Player p;
    assert(a.scan(root.string().c_str()));
    assert(!p.start(a, "bad"));
    assert(p.start(a, "main") && p.text == "Chord");
    ocha::majiro::Mixer m;
    m.playing = true;
    m.volume[2] = 1;
    assert(m.apply(a, p.audio, false));
    float initial[2]{};
    m.mix(initial, 1);
    assert(initial[0] == .3125f && initial[1] == .125f);
    assert(m.tracks[2]->loop && !m.tracks[3]->loop && m.tracks[AudioState::numbered + 6]);
    assert(p.step() && p.text == "Fade" && m.apply(a, p.audio, false));
    float tail[1000]{};
    m.mix(tail, 500);
    assert(tail[0] == .25f && tail[1] == .0625f && tail[480] == .125f && tail[481] == .0625f);
    assert(tail[960] == 0.f && tail[961] == .0625f);
    assert(!m.tracks[2] && m.tracks[3] && !m.tracks[AudioState::numbered + 6]);
    assert(p.step() && p.text == "Quiet" && m.apply(a, p.audio, false) && !m.hasAudio());
    assert(p.restore(a, "main", Bookmark{1}) && p.restored && m.apply(a, p.audio, true));
    float again[2]{};
    m.mix(again, 1);
    assert(initial[0] == again[0] && initial[1] == again[1]);
    assert(p.step() && !p.restored);
    cout << "PASS Majiro independent numbered effects, pan, volume, sample fade and replay" << endl;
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
    assert(first.find(R"("revision":1)") != string::npos &&
           first.find("MouseRight") != string::npos);
    assert(a.frameResponseJson(1).find("panel") == string::npos);
    ocha::FrameBuffer out{};
    assert(a.framePacket(out, .016f) == ocha::Animating && out.length == 0 && !out.data);
    assert(!a.dispatchControl(103, 0, 3, 1, OCHA_DEV_POINTER) &&
           !a.dispatchControl(103, 0, 12, 1, OCHA_DEV_POINTER));
    assert(!a.dispatchControl(104, 0, 2, 1, OCHA_DEV_POINTER) &&
           !a.dispatchControl(102, 0, -1, 1, OCHA_DEV_POINTER));
    assert(!a.dispatchControl(101, OCHA_PHASE_UP, 0, 1, OCHA_DEV_POINTER));
    assert(!a.dispatchControl(100, OCHA_PHASE_UP, 0, 1, OCHA_DEV_POINTER));
    assert(a.dispatchControl(100, OCHA_PHASE_DOWN, 0, 1, OCHA_DEV_POINTER));
    assert(!a.dispatchControl(100, OCHA_PHASE_UP, 0, 1, OCHA_DEV_KEY));
    assert(a.frameResponseJson(1).find("panel") == string::npos);
    assert(a.dispatchControl(100, OCHA_PHASE_UP, 0, 1, OCHA_DEV_POINTER));
    const auto changed = a.frameResponseJson(1, .016f);
    assert(changed.find(R"("id":101)") != string::npos);
    assert(!a.dispatchControl(100, OCHA_PHASE_UP, 0, 1, OCHA_DEV_POINTER) &&
           !a.dispatchControl(103, 0, 2, 1, OCHA_DEV_POINTER));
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
    cout << "Independent instances, lifecycle, UI deltas, config validation and GPU-only frame "
            "passed"
         << endl;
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
    u32 digest = 0;
    // Sample across the viewport above the dialogue panel.
    static constexpr int xs[] = {0, 32, 111, 236, 375, 463, 551, 639};
    static constexpr int ys[] = {0, 19, 71, 118, 162, 208, 238};
    u32 colors[size(ys)][size(xs)]{};
    void background(const Image &source) const {
        assert(source.w && source.h && source.rgba.size() == source.w * source.h);
        for (size_t row = 0; row < size(ys); ++row)
            for (size_t col = 0; col < size(xs); ++col) {
                // GLES samples at texel centres with linear interpolation.
                double u = clamp((xs[col] + .5) * source.w / 640 - .5, 0., source.w - 1.);
                double v = clamp((ys[row] + .5) * source.h / 360 - .5, 0., source.h - 1.);
                unsigned x = unsigned(u), y = unsigned(v);
                for (unsigned shift : {0u, 8u, 16u, 24u}) {
                    auto channel = [&](unsigned a, unsigned b) -> double {
                        size_t p = min(b, source.h - 1) * source.w + min(a, source.w - 1);
                        return (source.rgba[p] >> shift) & 255;
                    };
                    double top = lerp(channel(x, y), channel(x + 1, y), u - x);
                    double bottom = lerp(channel(x, y + 1), channel(x + 1, y + 1), u - x);
                    int expected = int(lround(lerp(top, bottom, v - y)));
                    int actual = int((colors[row][col] >> shift) & 255);
                    assert(abs(actual - expected) <= 2);
                }
            }
    }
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
        int stride = 0;
        assert(AImage_getPlaneRowStride(image, 0, &stride) == AMEDIA_OK && stride >= 4 * 640 &&
               len >= stride * 359 + 4 * 640);
        for (size_t row = 0; row < size(ys); ++row)
            for (size_t col = 0; col < size(xs); ++col)
                colors[row][col] = le(data + ys[row] * stride + xs[col] * 4);
        digest = 2166136261u;
        for (int y = 0; y < 360; y += 2)
            for (int x = 0; x < 640; x += 2)
                digest = (digest ^ le(data + y * stride + 4 * x)) * 16777619u;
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
    auto settle = [&](bool attached) {
        auto take = [&](float dt) {
            string v = e.frameResponseJson(7, dt);
            if (attached)
                output.pixel();
            return v;
        };
        auto current = take(0);
        if (current.find("跳过等待") != string::npos) {
            for (int i = 0; i < 600; ++i) {
                current = take(.1f);
                if (current.find("panel") != string::npos &&
                    current.find("跳过等待") == string::npos)
                    return current;
            }
            assert(false && "wait did not complete");
        }
        return current;
    };
    auto boot = settle(false);
#ifdef __ANDROID__
    // Keep the local tests silent without changing system audio settings.
    if (real) {
        e.dispatchInput("F10", OCHA_PHASE_UP, 0, 0, OCHA_DEV_KEY);
        for (int i = 0; i < 3; ++i) {
            OchaEvent level{};
            level.type = OCHA_CONFIG;
            level.action = 120 + i;
            level.value = 0;
            e.dispatch(level);
        }
        e.dispatchInput("Escape", OCHA_PHASE_UP, 0, 0, OCHA_DEV_KEY);
    }
#endif
    assert(boot.find("开始游戏") != string::npos);
    if (real) {
        assert(report.find("metadata\tstart.mjo\n") != string::npos);
        assert(boot.find("读取存档") != string::npos && boot.find("设置") != string::npos &&
               boot.find("确认操作") != string::npos);
    }
    e.setSurface(output.window, 640, 360);
    auto title = output.pixel();
    auto frame = [&]() { return settle(true); };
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
    if (real) {
        // On an authored menu the labels are SDK controls. The text overlay
        // must not paint a second generic "start game" button on the image.
        assert(menu.find(".ttf") != string::npos && menu.find("开始游戏") == string::npos);
#ifdef __ANDROID__
        auto startHighlight = output.digest;
        key("ArrowDown");
        assert(startHighlight != output.digest);
        key("ArrowUp");
        assert(startHighlight == output.digest);
#endif
        touch(710, 232);
        assert(frame().find("读取存档") != string::npos);
        key("Escape");
        touch(710, 292);
        assert(frame().find("自动间隔") != string::npos);
        key("Escape");
        touch(710, 470);
        auto confirm = frame();
        assert(confirm.find("\"是\"") != string::npos && confirm.find("\"否\"") != string::npos);
        key("ArrowDown");
        auto cancelled = key("Enter");
        assert(cancelled.find("开始游戏") != string::npos &&
               cancelled.find("close_game") == string::npos);
    } else
        assert(menu.find("开始游戏") != string::npos);
    touch(715, 184);
    string first = frame();
    e.frameResponseJson(7);
    auto start = output.pixel();
#ifdef __ANDROID__
    if (real) {
        // The real title script transfers to a scene with a timed fade.
        // Sample it until the original background has replaced the menu.
        assert(first.find("[\"animating\",\"1\"]") != string::npos);
        set<u32> samples{output.digest};
        int elapsed = 0;
        for (int step = 0; step < 32; ++step) {
            auto state = e.frameResponseJson(7, .1f);
            elapsed += 100;
            start = output.pixel();
            samples.insert(output.digest);
            if (state.find("[\"animating\",\"0\"]") != string::npos)
                break;
        }
        Archive files;
        Player reference;
        Image image;
        assert(files.scan((root / "data").string().c_str()));
        assert(reference.start(files, setting(files.environment, "STARTUP")));
        while (reference.waitMs)
            assert(reference.step());
        assert(reference.step(0));
        while (reference.waitMs)
            assert(reference.step());
        assert(samples.size() > 4 && abs(elapsed - reference.scene.duration()) <= 100);
        assert(loadImage(files, reference.scene.background, image));
        output.background(image);
    } else
        assert((start & 0xffffff) == 0x275497);
    assert(start != title);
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
    if (real) {
        e.setSurface(nullptr, 0, 0);
        auto send = [&](const char *code) {
            assert(e.dispatchInput(code, OCHA_PHASE_UP, 0, 0, OCHA_DEV_KEY));
            return settle(false);
        };
        for (int page = 2; page < 467; ++page)
            send("Space");
        send("F5");
        auto checkPage = [&](unsigned expected) {
            Saves saved{};
            assert(ocha::runtime::loadSaveFile(root.string().c_str(), "majiro-menu-v1", &saved,
                                               sizeof saved));
            assert(saved.quick.page == 467 && saved.latest.page == expected);
        };
        checkPage(467);
        auto movie = send("Enter");
        assert(movie.find("跳过影片") != string::npos);
        checkPage(467);
        e.setSurface(output.window, 640, 360);
        output.pixel();
        set<u32> images;
        for (int step = 0; step < 55; ++step) {
            auto current = e.frameResponseJson(7, .1f);
            assert(current.find("[\"animating\",\"1\"]") != string::npos);
            output.pixel();
#ifdef __ANDROID__
            images.insert(output.digest);
#endif
        }
        OchaEvent life{};
        life.type = OCHA_PAUSE;
        e.dispatch(life);
#ifdef __ANDROID__
        assert(images.size() > 3);
        auto held = output.digest;
#endif
        e.setSurface(nullptr, 0, 0);
        e.setSurface(output.window, 640, 360);
        output.pixel();
        assert(e.frameResponseJson(7, .1f).find("[\"animating\",\"0\"]") != string::npos);
        output.pixel();
#ifdef __ANDROID__
        assert(held == output.digest);
#endif
        life.type = OCHA_RESUME;
        e.dispatch(life);
        assert(key("ControlLeft").find("跳过影片") == string::npos);
        checkPage(468);
        e.setSurface(nullptr, 0, 0);
        send("F9");
        checkPage(467);
        assert(send("Enter").find("跳过影片") != string::npos);
        int ticks = 0;
        for (; ticks < 1000; ++ticks) {
            auto state = e.frameResponseJson(7, .1f);
            // Every new panel includes the PageUp binding ("回看"). Only
            // the items list changes from the movie to the post-roll wait.
            if (state.find("跳过等待") != string::npos)
                break;
        }
        assert(ticks >= 965 && ticks < 980);
        checkPage(467);
        int wait = 0;
        for (; wait < 600; ++wait) {
            auto state = e.frameResponseJson(7, .1f);
            auto items = state.find("\"items\":[");
            if (items != string::npos && state.find("回看", items) != string::npos) {
                assert(state.find("\"texts\":[]") == string::npos);
                break;
            }
        }
        assert(wait < 600);
        checkPage(468);
        cout << "PASS Majiro movie input, surface restoration, pause, skip, replay and EOF" << endl;
    }
    e.dispatch(ev);
    cout << "Majiro host, input, surface and save/load passed" << endl;
}

static void movies(const Archive &arc, OchaHost &host) {
    struct Clip {
        string name;
        unsigned width, height, frames;
        double seconds;
        bool audio;
    };
    // Independent counts from ffprobe -count_frames on the original files.
    const Clip files[] = {
        {"0001.avi", 800, 600, 120, 4.004, false},   {"0002.avi", 800, 600, 60, 2.002, false},
        {"0003.avi", 800, 600, 60, 2.002, false},    {"09_00_2.avi", 800, 600, 51, 1.7, false},
        {"aka_op.mpg", 640, 480, 3450, 115.0, true}, {"sumire.wmv", 1280, 720, 2907, 97.10, true}};
    Movie film;
    Stage surface;
    for (auto &clip : files) {
        MovieCommand cmd;
        cmd.name = clip.name;
        assert(film.start(&host, arc, cmd, 1));
        unsigned count = 0;
        bool audible = false;
        set<u32> checksums;
        for (unsigned step = 0; !film.done(); ++step) {
            assert(step < 60 * 120 * 4);
            auto before = film.last;
            assert(film.advance(surface, step ? 1. / 60 : 0));
            if (before < film.last) {
                ++count;
                assert(film.width == clip.width && film.height == clip.height);
                u32 hash = 0;
                for (size_t i = 0; i < film.pixels.size(); i += 3079)
                    hash = (hash ^ film.pixels[i]) * 16777619;
                checksums.insert(hash);
            }
            float pcm[1600]{};
            film.mix(pcm, 800);
            for (float v : pcm) {
                assert(isfinite(v) && abs(v) <= 1);
                audible |= abs(v) > .01f;
            }
        }
        cout << "Movie " << clip.name << " frames=" << count << " distinct=" << checksums.size()
             << " seconds=" << film.end << " audio=" << audible << endl;
        assert(count == clip.frames && checksums.size() > 2);
        assert(abs(film.end - clip.seconds) < .25 && audible == clip.audio);
        film.stop(surface);
    }
}

static void regression(const string &dll, const fs::path &root) {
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
    auto dir = fs::path(dll).parent_path().string();
    h.plugin_dir = dir.c_str();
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
    movies(arc, h);
    set<string> paths;
    int delays = 0, animations = 0;

    set<string> seenMovies;
    for (int route = 0; route < 15; ++route) {
        Player p;
        auto startup = setting(arc.environment, "STARTUP");
        assert(!startup.empty() && p.start(arc, startup));
        auto settle = [&](bool ok) {
            while (ok && p.waitMs) {
                ++delays;
                if (p.sprites.remaining()) {
                    assert(p.sprites.live.size() == 1 && p.waitMs == 550);
                    int layer = p.sprites.live.begin()->first;
                    auto current = [&] { return p.scene.sprites.at(layer); };
                    auto initial = current();
                    assert(initial.alpha == 0 && initial.x == 512 && initial.y == 288 &&
                           abs(initial.scaleX - .1f) < .001f && initial.anchorX == .5f);
                    auto mark = p.mark;
                    p.animate(125);
                    assert(abs(current().alpha - .5f) < .005f &&
                           abs(current().scaleX - .325f) < .001f);
                    p.animate(125);
                    assert(current().alpha == 1 && abs(current().scaleX - .55f) < .001f);
                    p.animate(300);
                    assert(current().scaleX == 1 && p.mark.page == mark.page &&
                           !p.sprites.remaining());
                    ok = p.step();
                    assert(ok && p.graphicMenu() && p.choices.size() == 9 &&
                           p.sprites.live.empty() && p.scene.sprites.size() == 1 &&
                           p.scene.sprites.begin()->second.file == initial.file);
                    Player replay;
                    assert(replay.restore(arc, startup, p.mark));
                    assert(replay.graphicMenu() && replay.scene.sprites.size() == 1 &&
                           replay.scene.sprites.begin()->second.file == initial.file);
                    ++animations;
                } else
                    ok = p.step();
            }
            return ok;
        };
        assert(settle(true));
        assert(p.graphicMenu() && p.choices.size() == 5 && !p.highlight.empty() &&
               arc.hasImage(p.highlight) && p.choices[0].x == 582.5f);
        assert(settle(p.step(0)) && p.mark.count == 1 && p.transfer == "game.mjo");
        int visits = 0;
        do {
            assert(!p.frames.empty() && p.mark.page < 32000);
            paths.insert(p.frames.back().file);
            assert(arc.find(p.scene.background + ".rct"));
            if (p.movie.waiting) {
                auto page = p.mark.page;
                assert(p.movie.playing && arc.find(p.movie.name) && p.text.empty());
                if (p.movie.name == "sumire.wmv")
                    assert(page == 467 && p.movie.w == 1024 && p.movie.h == 576);
                else
                    assert(p.movie.x == 112 && p.movie.y == -12 && p.movie.w == 800 &&
                           p.movie.h == 600);
                bool first = seenMovies.insert(p.movie.name).second;
                assert(settle(p.step()) && p.mark.page == page + 1);
                if (first) {
                    Player replay;
                    assert(replay.restore(arc, startup, p.mark));
                    assert(!replay.movie.waiting && replay.text == p.text &&
                           replay.scene.background == p.scene.background);
                }
            } else if (p.choices.empty()) {
                assert(!p.text.empty());
                if (!settle(p.step()))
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
                    if (p.mark.count == 1)
                        answer = 1;
                    if (p.choices.size() == 9)
                        answer = visits++ ? 8 : route - 6;
                }
                if (p.mark.count == 1) {
                    assert(p.choices.size() == 3);
                    assert(p.choices.front().label == "前往其他教室");
                    Player replay;
                    assert(replay.restore(arc, startup, p.mark));
                    assert(replay.choices.size() == p.choices.size());
                }
                assert(settle(p.step(answer)));
            }
        } while (!p.ended);
        assert(p.ended && !p.failed && p.mark.page > 15000);
        cout << "SUMIRE route " << route + 1 << " completed, " << p.mark.page << " pages, "
             << p.mark.count << " choices" << endl;
    }
    assert(animations >= 19 && delays > 2000);
    cout << "PASS Majiro timed waits=" << delays << " animated maps=" << animations << endl;
    assert(seenMovies.size() == 5);
    cout << "Visited " << paths.size() << " scripts and " << seenMovies.size()
         << " movies with user input" << endl;
}

int main(int argc, char **argv) {
    assert(argc >= 3);
    try {
        string dll = argv[1];
        fs::path root = fs::path(argv[2]) / "synthetic";
        assert(ocha::Engine::inspectPlugin(dll).starts_with("engines\tmajiro\t"));
        variants(dll, root.parent_path() / "variants");
        commands(root.parent_path() / "commands");
        soundChannels(root.parent_path() / "channels");
        fixture(root);
        authoredMenu(dll, root.parent_path() / "authored");
#ifdef _WIN32
        pipeline(dll, root);
#endif
        write(root / "majiro.save", "existing");
        hostTest(dll, root, false);
        assert(fs::file_size(root / "majiro.save") == 8 && fs::exists(root / "majiro-v2.save"));
        if (argc > 3) {
            hostTest(dll, argv[3], true);
            regression(dll, argv[3]);
        }
    } catch (const exception &e) {
        cerr << e.what() << endl;
        return 1;
    }
}
