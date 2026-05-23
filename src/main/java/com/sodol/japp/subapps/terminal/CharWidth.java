package com.sodol.japp.subapps.terminal;

/**
 * Terminal display width of a character: 1 (narrow) or 2 (wide) columns.
 *
 * <p>Terminals advance the cursor by two columns for East-Asian Wide/Fullwidth
 * characters and for many symbol/emoji code points, and render their glyph
 * across two cells. This is a compact, range-based approximation of Unicode
 * East Asian Width (UAX&nbsp;#11) plus the common wide symbol/emoji blocks —
 * enough for terminal use without shipping the full Unicode width tables.</p>
 *
 * <p>Zero-width handling (combining marks) is intentionally NOT done here: the
 * buffer is a fixed cell grid and we don't compose; combining marks fall back to
 * width 1, which matches how the rest of the engine treats them.</p>
 */
public final class CharWidth {

    private CharWidth() {}

    /**
     * @return 2 if {@code c} occupies two terminal cells, else 1.
     */
    public static int of(char c) {
        int cp = c;

        // Control / ASCII / Latin-1: narrow.
        if (cp < 0x1100) {
            return 1;
        }

        // Wide ranges (East Asian Wide/Fullwidth + common wide symbols).
        if (cp >= 0x1100 && cp <= 0x115F) return 2;   // Hangul Jamo
        if (cp == 0x2329 || cp == 0x232A) return 2;   // angle brackets 〈〉
        if (cp >= 0x2E80 && cp <= 0x303E) return 2;   // CJK radicals, Kangxi, punctuation
        if (cp >= 0x3041 && cp <= 0x33FF) return 2;   // Hiragana..CJK compat
        if (cp >= 0x3400 && cp <= 0x4DBF) return 2;   // CJK Ext A
        if (cp >= 0x4E00 && cp <= 0x9FFF) return 2;   // CJK Unified
        if (cp >= 0xA000 && cp <= 0xA4CF) return 2;   // Yi
        if (cp >= 0xAC00 && cp <= 0xD7A3) return 2;   // Hangul syllables
        if (cp >= 0xF900 && cp <= 0xFAFF) return 2;   // CJK compat ideographs
        if (cp >= 0xFE10 && cp <= 0xFE19) return 2;   // vertical forms
        if (cp >= 0xFE30 && cp <= 0xFE6F) return 2;   // CJK compat forms, small forms
        if (cp >= 0xFF00 && cp <= 0xFF60) return 2;   // fullwidth forms
        if (cp >= 0xFFE0 && cp <= 0xFFE6) return 2;   // fullwidth signs

        // NOTE: the Misc-Technical media-control block (U+23E9..U+23FA, incl.
        // ⏵ U+23F5 and ⏸ U+23F8) is East-Asian-Width "Ambiguous" and is treated
        // as WIDTH 1 by terminal apps such as Claude Code, which position the
        // following text assuming a single cell. Classifying it as wide here
        // shifts every following column and corrupts Claude's status line. So it
        // is intentionally NOT in the wide set — these are width 1.

        // Geometric/dingbat wide symbols + emoji presentation in the BMP.
        if (cp >= 0x25FD && cp <= 0x25FE) return 2;   // medium small squares
        if (cp >= 0x2614 && cp <= 0x2615) return 2;   // umbrella, hot beverage
        if (cp >= 0x2648 && cp <= 0x2653) return 2;   // zodiac
        if (cp == 0x267F) return 2;                   // wheelchair
        if (cp == 0x2693) return 2;                   // anchor
        if (cp == 0x26A1) return 2;                   // high voltage ⚡
        if (cp >= 0x26AA && cp <= 0x26AB) return 2;   // circles
        if (cp >= 0x2B1B && cp <= 0x2B1C) return 2;   // large squares
        if (cp == 0x2B50 || cp == 0x2B55) return 2;   // star, large circle

        return 1;
    }
}
