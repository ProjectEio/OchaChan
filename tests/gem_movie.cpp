// Use an original two-second 160x112 MPEG-1 test clip at 25 fps with MP2 audio.
#include "../plugins/gem/src/movie.hpp"
#include <cassert>
#include <iostream>
int main(int argc, char **argv) {
    using namespace gem;
    assert(argc == 2);
    Movie m;
    assert(m.open(Entry{argv[1], 0, u32(fileSize(argv[1]))}));
    auto ms = m.duration();
    assert(ms >= 1960 && ms <= 2040 && m.audio);
    assert(m.frame(0, true));
    auto before = m.image.rgba;
    assert(m.frame(35, true) && m.image.rgba != before);
    assert(m.frame(0, true) && m.image.rgba == before);
    Vorbis none;
    Track t(none);
    assert(m.pcm(t));
    float buffer[8192]{};
    assert(t.mix(buffer, 4096, .5f));
    assert(any_of(begin(buffer), end(buffer), [](float f) { return abs(f) > .001f; }));
    cout << "PASS MPEG video, rewind and MP2 stereo mix " << ms << " ms" << endl;
}