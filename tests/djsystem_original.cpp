// Regression for complete, independently verifiable FILECMB members in the
// publisher's partial web archive. No missing sound assets are substituted.
#include "../plugins/djsystem/src/sound.hpp"
#include "../plugins/djsystem/src/screen.hpp"
#include <cassert>
#include <iostream>

int main(int argc, char **argv) {
    using namespace djsystem;
    assert(argc == 2);
    Program data;
    for (auto name : {"BGM.dat", "Img.dat", "Scenario.dat"})
        assert(data.mount(string(argv[1]) + "/" + name));
    size_t images = 0, audio = 0, commands = 0, units = 0, pages = 0;
    for (const auto &[name, file] : data.files) {
        if (name.ends_with(".spt")) {
            string source;
            assert(data.script(name, source));
            ++units;
            string_view view = source;
            while (!view.empty()) {
                auto end = view.find('\n');
                Fields f;
                assert(f.parse(view.substr(0, end)));
                if (!f.words.empty()) {
                    ++commands;
                    if (f.op == "#msgdisp")
                        ++pages;
                }
                view.remove_prefix(end == view.npos ? view.size() : end + 1);
            }
        } else if (name.ends_with(".mp3")) {
            if (!data.check(name, false)) {
                cerr << name << " " << data.error << endl;
                return 2;
            }
            Track stream;
            assert(stream.open(data, {name, 1, 0, false}, 0));
            double power = 0;
            while (!stream.ended) {
                float samples[1920]{};
                assert(stream.mix(samples, 960, 1.f));
                for (float v : samples)
                    power += v * v;
            }
            assert(power > 1);
            assert(stream.offset == stream.clip.limit);
            ++audio;
        } else {
            assert(data.check(name, true));
            ++images;
        }
    }
    assert(units == 16 && images == 149 && audio == 11 && pages == 196);
    if (!data.compileUnits()) {
        cerr << data.error << endl;
        return 3;
    }
    assert(data.units == 15);
    size_t missing = 0;
    for (auto &[key, graphic] : data.references)
        if (!data.files.contains(key)) {
            assert(!graphic);
            ++missing;
        }
    // Execute only the control flow and visual instructions. The missing audio
    // references stay unresolved. Do not instantiate Mixer or open this as a game.
    if (!verify(data)) {
        cerr << data.error << endl;
        return 4;
    }
    for (int answer = 0; answer < 2; ++answer) {
        Player vm;
        vm.begin(data);
        djsystem::Screen canvas;
        assert(canvas.setup(data));
        unsigned page = 0, choices = 0, delays = 0, voices = 0;
        int before = 0;
        int var = data.slot("urara", Kind::Variable);
        assert(var >= 0);
        while (vm.stop != Stop::End) {
            bool pick = vm.stop == Stop::Choice;
            if (pick) {
                assert(vm.current().options.size() == 2);
                before = vm.values[var];
                ++choices;
                Player restore;
                assert(restore.restore(data, vm.save()));
                assert(restore.pc == vm.pc && restore.stop == Stop::Choice);
            }
            assert(vm.next(pick ? answer : -1));
            if (vm.stop == Stop::Text) {
                ++page;
                voices += vm.sounds.contains(Player::Voice);
            }
            if (vm.stop == Stop::Delay) {
                vm.time = (vm.start + vm.until) * .5;
                ++delays;
            }
            assert(canvas.stage(vm, nullptr, true));
        }
        assert(vm.scene == 15 && vm.episode == 1 && page == 196 && choices == 1 && voices == 191);
        assert(vm.values[var] == before + answer);
        cout << "DJSYSTEM control flow " << answer + 1 << ", " << page << " pages, " << delays
             << " timed commands, visual layers only" << endl;
    }
    assert(!data.link() && data.error.find("缺少资源") != string::npos);
    cout << "SPT compile " << data.code.size() << " instructions, " << missing
         << " missing audio files" << endl;
    cout << "PASS DJSYSTEM partial original, " << units << " units, " << commands << " commands, "
         << pages << " dialogue instructions, " << images << " images, " << audio
         << " tracks, incomplete game correctly rejected" << endl;
}