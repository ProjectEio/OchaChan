package dev.ocha;

import static android.view.KeyEvent.*;

/** Translate the same physical codes used by Flutter and the native plugins. */
final class WebKeys {
    private WebKeys() {}

    static int action(String phase) {
        return switch (phase) {
            case "down", "repeat" -> ACTION_DOWN;
            case "up", "cancel" -> ACTION_UP;
            default -> -1;
        };
    }

    static int modifiers(int held, int code, int action) {
        int bit = switch (code) {
            case KEYCODE_CTRL_LEFT -> META_CTRL_LEFT_ON;
            case KEYCODE_CTRL_RIGHT -> META_CTRL_RIGHT_ON;
            case KEYCODE_SHIFT_LEFT -> META_SHIFT_LEFT_ON;
            case KEYCODE_SHIFT_RIGHT -> META_SHIFT_RIGHT_ON;
            case KEYCODE_META_LEFT -> META_META_LEFT_ON;
            case KEYCODE_META_RIGHT -> META_META_RIGHT_ON;
            case KEYCODE_ALT_LEFT -> META_ALT_LEFT_ON;
            case KEYCODE_ALT_RIGHT -> META_ALT_RIGHT_ON;
            default -> 0;
        };
        return action == ACTION_DOWN ? held | bit : held & ~bit;
    }

    static int code(String key) {
        if (key.isEmpty()) return KEYCODE_UNKNOWN;
        char last = key.charAt(key.length() - 1);
        if (last >= 'A' && last <= 'Z' && key.length() == 4 && key.startsWith("Key"))
            return KEYCODE_A + last - 'A';
        if (last >= '0' && last <= '9') {
            if (key.length() == 6 && key.startsWith("Digit")) return KEYCODE_0 + last - '0';
            if (key.length() == 7 && key.startsWith("Numpad")) return KEYCODE_NUMPAD_0 + last - '0';
            if (key.length() == 2 && key.charAt(0) == 'F' && last != '0') return KEYCODE_F1 + last - '1';
        }
        return switch (key) {
            case "F10" -> KEYCODE_F10;
            case "F11" -> KEYCODE_F11;
            case "F12" -> KEYCODE_F12;
            case "Enter" -> KEYCODE_ENTER;
            case "Escape" -> KEYCODE_ESCAPE;
            case "Backspace" -> KEYCODE_DEL;
            case "Tab" -> KEYCODE_TAB;
            case "Space" -> KEYCODE_SPACE;
            case "Minus" -> KEYCODE_MINUS;
            case "Equal" -> KEYCODE_EQUALS;
            case "BracketLeft" -> KEYCODE_LEFT_BRACKET;
            case "BracketRight" -> KEYCODE_RIGHT_BRACKET;
            case "Backslash" -> KEYCODE_BACKSLASH;
            case "Semicolon" -> KEYCODE_SEMICOLON;
            case "Quote" -> KEYCODE_APOSTROPHE;
            case "Backquote" -> KEYCODE_GRAVE;
            case "Comma" -> KEYCODE_COMMA;
            case "Period" -> KEYCODE_PERIOD;
            case "Slash" -> KEYCODE_SLASH;
            case "CapsLock" -> KEYCODE_CAPS_LOCK;
            case "PrintScreen" -> KEYCODE_SYSRQ;
            case "ScrollLock" -> KEYCODE_SCROLL_LOCK;
            case "Pause" -> KEYCODE_BREAK;
            case "Insert" -> KEYCODE_INSERT;
            case "Home" -> KEYCODE_MOVE_HOME;
            case "PageUp" -> KEYCODE_PAGE_UP;
            case "Delete" -> KEYCODE_FORWARD_DEL;
            case "End" -> KEYCODE_MOVE_END;
            case "PageDown" -> KEYCODE_PAGE_DOWN;
            case "ArrowLeft" -> KEYCODE_DPAD_LEFT;
            case "ArrowRight" -> KEYCODE_DPAD_RIGHT;
            case "ArrowUp" -> KEYCODE_DPAD_UP;
            case "ArrowDown" -> KEYCODE_DPAD_DOWN;
            case "NumLock" -> KEYCODE_NUM_LOCK;
            case "NumpadDivide" -> KEYCODE_NUMPAD_DIVIDE;
            case "NumpadMultiply" -> KEYCODE_NUMPAD_MULTIPLY;
            case "NumpadSubtract" -> KEYCODE_NUMPAD_SUBTRACT;
            case "NumpadAdd" -> KEYCODE_NUMPAD_ADD;
            case "NumpadEnter" -> KEYCODE_NUMPAD_ENTER;
            case "NumpadDecimal" -> KEYCODE_NUMPAD_DOT;
            case "ControlLeft" -> KEYCODE_CTRL_LEFT;
            case "ControlRight" -> KEYCODE_CTRL_RIGHT;
            case "AltLeft" -> KEYCODE_ALT_LEFT;
            case "AltRight" -> KEYCODE_ALT_RIGHT;
            case "ShiftLeft" -> KEYCODE_SHIFT_LEFT;
            case "ShiftRight" -> KEYCODE_SHIFT_RIGHT;
            case "MetaLeft" -> KEYCODE_META_LEFT;
            case "MetaRight" -> KEYCODE_META_RIGHT;
            case "GamepadA" -> KEYCODE_BUTTON_A;
            case "GamepadB" -> KEYCODE_BUTTON_B;
            case "GamepadC" -> KEYCODE_BUTTON_C;
            case "GamepadX" -> KEYCODE_BUTTON_X;
            case "GamepadY" -> KEYCODE_BUTTON_Y;
            case "GamepadZ" -> KEYCODE_BUTTON_Z;
            case "GamepadL1" -> KEYCODE_BUTTON_L1;
            case "GamepadL2" -> KEYCODE_BUTTON_L2;
            case "GamepadL3" -> KEYCODE_BUTTON_THUMBL;
            case "GamepadR1" -> KEYCODE_BUTTON_R1;
            case "GamepadR2" -> KEYCODE_BUTTON_R2;
            case "GamepadR3" -> KEYCODE_BUTTON_THUMBR;
            case "GamepadStart" -> KEYCODE_BUTTON_START;
            case "GamepadSelect" -> KEYCODE_BUTTON_SELECT;
            case "GamepadMode" -> KEYCODE_BUTTON_MODE;
            default -> KEYCODE_UNKNOWN;
        };
    }
}
