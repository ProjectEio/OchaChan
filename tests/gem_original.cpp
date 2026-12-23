// A database-only test. An update package is never used as a complete game.
#include "../plugins/gem/src/settings.hpp"
#include "../plugins/gem/src/text.hpp"
#include <cassert>
#include <iostream>
int main(int argc, char **argv) {
    using namespace gem;
    assert(argc == 2);
    auto input = string(argv[1]) + "/scene.db6";
    Database db;
    assert(db.open(Entry{input, 0, u32(fileSize(input))}.read()));
    Database systemDb;
    auto cfg = string(argv[1]) + "/system.db3";
    assert(systemDb.open(Entry{cfg, 0, u32(fileSize(cfg))}.read()));
    Settings settings;
    if (!settings.loadSettings(systemDb)) {
        cerr << systemDb.error << " record " << systemDb.count << endl;
        return 3;
    }
    assert(settings.version == 120 && settings.locations.size() == 65 &&
           settings.layers.size() == 171 && settings.sounds.size() == 146 &&
           settings.faces.size() == 327);
    Story story;
    if (!story.loadStory(db)) {
        cerr << story.error << " count " << db.count << ", calls " << story.calls << endl;
        return 1;
    }
    assert(story.lines == 41262 && story.calls == 105173 && story.chapters.size() == 364 &&
           story.atoms.size() == 405);
    assert(story.phrases == 50137 && story.detached == 12);
    size_t glyphs = 0, rubies = 0, tests = 0;
    for (auto &[id, c] : story.chapters) {
        for (auto &[key, t] : c.talks) {
            Text text;
            for (auto &[no, phrase] : t.phrases)
                if (phrase.text && !text.append(*phrase.text, -1, -1, -1)) {
                    cerr << "invalid text " << id << " " << key << " " << no << endl;
                    return 4;
                }
            assert(text.at(text.end) == text.plain.size());
            glyphs += text.visible.size();
            rubies += text.ruby.size();
        }
        Flags flags;
        auto evaluate = [&](const Link &l) {
            bool ok = false;
            assert(flags.test(l.condition, ok));
            tests += !l.condition.empty();
        };
        for (auto &[key, l] : c.transfers)
            evaluate(l);
        for (auto &[key, opts] : c.selections)
            for (auto &[no, l] : opts)
                evaluate(l);
    }
    cout << "GEM glyphs=" << glyphs << " ruby=" << rubies << " conditions=" << tests << endl;
    cout << "PASS GEM original scenes=" << story.chapters.size() << " lines=" << story.lines
         << " calls=" << story.calls << " phrases=" << story.phrases
         << " detached=" << story.detached << endl;
}