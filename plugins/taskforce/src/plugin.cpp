#include "archive_module.hpp"
#include "package.hpp"

constexpr ModuleSpec spec{
    "taskforce",
    "Taskforce",
    {
        ocha_create_detector(".dat", ocha_signature("tskforce"), ocha_preview()),
    }};

using ocha::pack::mountTaskforceDat;
OCHA_MODULE("taskforce", OCHA_ENGINE, ocha_register_package<mountTaskforceDat>)
