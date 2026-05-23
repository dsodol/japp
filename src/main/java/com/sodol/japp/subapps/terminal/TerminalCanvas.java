package com.sodol.japp.subapps.terminal;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.FontStyle;
import com.sodol.japp.ui.IFontRef;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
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

    public TerminalCanvas(Composite parent, TerminalEngine engine, FontStyle fontStyle,
                          double dpiScaleX, double dpiScaleY) {
        super(parent, SWT.V_SCROLL, fontStyle, dpiScaleX, dpiScaleY);
        this.engine = engine;
        this.buffer = engine.getBuffer();
        this.fontStyle = fontStyle;

        // Input: keystrokes -> shell. Click to focus so the canvas receives keys.
        addListener(SWT.KeyDown, this::onKeyDown);
        addListener(SWT.MouseDown, e -> {
            if (!isFocusControl()) {
                setFocus();
            }
        });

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

    private void onKeyDown(Event e) {
        if (!engine.isRunning()) {
            return;
        }
        String toSend = translateKeyToAnsi(e.keyCode, e.character, e.stateMask);
        if (toSend != null) {
            stickToBottom = true;  // typing returns to the live (bottom) view
            engine.write(toSend);
            e.doit = false;  // we handled it; stop SWT default (e.g. Tab traversal)
        }
    }

    /**
     * Translate an SWT key event into the byte sequence a VT100/ANSI shell
     * expects. Application-cursor-keys mode (set by full-screen programs) swaps
     * the CSI prefix from ESC[ to ESCO for arrows.
     */
    private String translateKeyToAnsi(int keyCode, char character, int stateMask) {
        boolean ctrl = (stateMask & SWT.CTRL) != 0;
        boolean appCursor = buffer.isApplicationCursorKeys();
        String csi = appCursor ? ESC + "O" : ESC + "[";

        switch (keyCode) {
            case SWT.CR:
            case SWT.LF:        return "\r";
            case SWT.BS:        return DEL;   // 0x7f — cmd.exe expects DEL, not BS
            case SWT.TAB:       return "\t";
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

            for (int line = firstLine; line < lastLine; line++) {
                TerminalLine tl = buffer.getLine(line);
                if (tl == null) continue;
                int y = (line - firstLine) * cellH;
                paintLine(tl, y, cols, cellW, cellH, font);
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

    private void paintLine(TerminalLine tl, int y, int cols, int cellW, int cellH, IFontRef font) {
        char[] chars = tl.getChars();
        int[] fg = tl.getFgColors();
        int[] bg = tl.getBgColors();
        int[] attr = tl.getAttrs();

        int n = Math.min(cols, chars.length);
        for (int col = 0; col < n; col++) {
            int x = col * cellW;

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

            // Cell background (only when it differs from the page bg, but cheap
            // enough to always draw — keeps reverse-video / coloured bg correct).
            fillRect(x, y, cellW, cellH, bgRgb);

            char c = chars[col];
            if (c != ' ' && c != '\0') {
                drawChar(x, y, c, fgRgb, font);
            }

            if ((a & ATTR_UNDERLINE) != 0) {
                int uy = y + cellH - 2;
                drawLine(x, uy, x + cellW, uy, fgRgb);
            }
            if ((a & ATTR_STRIKE) != 0) {
                int sy = y + cellH / 2;
                drawLine(x, sy, x + cellW, sy, fgRgb);
            }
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
        fillRect(x, y, cellW, cellH, fgRgb);

        char c = buffer.getCharAt(buffer.getCursorRow(), col);
        if (c != ' ' && c != '\0') {
            drawChar(x, y, c, bgRgb, font);
        }
    }
}
