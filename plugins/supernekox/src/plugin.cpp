#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "supernekox",
    "Super NekoX",
    {
        ocha_create_detector(".gpc", ocha_signature("Gpc7"), ocha_min_size(8), ocha_preview()),
    }};

using ocha::pack::mountSuperNekoXGpc7;
OCHA_MODULE("supernekox", OCHA_ENGINE, ocha_register_package<mountSuperNekoXGpc7>)
