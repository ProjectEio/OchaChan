#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "kscript",
    "KScript",
    {
        ocha_create_detector(".kpc", ocha_signature("SCRPACK1"), ocha_preview()),
    }};

using ocha::pack::mountKscriptHeader;
OCHA_MODULE("kscript", OCHA_ENGINE, ocha_register_header<mountKscriptHeader>)
