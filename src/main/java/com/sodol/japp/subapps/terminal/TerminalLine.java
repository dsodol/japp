package com.sodol.japp.subapps.terminal;

import java.util.Arrays;

/**
 * A single line of terminal content.
 * Stores character data and per-character styling (colors, attributes).
 */
public class TerminalLine {

    private char[] chars;
    private int[] fgColors;
    private int[] bgColors;
    private int[] attrs;

    /**
     * Create a new empty line with the specified width.
     */
    public TerminalLine(int cols) {
        chars = new char[cols];
        Arrays.fill(chars, ' ');
        fgColors = new int[cols];
        Arrays.fill(fgColors, TerminalBuffer.DEFAULT_FG);  // theme default fg
        bgColors = new int[cols];
        Arrays.fill(bgColors, TerminalBuffer.DEFAULT_BG);  // theme default bg
        attrs = new int[cols];
    }

    /**
     * Create a line by copying existing data.
     */
    public TerminalLine(char[] chars, int[] fgColors, int[] bgColors, int[] attrs) {
        this.chars = chars.clone();
        this.fgColors = fgColors.clone();
        this.bgColors = bgColors.clone();
        this.attrs = attrs.clone();
    }

    public int getCols() {
        return chars.length;
    }

    public char[] getChars() {
        return chars;
    }

    public int[] getFgColors() {
        return fgColors;
    }

    public int[] getBgColors() {
        return bgColors;
    }

    public int[] getAttrs() {
        return attrs;
    }

    public char getChar(int col) {
        if (col < 0 || col >= chars.length) return ' ';
        return chars[col];
    }

    public void setChar(int col, char c, int fg, int bg, int attr) {
        if (col < 0 || col >= chars.length) return;
        chars[col] = c;
        fgColors[col] = fg;
        bgColors[col] = bg;
        attrs[col] = attr;
    }

    /**
     * Clear the line (fill with spaces, reset colors).
     */
    public void clear(int defaultFg, int defaultBg) {
        Arrays.fill(chars, ' ');
        Arrays.fill(fgColors, defaultFg);
        Arrays.fill(bgColors, defaultBg);
        Arrays.fill(attrs, 0);
    }

    /**
     * Erase part of the line.
     */
    public void erase(int startCol, int endCol, int defaultFg, int defaultBg) {
        for (int c = startCol; c <= endCol && c < chars.length; c++) {
            chars[c] = ' ';
            fgColors[c] = defaultFg;
            bgColors[c] = defaultBg;
            attrs[c] = 0;
        }
    }

    /**
     * Resize the line to a new width.
     * If shrinking, content is truncated.
     * If growing, new space is filled with blanks.
     */
    public void resize(int newCols, int defaultFg, int defaultBg) {
        if (newCols == chars.length) return;

        char[] newChars = new char[newCols];
        int[] newFg = new int[newCols];
        int[] newBg = new int[newCols];
        int[] newAttrs = new int[newCols];

        int copyLen = Math.min(chars.length, newCols);
        System.arraycopy(chars, 0, newChars, 0, copyLen);
        System.arraycopy(fgColors, 0, newFg, 0, copyLen);
        System.arraycopy(bgColors, 0, newBg, 0, copyLen);
        System.arraycopy(attrs, 0, newAttrs, 0, copyLen);

        // Fill new space with blanks
        for (int c = copyLen; c < newCols; c++) {
            newChars[c] = ' ';
            newFg[c] = defaultFg;
            newBg[c] = defaultBg;
            newAttrs[c] = 0;
        }

        chars = newChars;
        fgColors = newFg;
        bgColors = newBg;
        attrs = newAttrs;
    }

    /**
     * Insert characters at position, shifting existing content right.
     */
    public void insertChars(int col, int count, int defaultFg, int defaultBg) {
        int cols = chars.length;
        // Shift right
        for (int c = cols - 1; c >= col + count; c--) {
            chars[c] = chars[c - count];
            fgColors[c] = fgColors[c - count];
            bgColors[c] = bgColors[c - count];
            attrs[c] = attrs[c - count];
        }
        // Clear inserted space
        for (int c = col; c < col + count && c < cols; c++) {
            chars[c] = ' ';
            fgColors[c] = defaultFg;
            bgColors[c] = defaultBg;
            attrs[c] = 0;
        }
    }

    /**
     * Delete characters at position, shifting content left.
     */
    public void deleteChars(int col, int count, int defaultFg, int defaultBg) {
        int cols = chars.length;
        // Shift left
        for (int c = col; c < cols - count; c++) {
            chars[c] = chars[c + count];
            fgColors[c] = fgColors[c + count];
            bgColors[c] = bgColors[c + count];
            attrs[c] = attrs[c + count];
        }
        // Clear end
        for (int c = cols - count; c < cols; c++) {
            chars[c] = ' ';
            fgColors[c] = defaultFg;
            bgColors[c] = defaultBg;
            attrs[c] = 0;
        }
    }
}
