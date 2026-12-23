// Local format test for a publisher update. It contains scp.cab, no base graphics.
// Measure parsing and actual control flow separately from rendering and playback.
#include "../plugins/e3/src/player.hpp"
#include <cassert>
#include <iostream>
int main(int argc, char **argv) {
    using namespace e3;
    assert(argc == 2);
    Program game;
    assert(game.mount("scp.cab", argv[1]));
    unsigned scripts = 0, malformed = 0, commands = 0, actions = 0, lines = 0, menus = 0;
    for (auto &[key, f] : game.files) {
        Script s;
        if (!s.parse(key, f.read())) {
            ++malformed;
            assert(!s.error.empty());
            continue;
        }
        ++scripts;
        commands += unsigned(s.code.size());
        actions += unsigned(s.actions.size());
        for (auto &[name, action] : s.actions) {
            Pose state;
            for (int t = 0; t <= action.length; ++t)
                assert(action.sample({}, float(t), state));
        }
        for (auto &c : s.code) {
            lines += c.op == Op::Message && !c.text.empty();
            menus += c.op == Op::Select;
        }
    }
    cout << "E3 scripts=" << scripts << " malformed=" << malformed << " commands=" << commands
         << " movements=" << actions << " messages=" << lines << " selections=" << menus << endl;
    assert(scripts == 157 && malformed == 6 && commands == 60800 && actions == 74 &&
           lines == 21394 && menus == 56);
    Flow f;
    assert(f.begin(game));
    unsigned messages = 0;
    while (!f.waiting) {
        auto c = f.readNext();
        assert(c);
        messages += (c->op == Op::Message && !c->text.empty());
    }
    assert(f.waiting->items.size() == 3);
    set<string> targets;
    for (unsigned i = 0; i < f.waiting->items.size(); ++i) {
        Flow branch = f;
        assert(branch.resume(i));
        for (unsigned j = 0; j < 4000; ++j) {
            auto c = branch.readNext();
            assert(c);
            if (c->op == Op::Message && !c->text.empty()) {
                targets.insert(branch.stack.back().script->path);
                break;
            }
        }
    }
    assert(targets.size() == 3);
    cout << "PASS E3 entry to first choice, messages=" << messages
         << " distinct destinations=" << targets.size() << endl;
    assert(!Player::verify(game));
    assert(game.error.find("PNG") != game.error.npos);
    cout << "PASS E3 incomplete update blocked before playback" << endl;
}
