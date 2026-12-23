#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "flyingshine",
    "Flying Shine PD",
    {
        ocha_create_detector(".pd", ocha_signature("PackOnly"), ocha_preview()),
        ocha_create_detector(".pd", ocha_signature("PackPlus"), ocha_preview()),
        ocha_create_detector(".pd", ocha_signature("FlyingShinePDFile"), ocha_min_size(17),
                             ocha_preview()),
    }};

using ocha::pack::mountFlyingShinePd;
OCHA_MODULE("flyingshine", OCHA_ENGINE, ocha_register_package<mountFlyingShinePd>)
