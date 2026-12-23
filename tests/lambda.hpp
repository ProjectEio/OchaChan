#pragma once
namespace native_scenarios {
namespace cls_fixture {
using Files = vector<pair<string, string>>;
static string pack(const Files &inputs) {
    string out(64 + 64 * inputs.size(), 0);
    out.replace(0, 12, "CLS_FILELINK");
    out.replace(16, 4, little(unsigned(inputs.size())));
    out.replace(24, 4, little(64));
    out.replace(28, 4, little(unsigned(out.size())));
    unsigned pos = 64, id = 1;
    for (auto &[key, data] : inputs) {
        assert(key.size() < 40);
        out.replace(pos, key.size(), key);
        out.replace(pos + 40, 4, little(id++));
        out.replace(pos + 44, 4, little(unsigned(out.size())));
        out.replace(pos + 48, 4, little(unsigned(data.size())));
        out += data;
        pos += 64;
    }
    return out;
}
static string picture() {
    // Raw BGR image with distinct corners.
    string out(48 + 512, 0);
    out.replace(0, 11, "CLS_TEXFILE");
    out.replace(16, 24,
                little(1) + little(32) + little(48) + little(572) + little(48) + little(524));
    out.replace(48, 8, little(512) + little(1));
    out.replace(60, 8, little(524) + little(12));
    out.replace(76, 8, little(2) + little(2));
    out[97] = 4;
    out.replace(120, 4, little(512));
    out.replace(136, 4, little(12));
    return out + "\x00\x00\xff\x00\xff\x00\xff\x00\x00\xff\xff\xff"s;
}
static string word(unsigned n) { return little(n).substr(0, 2); }
static string code() {
    auto w = word;
    return w(0x19) + w(0x1c) + w(0x3e) + w(4) + "BG_NIWA\0"s + w(0x39) + w(0x1b) + w(0x40) + "Jo" +
           w(0x41) + w(6) + "Arrival!" + w(7) + w(0x1a) + w(0x19) + w(8) + little(18) + "Return" +
           w(7) + w(0x1a) + w(5) + w(7) + w(0x1a);
}
static string script(const string &label, const string &raw) {
    string out(512, 0);
    unsigned index = 512 + unsigned(raw.size());
    out.replace(0, 16, "CLS\0"s + little(0x20040801) + little(64) + little(index + 72));
    out.replace(32, 20, little(64) + little(512) + little(256) + little(index) + little(index + 4));
    out += raw + little(0) + little(1) + little(0) + little(1) + string(8, 0) + label;
    out.resize(index + 72, 0);
    return out;
}
static string mbt(const vector<string> &rows) {
    auto n = unsigned(rows.size() + 1), pos = 16 + 4 * n;
    string out = "MBT0"s + little(1) + little(n) + little(pos) + string(4 * n, 0) + little(1) +
                 little(n - 1) + little(pos + 12) + "Intro\0\0\0"s;
    unsigned index = 20;
    for (auto &row : rows) {
        out.replace(index, 4, little(unsigned(out.size())));
        index += 4;
        out += row;
        out.push_back(0);
        while (out.size() % 4)
            out.push_back(0);
    }
    return out;
}
} // namespace cls_fixture
static void playLambda(ocha::Engine &host, const fs::path &root) {
    using namespace cls_fixture;
    for (int i = 0; i < 23; ++i) {
        Game game(host, root / ("bin" + to_string(i)));
        auto p = picture(), raw = code();
        auto boot = "base.dat\r\nFIX.DAT\r\n"s;
        if (i == 1)
            boot = "BASE.DAT\n";
        if (i == 2)
            boot = "Fix.dat\nbase.dat\n";
        if (i == 3)
            boot += "BASE.DAT\n";
        if (i == 4)
            boot += "Another.dat\n";
        if (i == 5)
            boot += "../dir/item.dat\n";
        if (i == 6)
            boot = "other.dat";
        if (i == 7)
            game.add("other_BOOT.DAT", boot);
        if (i == 8)
            raw.replace(2, 2, word(0x77));
        if (i == 9)
            raw.resize(raw.size() - 4);
        if (i == 10)
            raw.replace(6, 2, word(100));
        if (i == 11)
            raw[15] = 'A';
        if (i == 12)
            raw.erase(raw.rfind(word(0x41)), 2);
        if (i == 13)
            raw.replace(raw.find(little(18)), 4, little(61000));
        if (i == 14)
            p.pop_back();
        if (i == 15)
            p.replace(120, 4, little(513));
        if (i == 16)
            p.replace(76, 4, little(0));
        if (i == 17)
            p[96] = 2;
        if (i == 18)
            p.replace(32, 4, little(50));
        auto source = script(i == 19 ? "OPEN2" : "OPEN1", raw);
        auto items = Files{{"SID_ADV_OPEN1", source}, {"CID_BG_NIWA", "invalid"}};
        if (i == 20)
            items.emplace_back("cid_bg_niwa", p);
        if (i == 21)
            items.emplace_back("other", script("open1", raw));
        auto data = pack(items);
        if (i == 22)
            data.replace(128 + 44, 4, data.substr(64 + 44, 4));
        game.add("Base.dat", data);
        game.add("Fix.dat", pack({{"cid_bg_niwa", p}}));
        game.add("BOOT.DAT", boot);
        game.check("lambda", i == 0);
        if (i)
            continue;
        game.expect("Enter", "Arrival!");
        game.key("F5");
        game.key("Enter");
        host.frameResponseJson(1, .2f);
        auto r = host.frameResponseJson(1, .1f);
        if (r.find("Return") == string::npos) {
            cerr << r << endl;
            abort();
        }
        game.expect("F9", "Arrival!");
        game.key("Enter");
        game.expect("Enter", "Return");
        game.expect("Enter", "开始游戏");
        game.stop();
    }

    for (int i = 0; i < 21; i++) {
        Game game(host, root / ("msg" + to_string(i)));
        vector<string> rows{"#TYPE_OP",        "#BG:cid_waves", "River",
                            "#VSEL:East:West", "#VSEL_1",       "#EVENT_FLAG_OFF:red",
                            "Sunset",          "#VSEL_0",       "#EVENT_FLAG_ON:red",
                            "Sunrise",         "#VEND",         "#FSEL:red",
                            "#FSEL_ON",        "Day",           "#FSEL_OFF",
                            "Night",           "#FEND",         "#TYPE_OP_END"};
        if (i == 1)
            rows.erase(rows.begin() + 17);
        if (i == 2)
            rows[7] = "#VSEL_1";
        if (i == 3)
            rows[4] = "#VSEL_2";
        if (i == 4)
            rows[7] = "#FSEL_ON";
        if (i == 5)
            rows[6] = "#Unknown:123";
        if (i == 6)
            rows[1] = "#STM:notPresent";
        if (i == 7)
            rows[1] = "#SE:tide";
        if (i == 8)
            rows[6] = "[voice]Test";
        if (i == 9)
            rows[3] = "#VSEL::West";
        if (i == 10)
            rows[5] = "#WAIT:-1";
        if (i == 11)
            rows[0] = "#TYPE_OTHER";
        if (i == 12)
            rows[10] = "#FEND";
        if (i == 13)
            rows[12] = "#FSEL_OFF";
        if (i == 14)
            rows[14] = "#FSEL_BOTH";
        if (i == 15)
            rows[6] = "#TYPE_OP_END";
        if (i == 16)
            rows.push_back("Unused");
        auto data = mbt(rows);
        if (i == 17)
            data[16] = 1;
        if (i == 18)
            data.replace(20, 4, little(20));
        if (i == 19)
            data.replace(24, 4, data.substr(20, 4));
        if (i == 20)
            data.back() = 'x';
        game.add("Message.DAT", pack({{"Text", data}, {"CID_WAVES", picture()}}));
        game.add("test_BOOT.DAT", "MESSAGE.DAT\n");
        game.check("lambda", i == 0);
        if (i)
            continue;
        game.expect("Enter", "River");
        game.expect("Enter", "West");
        game.key("F5");
        game.key("ArrowDown");
        game.expect("Enter", "Sunset");
        game.expect("Enter", "Night");
        game.expect("F9", "East");
        game.expect("Enter", "Sunrise");
        game.key("F5");
        game.expect("Enter", "Day");
        game.expect("Enter", "剧本已结束");
        game.expect("F9", "Sunrise");
        game.expect("Enter", "Day");
        game.stop();
    }
    cout << "PASS Lambda CLS opening, update order, timed waits and MBT0 branch replay" << endl;
}
} // namespace native_scenarios
