#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "winters",
    "Winters",
    {
        ocha_create_detector(".ifp", ocha_signature("IAGS_IFP_01"), ocha_preview()),
    }};

using ocha::pack::mountWintersIfp;
OCHA_MODULE("winters", OCHA_ENGINE, ocha_register_package<mountWintersIfp>)
