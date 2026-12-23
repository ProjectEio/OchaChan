#pragma once
namespace native_scenarios {
namespace mwb_fixture {
static string be(unsigned n) {
    string out = little(n);
    reverse(out.begin(), out.end());
    return out;
}
static string mwb(int bad) {
    auto token = [](int type, unsigned n) { return char(type) + be(n); };
    auto str = [&](const string &s) { return token(0x1a, unsigned(s.size())) + s + char(0); };
    auto list = [&](unsigned n) { return token(0x20, n); };
    auto def = [&](string s, unsigned id) {
        return str(s) + token(5, id) + token(5, ~0u) + token(5, 1);
    };
    auto command = [&](unsigned id, string s) {
        return token(0x15, 5) + token(6, 1) + char(7) + be(0) + be(id) + str(s);
    };
    auto arg = [&](int flags, int attr) { return token(0x15, flags) + token(6, attr); };
    auto page = [&](string s) { return list(1) + arg(4, 8) + str(s) + '!'; };
    string empty = list(0) + '!';
    string intro = list(2) + arg(0, 35) + command(910, "text") + '!';
    string end = list(2) + arg(0, 35) + command(911, "endtext") + '!';
    string raw = empty + empty + list(2) + def("text", 910) +
                 def(bad == 1 ? "go" : "endtext", 911) + '!' + list(bad == 2 ? 2 : 1) +
                 str("story.txt") + empty + empty + list(7);
    raw += bad == 3 ? page("outside") : intro;
    raw += page("River") + page(bad == 4 ? "\xed\xa0\x80" : "Breeze") + end;
    raw += list(5) + arg(0, 35) + command(bad == 5 ? 2000 : 910, bad == 6 ? "wrong" : "text") +
           arg(0, 40) + arg(4, bad == 7 ? 2 : 5) + str("Mira") + arg(0, 41) + '!';
    raw += page("Home") + (bad == 8 ? intro : end) + "!!";
    if (bad == 9)
        raw += "trailing";
    if (bad == 10)
        raw[4] = char(255);
    auto data = storedZlib(raw);
    if (bad == 11)
        data.back() ^= 1;
    string h = "ZMOA";
    h.resize(16);
    return h + little(bad == 12 ? 1 : 100) + little(unsigned(raw.size())) +
           little(unsigned(data.size()) + (bad == 13)) + data;
}
static string gxp(string script, bool invalid) {
    string name;
    for (char c : "bincode\\moacode.mwb"s)
        name += c + string(1, 0);
    auto size = unsigned(name.size() + 34);
    auto len = unsigned(script.size());
    return "GXP\0"s + little(100) + little(0x10203040) + little(1) + little(0) + little(0) +
           little(1) + little(size) + little(len) + little(0) + little(48 + size) + little(0) +
           little(size) + little(len) + little(0) + little(unsigned(name.size() / 2)) +
           string(8, 0) + little(invalid ? 1 : 0) + little(0) + name + string(2, 0) + script;
}
} // namespace mwb_fixture
static void playGiga(ocha::Engine &host, const fs::path &root) {
    using namespace mwb_fixture;
    for (int i = 0; i < 17; ++i) {
        Game game(host, root / to_string(i));
        auto data = mwb(i >= 2 && i <= 14 ? i - 1 : 0);
        if (i == 1 || i == 15)
            game.add("bincode.gxp", gxp(data, i == 15));
        else {
            if (i == 16)
                data.resize(29);
            game.add("bincode/moacode.mwb", data);
        }
        game.check("giga", i < 2);
        if (i < 2) {
            game.expect("Enter", "River");
            game.key("F5");
            game.expect("Enter", "Breeze");
            game.expect("F9", "River");
            game.expect("Enter", "Breeze");
            game.expect("Enter", "Mira");
            game.expect("Enter", "剧本已结束");
            game.stop();
        }
    }
}
} // namespace native_scenarios
