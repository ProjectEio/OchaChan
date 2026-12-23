// Run against SCR.IFP from the publisher's 080725_SCR update. No game data
// or dialogue is stored in this test. The target checksum is over instruction
// numbers in menu order, calculated independently from the source label tables.
#include "formats.hpp"
#include "../plugins/winters/src/package.hpp"
#include "../plugins/winters/src/isd.hpp"
#include "runtime/sound.hpp"
#include "stb_vorbis.c"
#include <cassert>
#include <iostream>
int main(int argc, char **argv) {
    using namespace ocha::pack;
    using namespace winters;
    assert(argc == 2 || argc == 3);
    MountedPack pack;
    assert(mountArchive<mountWintersIfp>(argv[1], pack));
    assert(pack.entries.size() == 104);
    size_t menus = 0, answers = 0, direct = 0, jumps = 0, voices = 0;
    u32 hash = 2166136261u;
    for (auto &entry : pack.entries) {
        assert(entry.name.ends_with(".isd"));
        auto bytes = Entry{argv[1], u32(entry.offset), u32(entry.size)}.read();
        Program p;
        if (entry.name != "entry_0.isd") {
            assert(p.unit.parse(bytes));
            continue;
        }
        assert(!p.parse(bytes) && p.unsupported == 16 && p.unit.code.front().op == 0x88);
        auto &u = p.unit;
        if (argc == 3) {
            // The publisher supplies the matching voice in a separate correction.
            constexpr unsigned clip = 3548;
            assert(u.voices.at(clip) == "iza_0501");
            p.files.emplace(u.voices[clip] + ".ogg", Entry{argv[2], 0, u32(fileSize(argv[2]))});
            assert(p.voice(clip));
            Player vm;
            vm.program = &p;
            while (vm.pc < u.code.size() && (u.code[vm.pc].op != 0x60 || u.code[vm.pc].b != clip))
                ++vm.pc;
            assert(vm.step() && vm.scene.voice == u.voices[clip] && !vm.text.empty());
            Vorbis decoder{nullptr,
                           stb_vorbis_open_memory,
                           stb_vorbis_close,
                           stb_vorbis_get_info,
                           stb_vorbis_seek_start,
                           stb_vorbis_get_samples_float_interleaved};
            Track audio(decoder);
            assert(audio.open(p, vm.scene.voice, false) && audio.refill() && audio.frames > 0);
            std::cout << "PASS ISD voice " << clip << ", " << audio.rate << " Hz, "
                      << audio.channels << " channel(s)\n";
        }
        assert(u.code.size() == 21801 && u.messages.size() == 13229);
        for (size_t i = 0; i < u.code.size(); ++i) {
            auto cmd = u.code[i];
            if (cmd.op == 0x40) {
                size_t dest;
                assert(u.jump(i, dest) && u.code[dest].op == 0x4e);
                ++jumps;
            }
            if (cmd.op == 0x60 && cmd.b != 0xffff) {
                assert(cmd.b == voices++);
            }
            if (cmd.op != 0x68)
                continue;
            ++menus;
            assert(u.menu(i, p.menus[i]));
            Player start;
            start.program = &p;
            start.pc = i;
            assert(start.step() && !start.choices.empty());
            for (size_t j = 0; j < start.choices.size(); ++j) {
                auto vm = start;
                size_t target = size_t(vm.choices[j].result);
                hash = (hash ^ u32(target)) * 16777619u;
                assert(u.code[target].op == 0x4e);
                auto first = u.code[target + 1];
                bool show = vm.step(int(j));
                assert(vm.mark.answers[0] == j && vm.mark.count == 1 && !vm.ended);
                if (first.op == 0x60) {
                    assert(show && vm.pc == target + 2 && vm.text == u.messages[first.a]);
                    ++direct;
                } else {
                    assert(!show && vm.pc == target + 1);
                }
                ++answers;
            }
        }
    }
    assert(menus == 49 && answers == 106 && hash == 0x76c7fc17u);
    assert(jumps == 328 && voices == 5572 && direct == 37);
    std::cout << "PASS 104 ISD structures, " << menus << " menus, " << answers << " targets, "
              << direct << " immediate pages, " << jumps << " jumps and " << voices
              << " voice references\n";
}
