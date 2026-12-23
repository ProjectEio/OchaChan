#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "giga",
    "Giga / GXP",
    {
        ocha_create_detector(".gxp", "GXP", ocha_signature("GXP\000"), ocha_preview()),
    }};

using ocha::pack::mountGigaGxp;
OCHA_MODULE("giga", OCHA_ENGINE, ocha_register_header<mountGigaGxp>)
