#include "player.hpp"
#include <array>
#include <cassert>
#include <string>

int main(int argc, char **argv) {
    assert(argc == 2);
    using Fields = std::array<std::string, OCHA_FIELD_COUNT>;
    Fields values{};
    OchaHost host{};
    host.abi = OCHA_ABI;
    host.size = sizeof(host);
    host.data_dir = argv[1];
    host.context = &values;
    host.get_field = [](void *p, OchaField key) {
        return static_cast<Fields *>(p)->at(key).c_str();
    };
    host.set_field = [](void *p, OchaField key, const char *value) {
        static_cast<Fields *>(p)->at(key) = value;
        return 0;
    };
    ocha::pvzfusion::Player plugin;
    for (auto *entry : {"../PlantsVsZombiesRH.exe", "PlantsVsZombies.exe", "UnityPlayer.dll"}) {
        values[OCHA_FIELD_ENTRY] = entry;
        assert(plugin.onParse(&host) == OCHA_DECLINED);
    }
    values[OCHA_FIELD_ENTRY] = "missing/PlantsVsZombiesRH.exe";
    assert(plugin.onParse(&host) == OCHA_INDEX_ONLY && values[OCHA_FIELD_VERSION].empty());
    values[OCHA_FIELD_ENTRY] = "PlantsVsZombiesRH.exe";
    assert(plugin.onParse(&host) == OCHA_INDEX_ONLY);
    assert(values[OCHA_FIELD_VERSION] == "4.2");
    assert(values[OCHA_FIELD_FORMAT].find("IL2CPP v31") != std::string::npos);
    assert(!values[OCHA_FIELD_REASON].empty());
    std::puts("PASS original package, incomplete package, wrong engine, unsafe path, no fallback");
}
