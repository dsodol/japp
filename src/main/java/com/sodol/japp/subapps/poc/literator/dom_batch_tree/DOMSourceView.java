package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import com.sodol.infra.windows.GDI32;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.ScrollBar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.util.List;

/**
 * SWT Canvas that renders formatted DOM source from a FormattedDOMTree.
 * Read-only view with syntax highlighting and line numbers.
 */
public class DOMSourceView extends Canvas {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected static final int GUTTER_PADDING = 8;
    protected static final int LINE_SPACING = 2;

    protected FormattedDOMTree tree;
    protected SyntaxStyles styles;

    protected int scrollX;
    protected int scrollY;
    protected int charWidth;
    protected int lineHeight;
    protected int gutterWidth;

    protected boolean metricsComputed;

    protected int caretLine = -1;
    protected int caretColumn = -1;

    // Pre-allocated buffer for single wchar_t (2 bytes), reused for every char draw
    private MemorySegment charBuffer;
    private Arena charBufferArena;

    public DOMSourceView(Composite parent, int style) {
        super(parent, style | SWT.V_SCROLL | SWT.H_SCROLL | SWT.DOUBLE_BUFFERED | SWT.NO_BACKGROUND);

        addPaintListener(this::onPaint);
        addListener(SWT.Resize, e -> onResize());
        addListener(SWT.Dispose, e -> onDispose());

        ScrollBar vbar = getVerticalBar();
        if (vbar != null) {
            vbar.addListener(SWT.Selection, e -> {
                scrollY = vbar.getSelection();
                redraw();
            });
        }

        ScrollBar hbar = getHorizontalBar();
        if (hbar != null) {
            hbar.addListener(SWT.Selection, e -> {
                scrollX = hbar.getSelection();
                redraw();
            });
        }

        addListener(SWT.MouseWheel, e -> {
            if (lineHeight > 0) {
                scrollY -= e.count * lineHeight * 3;
                scrollY = Math.max(0, scrollY);
                updateVerticalScrollBar();
                redraw();
            }
        });
    }

    public void setTree(FormattedDOMTree tree) {
        this.tree = tree;
        if (tree != null) {
            tree.setOnUpdate(this::onTreeUpdate);
        }
        metricsComputed = false;
        redraw();
    }

    private void onTreeUpdate() {
        if (metricsComputed) {
            setupScrollBars();
        }
        redraw();
    }

    public FormattedDOMTree getTree() {
        return tree;
    }

    public void setStyles(SyntaxStyles styles) {
        if (this.styles != null) {
            this.styles.dispose();
        }
        this.styles = styles;
        metricsComputed = false;
        redraw();
    }

    public SyntaxStyles getStyles() {
        return styles;
    }

    public void refresh() {
        redraw();
    }

    public void scrollToLine(int lineIndex) {
        if (lineHeight <= 0) {
            return;
        }
        scrollY = lineIndex * lineHeight;
        updateVerticalScrollBar();
        redraw();
    }

    protected void ensureCaretVisible() {
        if (caretLine < 0 || lineHeight <= 0 || charWidth <= 0 || tree == null) {
            return;
        }

        Rectangle clientArea = getClientArea();

        // Vertical scroll
        int lineY = caretLine * lineHeight;
        int viewportHeight = clientArea.height;
        if (lineY < scrollY) {
            scrollY = lineY;
        } else if (lineY + lineHeight > scrollY + viewportHeight) {
            scrollY = lineY + lineHeight - viewportHeight;
        }

        // Horizontal scroll
        List<Line> lines = tree.getLines();
        if (caretLine < lines.size()) {
            Line line = lines.get(caretLine);
            int indent = line.getIndentLevel() * tree.getIndentSize();
            int caretX = (indent + caretColumn) * charWidth;
            int viewportWidth = clientArea.width - gutterWidth - GUTTER_PADDING;

            if (caretX < scrollX) {
                scrollX = caretX;
            } else if (caretX > scrollX + viewportWidth - charWidth) {
                scrollX = caretX - viewportWidth + charWidth;
            }
        }

        updateVerticalScrollBar();
        updateHorizontalScrollBar();
    }

    public void scrollToElement(String elementId) {
        if (tree == null) {
            return;
        }
        LineRange range = tree.getLineRange(elementId);
        if (range != null) {
            scrollToLine(range.getStartLine());
        }
    }

    public void setCaretPosition(String elementId, int offset) {
        caretLine = -1;
        caretColumn = -1;

        if (tree == null || elementId == null) {
            redraw();
            return;
        }

        LineRange range = tree.getLineRange(elementId);
        if (range == null) {
            redraw();
            return;
        }

        // Find first CONTENT line for this element
        List<Line> lines = tree.getLines();
        for (int i = range.getStartLine(); i <= range.getEndLine(); i++) {
            Line line = lines.get(i);
            if (line.getType() == LineType.CONTENT && line.getElementId().equals(elementId)) {
                caretLine = i;
                caretColumn = offset;
                break;
            }
        }


        // Auto-scroll to make caret visible
        if (caretLine >= 0) {
            ensureCaretVisible();
        }

        redraw();
    }

    // === Paint ===

    protected void onPaint(PaintEvent event) {
        GC gc = event.gc;
        Rectangle clientArea = getClientArea();

        if (clientArea.width == 0 || clientArea.height == 0) {
            return;
        }

        // Initialize styles if needed
        if (styles == null) {
            styles = SyntaxStyles.createDefault(getDisplay());
        }

        // Compute metrics if needed
        if (!metricsComputed) {
            computeMetrics(gc);
            computeGutterWidth();
            setupScrollBars();
            metricsComputed = true;
        }

        // Draw background
        gc.setBackground(styles.getBackgroundColor());
        gc.fillRectangle(clientArea);

        // Draw gutter background
        gc.setBackground(styles.getGutterColor());
        gc.fillRectangle(0, 0, gutterWidth, clientArea.height);

        // Draw character grid
        drawGrid(gc, clientArea);

        if (tree == null || lineHeight <= 0) {
            return;
        }

        List<Line> lines = tree.getLines();
        if (lines.isEmpty()) {
            return;
        }

        // Calculate visible lines
        int firstVisibleLine = scrollY / lineHeight;
        int lastVisibleLine = (scrollY + clientArea.height) / lineHeight + 1;
        lastVisibleLine = Math.min(lastVisibleLine, lines.size() - 1);

        // Draw visible lines (clip content area to exclude gutter)
        gc.setClipping(gutterWidth, 0, clientArea.width - gutterWidth, clientArea.height);
        for (int i = firstVisibleLine; i <= lastVisibleLine; i++) {
            int y = i * lineHeight - scrollY;
            drawLineNumber(gc, i, y);
            drawLine(gc, lines.get(i), y);
        }
        gc.setClipping((Rectangle) null);

        // Draw caret indicator
        drawCaret(gc);
    }

    protected void drawLineNumber(GC gc, int lineIndex, int y) {
        String num = String.valueOf(lineIndex + 1);
        gc.setForeground(styles.getLineNumberColor());
        gc.setFont(styles.getFont());

        Point extent = gc.textExtent(num);
        int x = gutterWidth - extent.x - GUTTER_PADDING;
        gc.drawText(num, x, y, true);
    }

    protected void drawLine(GC gc, Line line, int y) {
        ensureCharBuffer();

        int baseX = gutterWidth + GUTTER_PADDING;
        int col = line.getIndentLevel() * tree.getIndentSize();

        gc.setFont(styles.getFont());

        for (StyledRun run : line.getRuns()) {
            gc.setForeground(styles.getColor(run.getStyle()));

            // Get HDC with state prepared (font, text color applied to DC)
            long hdc = gc.prepareAndGetHandle(true);
            MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

            String text = run.getText();
            for (int i = 0; i < text.length(); i++) {
                int x = baseX + (col * charWidth) - scrollX;

                // Write char to pre-allocated buffer
                charBuffer.set(ValueLayout.JAVA_CHAR, 0, text.charAt(i));

                // Draw single char at exact position
                GDI32.ExtTextOutW(hdcSeg, x, y, charBuffer, 1);

                col++;
            }
        }
    }

    private void ensureCharBuffer() {
        if (charBuffer == null) {
            charBufferArena = Arena.ofConfined();
            charBuffer = charBufferArena.allocate(ValueLayout.JAVA_CHAR);  // 2 bytes for wchar_t
        }
    }

    protected void drawCaret(GC gc) {
        if (caretLine < 0 || tree == null) {
            return;
        }

        List<Line> lines = tree.getLines();
        if (caretLine >= lines.size()) {
            return;
        }

        Line line = lines.get(caretLine);
        int indent = line.getIndentLevel() * tree.getIndentSize();

        int y = caretLine * lineHeight - scrollY;
        int x = gutterWidth + GUTTER_PADDING + (indent + caretColumn) * charWidth - scrollX;

        log.trace("drawCaret: caretLine={}, caretColumn={}, indent={}, charWidth={}, x={}",
                  caretLine, caretColumn, indent, charWidth, x);

        gc.setForeground(getDisplay().getSystemColor(SWT.COLOR_RED));
        gc.setLineWidth(2);
        gc.drawLine(x, y, x, y + lineHeight);
    }

    protected void drawGrid(GC gc, Rectangle clientArea) {
        if (charWidth <= 0 || lineHeight <= 0) {
            return;
        }

        gc.setForeground(styles.getGridColor());
        gc.setLineStyle(SWT.LINE_DOT);

        int contentStartX = gutterWidth + GUTTER_PADDING;

        // Vertical lines (column boundaries)
        int maxColumns = (clientArea.width - contentStartX) / charWidth + 2;
        int firstCol = scrollX / charWidth;
        for (int col = firstCol; col < firstCol + maxColumns; col++) {
            int x = contentStartX + (col * charWidth) - scrollX;
            if (x > gutterWidth && x < clientArea.width) {
                gc.drawLine(x, 0, x, clientArea.height);
            }
        }

        // Horizontal lines (row boundaries)
        int lineCount = tree != null ? tree.getLineCount() : 0;
        int firstLine = scrollY / lineHeight;
        int lastLine = (scrollY + clientArea.height) / lineHeight + 1;
        lastLine = Math.min(lastLine, lineCount);
        for (int i = firstLine; i <= lastLine; i++) {
            int y = i * lineHeight - scrollY;
            gc.drawLine(gutterWidth, y, clientArea.width, y);
        }

        gc.setLineStyle(SWT.LINE_SOLID);
    }

    // === Metrics ===

    protected void computeMetrics(GC gc) {
        ensureCharBuffer();

        // Set font and get HDC with font selected
        Font font = styles != null ? styles.getFont() : null;
        if (font != null) {
            gc.setFont(font);
        }
        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        // Measure "M" using WinAPI on the same DC we'll draw on
        charBuffer.set(ValueLayout.JAVA_CHAR, 0, 'M');
        GDI32.TextExtent extent = GDI32.GetTextExtentPoint32W(hdcSeg, charBuffer, 1, charBufferArena);

        if (extent != null) {
            charWidth = extent.cx();
            lineHeight = extent.cy() + LINE_SPACING;
        }
    }

    protected void computeGutterWidth() {
        int lineCount = tree != null ? tree.getLineCount() : 0;
        int digits = Math.max(3, String.valueOf(lineCount).length());
        gutterWidth = digits * charWidth + GUTTER_PADDING * 2;
        // if (log.isTraceEnabled()) {
        //     log.trace("Computed gutterWidth={} for {} lines", gutterWidth, lineCount);
        // }
    }

    // === Scroll bars ===

    protected void setupScrollBars() {
        updateVerticalScrollBar();
        updateHorizontalScrollBar();
    }

    protected void updateVerticalScrollBar() {
        ScrollBar vbar = getVerticalBar();
        if (vbar == null) {
            return;
        }

        Rectangle clientArea = getClientArea();
        int lineCount = tree != null ? tree.getLineCount() : 0;
        int totalHeight = lineCount * lineHeight;
        int viewportHeight = clientArea.height;

        if (totalHeight <= viewportHeight) {
            vbar.setEnabled(false);
            vbar.setSelection(0);
            scrollY = 0;
        } else {
            vbar.setEnabled(true);
            vbar.setMinimum(0);
            vbar.setMaximum(totalHeight);
            vbar.setThumb(viewportHeight);
            vbar.setIncrement(lineHeight);
            vbar.setPageIncrement(viewportHeight);
            scrollY = Math.min(scrollY, totalHeight - viewportHeight);
            vbar.setSelection(scrollY);
        }
    }

    protected void updateHorizontalScrollBar() {
        ScrollBar hbar = getHorizontalBar();
        if (hbar == null) {
            return;
        }

        Rectangle clientArea = getClientArea();
        int maxWidth = computeMaxLineWidth();
        int viewportWidth = clientArea.width - gutterWidth - GUTTER_PADDING;

        if (maxWidth <= viewportWidth) {
            hbar.setEnabled(false);
            hbar.setSelection(0);
            scrollX = 0;
        } else {
            hbar.setEnabled(true);
            hbar.setMinimum(0);
            hbar.setMaximum(maxWidth);
            hbar.setThumb(viewportWidth);
            hbar.setIncrement(charWidth * 4);
            hbar.setPageIncrement(viewportWidth);
            scrollX = Math.min(scrollX, maxWidth - viewportWidth);
            hbar.setSelection(scrollX);
        }
    }

    protected int computeMaxLineWidth() {
        if (tree == null || charWidth <= 0) {
            return 0;
        }

        int maxWidth = 0;
        for (Line line : tree.getLines()) {
            int lineWidth = line.getIndentLevel() * tree.getIndentSize() * charWidth;
            lineWidth += line.getTextLength() * charWidth;
            maxWidth = Math.max(maxWidth, lineWidth);
        }
        return maxWidth;
    }

    // === Event handlers ===

    protected void onResize() {
        if (metricsComputed) {
            setupScrollBars();
        }
        redraw();
    }

    protected void onDispose() {
        if (styles != null) {
            styles.dispose();
            styles = null;
        }
        if (tree != null) {
            tree.setOnUpdate(null);
        }
        if (charBufferArena != null) {
            charBufferArena.close();
            charBufferArena = null;
            charBuffer = null;
        }
    }
}
