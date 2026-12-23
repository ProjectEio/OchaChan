#include "web.hpp"
#include "formats.hpp"

constexpr ModuleSpec spec{"gamemaker", "GameMaker", {
    ocha_create_detector("data.win", "GameMaker FORM", ocha_signature("FORM"), ocha_contains("GEN8"),
                         ocha_preview()),
    ocha_create_detector("game.droid", "GameMaker FORM", ocha_signature("FORM"),
                         ocha_contains("GEN8"), ocha_preview()),
}, webPages};

OCHA_MODULE("gamemaker", OCHA_ENGINE, ocha_register_index)
