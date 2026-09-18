package com.sodol.japp.subapps.terminal;

/**
 * UI-free terminal input encoder: maps a key press (in a neutral form) to the byte
 * sequence a VT/ANSI program expects, honouring the keyboard protocol the program has
 * negotiated — kitty keyboard protocol, xterm modifyOtherKeys, application-cursor-keys,
 * or legacy xterm. It deliberately has NO SWT dependency (its own {@link Key} enum, not
 * SWT key codes) so it can be unit-tested headlessly, without loading a Display.
 *
 * <p>The host widget ({@code TerminalCanvas}) translates its platform key event into a
 * {@link Key} + base code point + modifiers and calls {@link #encode}; the returned
 * String (possibly {@code null} = "send nothing") is written to the child.</p>
 *
 * <p>This is the generic fix for "Ctrl+Enter == Enter": under the kitty protocol it
 * encodes Ctrl+Enter as {@code CSI 13;5u}, exactly as Windows Terminal does — a property
 * of the emulator, not of any one application.</p>
 */
public final class TerminalInput {

    private TerminalInput() {}

    /** Non-text keys the encoder distinguishes (plain text keys are passed via {@code character}). */
    public enum Key {
        ENTER, BACKSPACE, TAB, ESC,
        UP, DOWN, RIGHT, LEFT, HOME, END, PAGE_UP, PAGE_DOWN, INSERT, DELETE,
        F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12
    }

    private static final String ESC = String.valueOf((char) 0x1b);
    private static final String CSI = ESC + "[";
    private static final String SS3 = ESC + "O";
    private static final String DEL = String.valueOf((char) 0x7f);

    /**
     * Encode one key press to the bytes to send to the child.
     *
     * @param key       the non-text key, or {@code null} for a plain text character
     * @param character the resolved typed character (layout/shift applied), or 0 for special keys
     * @param baseChar  the un-shifted base code point of a text key (e.g. {@code 'a'}, {@code '5'},
     *                  {@code ' '}), else 0 — used for Ctrl-folding and kitty disambiguation, where
     *                  {@code character} would be a control byte or the shifted glyph
     * @param ctrl,shift,alt active modifiers
     * @param state     negotiated keyboard state (kitty flags, modifyOtherKeys, app-cursor-keys)
     * @return the bytes to send, or {@code null} to send nothing
     */
    public static String encode(Key key, char character, int baseChar,
                                boolean ctrl, boolean shift, boolean alt, TerminalBuffer state) {
        // 0) win32-input-mode: the program (e.g. cmd.exe) asked for full Win32 key records
        //    encoded as VT. When active it takes priority over the other schemes.
        if (state != null && state.isWin32InputMode()) {
            return encodeWin32(key, character, baseChar, ctrl, shift, alt);
        }
        // 1) Kitty keyboard protocol (disambiguate): modified / ambiguous keys become
        //    CSI codepoint ; modifiers u. Plain unmodified keys stay legacy (fall through).
        if (state != null && state.isKittyKeyboard()) {
            String k = encodeKitty(key, baseChar, ctrl, shift, alt);
            if (k != null) return k;
        }
        // 2) xterm modifyOtherKeys: modified "other" keys -> CSI 27 ; mods ; codepoint ~
        if (state != null && state.getModifyOtherKeys() >= 1) {
            String m = encodeModifyOtherKeys(key, baseChar, ctrl, shift, alt);
            if (m != null) return m;
        }
        // 3) Legacy xterm encoding.
        return encodeLegacy(key, character, baseChar, ctrl, shift, alt, state);
    }

    /**
     * Encode a mouse event in SGR (1006) form: {@code CSI < Cb ; col ; row M|m}, with col/row
     * 1-based. {@code button} is 0=left/1=middle/2=right (64/65 for wheel up/down); {@code motion}
     * adds the drag bit; {@code press} selects 'M' (press/motion) vs 'm' (release).
     */
    public static String encodeMouseSgr(int button, int col, int row, boolean press,
                                        boolean motion, boolean ctrl, boolean shift, boolean alt) {
        int cb = button;
        if (motion) cb += 32;
        if (shift)  cb += 4;
        if (alt)    cb += 8;
        if (ctrl)   cb += 16;
        return CSI + "<" + cb + ";" + col + ";" + row + (press ? 'M' : 'm');
    }

    // --- win32-input-mode (CSI ?9001h) ---
    // Encodes one key-down as ESC [ Vk ; Sc ; Uc ; Kd ; Cs ; Rc _ (Microsoft's format).
    // Scan code is 0 (best-effort: apps key off Vk + Unicode + control-key-state); Kd=1
    // (key down), Rc=1 (repeat). Control-key-state uses the standard Win32 bits.
    private static final int CKS_RIGHT_ALT  = 0x0001;
    private static final int CKS_LEFT_ALT   = 0x0002;
    private static final int CKS_LEFT_CTRL  = 0x0008;
    private static final int CKS_SHIFT      = 0x0010;

    public static String encodeWin32(Key key, char character, int baseChar,
                                     boolean ctrl, boolean shift, boolean alt) {
        int vk = win32Vk(key, baseChar);
        int uc = character != 0 ? character : 0;
        int cks = 0;
        if (shift) cks |= CKS_SHIFT;
        if (ctrl)  cks |= CKS_LEFT_CTRL;
        if (alt)   cks |= CKS_LEFT_ALT;
        return CSI + vk + ";0;" + uc + ";1;" + cks + ";1_";
    }

    /** Best-effort Win32 virtual-key code for a neutral key / base code point. */
    private static int win32Vk(Key key, int baseChar) {
        if (key != null) {
            switch (key) {
                case ENTER: return 0x0D;
                case BACKSPACE: return 0x08;
                case TAB: return 0x09;
                case ESC: return 0x1B;
                case UP: return 0x26;
                case DOWN: return 0x28;
                case RIGHT: return 0x27;
                case LEFT: return 0x25;
                case HOME: return 0x24;
                case END: return 0x23;
                case PAGE_UP: return 0x21;
                case PAGE_DOWN: return 0x22;
                case INSERT: return 0x2D;
                case DELETE: return 0x2E;
                case F1: return 0x70; case F2: return 0x71; case F3: return 0x72; case F4: return 0x73;
                case F5: return 0x74; case F6: return 0x75; case F7: return 0x76; case F8: return 0x77;
                case F9: return 0x78; case F10: return 0x79; case F11: return 0x7A; case F12: return 0x7B;
            }
        }
        if (baseChar >= 'a' && baseChar <= 'z') return baseChar - 'a' + 0x41;
        if (baseChar >= 'A' && baseChar <= 'Z') return baseChar - 'A' + 0x41;
        if (baseChar >= '0' && baseChar <= '9') return baseChar;  // 0x30-0x39
        if (baseChar == ' ') return 0x20;
        // Punctuation lives in the VK_OEM_* range (US layout). Its ASCII code is NOT its VK:
        // '.' 0x2E is VK_DELETE, '\'' 0x27 is VK_RIGHT, ',' 0x2C is VK_SNAPSHOT, '-' 0x2D is
        // VK_INSERT — sent as those, the key navigates/deletes instead of typing.
        switch (baseChar) {
            case ';':  return 0xBA;  // VK_OEM_1
            case '=':  return 0xBB;  // VK_OEM_PLUS
            case ',':  return 0xBC;  // VK_OEM_COMMA
            case '-':  return 0xBD;  // VK_OEM_MINUS
            case '.':  return 0xBE;  // VK_OEM_PERIOD
            case '/':  return 0xBF;  // VK_OEM_2
            case '`':  return 0xC0;  // VK_OEM_3
            case '[':  return 0xDB;  // VK_OEM_4
            case '\\': return 0xDC;  // VK_OEM_5
            case ']':  return 0xDD;  // VK_OEM_6
            case '\'': return 0xDE;  // VK_OEM_7
        }
        // Unknown key: Vk=0 + the Unicode char is taken as plain character input, so it can
        // never turn into an unrelated navigation key.
        return 0;
    }

    /** Modifier parameter for CSI sequences: 1 + (shift?1) + (alt?2) + (ctrl?4). */
    private static int modCode(boolean ctrl, boolean shift, boolean alt) {
        return 1 + (shift ? 1 : 0) + (alt ? 2 : 0) + (ctrl ? 4 : 0);
    }

    private static String csiU(int cp, int mods) {
        return mods > 1 ? CSI + cp + ";" + mods + "u" : CSI + cp + "u";
    }

    // --- Kitty keyboard protocol ---
    private static String encodeKitty(Key key, int baseChar, boolean ctrl, boolean shift, boolean alt) {
        int mods = modCode(ctrl, shift, alt);
        boolean mod = mods > 1;
        if (key == Key.ENTER)     return mod ? csiU(13, mods)  : null;  // Ctrl+Enter -> CSI 13;5u
        if (key == Key.TAB)       return mod ? csiU(9, mods)   : null;
        if (key == Key.BACKSPACE) return mod ? csiU(127, mods) : null;
        if (key == Key.ESC)       return csiU(27, mods);                // ESC is always disambiguated
        if (key == null && baseChar > 0 && (ctrl || alt)) {
            return csiU(Character.toLowerCase(baseChar), mods);         // Ctrl/Alt + printable
        }
        return null;  // arrows / F-keys / plain text -> legacy (its CSI forms are kitty-valid)
    }

    // --- xterm modifyOtherKeys ---
    private static String encodeModifyOtherKeys(Key key, int baseChar, boolean ctrl, boolean shift, boolean alt) {
        int mods = modCode(ctrl, shift, alt);
        if (mods == 1) return null;  // only modified ("other") keys are re-encoded
        if (key == Key.ENTER)     return CSI + "27;" + mods + ";13~";
        if (key == Key.TAB)       return CSI + "27;" + mods + ";9~";
        if (key == Key.BACKSPACE) return CSI + "27;" + mods + ";127~";
        if (key == Key.ESC)       return CSI + "27;" + mods + ";27~";
        if (key == null && baseChar > 0 && (ctrl || alt)) {
            return CSI + "27;" + mods + ";" + Character.toLowerCase(baseChar) + "~";
        }
        return null;
    }

    // --- Legacy xterm ---
    private static String encodeLegacy(Key key, char character, int baseChar,
                                       boolean ctrl, boolean shift, boolean alt, TerminalBuffer state) {
        int mods = modCode(ctrl, shift, alt);
        boolean appCursor = state != null && state.isApplicationCursorKeys();

        if (key != null) {
            switch (key) {
                case ENTER:     return "\r";
                case BACKSPACE: return DEL;                       // cmd.exe expects DEL (0x7f), not BS
                case TAB:       return shift ? CSI + "Z" : "\t";  // Shift+Tab = back-tab (CBT)
                case ESC:       return ESC;
                case UP:        return cursor('A', mods, appCursor);
                case DOWN:      return cursor('B', mods, appCursor);
                case RIGHT:     return cursor('C', mods, appCursor);
                case LEFT:      return cursor('D', mods, appCursor);
                case HOME:      return cursor('H', mods, appCursor);
                case END:       return cursor('F', mods, appCursor);
                case PAGE_UP:   return tilde(5, mods);
                case PAGE_DOWN: return tilde(6, mods);
                case INSERT:    return tilde(2, mods);
                case DELETE:    return tilde(3, mods);
                case F1:        return func('P', mods);
                case F2:        return func('Q', mods);
                case F3:        return func('R', mods);
                case F4:        return func('S', mods);
                case F5:        return tilde(15, mods);
                case F6:        return tilde(17, mods);
                case F7:        return tilde(18, mods);
                case F8:        return tilde(19, mods);
                case F9:        return tilde(20, mods);
                case F10:       return tilde(21, mods);
                case F11:       return tilde(23, mods);
                case F12:       return tilde(24, mods);
            }
        }

        // Plain text key (key == null here, since every key case returns above).
        if (alt) {
            String base = ctrl ? ctrlChar(baseChar) : (character != 0 ? String.valueOf(character) : null);
            return base == null ? null : ESC + base;   // Meta = ESC prefix + char
        }
        if (ctrl) {
            return ctrlChar(baseChar);                  // may be null (nothing to send)
        }
        return character != 0 ? String.valueOf(character) : null;
    }

    /** Arrow/Home/End: SS3 form under app-cursor when unmodified, else CSI; CSI 1;mods&lt;L&gt; when modified. */
    private static String cursor(char letter, int mods, boolean appCursor) {
        if (mods > 1) return CSI + "1;" + mods + letter;
        return (appCursor ? SS3 : CSI) + letter;
    }

    /** CSI n ~  (with ;mods when modified). */
    private static String tilde(int n, int mods) {
        return mods > 1 ? CSI + n + ";" + mods + "~" : CSI + n + "~";
    }

    /** F1-F4: SS3 P/Q/R/S unmodified, CSI 1;mods P/Q/R/S when modified. */
    private static String func(char letter, int mods) {
        return mods > 1 ? CSI + "1;" + mods + letter : SS3 + letter;
    }

    /** Ctrl-fold a base code point to its control byte (a-z / A-Z and a few symbols), else null. */
    private static String ctrlChar(int baseChar) {
        if (baseChar >= 'a' && baseChar <= 'z') return String.valueOf((char) (baseChar - 'a' + 1));
        if (baseChar >= 'A' && baseChar <= 'Z') return String.valueOf((char) (baseChar - 'A' + 1));
        switch (baseChar) {
            case ' ':
            case '@':  return String.valueOf((char) 0);   // Ctrl+Space / Ctrl+@ = NUL
            case '[':  return String.valueOf((char) 27);
            case '\\': return String.valueOf((char) 28);
            case ']':  return String.valueOf((char) 29);
            case '^':  return String.valueOf((char) 30);
            case '_':  return String.valueOf((char) 31);
            default:   return null;
        }
    }
}
