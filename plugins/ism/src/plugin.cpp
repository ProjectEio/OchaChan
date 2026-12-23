#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "ism",
    "ISM",
    {
        ocha_create_detector(".isa", ocha_signature("ISM ARCHIVED"), ocha_preview()),
    }};

using ocha::pack::mountIsmIsa;
OCHA_MODULE("ism", OCHA_ENGINE, ocha_register_package<mountIsmIsa>)
