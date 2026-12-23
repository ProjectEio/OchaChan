#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "nekopack",
    "NEKOPACK / Rosebleu",
    {
        ocha_create_detector(".dat", ocha_signature("NEKOPACK"), ocha_preview()),
    }};

using ocha::pack::mountNekopackHeader;
OCHA_MODULE("nekopack", OCHA_ENGINE, ocha_register_header<mountNekopackHeader>)
