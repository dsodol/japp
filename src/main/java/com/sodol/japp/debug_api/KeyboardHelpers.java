package com.sodol.japp.debug_api;

import java.awt.Robot;
import java.awt.event.KeyEvent;

/**
 * Keyboard input helpers for Debug API.
 * Provides character typing and key code conversion.
 */
public class KeyboardHelpers {

    /**
     * Type a single character using Robot.
     */
    public static void typeChar(Robot r, char c) {
        int keyCode;
        boolean shift = false;

        // Handle characters that getExtendedKeyCodeForChar doesn't handle reliably
        switch (c) {
            case '/':
                keyCode = KeyEvent.VK_SLASH;
                break;
            case '\\':
                keyCode = KeyEvent.VK_BACK_SLASH;
                break;
            case ':':
                keyCode = KeyEvent.VK_SEMICOLON;  // : is Shift+; on US keyboard
                shift = true;
                break;
            case '_':
                keyCode = KeyEvent.VK_MINUS;  // _ is Shift+- on US keyboard
                shift = true;
                break;
            default:
                keyCode = KeyEvent.getExtendedKeyCodeForChar(c);
                if (keyCode == KeyEvent.VK_UNDEFINED) {
                    return;
                }
                shift = Character.isUpperCase(c) || "~!@#$%^&*()_+{}|:\"<>?".indexOf(c) >= 0;
        }

        if (shift) {
            r.keyPress(KeyEvent.VK_SHIFT);
        }
        r.keyPress(keyCode);
        r.keyRelease(keyCode);
        if (shift) {
            r.keyRelease(KeyEvent.VK_SHIFT);
        }
    }

    /**
     * Convert key name to KeyEvent constant.
     */
    public static int getKeyCode(String key) {
        return switch (key) {
            case "ENTER" -> KeyEvent.VK_ENTER;
            case "TAB" -> KeyEvent.VK_TAB;
            case "ESCAPE", "ESC" -> KeyEvent.VK_ESCAPE;
            case "SPACE" -> KeyEvent.VK_SPACE;
            case "BACKSPACE" -> KeyEvent.VK_BACK_SPACE;
            case "DELETE" -> KeyEvent.VK_DELETE;
            case "UP" -> KeyEvent.VK_UP;
            case "DOWN" -> KeyEvent.VK_DOWN;
            case "LEFT" -> KeyEvent.VK_LEFT;
            case "RIGHT" -> KeyEvent.VK_RIGHT;
            case "HOME" -> KeyEvent.VK_HOME;
            case "END" -> KeyEvent.VK_END;
            case "PAGE_UP" -> KeyEvent.VK_PAGE_UP;
            case "PAGE_DOWN" -> KeyEvent.VK_PAGE_DOWN;
            case "F1" -> KeyEvent.VK_F1;
            case "F2" -> KeyEvent.VK_F2;
            case "F3" -> KeyEvent.VK_F3;
            case "F4" -> KeyEvent.VK_F4;
            case "F5" -> KeyEvent.VK_F5;
            case "F6" -> KeyEvent.VK_F6;
            case "F7" -> KeyEvent.VK_F7;
            case "F8" -> KeyEvent.VK_F8;
            case "F9" -> KeyEvent.VK_F9;
            case "F10" -> KeyEvent.VK_F10;
            case "F11" -> KeyEvent.VK_F11;
            case "F12" -> KeyEvent.VK_F12;
            default -> {
                if (key.length() == 1) {
                    yield KeyEvent.getExtendedKeyCodeForChar(key.charAt(0));
                }
                yield KeyEvent.VK_UNDEFINED;
            }
        };
    }
}
