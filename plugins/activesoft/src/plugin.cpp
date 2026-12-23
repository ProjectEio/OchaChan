#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "activesoft",
    "ActiveSoft",
    {
        ocha_create_detector(".pak", ocha_signature("ADPACK32"), ocha_preview()),
        ocha_create_detector(".pak", ocha_signature("ADPACK"), ocha_preview()),
    }};

using ocha::pack::mountAdpack32;
OCHA_MODULE("activesoft", OCHA_ENGINE, ocha_register_package<mountAdpack32>)
