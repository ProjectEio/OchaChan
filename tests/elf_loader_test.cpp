#include "bridge.hpp"
#include "elf_loader.hpp"
#include "engine.hpp"
#include <cassert>
#include <iostream>
#include <stdexcept>
#include <thread>
#include <utility>

int main(int argc, char **argv) {
    assert(argc >= 3);
    int destroyed = 0;
    ocha::ElfModule first, second;
    try {
        first.load(argv[1]);
        assert(false && "unresolved DT_NEEDED accepted");
    } catch (const std::runtime_error &e) {
        assert(std::string(e.what()).find("libocha_fixture_dep.so") != std::string::npos);
    }
    assert(!first.loaded());
    ocha::Engine engine("");
    void *libc = engine.openLib("libc.so");
    assert(libc && engine.libSymbol(libc, "memset"));
    engine.closeLib(libc);
    first.load(argv[2]);
    auto fn = first.symbolAs<int (*)(int *)>("fixture_call");
    assert(fn && fn(&destroyed) == 43 && fn(nullptr) == 44);
    std::thread other([&] { assert(fn(nullptr) == 43); });
    other.join();
    assert(!first.symbol("missing_symbol"));
    second.load(argv[2]);
    first.unload();
    assert(!first.loaded() && !destroyed);
    first = std::move(second);
    assert(!second.loaded() && first.loaded() && fn(nullptr) == 45);
    first.unload();
    assert(destroyed == 1);
    assert(ocha::Engine::inspectPlugin(argv[2]).starts_with("engines\tfixture\t"));
    if (argc > 3) {
        // Exercise the actual host DSO with every engine live at the same time.
        ocha::ElfModule host;
        host.load(argv[3]);
        auto call = host.symbolAs<decltype(&ocha_call)>("ocha_call");
        auto release = host.symbolAs<decltype(&ocha_release)>("ocha_release");
        assert(call && release && host.symbol("ocha_start") && host.symbol("ocha_submit"));
        assert(host.symbol("Java_dev_ocha_MainActivity_nativeSetSurface"));
        std::string paths;
        for (int i = 4; i < argc; ++i) {
            if (!paths.empty()) paths += ',';
            paths += argv[i];
        }
        const char *raw = call("catalog_selected", "", "", paths.c_str());
        assert(raw);
        const std::string catalog(raw);
        release(const_cast<char *>(raw));
        if (!catalog.starts_with("{\"data\":")) throw std::runtime_error(catalog);
        for (int i = 4; i < argc; ++i) {
            const std::string path = argv[i];
            const std::string name = path.substr(path.find_last_of('/') + 1);
            // The host JSON encoder escapes control bytes as \u00xx.
            const auto row = "engines\\u0009" + name.substr(0, name.size() - 3) + "\\u0009";
            if (catalog.find(row) == std::string::npos)
                throw std::runtime_error("missing registration: " + name);
        }
    }
    std::cout << "PASS DT_NEEDED, RUNPATH, libc, TLS, C++ unwind, init/fini, reference counts and "
              << (argc > 3 ? argc - 4 : 0) << " engine registrations\n";
}
