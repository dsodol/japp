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
    private static final int ATTR_UNDERLINE = 8;
    private static final int ATTR_REVERSE = 32;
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

    /** ESC (0x1b) as a String, built from the code point to keep source clean. */
    private static final String ESC = String.valueOf((char) 0x1b);

    /**
     * DEL (0x7f) — the byte Windows ConPTY / cmd.exe expects for the Backspace
     * key. Sending BS (0x08) instead makes cmd's line editor erase the whole
     * input region. Verified headlessly: 0x7f removes exactly one char, 0x08
     * wipes all typed chars. (See TestTerminalEngine backspace diagnostic.)
     */
    private static final String DEL = String.valueOf((char) 0x7f);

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

        String toSend = translateKeyToAnsi(e.keyCode, e.character, e.stateMask);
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
     * Translate an SWT key event into the byte sequence a VT100/ANSI shell
     * expects. Application-cursor-keys mode (set by full-screen programs) swaps
     * the CSI prefix from ESC[ to ESCO for arrows.
     */
    private String translateKeyToAnsi(int keyCode, char character, int stateMask) {
        boolean ctrl = (stateMask & SWT.CTRL) != 0;
        boolean shift = (stateMask & SWT.SHIFT) != 0;
        boolean appCursor = buffer.isApplicationCursorKeys();
        String csi = appCursor ? ESC + "O" : ESC + "[";

        switch (keyCode) {
            case SWT.CR:
            case SWT.LF:        return "\r";
            case SWT.BS:        return DEL;   // 0x7f — cmd.exe expects DEL, not BS
            case SWT.TAB:       return shift ? ESC + "[Z" : "\t";  // Shift+Tab = back-tab (CBT)
            case SWT.ESC:       return ESC;
            case SWT.ARROW_UP:    return csi + "A";
            case SWT.ARROW_DOWN:  return csi + "B";
            case SWT.ARROW_RIGHT: return csi + "C";
            case SWT.ARROW_LEFT:  return csi + "D";
            case SWT.HOME:      return ESC + "[H";
            case SWT.END:       return ESC + "[F";
            case SWT.PAGE_UP:   return ESC + "[5~";
            case SWT.PAGE_DOWN: return ESC + "[6~";
            case SWT.INSERT:    return ESC + "[2~";
            case SWT.DEL:       return ESC + "[3~";
            default:
                if (ctrl) {
                    // Ctrl+A..Z -> control bytes 0x01..0x1a (e.g. Ctrl+C = 0x03).
                    if (keyCode >= 'a' && keyCode <= 'z') {
                        return String.valueOf((char) (keyCode - 'a' + 1));
                    }
                    if (keyCode >= 'A' && keyCode <= 'Z') {
                        return String.valueOf((char) (keyCode - 'A' + 1));
                    }
                    return null;
                }
                if (character != 0 && character != SWT.DEL) {
                    return String.valueOf(character);
                }
                return null;
        }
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
            fillCell(x, y, spanW, cellH, bgRgb);

            if (c != ' ') {
                // Fit-to-cell: a fallback (symbol/emoji) glyph may be wider than
                // the monospace cell; shrink it so it stays within its span.
                drawCharFit(x, y, c, fgRgb, font, spanW, cellH);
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
        if (e.button == 1) {
            selecting = false;
        }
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
