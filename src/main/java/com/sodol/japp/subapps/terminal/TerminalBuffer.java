package com.sodol.japp.subapps.terminal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Terminal buffer with unified content model.
 *
 * All content is stored in a single list of lines. The "screen" (where cursor
 * can move) is the last viewportRows lines. Lines before that are scrollback
 * history.
 *
 * Supports dynamic resize - when viewport grows, lines from scrollback become
 * screen lines; when viewport shrinks, screen lines become scrollback.
 *
 * No UI dependencies - rendering is handled by canvas classes.
 */
public class TerminalBuffer {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Content storage - unified list (no separate screen/scrollback)
    private final List<TerminalLine> lines = new ArrayList<>();

    // Viewport dimensions
    private int viewportCols;
    private int viewportRows;

    // Cursor state (relative to viewport, not absolute)
    private int cursorRow = 0;
    private int cursorCol = 0;
    private int savedCursorRow = 0;
    private int savedCursorCol = 0;

    // Scroll region (relative to viewport)
    private int scrollTop = 0;
    private int scrollBottom;

    // Sentinel color indices meaning "use the theme's default", resolved at
    // render time to theme.getForeground() / theme.getBackground(). Keeping
    // default cells as sentinels (rather than ANSI index 7/0) makes the terminal
    // render correctly in BOTH light and dark themes: ANSI index 0 is hard-black
    // in every palette, so filling default cells with index 0 only looked right
    // on a dark background.
    public static final int DEFAULT_FG = -1;
    public static final int DEFAULT_BG = -2;

    // Current text attributes
    private int currentFg = DEFAULT_FG;
    private int currentBg = DEFAULT_BG;
    private int currentAttr = 0;

    // Terminal modes
    private boolean autoWrap = true;
    private boolean cursorVisible = true;
    private boolean cursorBlink = true;
    private boolean applicationCursorKeys = false;
    private boolean alternateScreen = false;
    // Bracketed paste mode (DECSET 2004). When the child app enables it, bulk
    // input must be wrapped in ESC[200~ ... ESC[201~ so the app ingests it as one
    // atomic paste instead of a fast keystroke burst (which loses characters).
    private boolean bracketedPaste = false;

    // --- Keyboard protocol negotiation (set by the parser from the child's enable
    // sequences, read by the input encoder). This is how a production emulator like
    // Windows Terminal advertises which keyboard capabilities the app may use. ---
    // Kitty keyboard protocol progressive-enhancement flags (0 = off / legacy) with a
    // push/pop stack (CSI > flags u / CSI < u). Disambiguate (bit 1) is what makes
    // Ctrl+Enter, Shift+Enter, modified keys, etc. distinguishable from their legacy bytes.
    private int kittyFlags = 0;
    private final java.util.Deque<Integer> kittyStack = new java.util.ArrayDeque<>();
    // xterm modifyOtherKeys level (CSI > 4 ; n m): 0 off, 1 or 2 on.
    private int modifyOtherKeys = 0;
    // win32-input-mode (DECSET 9001): tracked now; emission is a later best-effort step.
    private boolean win32InputMode = false;

    // Saved primary screen while the alternate screen is active. A full-screen
    // TUI (e.g. Claude Code, vim) switches to the alternate screen to draw; on
    // exit the primary screen + scrollback must reappear unchanged.
    private List<TerminalLine> savedPrimaryLines;
    private int savedPrimaryCursorRow;
    private int savedPrimaryCursorCol;

    // Theme for color mapping
    private TerminalTheme theme = TerminalTheme.LIGHT;

    // Dirty tracking for efficient rendering
    private boolean dirty = false;

    public TerminalBuffer(int cols, int rows) {
        this.viewportCols = cols;
        this.viewportRows = rows;
        this.scrollBottom = rows - 1;

        // Initialize with viewportRows empty lines
        for (int i = 0; i < rows; i++) {
            lines.add(new TerminalLine(cols));
        }

        log.debug("TerminalBuffer created: {}x{}", cols, rows);
    }

    // =========================================================================
    // Dimensions and Accessors
    // =========================================================================

    public int getCols() {
        return viewportCols;
    }

    public int getRows() {
        return viewportRows;
    }

    /**
     * Total lines in buffer (scrollback + screen).
     */
    public int getTotalLines() {
        return lines.size();
    }

    /**
     * Number of scrollback lines (lines above viewport).
     */
    public int getScrollbackSize() {
        return Math.max(0, lines.size() - viewportRows);
    }

    /**
     * Index into lines list where the viewport (screen) starts.
     */
    public int getScreenStartIndex() {
        return Math.max(0, lines.size() - viewportRows);
    }

    // =========================================================================
    // Cursor State
    // =========================================================================

    public int getCursorRow() {
        return cursorRow;
    }

    public int getCursorCol() {
        return cursorCol;
    }

    public boolean isCursorVisible() {
        return cursorVisible;
    }

    /**
     * Get absolute line index for cursor position.
     */
    public int getCursorAbsoluteLine() {
        return getScreenStartIndex() + cursorRow;
    }

    // =========================================================================
    // Line Access (for rendering)
    // =========================================================================

    /**
     * Get a line by absolute index (0 = oldest line in buffer).
     */
    public TerminalLine getLine(int absoluteIndex) {
        if (absoluteIndex < 0 || absoluteIndex >= lines.size()) {
            return null;
        }
        return lines.get(absoluteIndex);
    }

    /**
     * Get a screen line by viewport-relative row (0 = first row of viewport).
     */
    public TerminalLine getScreenLine(int viewportRow) {
        int absIndex = getScreenStartIndex() + viewportRow;
        return getLine(absIndex);
    }

    /**
     * Get character at cursor position.
     */
    public char getCharAt(int viewportRow, int col) {
        TerminalLine line = getScreenLine(viewportRow);
        if (line == null || col < 0 || col >= viewportCols) return ' ';
        return line.getChar(col);
    }

    // =========================================================================
    // Resize
    // =========================================================================

    /**
     * Resize the viewport. Lines shift between scrollback and screen.
     * Cursor position is adjusted to maintain absolute position.
     */
    public void resize(int newCols, int newRows) {
        if (newCols == viewportCols && newRows == viewportRows) {
            return;
        }

        log.debug("Resize: {}x{} -> {}x{}", viewportCols, viewportRows, newCols, newRows);

        // Calculate cursor's absolute line before resize
        int cursorAbsLine = getScreenStartIndex() + cursorRow;

        // Resize existing lines if column count changed
        if (newCols != viewportCols) {
            for (TerminalLine line : lines) {
                line.resize(newCols, currentFg, currentBg);
            }
        }

        int oldRows = viewportRows;
        viewportCols = newCols;
        viewportRows = newRows;

        // Ensure we have at least viewportRows lines
        while (lines.size() < viewportRows) {
            lines.add(new TerminalLine(viewportCols));
        }

        // Adjust cursor row to maintain absolute position
        int newScreenStart = getScreenStartIndex();
        cursorRow = cursorAbsLine - newScreenStart;

        // Clamp cursor within viewport
        if (cursorRow < 0) {
            cursorRow = 0;
        } else if (cursorRow >= viewportRows) {
            cursorRow = viewportRows - 1;
        }

        // Clamp cursor column
        if (cursorCol >= viewportCols) {
            cursorCol = viewportCols - 1;
        }

        // Update scroll region
        scrollTop = 0;
        scrollBottom = viewportRows - 1;

        markDirty();
    }

    // =========================================================================
    // Clear Operations
    // =========================================================================

    /**
     * Clear the viewport (screen area).
     */
    public void clear() {
        int start = getScreenStartIndex();
        for (int i = 0; i < viewportRows && start + i < lines.size(); i++) {
            lines.get(start + i).clear(currentFg, currentBg);
        }
        markDirty();
    }

    /**
     * Clear scrollback history.
     */
    public void clearScrollback() {
        int scrollbackSize = getScrollbackSize();
        if (scrollbackSize > 0) {
            lines.subList(0, scrollbackSize).clear();
        }
        markDirty();
    }

    /**
     * Clear screen and scrollback.
     */
    public void clearAll() {
        lines.clear();
        for (int i = 0; i < viewportRows; i++) {
            lines.add(new TerminalLine(viewportCols));
        }
        cursorRow = 0;
        cursorCol = 0;
        markDirty();
    }

    // =========================================================================
    // Character Output
    // =========================================================================

    /**
     * Put a character at current cursor position.
     */
    public void putChar(char c) {
        if (c == '\0') return;

        int width = CharWidth.of(c);

        if (cursorCol >= viewportCols) {
            if (autoWrap) {
                cursorCol = 0;
                lineFeed();
            } else {
                cursorCol = viewportCols - 1;
            }
        }

        // A wide (2-cell) char that would straddle the right edge wraps first so
        // it isn't split across two rows.
        if (width == 2 && cursorCol == viewportCols - 1) {
            if (autoWrap) {
                cursorCol = 0;
                lineFeed();
            } else {
                // No room and no wrap: drop to a single cell.
                width = 1;
            }
        }

        TerminalLine line = getScreenLine(cursorRow);
        if (line != null) {
            line.setChar(cursorCol, c, currentFg, currentBg, currentAttr);
            if (width == 2 && cursorCol + 1 < viewportCols) {
                // Trailing spacer cell of a wide char: null glyph, same colours.
                // The renderer draws the wide glyph across both cells and skips
                // this one.
                line.setChar(cursorCol + 1, '\0', currentFg, currentBg, currentAttr);
            }
        }
        cursorCol += width;
        markDirty();
    }

    public void carriageReturn() {
        cursorCol = 0;
    }

    public void lineFeed() {
        if (cursorRow == scrollBottom) {
            scrollUp(1);
        } else if (cursorRow < viewportRows - 1) {
            cursorRow++;
        }
    }

    public void reverseIndex() {
        if (cursorRow == scrollTop) {
            scrollDown(1);
        } else if (cursorRow > 0) {
            cursorRow--;
        }
    }

    public void backspace() {
        if (cursorCol > 0) {
            cursorCol--;
        }
    }

    public void tab() {
        int nextTab = ((cursorCol / 8) + 1) * 8;
        cursorCol = Math.min(nextTab, viewportCols - 1);
    }

    // =========================================================================
    // Cursor Movement
    // =========================================================================

    public void cursorUp(int n) {
        cursorRow = Math.max(scrollTop, cursorRow - n);
    }

    public void cursorDown(int n) {
        cursorRow = Math.min(scrollBottom, cursorRow + n);
    }

    public void cursorForward(int n) {
        cursorCol = Math.min(viewportCols - 1, cursorCol + n);
    }

    public void cursorBack(int n) {
        cursorCol = Math.max(0, cursorCol - n);
    }

    public void cursorNextLine(int n) {
        cursorCol = 0;
        cursorDown(n);
    }

    public void cursorPreviousLine(int n) {
        cursorCol = 0;
        cursorUp(n);
    }

    public void cursorColumn(int col) {
        cursorCol = Math.max(0, Math.min(viewportCols - 1, col - 1));
    }

    public void cursorRow(int row) {
        cursorRow = Math.max(0, Math.min(viewportRows - 1, row - 1));
    }

    public void cursorPosition(int row, int col) {
        cursorRow = Math.max(0, Math.min(viewportRows - 1, row - 1));
        cursorCol = Math.max(0, Math.min(viewportCols - 1, col - 1));
    }

    public void saveCursor() {
        savedCursorRow = cursorRow;
        savedCursorCol = cursorCol;
    }

    public void restoreCursor() {
        cursorRow = savedCursorRow;
        cursorCol = savedCursorCol;
    }

    // =========================================================================
    // Erase Operations
    // =========================================================================

    /**
     * Erase in display.
     * 0 = cursor to end, 1 = start to cursor, 2 = entire screen, 3 = entire screen + scrollback
     */
    public void eraseInDisplay(int mode) {
        switch (mode) {
            case 0:  // Cursor to end
                eraseLineRange(cursorCol, viewportCols - 1);
                for (int r = cursorRow + 1; r < viewportRows; r++) {
                    eraseRow(r);
                }
                break;
            case 1:  // Start to cursor
                for (int r = 0; r < cursorRow; r++) {
                    eraseRow(r);
                }
                eraseLineRange(0, cursorCol);
                break;
            case 2:  // Entire screen
                clear();
                break;
            case 3:  // Entire screen + scrollback
                clearAll();
                break;
        }
    }

    /**
     * Erase in line.
     * 0 = cursor to end, 1 = start to cursor, 2 = entire line
     */
    public void eraseInLine(int mode) {
        switch (mode) {
            case 0:
                eraseLineRange(cursorCol, viewportCols - 1);
                break;
            case 1:
                eraseLineRange(0, cursorCol);
                break;
            case 2:
                eraseRow(cursorRow);
                break;
        }
    }

    private void eraseLineRange(int startCol, int endCol) {
        TerminalLine line = getScreenLine(cursorRow);
        if (line != null) {
            line.erase(startCol, endCol, currentFg, currentBg);
        }
        markDirty();
    }

    private void eraseRow(int viewportRow) {
        TerminalLine line = getScreenLine(viewportRow);
        if (line != null) {
            line.clear(currentFg, currentBg);
        }
        markDirty();
    }

    public void eraseChars(int n) {
        TerminalLine line = getScreenLine(cursorRow);
        if (line != null) {
            for (int i = 0; i < n && cursorCol + i < viewportCols; i++) {
                line.setChar(cursorCol + i, ' ', currentFg, currentBg, 0);
            }
        }
        markDirty();
    }

    public void insertChars(int n) {
        TerminalLine line = getScreenLine(cursorRow);
        if (line != null) {
            line.insertChars(cursorCol, n, currentFg, currentBg);
        }
        markDirty();
    }

    public void deleteChars(int n) {
        TerminalLine line = getScreenLine(cursorRow);
        if (line != null) {
            line.deleteChars(cursorCol, n, currentFg, currentBg);
        }
        markDirty();
    }

    // =========================================================================
    // Line Insert/Delete
    // =========================================================================

    public void insertLines(int n) {
        int start = getScreenStartIndex();
        // Insert n empty lines at cursorRow, push content down
        for (int i = 0; i < n && cursorRow + i <= scrollBottom; i++) {
            int insertIndex = start + cursorRow;
            int removeIndex = start + scrollBottom;
            if (removeIndex < lines.size()) {
                lines.remove(removeIndex);
            }
            lines.add(insertIndex, new TerminalLine(viewportCols));
        }
        markDirty();
    }

    public void deleteLines(int n) {
        int start = getScreenStartIndex();
        // Remove n lines at cursorRow, add empty lines at scrollBottom
        for (int i = 0; i < n && cursorRow <= scrollBottom; i++) {
            int removeIndex = start + cursorRow;
            if (removeIndex < lines.size()) {
                lines.remove(removeIndex);
            }
            int insertIndex = start + scrollBottom;
            if (insertIndex > lines.size()) {
                insertIndex = lines.size();
            }
            lines.add(insertIndex, new TerminalLine(viewportCols));
        }
        markDirty();
    }

    // =========================================================================
    // Scrolling
    // =========================================================================

    public void scrollUp(int n) {
        // In unified model, scrolling up adds new lines at the end
        // Old lines naturally become scrollback
        int start = getScreenStartIndex();

        // If we have a scroll region, we need to move lines within it
        if (scrollTop > 0 || scrollBottom < viewportRows - 1) {
            // Scroll region scrolling - shift lines within region
            for (int i = 0; i < n; i++) {
                int removeIndex = start + scrollTop;
                if (removeIndex < lines.size()) {
                    // Save to scrollback only if scrolling from top of screen
                    if (scrollTop == 0 && !alternateScreen) {
                        // Line goes to scrollback (stays in list)
                    } else {
                        lines.remove(removeIndex);
                    }
                }
                int insertIndex = start + scrollBottom;
                if (insertIndex > lines.size()) {
                    insertIndex = lines.size();
                }
                lines.add(insertIndex, new TerminalLine(viewportCols));
            }
        } else {
            // Full screen scroll.
            for (int i = 0; i < n; i++) {
                if (alternateScreen) {
                    // Alt screen is fixed-size with NO scrollback: drop the top
                    // line and add a blank one at the bottom.
                    if (!lines.isEmpty()) {
                        lines.remove(start);
                    }
                    lines.add(new TerminalLine(viewportCols));
                } else {
                    // Primary screen: appended line pushes the top into scrollback.
                    lines.add(new TerminalLine(viewportCols));
                }
            }
        }
        markDirty();
    }

    public void scrollDown(int n) {
        int start = getScreenStartIndex();
        // Insert lines at scrollTop, remove from scrollBottom
        for (int i = 0; i < n; i++) {
            int insertIndex = start + scrollTop;
            lines.add(insertIndex, new TerminalLine(viewportCols));
            int removeIndex = start + scrollBottom + 1;
            if (removeIndex < lines.size()) {
                lines.remove(removeIndex);
            }
        }
        markDirty();
    }

    public void setScrollRegion(int top, int bottom) {
        scrollTop = Math.max(0, top - 1);
        scrollBottom = Math.min(viewportRows - 1, bottom - 1);
        cursorRow = scrollTop;
        cursorCol = 0;
    }

    // =========================================================================
    // SGR (Select Graphic Rendition)
    // =========================================================================

    public void setSgr(int[] params) {
        if (params.length == 0) {
            params = new int[]{0};
        }

        for (int i = 0; i < params.length; i++) {
            int p = params[i];
            switch (p) {
                case 0:  // Reset
                    currentFg = DEFAULT_FG;
                    currentBg = DEFAULT_BG;
                    currentAttr = 0;
                    break;
                case 1:  // Bold
                    currentAttr |= 1;
                    break;
                case 2:  // Dim
                    currentAttr |= 2;
                    break;
                case 3:  // Italic
                    currentAttr |= 4;
                    break;
                case 4:  // Underline
                    currentAttr |= 8;
                    break;
                case 5:  // Blink
                case 6:  // Rapid blink
                    currentAttr |= 16;
                    break;
                case 7:  // Reverse
                    currentAttr |= 32;
                    break;
                case 8:  // Hidden
                    currentAttr |= 64;
                    break;
                case 9:  // Strikethrough
                    currentAttr |= 128;
                    break;
                case 22: // Normal intensity
                    currentAttr &= ~3;
                    break;
                case 23: // Not italic
                    currentAttr &= ~4;
                    break;
                case 24: // Not underline
                    currentAttr &= ~8;
                    break;
                case 25: // Not blink
                    currentAttr &= ~16;
                    break;
                case 27: // Not reverse
                    currentAttr &= ~32;
                    break;
                case 28: // Not hidden
                    currentAttr &= ~64;
                    break;
                case 29: // Not strikethrough
                    currentAttr &= ~128;
                    break;
                case 30: case 31: case 32: case 33:
                case 34: case 35: case 36: case 37:
                    currentFg = p - 30;
                    break;
                case 38:
                    if (i + 2 < params.length && params[i + 1] == 5) {
                        currentFg = params[i + 2];
                        i += 2;
                    } else if (i + 4 < params.length && params[i + 1] == 2) {
                        int r = params[i + 2];
                        int g = params[i + 3];
                        int b = params[i + 4];
                        currentFg = rgbTo256(r, g, b);
                        i += 4;
                    }
                    break;
                case 39:
                    currentFg = DEFAULT_FG;
                    break;
                case 40: case 41: case 42: case 43:
                case 44: case 45: case 46: case 47:
                    currentBg = p - 40;
                    break;
                case 48:
                    if (i + 2 < params.length && params[i + 1] == 5) {
                        currentBg = params[i + 2];
                        i += 2;
                    } else if (i + 4 < params.length && params[i + 1] == 2) {
                        int r = params[i + 2];
                        int g = params[i + 3];
                        int b = params[i + 4];
                        currentBg = rgbTo256(r, g, b);
                        i += 4;
                    }
                    break;
                case 49:
                    currentBg = DEFAULT_BG;
                    break;
                case 90: case 91: case 92: case 93:
                case 94: case 95: case 96: case 97:
                    currentFg = p - 90 + 8;
                    break;
                case 100: case 101: case 102: case 103:
                case 104: case 105: case 106: case 107:
                    currentBg = p - 100 + 8;
                    break;
            }
        }
    }

    private int rgbTo256(int r, int g, int b) {
        int ri = (r * 5) / 255;
        int gi = (g * 5) / 255;
        int bi = (b * 5) / 255;
        return 16 + (36 * ri) + (6 * gi) + bi;
    }

    // =========================================================================
    // Mode Setters
    // =========================================================================

    public void setAutoWrap(boolean enabled) {
        this.autoWrap = enabled;
    }

    public void setCursorVisible(boolean visible) {
        this.cursorVisible = visible;
    }

    public void setCursorBlink(boolean blink) {
        this.cursorBlink = blink;
    }

    public void setApplicationCursorKeys(boolean app) {
        this.applicationCursorKeys = app;
    }

    public boolean isApplicationCursorKeys() {
        return applicationCursorKeys;
    }

    // --- Keyboard protocol negotiation (kitty / modifyOtherKeys / win32-input-mode) ---

    public int getKittyFlags() {
        return kittyFlags;
    }

    /** True when any kitty progressive-enhancement flag is active. */
    public boolean isKittyKeyboard() {
        return kittyFlags != 0;
    }

    /** CSI > flags u : push the current flags and activate the new set (stack depth-capped at 8). */
    public void pushKittyFlags(int flags) {
        if (kittyStack.size() >= 8) {
            kittyStack.removeLast();  // drop the oldest, keep the stack bounded
        }
        kittyStack.push(kittyFlags);
        kittyFlags = flags;
    }

    /** CSI < u : pop the most recently pushed flags (0 when the stack is empty). */
    public void popKittyFlags() {
        kittyFlags = kittyStack.isEmpty() ? 0 : kittyStack.pop();
    }

    /**
     * CSI = flags ; mode u : set flags. mode 1 (or absent) = replace all bits,
     * 2 = set the given bits, 3 = clear the given bits.
     */
    public void setKittyFlags(int flags, int mode) {
        switch (mode) {
            case 2  -> kittyFlags |= flags;
            case 3  -> kittyFlags &= ~flags;
            default -> kittyFlags = flags;
        }
    }

    public int getModifyOtherKeys() {
        return modifyOtherKeys;
    }

    public void setModifyOtherKeys(int level) {
        this.modifyOtherKeys = level;
    }

    public boolean isWin32InputMode() {
        return win32InputMode;
    }

    public void setWin32InputMode(boolean on) {
        this.win32InputMode = on;
    }

    public void setBracketedPaste(boolean on) {
        bracketedPaste = on;
    }

    public boolean isBracketedPaste() {
        return bracketedPaste;
    }

    public void setAlternateScreen(boolean alt) {
        if (alt == alternateScreen) {
            return;
        }
        alternateScreen = alt;

        if (alt) {
            // Enter: save the primary screen + scrollback, switch to a fresh
            // blank screen with NO scrollback (alt screen never scrolls back).
            savedPrimaryLines = new ArrayList<>(lines);
            savedPrimaryCursorRow = cursorRow;
            savedPrimaryCursorCol = cursorCol;

            lines.clear();
            for (int i = 0; i < viewportRows; i++) {
                lines.add(new TerminalLine(viewportCols));
            }
            cursorRow = 0;
            cursorCol = 0;
        } else {
            // Leave: discard the alt screen, restore the primary screen exactly.
            if (savedPrimaryLines != null) {
                lines.clear();
                lines.addAll(savedPrimaryLines);
                savedPrimaryLines = null;
                // Re-fit restored content to the current viewport size.
                for (TerminalLine line : lines) {
                    line.resize(viewportCols, currentFg, currentBg);
                }
                while (lines.size() < viewportRows) {
                    lines.add(new TerminalLine(viewportCols));
                }
                cursorRow = Math.min(savedPrimaryCursorRow, viewportRows - 1);
                cursorCol = Math.min(savedPrimaryCursorCol, viewportCols - 1);
            }
        }
        markDirty();
    }

    // =========================================================================
    // Theme and Colors
    // =========================================================================

    public TerminalTheme getTheme() {
        return theme;
    }

    public void setTheme(TerminalTheme theme) {
        this.theme = theme;
        markDirty();
    }

    /**
     * Convert color index to RGB value.
     */
    public int getColorRgb(int colorIndex) {
        // Sentinel "default" colors resolve to the theme's fg/bg.
        if (colorIndex == DEFAULT_FG) {
            return theme.getForeground();
        }
        if (colorIndex == DEFAULT_BG) {
            return theme.getBackground();
        }
        int[] ansiColors = theme.getAnsiColors();
        if (colorIndex < 16) {
            return ansiColors[colorIndex];
        } else if (colorIndex < 232) {
            int idx = colorIndex - 16;
            int r = (idx / 36) * 51;
            int g = ((idx / 6) % 6) * 51;
            int b = (idx % 6) * 51;
            return (r << 16) | (g << 8) | b;
        } else {
            int gray = (colorIndex - 232) * 10 + 8;
            return (gray << 16) | (gray << 8) | gray;
        }
    }

    // =========================================================================
    // Dirty Tracking
    // =========================================================================

    private void markDirty() {
        dirty = true;
    }

    public boolean isDirty() {
        return dirty;
    }

    public void clearDirty() {
        dirty = false;
    }
}
