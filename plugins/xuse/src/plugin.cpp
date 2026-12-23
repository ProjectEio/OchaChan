#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "xuse",
    "Xuse / ETERNAL",
    {
        ocha_create_detector(".xarc", ocha_signature("XARC"), ocha_preview()),
        ocha_create_detector(".arc", ocha_signature("MIKO"), ocha_preview()),
        ocha_create_detector(".arc", ocha_signature("KOTORI"), ocha_preview()),
    }};

using ocha::pack::mountXuseXarc;
OCHA_MODULE("xuse", OCHA_ENGINE, ocha_register_package<mountXuseXarc>)
