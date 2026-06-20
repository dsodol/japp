package com.sodol.japp.subapps.terminal;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.FontStyle;
import com.sodol.japp.ui.IFontRef;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Renders a {@link TerminalBuffer} onto a DS_Canvas (GDI drawing surface).
 *
 * <p>The canvas only reads the buffer — the engine's reader thread mutates it.
 * All buffer access here is synchronized on the buffer instance. Drawing is
 * done in physical pixels via the IDrawingSurface API; colours come from the
 * buffer's theme via {@link TerminalBuffer#getColorRgb(int)} (which resolves the
 * default-fg/bg sentinels to the theme's foreground/background).</p>
 */
public class TerminalCanvas extends DS_Canvas {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // SGR attribute bits (match TerminalBuffer.setSgr)
    private static final int ATTR_BOLD = 1;
    private static final int ATTR_DIM = 2;
    private static final int ATTR_ITALIC = 4;
    private static final int ATTR_UNDERLINE = 8;
    private static final int ATTR_REVERSE = 32;
    private static final int ATTR_CONCEAL = 64;
    private static final int ATTR_STRIKE = 128;

    private final TerminalEngine engine;
    private final TerminalBuffer buffer;
    private FontStyle fontStyle;

    /**
     * When true the view follows new output (sticks to the bottom). Set false
     * when the user scrolls up to read history; set true again when they scroll
     * back to the bottom.
     */
    private boolean stickToBottom = true;

    // Selection, in ABSOLUTE buffer coordinates (col, line) so it survives
    // scrolling. -1 line means "no selection".
    private int selAnchorCol, selAnchorLine = -1;
    private int selEndCol, selEndLine = -1;
    private boolean selecting;

    // Cell metrics + top line from the last paint, so mouse->cell mapping (which
    // happens outside paint) uses the same geometry that was rendered.
    private int lastCellW = 1, lastCellH = 1, lastFirstLine;

    public TerminalCanvas(Composite parent, TerminalEngine engine, FontStyle fontStyle,
                          double dpiScaleX, double dpiScaleY) {
        super(parent, SWT.V_SCROLL, fontStyle, dpiScaleX, dpiScaleY);
        this.engine = engine;
        this.buffer = engine.getBuffer();
        this.fontStyle = fontStyle;

        // Input: keystrokes -> shell.
        addListener(SWT.KeyDown, this::onKeyDown);

        // Stop SWT from consuming Tab / Shift+Tab as focus traversal — the
        // terminal needs them (e.g. Claude Code uses Shift+Tab). Cancelling
        // traversal lets the keys arrive at KeyDown.
        addListener(SWT.Traverse, e -> {
            if (e.detail == SWT.TRAVERSE_TAB_NEXT || e.detail == SWT.TRAVERSE_TAB_PREVIOUS) {
                e.doit = false;
            }
        });

        // Mouse: left button starts/extends a text selection; also click-to-focus.
        addListener(SWT.MouseDown, this::onMouseDown);
        addListener(SWT.MouseMove, this::onMouseMove);
        addListener(SWT.MouseUp, this::onMouseUp);

        // Focus reporting (DECSET 1004): tell the app when the terminal gains/loses focus.
        // ESC is the octal \033 to dodge the unicode-escape write hazard.
        addListener(SWT.FocusIn, e -> {
            if (buffer.isFocusReporting() && engine.isRunning()) engine.write("\033[I");
        });
        addListener(SWT.FocusOut, e -> {
            if (buffer.isFocusReporting() && engine.isRunning()) engine.write("\033[O");
        });

        setMenu(buildContextMenu());

        // Vertical scrollbar: dragging / wheel changes selection -> repaint.
        // Track whether the user parked at the bottom (follow output) or scrolled
        // up (freeze on history).
        org.eclipse.swt.widgets.ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            vBar.addListener(SWT.Selection, e -> {
                stickToBottom = isBarAtBottom();
                redraw();
            });
        }

        log.trace("TerminalCanvas created: font={}, dpiScale={}x{}", fontStyle, dpiScaleX, dpiScaleY);
    }

    private boolean isBarAtBottom() {
        org.eclipse.swt.widgets.ScrollBar vBar = getVerticalBar();
        if (vBar == null) return true;
        return vBar.getSelection() + vBar.getThumb() >= vBar.getMaximum();
    }

    /**
     * Change the rendering font at runtime (Options font change). The DS_Canvas
     * font registry caches by FontStyle, so the new font resolves on next paint.
     */
    public void setFontStyle(FontStyle newStyle) {
        if (newStyle == null || newStyle.equals(fontStyle)) {
            return;
        }
        this.fontStyle = newStyle;
        log.debug("TerminalCanvas font changed to {}", newStyle);
        if (!isDisposed()) {
            redraw();
        }
    }

    /**
     * How many columns/rows fit in the current physical size for this font.
     * Used by the frame to resize the engine to match the visible area.
     */
    public int columnsForWidth() {
        IFontRef font = getOrCreateFontRef(fontStyle);
        int cw = cellWidth(font);
        return cw > 0 ? Math.max(1, getPhysicalWidth() / cw) : 1;
    }

    public int rowsForHeight() {
        IFontRef font = getOrCreateFontRef(fontStyle);
        int ch = font.getCellHeight();
        return ch > 0 ? Math.max(1, getPhysicalHeight() / ch) : 1;
    }

    private int cellWidth(IFontRef font) {
        // Monospace: every glyph is the same width. Measure a representative one.
        int w = font.getTextWidth("M");
        return w > 0 ? w : font.getCharacterBodyHeight() / 2;  // crude fallback
    }

    // =========================================================================
    // Input
    // =========================================================================

    /** Optional observer fired when the user sends input (a keystroke) into the terminal. */
    private Runnable onUserInput;

    /** Set an observer notified when the user types into this terminal. */
    public void setOnUserInput(Runnable onUserInput) {
        this.onUserInput = onUserInput;
    }

    private void onKeyDown(Event e) {
        if (!engine.isRunning()) {
            return;
        }

        boolean ctrl = (e.stateMask & SWT.CTRL) != 0;
        boolean shift = (e.stateMask & SWT.SHIFT) != 0;
        int kc = Character.toLowerCase(e.keyCode);

        // Ctrl+C: copy if there is a selection, otherwise fall through to send the
        // interrupt byte (0x03) like a normal terminal.
        if (ctrl && kc == 'c' && hasSelection()) {
            copySelection();
            e.doit = false;
            return;
        }
        // Ctrl+V or Shift+Insert: paste.
        if ((ctrl && kc == 'v') || (shift && e.keyCode == SWT.INSERT)) {
            paste();
            e.doit = false;
            return;
        }

        boolean alt = (e.stateMask & SWT.ALT) != 0;
        TerminalInput.Key key = mapSwtKey(e.keyCode);
        // Base (un-shifted) code point for a text key — used for Ctrl-folding and kitty
        // disambiguation, where e.character would be a control byte or the shifted glyph.
        int baseChar = (e.keyCode >= 0x20 && e.keyCode < 0x7f) ? e.keyCode : 0;
        String toSend = TerminalInput.encode(key, e.character, baseChar, ctrl, shift, alt, buffer);
        if (toSend != null) {
            clearSelection();
            stickToBottom = true;  // typing returns to the live (bottom) view
            engine.write(toSend);
            e.doit = false;  // we handled it; stop SWT default (e.g. Tab traversal)
            Runnable cb = onUserInput;
            if (cb != null) cb.run();
        }
    }

    /**
     * Map an SWT key code to a {@link TerminalInput.Key}, or null for a plain text key
     * (whose bytes come from the event's character + base code point). The actual byte
     * encoding — kitty / modifyOtherKeys / application-cursor / legacy — lives in the
     * UI-free {@link TerminalInput} so it can be unit-tested without a Display.
     */
    private static TerminalInput.Key mapSwtKey(int keyCode) {
        return switch (keyCode) {
            case SWT.CR, SWT.LF   -> TerminalInput.Key.ENTER;
            case SWT.BS           -> TerminalInput.Key.BACKSPACE;
            case SWT.TAB          -> TerminalInput.Key.TAB;
            case SWT.ESC          -> TerminalInput.Key.ESC;
            case SWT.ARROW_UP     -> TerminalInput.Key.UP;
            case SWT.ARROW_DOWN   -> TerminalInput.Key.DOWN;
            case SWT.ARROW_RIGHT  -> TerminalInput.Key.RIGHT;
            case SWT.ARROW_LEFT   -> TerminalInput.Key.LEFT;
            case SWT.HOME         -> TerminalInput.Key.HOME;
            case SWT.END          -> TerminalInput.Key.END;
            case SWT.PAGE_UP      -> TerminalInput.Key.PAGE_UP;
            case SWT.PAGE_DOWN    -> TerminalInput.Key.PAGE_DOWN;
            case SWT.INSERT       -> TerminalInput.Key.INSERT;
            case SWT.DEL          -> TerminalInput.Key.DELETE;
            case SWT.F1  -> TerminalInput.Key.F1;
            case SWT.F2  -> TerminalInput.Key.F2;
            case SWT.F3  -> TerminalInput.Key.F3;
            case SWT.F4  -> TerminalInput.Key.F4;
            case SWT.F5  -> TerminalInput.Key.F5;
            case SWT.F6  -> TerminalInput.Key.F6;
            case SWT.F7  -> TerminalInput.Key.F7;
            case SWT.F8  -> TerminalInput.Key.F8;
            case SWT.F9  -> TerminalInput.Key.F9;
            case SWT.F10 -> TerminalInput.Key.F10;
            case SWT.F11 -> TerminalInput.Key.F11;
            case SWT.F12 -> TerminalInput.Key.F12;
            default -> null;
        };
    }

    @Override
    public void paint() {
        IFontRef font = getOrCreateFontRef(fontStyle);
        int cellH = font.getCellHeight();
        int cellW = cellWidth(font);
        if (cellH <= 0 || cellW <= 0) {
            return;
        }

        synchronized (buffer) {
            TerminalTheme theme = buffer.getTheme();

            // Page background = theme background.
            fillBackground(theme.getBackground());

            int cols = buffer.getCols();
            int total = buffer.getTotalLines();
            int viewportPx = getPhysicalHeight();

            // Whole rows that fully fit. Rendering only whole rows guarantees the
            // bottom line is never clipped (visibleRows*cellH <= viewportPx).
            int visibleRows = Math.max(1, viewportPx / cellH);

            // Scroll in whole-line units, bottom-aligned: the last line sits flush
            // at the bottom of the last full row.
            int firstLine = updateScrollbar(total, visibleRows);
            int lastLine = Math.min(total, firstLine + visibleRows);

            // Remember geometry for mouse->cell mapping (done outside paint).
            lastCellW = cellW;
            lastCellH = cellH;
            lastFirstLine = firstLine;

            for (int line = firstLine; line < lastLine; line++) {
                TerminalLine tl = buffer.getLine(line);
                if (tl == null) continue;
                int y = (line - firstLine) * cellH;
                paintLine(tl, line, y, cols, cellW, cellH, font);
            }

            paintCursor(firstLine, lastLine, cols, cellW, cellH, font, theme);
        }
    }

    /**
     * Configure the vertical scrollbar in whole-line units and return the index
     * of the top visible line. When {@link #stickToBottom} is set the view is
     * pinned so the last line is flush at the bottom (fully visible).
     */
    private int updateScrollbar(int totalLines, int visibleRows) {
        int maxFirstLine = Math.max(0, totalLines - visibleRows);

        org.eclipse.swt.widgets.ScrollBar vBar = getVerticalBar();
        if (vBar == null) {
            return maxFirstLine;
        }
        vBar.setMinimum(0);
        vBar.setMaximum(Math.max(visibleRows, totalLines));
        vBar.setThumb(visibleRows);
        vBar.setIncrement(1);
        vBar.setPageIncrement(visibleRows);

        if (stickToBottom) {
            vBar.setSelection(maxFirstLine);
        }
        int firstLine = vBar.getSelection();
        if (firstLine > maxFirstLine) {
            firstLine = maxFirstLine;
            vBar.setSelection(firstLine);
        }
        if (firstLine < 0) firstLine = 0;
        return firstLine;
    }

    /**
     * Fill one character cell with a solid colour, with NO seam between adjacent
     * cells. The shared GdiDrawingSurface.fillRect uses GDI Rectangle() with a
     * NULL_PEN, which fills the interior up to (but excluding) the right/bottom
     * edge — leaving a 1px gap between cells (visible on selection / coloured
     * backgrounds). We compensate here, in terminal code, by extending the fill
     * by 1px on each axis so neighbouring cells abut exactly.
     */
    private void fillCell(int x, int y, int cellW, int cellH, int colorRef) {
        fillRect(x, y, cellW + 1, cellH + 1, colorRef);
    }

    /** Per-channel midpoint of two 0xRRGGBB colours — used to render the SGR "dim" attribute. */
    private static int blendHalf(int a, int b) {
        int r = (((a >> 16) & 0xFF) + ((b >> 16) & 0xFF)) / 2;
        int g = (((a >> 8) & 0xFF) + ((b >> 8) & 0xFF)) / 2;
        int bl = ((a & 0xFF) + (b & 0xFF)) / 2;
        return (r << 16) | (g << 8) | bl;
    }

    private void paintLine(TerminalLine tl, int absLine, int y, int cols, int cellW, int cellH, IFontRef font) {
        char[] chars = tl.getChars();
        int[] fg = tl.getFgColors();
        int[] bg = tl.getBgColors();
        int[] attr = tl.getAttrs();

        int n = Math.min(cols, chars.length);
        int col = 0;
        while (col < n) {
            char c = chars[col];

            // Width of this cell's glyph. A '\0' spacer (the trailing half of a
            // wide char) should never start a run — skip it (it was already
            // covered by the preceding wide glyph).
            if (c == '\0') {
                col++;
                continue;
            }
            int cw = CharWidth.of(c);
            if (cw == 2 && col + 1 >= n) {
                cw = 1;  // no room for the second half at the right edge
            }

            int x = col * cellW;
            int spanW = cellW * cw;

            int fgIdx = fg[col];
            int bgIdx = bg[col];
            int a = attr[col];

            // Reverse video swaps fg/bg.
            if ((a & ATTR_REVERSE) != 0) {
                int t = fgIdx;
                fgIdx = bgIdx;
                bgIdx = t;
            }

            int fgRgb = buffer.getColorRgb(fgIdx);
            int bgRgb = buffer.getColorRgb(bgIdx);

            // Selection inverts fg/bg (test the leading cell of the glyph).
            if (isSelected(col, absLine)) {
                int t = fgRgb;
                fgRgb = bgRgb;
                bgRgb = t;
            }

            // Background spans the full glyph width (1 or 2 cells).
            // Dim lowers intensity (blend toward bg); conceal hides the glyph (fg = bg).
            if ((a & ATTR_CONCEAL) != 0) {
                fgRgb = bgRgb;
            } else if ((a & ATTR_DIM) != 0) {
                fgRgb = blendHalf(fgRgb, bgRgb);
            }

            fillCell(x, y, spanW, cellH, bgRgb);

            if (c != ' ') {
                // Bold / italic resolve a font variant (cached by the canvas font registry).
                IFontRef glyphFont = font;
                boolean bold = (a & ATTR_BOLD) != 0;
                boolean italic = (a & ATTR_ITALIC) != 0;
                if (bold || italic) {
                    glyphFont = getOrCreateFontRef(
                            new FontStyle(fontStyle.name(), fontStyle.size(), bold, italic, false, false));
                }
                // Fit-to-cell: a fallback (symbol/emoji) glyph may be wider than
                // the monospace cell; shrink it so it stays within its span.
                drawCharFit(x, y, c, fgRgb, glyphFont, spanW, cellH);
            }

            if ((a & ATTR_UNDERLINE) != 0) {
                int uy = y + cellH - 2;
                drawLine(x, uy, x + spanW, uy, fgRgb);
            }
            if ((a & ATTR_STRIKE) != 0) {
                int sy = y + cellH / 2;
                drawLine(x, sy, x + spanW, sy, fgRgb);
            }

            col += cw;
        }
    }

    private void paintCursor(int firstLine, int lastLine, int cols, int cellW, int cellH,
                             IFontRef font, TerminalTheme theme) {
        if (!buffer.isCursorVisible()) return;

        int cursorLine = buffer.getCursorAbsoluteLine();
        // Only draw the cursor when it is within the visible range.
        if (cursorLine < firstLine || cursorLine >= lastLine) return;
        int row = cursorLine - firstLine;

        int col = buffer.getCursorCol();
        if (col < 0 || col >= cols) return;

        int x = col * cellW;
        int y = row * cellH;

        // Block cursor: fill with foreground, draw the glyph in background colour.
        int fgRgb = theme.getForeground();
        int bgRgb = theme.getBackground();
        fillCell(x, y, cellW, cellH, fgRgb);

        char c = buffer.getCharAt(buffer.getCursorRow(), col);
        if (c != ' ' && c != '\0') {
            drawChar(x, y, c, bgRgb, font);
        }
    }

    // =========================================================================
    // Mouse selection
    // =========================================================================

    private void onMouseDown(Event e) {
        if (!isFocusControl()) {
            setFocus();
        }
        // When the app has enabled mouse tracking, forward the event instead of selecting locally.
        if (buffer.isMouseReporting()) {
            sendMouse(e, true, false);
            return;
        }
        if (e.button != 1) {
            return;  // right button -> context menu; middle ignored
        }
        int[] cell = mouseToCell();
        selAnchorCol = cell[0];
        selAnchorLine = cell[1];
        selEndCol = cell[0];
        selEndLine = cell[1];
        selecting = true;
        redraw();
    }

    private void onMouseMove(Event e) {
        if (buffer.isMouseReporting()) {
            boolean anyButton = (e.stateMask & (SWT.BUTTON1 | SWT.BUTTON2 | SWT.BUTTON3)) != 0;
            // 1003 = any-motion; 1002 = motion only while a button is held.
            if (buffer.getMouseMode() == 1003 || (buffer.getMouseMode() == 1002 && anyButton)) {
                sendMouse(e, true, true);
            }
            return;
        }
        if (!selecting || (e.stateMask & SWT.BUTTON1) == 0) {
            return;
        }
        int[] cell = mouseToCell();
        if (cell[0] != selEndCol || cell[1] != selEndLine) {
            selEndCol = cell[0];
            selEndLine = cell[1];
            redraw();
        }
    }

    private void onMouseUp(Event e) {
        if (buffer.isMouseReporting()) {
            sendMouse(e, false, false);
            return;
        }
        if (e.button == 1) {
            selecting = false;
        }
    }

    /** Encode a mouse event in SGR (1006) form and send it to the child (app mouse tracking). */
    private void sendMouse(Event e, boolean press, boolean motion) {
        int[] cell = mouseToCell();
        int col = Math.max(1, cell[0] + 1);
        int row = Math.max(1, (cell[1] - lastFirstLine) + 1);  // screen-relative, 1-based
        int button;
        if (e.button == 1 || (e.stateMask & SWT.BUTTON1) != 0) button = 0;
        else if (e.button == 2 || (e.stateMask & SWT.BUTTON2) != 0) button = 1;
        else if (e.button == 3 || (e.stateMask & SWT.BUTTON3) != 0) button = 2;
        else button = 0;
        boolean ctrl = (e.stateMask & SWT.CTRL) != 0;
        boolean shift = (e.stateMask & SWT.SHIFT) != 0;
        boolean alt = (e.stateMask & SWT.ALT) != 0;
        engine.write(TerminalInput.encodeMouseSgr(button, col, row, press, motion, ctrl, shift, alt));
    }

    /** Map the current physical mouse position to an absolute (col, line). */
    private int[] mouseToCell() {
        int x = 0, y = 0;
        int[] screen = User32.GetPhysicalCursorPos();
        if (screen != null) {
            int[] client = User32.ScreenToClient(handle, screen[0], screen[1]);
            if (client != null) {
                x = client[0];
                y = client[1];
            }
        }
        int col = lastCellW > 0 ? x / lastCellW : 0;
        int row = lastCellH > 0 ? y / lastCellH : 0;
        int line = lastFirstLine + row;

        int cols = buffer.getCols();
        int total = buffer.getTotalLines();
        if (col < 0) col = 0;
        if (col > cols) col = cols;          // allow one past end (line-end select)
        if (line < 0) line = 0;
        if (line > total - 1) line = Math.max(0, total - 1);
        return new int[]{col, line};
    }

    // =========================================================================
    // Selection model
    // =========================================================================

    private boolean hasSelection() {
        return selAnchorLine >= 0 && selEndLine >= 0
                && !(selAnchorCol == selEndCol && selAnchorLine == selEndLine);
    }

    private void clearSelection() {
        if (selAnchorLine >= 0 || selEndLine >= 0) {
            selAnchorLine = -1;
            selEndLine = -1;
            redraw();
        }
    }

    /** True if the cell (col, absLine) lies within the normalized selection. */
    private boolean isSelected(int col, int absLine) {
        if (!hasSelection()) return false;

        int sLine = selAnchorLine, sCol = selAnchorCol;
        int eLine = selEndLine, eCol = selEndCol;
        // Normalize so (sLine,sCol) is before (eLine,eCol).
        if (sLine > eLine || (sLine == eLine && sCol > eCol)) {
            int tl = sLine; sLine = eLine; eLine = tl;
            int tc = sCol; sCol = eCol; eCol = tc;
        }

        if (absLine < sLine || absLine > eLine) return false;
        if (sLine == eLine) return col >= sCol && col < eCol;
        if (absLine == sLine) return col >= sCol;
        if (absLine == eLine) return col < eCol;
        return true;  // fully selected middle line
    }

    /** Selected text as plain string; lines joined with '\n', trailing spaces trimmed. */
    private String getSelectedText() {
        if (!hasSelection()) return "";

        int sLine = selAnchorLine, sCol = selAnchorCol;
        int eLine = selEndLine, eCol = selEndCol;
        if (sLine > eLine || (sLine == eLine && sCol > eCol)) {
            int tl = sLine; sLine = eLine; eLine = tl;
            int tc = sCol; sCol = eCol; eCol = tc;
        }

        StringBuilder sb = new StringBuilder();
        synchronized (buffer) {
            int cols = buffer.getCols();
            for (int line = sLine; line <= eLine; line++) {
                TerminalLine tl = buffer.getLine(line);
                if (tl == null) continue;
                char[] chars = tl.getChars();
                int from = (line == sLine) ? sCol : 0;
                int to = (line == eLine) ? eCol : cols;     // exclusive
                from = Math.max(0, Math.min(from, chars.length));
                to = Math.max(from, Math.min(to, chars.length));

                int end = to;
                while (end > from && chars[end - 1] == ' ') end--;  // trim trailing spaces
                sb.append(chars, from, end - from);
                if (line < eLine) sb.append('\n');
            }
        }
        return sb.toString();
    }

    // =========================================================================
    // Clipboard
    // =========================================================================

    private void copySelection() {
        String text = getSelectedText();
        if (text.isEmpty()) return;
        Clipboard clipboard = new Clipboard(getDisplay());
        try {
            clipboard.setContents(new Object[]{text}, new Transfer[]{TextTransfer.getInstance()});
            log.debug("Copied {} chars to clipboard", text.length());
        } finally {
            clipboard.dispose();
        }
    }

    private void paste() {
        if (!engine.isRunning()) return;
        Clipboard clipboard = new Clipboard(getDisplay());
        try {
            String text = (String) clipboard.getContents(TextTransfer.getInstance());
            if (text != null && !text.isEmpty()) {
                stickToBottom = true;
                // Bracketed paste (mode 2004) when the app supports it: the block is
                // ingested atomically so a large paste can't outrun the app's input
                // handling. ESC is octal \033 to dodge the unicode-escape write hazard.
                if (engine.getBuffer().isBracketedPaste()) {
                    engine.write("\033[200~" + text + "\033[201~");
                } else {
                    engine.write(text);
                }
                log.debug("Pasted {} chars from clipboard", text.length());
            }
        } finally {
            clipboard.dispose();
        }
    }

    // =========================================================================
    // Theme
    // =========================================================================

    private void setTheme(TerminalTheme theme) {
        engine.setTheme(theme);  // engine fires onUpdate -> async redraw
    }

    private Menu buildContextMenu() {
        Menu menu = new Menu(this);

        MenuItem copy = new MenuItem(menu, SWT.PUSH);
        copy.setText("Copy\tCtrl+C");
        copy.addListener(SWT.Selection, e -> copySelection());

        MenuItem paste = new MenuItem(menu, SWT.PUSH);
        paste.setText("Paste\tCtrl+V");
        paste.addListener(SWT.Selection, e -> paste());

        new MenuItem(menu, SWT.SEPARATOR);

        MenuItem light = new MenuItem(menu, SWT.PUSH);
        light.setText("Light theme");
        light.addListener(SWT.Selection, e -> setTheme(TerminalTheme.LIGHT));

        MenuItem dark = new MenuItem(menu, SWT.PUSH);
        dark.setText("Dark theme");
        dark.addListener(SWT.Selection, e -> setTheme(TerminalTheme.DARK));

        return menu;
    }
}
