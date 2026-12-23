#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "cherry",
    "Cherry",
    {
        ocha_create_detector(".pak", ocha_signature("CHERRY PACK 2.0"), ocha_preview()),
        ocha_create_detector(".pak", ocha_signature("CHERRY PACK 3.0"), ocha_preview()),
    }};

using ocha::pack::mountCherryPak;
OCHA_MODULE("cherry", OCHA_ENGINE, ocha_register_package<mountCherryPak>)
