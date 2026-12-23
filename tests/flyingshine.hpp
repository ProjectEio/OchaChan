#pragma once
namespace native_scenarios {
static void playFlyingShine(ocha::Engine &host, const fs::path &root) {
    using Contents = vector<pair<string, string>>;
    auto pd = [](const Contents &files) {
        string index = "PackOnly";
        index.resize(0x40);
        index += little(unsigned(files.size())) + little(0);
        size_t start = 0x48 + files.size() * 0x90;
        string body;
        for (auto &[key, value] : files) {
            index += key + string(128 - key.size(), 0);
            index += little(unsigned(start + body.size())) + little(0) +
                     little(unsigned(value.size())) + little(0);
            body += value;
        }
        return index + body;
    };
    const string def = "// variables\r\nNUM $B 0\r\nNUM $B 0\r\nNUM $route 1\r\n";
    const string script = "WCLOSE 0\r\nWOPEN 0 NOVEL 0 0 640 480\r\n"
                          "GL 0 dawn\r\nGP 0 2 -5\r\nGS 0 1\r\nWVP 1 music.wav 0 0 0\r\n"
                          "\x82\xa0\r\nFirst\r\nTL\r\nSecond\r\nTP\r\n"
                          "CALL parts\r\nIF $B == 2 JMP RIGHT\r\n"
                          "$route - 1\r\nJMP NEXT\r\n:RIGHT\r\n$route + 1\r\n:NEXT\r\n"
                          "WVS 1 1\r\nGS 0 0\r\nJF last\r\n";
    const string part = "CALL menu\nRET\n";
    const string choice = "CSQ 0 1 1\n// comment\n \x81\x40\x81\x45North\n -South\nRET\n";
    const string last =
        "WVP 0 voice\nIF $route >= 2 JMP end\nForest\nTP\nRET\n:end\nRiver\nTP\nRET\n";
    for (int i = 0; i < 5; ++i) {
        Game game(host, root / to_string(i));
        Contents media = {
            {"dawn.BMP", ::bitmap(true)}, {"VOICE.WAV", wave()}, {"music.wav", wave()}};
        Contents scripts = {{"START.DSF", script},
                            {"Global.DEF", def},
                            {"Parts.Dsf", part},
                            {"Menu.DSF", choice},
                            {"Last.dsf", last}};
        if (i == 1) {
            scripts[1].first = "player.def";
            scripts[3].second = "CSQ 0 1 1\r\n -North\r\n - South\r\nRET\r\n";
        }
        if (i == 4) {
            scripts[2].second = "CALL menu\nIF $B > 0 JMP done\nText.\nTP\n:done\nRET\n";
            scripts[4].second = "WVP 1 voice 1 0 0\n" + last;
        }
        if (i == 2) {
            game.add("A.PD", pd(media));
            game.add("Scenario.pd", pd(scripts));
        } else if (i < 2) {
            for (auto &item : media)
                game.add(item.first, item.second);
            for (auto &item : scripts)
                game.add(item.first, item.second);
        } else {
            scripts.insert(scripts.end(), media.begin(), media.end());
            game.add("Story.PD", pd(scripts));
        }
        game.check("flyingshine", true);
        game.expect("Enter", "あ");
        game.expect("Enter", "Second");
        game.expect("Enter", "North");
        game.key("F5");
        if (i % 2)
            game.key("ArrowDown");
        game.expect("Enter", i % 2 ? "River" : "Forest");
        game.expect("F9", "South");
        if (!(i % 2))
            game.key("ArrowDown");
        game.expect("Enter", i % 2 ? "Forest" : "River");
        game.key("F5");
        game.expect("Enter", "剧本已结束");
        game.expect("F9", i % 2 ? "Forest" : "River");
        game.expect("Enter", "剧本已结束");
        game.stop();
    }
    const string pass = "OK.\nTP\nRET\n";
    const vector<string> bad = {
        "TP\nRET\n",
        "Text\nRET\n",
        "Text\nTP\n",
        "Some text\nTL\nRET\n",
        "JMP missing\n" + pass,
        "CALL absent\n" + pass,
        "JF ../escape\n" + pass,
        "IF $unknown == 2 JMP next\n:next\n" + pass,
        "$B + 2147483648\n" + pass,
        "$B = 2147483647\n$B + 1\n" + pass,
        "$B * 4\n" + pass,
        ":a\n:A\n" + pass,
        ":x\nJMP x\n",
        "CALL start\nRET\n",
        "GS 0 1\n" + pass,
        "GS 0 2\n" + pass,
        "GL 2 absent\n" + pass,
        "WVP 0 absent\n" + pass,
        "WOPEN 0 MOVIE 0 0 640 480\n" + pass,
        "MVP logo\nMVS\n" + pass,
        "WOPEN 0 TITLE 0 0 640 480\n" + pass,
        "WCLOSE 0\n" + pass,
        "CSQ 0 1 1\n - One\nRET\n",
        "CSQ 0 1 0\n - One\n - Two\n" + pass,
        "CSQ 0 1 1\n - One\n - Two\nIF $B != 2 JMP next\nGS 1 1\n:next\n" + pass,
        "CSQ 0 1 1\n - One\n - Two\nIF $B == 2 JMP hang\n" + pass + ":hang\nJMP hang\n",
        "CSQ 0 1 1\n - One\n - Two\nRET\n",
        "Text\nUNKNOWN 1\nTP\nRET\n",
        "Text\0Text\nTP\nRET\n"s,
        "\x81\nTP\nRET\n"s,
        string(4097, 'a') + "\nTP\nRET\n"};
    for (size_t i = 0; i < bad.size(); ++i) {
        Game game(host, root / ("invalid" + to_string(i)));
        game.add("scenario.pd", pd({{"start.dsf", bad[i]}, {"global.def", def}}));
        game.check("flyingshine", false);
    }
    for (int i = 0; i < 12; ++i) {
        Game game(host, root / ("pd" + to_string(i)));
        Contents files = {{"start.dsf", pass}, {"global.def", def}};
        if (i == 0)
            files.push_back({"Start.DSF", pass});
        if (i == 1)
            files[0].first = "other.dsf";
        if (i == 2)
            files[1].second += "NUM $b 4\n";
        if (i == 3)
            files[1].second = "UNKNOWN $bad 3\n";
        if (i == 4)
            files[0].first = "../start.dsf";
        if (i == 5)
            files[0].second = script;
        if (i == 6)
            game.add("extra.PD", pd({{"START.DSF", pass}}));
        string blob = pd(files);
        if (i == 7)
            blob.replace(0, 8, "PackPlus");
        if (i == 8)
            blob[0x44] = 1;
        if (i == 9)
            blob[0x48 + 0x8c] = 1;
        if (i == 10)
            blob.pop_back();
        if (i == 11)
            blob[0x48 + 0x84] = 1;
        game.add("pack.pd", blob);
        game.check("flyingshine", false);
    }
    for (int i = 0; i < 5; ++i) {
        Game game(host, root / ("media" + to_string(i)));
        Contents files = {
            {"start.dsf", (i < 2 ? "GL 0 image\nGS 0 1\n"s : "WVP 0 clip\n"s) + pass}};
        if (i == 0)
            files.push_back({"image.bmp", "invalid"});
        if (i == 1) {
            files.push_back({"image.bmp", ::bitmap(true)});
            files.push_back({"image.png", "ambiguous"});
        }
        if (i == 2)
            files.push_back({"clip.wav", wave().substr(0, 50)});
        if (i == 3)
            files.push_back({"clip.ogg", "bad"});
        if (i == 4) {
            files.push_back({"clip.wav", wave()});
            files.push_back({"clip.ogg", "ambiguous"});
        }
        game.add("assets.pd", pd(files));
        game.check("flyingshine", false);
    }
    Game plain(host, root / "plain");
    plain.add("start.dsf", pass);
    plain.add("Elsewhere/global.def", def);
    put(plain.root / "index.tsv", plain.files);
    put(plain.root / "title.txt", "plain");
    assert(host.analyze(plain.root.string(), false).find("engine_id\tflyingshine\n") ==
           string::npos);
}
} // namespace native_scenarios
