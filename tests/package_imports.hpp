#pragma once
// Exercise registration and file reads in the actual packaged module. These cases
// never contribute to playable.tsv, even when every directory entry is valid.
static void testPackageImports(ocha::Engine &host, const fs::path &root) {
    auto file = [](string magic, size_t size, initializer_list<pair<size_t, unsigned>> words) {
        magic.resize(size);
        for (auto [at, value] : words)
            magic.replace(at, 4, native_scenarios::little(value));
        return magic;
    };
    auto check = [&](string id, string name, string bytes, bool directory = true) {
        auto dir = root / id;
        put(dir / "title.txt", id);
        for (int i = 0; i < 2; ++i) {
            put(dir / "data" / name, bytes);
            put(dir / "index.tsv", to_string(bytes.size()) + "\t" + name + "\n");
            auto result = host.analyze(dir.string(), false);
            auto expected = i ? "资源包结构不完整" : directory ? "共 1 个条目" : "文件头";
            if (result.find("engine_id\t" + id + "\n") == string::npos ||
                result.find("playable\tno\n") == string::npos ||
                result.find(expected) == string::npos) {
                cerr << dir << " expected " << expected << '\n' << result << endl;
                abort();
            }
            bytes.pop_back();
        }
    };
    check("activesoft", "pack.pak", file("ADPACK32", 81, {{12, 2}, {16, 'a'}, {44, 80}, {76, 81}}));
    check("caramelbox", "pack.bin",
          file("ARC4", 56, {{4, 0x10000}, {8, 8}, {12, 4}, {16, 1}, {20, 48}, {28, 52}, {36, 54}}),
          false);
    check("caramelbox", "pack.bin",
          file("arc3", 33, {{8, 0x1000000}, {24, 0x20000000}, {28, 0x1000000}}), false);
    check("cherry", "pack.pak",
          file("CHERRY PACK 2.0", 53, {{20, 1}, {24, 52}, {28, 'n'}, {48, 1}}));
    check(
        "den", "pack.dat",
        file("DAF1", 51, {{4, 24}, {8, 1}, {16, 50}, {24, 26}, {28, 50}, {32, 1}, {46, 0x610000}}));
    string list = "FILECMB-DATA-LIST-IN\na.dat\t48\t49\nLIST-END\n";
    list.resize(49, 'x');
    check("djsystem", "pack.dat", list);
    check("e3", "pack.cab",
          file("PackDat3", 281, {{8, 1}, {12, 'a'}, {268, 280}, {272, 1}, {276, 16}}));
    check("flyingshine", "pack.pd",
          file("PackPlus", 217, {{64, 1}, {72, 'a'}, {200, 216}, {208, 1}}));
    check("gem", "pack.axr", file("AXRe", 17, {}), false);
    check("giga", "pack.gxp", file("GXP\0"s, 80, {{24, 1}, {28, 32}, {40, 80}}), false);
    check("ism", "pack.isa", file("ISM ARCHIVED", 49, {{12, 1}, {16, 'a'}, {32, 48}, {36, 1}}));
    check("ism", "pack.isa",
          file("ISM ARCHIVED", 81, {{12, 0x10001}, {16, 'b'}, {68, 80}, {72, 1}}));
    check("kscript", "pack.kpc", file("SCRPACK1", 64, {{8, 1}, {12, 32}}), false);
    check("lambda", "pack.dat",
          file("CLS_FILELINK", 97, {{16, 1}, {24, 32}, {32, 'x'}, {76, 96}, {80, 1}}));
    check("nekopack", "pack.dat", file("NEKOPACK", 32, {{20, 8}}), false);
    check("supernekox", "pack.gpc", file("Gpc7", 13, {{4, 1}, {8, 12}}));
    check("taskforce", "pack.dat",
          file("tskforce", 281, {{8, 1}, {12, 'a'}, {268, 280}, {272, 16}, {276, 1}}));
    check("winters", "pack.ifp",
          file("IAGS_IFP_01     ", 50, {{16, 1}, {24, 32}, {36, 48}, {40, 1}, {44, 1}}));
    check("xuse", "pack.xarc",
          file("XARC", 50, {{4, 1}, {8, 14}, {14, 0x41544144}, {38, 1}, {42, 1}, {46, 'x'}}));
    cout << "PASS 17 package plugins, 19 valid structures and 19 truncations, all non-playable"
         << endl;
}
