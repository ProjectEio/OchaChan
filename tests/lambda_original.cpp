// Local read-only format checks on the publisher's downloadable updates.
// Keep only the aggregate counts. No media or script lines are exported.
#include "../plugins/lambda/src/messages.hpp"
#include <cassert>
#include <iostream>
int main(int argc, char **argv) {
    using namespace lambda_cls;
    using namespace ocha::pack;
    assert(argc == 2);
    unsigned tables = 0, groups = 0, lines = 0;
    unsigned pictures = 0, textures = 0, units = 0, routines = 0, ops = 0;
    for (auto dat : {"WL_UP.DAT", "DA3P_ADD.DAT", "DA3_ADD.DAT", "DM3_ZADD.DAT", "DMB_TZADD.DAT",
                     "FMP_ADD.DAT", "FM_MES.DAT", "GOW_TADD.DAT", "SAM_ADD.DAT", "TM_ADD_T.DAT"}) {
        MountedPack pack;
        auto path = string(argv[1]) + "/" + dat;
        assert(mountArchive<mountLambdaCls>(path.c_str(), pack));
        for (auto &f : pack.entries) {
            auto bytes = Entry{path, u32(f.offset), u32(f.size)}.read(64u << 20);
            if (bytes.size() >= 4 && !memcmp(bytes.data(), "CLS\0", 4)) {
                Unit unit;
                if (!unit.parse(bytes)) {
                    cerr << "script error " << units << endl;
                    return 4;
                }
                ++units;
                routines += unsigned(unit.sections.size());
                for (auto &[key, section] : unit.sections)
                    ops += unsigned(section.size());
            }
            if (bytes.size() >= 4 && !memcmp(bytes.data(), "MBT0", 4)) {
                Messages m;
                if (!m.parse(bytes)) {
                    cerr << "message table error " << dat << " " << tables << endl;
                    return 5;
                }
                ++tables;
                groups += unsigned(m.groups.size());
                for (auto &group : m.groups)
                    lines += group.count;
            }
            if (bytes.size() >= 11 && !memcmp(bytes.data(), "CLS_TEXFILE", 11)) {
                vector<Frame> meta;
                if (!frames(bytes, meta)) {
                    cerr << "invalid texture " << dat << " " << textures << endl;
                    return 2;
                }
                for (auto &desc : meta) {
                    Image pic;
                    if (!decode(bytes, desc, pic)) {
                        cerr << "invalid channel " << dat << " " << pictures << endl;
                        return 3;
                    }
                    assert(pic.rgba.size() == size_t(pic.w) * pic.h);
                    ++pictures;
                }
                ++textures;
            }
        }
    }
    cout << "CLS scripts=" << units << " entry points=" << routines << " commands=" << ops << endl;
    assert(units == 56 && routines == 297 && ops == 46204);
    cout << "MBT0 tables=" << tables << " groups=" << groups << " lines=" << lines << endl;
    assert(tables == 22 && groups == 5905 && lines == 96233);
    assert(pictures == 286 && textures == 240);
    cout << "PASS Lambda textures=" << textures << " pictures=" << pictures << endl;
}