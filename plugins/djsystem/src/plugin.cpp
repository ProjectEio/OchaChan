#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "djsystem",
    "DJSYSTEM",
    {
        ocha_create_detector(".dat", ocha_signature("FILECMB-DATA"), ocha_preview()),
    }};

using ocha::pack::mountDjSystemDat;
OCHA_MODULE("djsystem", OCHA_ENGINE, ocha_register_package<mountDjSystemDat>)
