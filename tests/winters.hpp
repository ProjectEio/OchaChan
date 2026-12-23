#pragma once
namespace native_scenarios {
static void playWinters(ocha::Engine &host, const fs::path &root) {
    auto op = [](unsigned id, unsigned a, unsigned b = 0, unsigned c = 0) {
        return little(id | (a << 16)) + little(b | (c << 16));
    };
    auto block = [](const string &s) { return little(unsigned(s.size())) + s; };
    auto isd = [&](string code, string labels, string refs, string voices, string messages) {
        return "IAGS_ISD_02 "s + little(unsigned(code.size() + 8)) + code + string(8, char(255)) +
               block(labels) + block(refs) + block(voices) + block(messages);
    };
    auto pack = [](string data, unsigned type = 0x15) {
        return "IAGS_IFP_01     "s + little(1) + little(16) + little(32) + little(0) +
               little(type) + little(48) + little(unsigned(data.size())) + little(0) + data;
    };
    auto say = [&](int i) { return op(0x60, i, 0xffff); };
    auto script = [&](unsigned n, unsigned rotation = 0) {
        const string items[] = {"Red", "Blue", "Gold", "Grey"};
        const string outcomes[] = {"Apple", "Ocean", "Sun", "Mist"};
        string labels, refs, menu, lines;
        string code = say(0) + op(0x68, 1, 0xffff);
        for (unsigned i = 0; i < n; ++i) {
            menu += (i ? "," : "") + items[i];
            labels += "place" + to_string(i) + "\r\n";
            refs += "place" + to_string((n - 1 - i + rotation) % n) + "\r\n";
            lines += outcomes[i] + "\r\n";
            if (i + 1 < n)
                code += op(0xc70, 27 + i, 1, i + 1) + op(0x40, (n - 1 - i + rotation) % n) +
                        op(0x7e, 27 + i);
        }
        code += op(0x40, rotation);
        for (unsigned i = n - 1; i > 0; --i)
            code += op(0x7f, 26 + i);
        for (unsigned i = 0; i < n; ++i)
            code += op(0x4e, i) + say(i + 2) + op(0x40, n);
        code += op(0x4e, n) + say(n + 2);
        return isd(code, labels + "done\r\n", refs + "done\r\n", "",
                   "\x82\xa0\r\n" + menu + "\r\n" + lines + "Finish\r\n");
    };
    for (unsigned n = 2; n <= 4; ++n) {
        for (unsigned pick = 0; pick < n; ++pick) {
            Game game(host, root / (to_string(n) + "-" + to_string(pick)));
            if (pick == 1)
                game.add("CG.IFP", pack("asset", 11));
            game.add(pick == 0 ? "scr.ifp" : "SCR.IFP", pack(script(n, pick)));
            game.check("winters", true);
            game.expect("Enter", "あ");
            game.expect("Enter", "Red");
            game.key("F5");
            for (unsigned j = 0; j < pick; ++j)
                game.key("ArrowDown");
            const char *result[] = {"Apple", "Ocean", "Sun", "Mist"};
            game.expect("Enter", result[pick]);
            game.expect("Enter", "Finish");
            game.expect("F9", "Blue");
            for (unsigned j = 0; j < (pick + 1) % n; ++j)
                game.key("ArrowDown");
            game.expect("Enter", result[(pick + 1) % n]);
            game.key("F5");
            game.expect("Enter", "Finish");
            game.expect("F9", result[(pick + 1) % n]);
            game.expect("Enter", "Finish");
            game.expect("Enter", "剧本已结束");
            game.stop();
        }
    }
    string valid = script(3);
    auto change = [&](size_t pos, string replacement) {
        auto copy = valid;
        return copy.replace(pos, replacement.size(), replacement);
    };
    auto word = [&](size_t i, string bytes) { return change(16 + i * 8, bytes); };
    string loop = op(0x4e, 0) + say(0) + op(0x40, 0);
    size_t after = 16 + 22 * 8;
    const vector<string> invalid = {"IAGS_ISD_02 ",
                                    change(0, "IAGS_ISD_01 "),
                                    change(12, little(8)),
                                    change(12, little(17)),
                                    change(12, little(0xfffffff8)),
                                    valid.substr(0, valid.size() - 1),
                                    valid + "X",
                                    word(0, op(0x88, 1)),
                                    word(0, op(0x60, 0, 0)),
                                    word(0, say(22)),
                                    word(1, op(0x68, 1, 0)),
                                    word(2, op(0xc70, 27, 2, 1)),
                                    word(2, op(0xc70, 27, 1, 2)),
                                    word(3, op(0x40, 10)),
                                    word(4, op(0x7e, 28)),
                                    word(5, op(0xc70, 27, 1, 2)),
                                    word(7, op(0x7e, 27)),
                                    word(8, op(0x40, 1, 1)),
                                    word(9, op(0x7f, 27)),
                                    word(10, op(0x7f, 99)),
                                    word(11, op(0x4e, 1)),
                                    word(12, op(0x88, 100)),
                                    word(17, op(0x4e, 3)),
                                    word(19, op(0x40, 0)),
                                    word(21, say(65535)),
                                    change(after + 8, little(0)),
                                    change(after + 16, little(0xffffffff)),
                                    change(valid.find("place0"), "absent"),
                                    change(valid.find("place1"), "place0"),
                                    change(valid.find("Red"), ",ed"),
                                    change(valid.find("Blue"), "Bl,e"),
                                    change(valid.find("Gold"), "Go\0d"s),
                                    isd(loop, "here\r\n", "here\r\n", "", "Forever\r\n"),
                                    isd(say(0), "", "", "", "Bad\n"),
                                    isd(say(0), "", "", "", "\x81\r\n"),
                                    isd(say(0), "", "", "", "No newline"),
                                    isd(op(0x60, 0, 0), "", "", "voice\r\n", "No voice\r\n"),
                                    isd(op(0x60, 0, 0), "", "", "../voice\r\n", "Unsafe\r\n"),
                                    isd(op(0x4e, 0), "empty\r\n", "", "", "")};
    for (size_t i = 0; i < invalid.size(); ++i) {
        Game game(host, root / ("bad" + to_string(i)));
        game.add("SCR.IFP", pack(invalid[i]));
        game.check("winters", false);
    }
    Game corrupt(host, root / "voice");
    corrupt.add("SCR.IFP", pack(isd(op(0x60, 0, 0), "", "", "clip\r\n", "Speech\r\n")));
    corrupt.add("voice/clip.ogg", "OggS" + string(128, 0));
    corrupt.check("winters", false);
    for (int i = 0; i < 5; ++i) {
        Game game(host, root / ("other" + to_string(i)));
        string data = pack(valid, i == 0 ? 12 : 21);
        if (i == 1)
            data.pop_back();
        if (i == 2)
            data.replace(36, 4, little(32));
        if (i == 3)
            data.replace(16, 4, little(0));
        game.add(i == 4 ? "CG.IFP" : "SCR.IFP", data);
        game.check("winters", false);
    }
}
} // namespace native_scenarios
