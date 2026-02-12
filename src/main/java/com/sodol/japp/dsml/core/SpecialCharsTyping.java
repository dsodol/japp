package com.sodol.japp.dsml.core;

/**
 * Handles special character keyboard shortcuts (smart quotes, etc.)
 */
public class SpecialCharsTyping {

    private static final char LEFT_DOUBLE_QUOTE = '\u00AB';   // «
    private static final char RIGHT_DOUBLE_QUOTE = '\u00BB';  // »

    /**
     * Returns smart double quote based on context.
     * If unmatched left quote exists before caret, returns right quote.
     */
    public static char getSmartDoubleQuote(SoftPar softPar) {
        if (hasUnmatchedLeftQuote(softPar)) {
            return RIGHT_DOUBLE_QUOTE;
        }
        return LEFT_DOUBLE_QUOTE;
    }

    private static boolean hasUnmatchedLeftQuote(SoftPar softPar) {
        int leftCount = 0;
        int rightCount = 0;

        // Scan from start to caret position (same package, protected access)
        TextRun.CharBox box = softPar.textRuns.first != null
                ? softPar.textRuns.first.charBoxes.first : null;

        while (box != null && box != softPar.caretBox) {
            char c = box.ch;
            if (c == LEFT_DOUBLE_QUOTE) leftCount++;
            else if (c == RIGHT_DOUBLE_QUOTE) rightCount++;
            box = box.next;
        }

        return leftCount > rightCount;
    }
}
