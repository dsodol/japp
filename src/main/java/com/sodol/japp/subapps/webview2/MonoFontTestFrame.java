package com.sodol.japp.subapps.webview2;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;

/**
 * Test frame for WinAPI monospace text rendering.
 * ALL drawing done via WinAPI - text AND grid lines.
 */
public class MonoFontTestFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Top area: ONE LINE of meaningful HTML with tags
    private static final String DEBUG_LINE =
        "<p class=\"intro\">Memory management is <strong>critical</strong> for application performance. Understanding how your program <em>allocates</em> and frees memory prevents slowdowns and crashes.</p>";

    // Bottom area: Meaningful HTML article content
    private static final String[] CONTENT = {
        "<!DOCTYPE html>",
        "<html lang=\"en\">",
        "<head>",
        "    <meta charset=\"UTF-8\">",
        "    <title>Understanding Memory Management in Modern Applications</title>",
        "</head>",
        "<body>",
        "    <article>",
        "        <h1>Understanding Memory Management in Modern Applications</h1>",
        "        <p class=\"author\">By Denis Sodol | January 21, 2026</p>",
        "",
        "        <p>Memory management remains one of the most critical aspects of",
        "        software development. Whether you're building desktop applications,",
        "        web services, or embedded systems, understanding how your program",
        "        allocates and frees memory can mean the difference between a",
        "        responsive application and one that crawls to a halt.</p>",
        "",
        "        <h2>The Stack vs The Heap</h2>",
        "        <p>When your program runs, it has access to two primary regions",
        "        of memory: the <strong>stack</strong> and the <strong>heap</strong>.",
        "        The stack is fast but limited in size. Local variables live here.",
        "        The heap is larger but requires explicit management.</p>",
        "",
        "        <pre><code>// Stack allocation - automatic, fast",
        "int counter = 0;",
        "double values[100];",
        "",
        "// Heap allocation - manual, flexible",
        "int* data = malloc(sizeof(int) * n);",
        "if (data == NULL) {",
        "    fprintf(stderr, \"Allocation failed\\n\");",
        "    return -1;",
        "}</code></pre>",
        "",
        "        <p>In languages like Java and C#, the garbage collector handles",
        "        heap memory automatically. But this convenience comes with a cost:",
        "        unpredictable pause times when collection occurs.</p>",
        "",
        "        <h2>Common Memory Problems</h2>",
        "        <ul>",
        "            <li><strong>Memory leaks</strong> - allocating without freeing</li>",
        "            <li><strong>Dangling pointers</strong> - using freed memory</li>",
        "            <li><strong>Buffer overflows</strong> - writing past boundaries</li>",
        "            <li><strong>Double free</strong> - freeing the same block twice</li>",
        "        </ul>",
        "",
        "        <h2>Best Practices</h2>",
        "        <p>Follow these guidelines to avoid memory-related bugs:</p>",
        "        <ol>",
        "            <li>Always check allocation return values</li>",
        "            <li>Use smart pointers in C++ when possible</li>",
        "            <li>Profile your application with tools like Valgrind</li>",
        "            <li>Set pointers to NULL after freeing</li>",
        "        </ol>",
        "",
        "        <h2>Conclusion</h2>",
        "        <p>Memory management is a skill that improves with practice.",
        "        Understanding the underlying mechanisms helps you write more",
        "        efficient and reliable software. Take time to learn the memory",
        "        model of your language and platform.</p>",
        "",
        "        <footer>",
        "            <p>&copy; 2026 Denis Sodol. All rights reserved.</p>",
        "        </footer>",
        "    </article>",
        "</body>",
        "</html>"
    };

    private Canvas debugCanvas;
    private Canvas scrollCanvas;
    private Label infoLabel;
    private Font monoFont;

    private int charWidth = 0;
    private int lineHeight = 0;
    private int dpiX = 0;
    private int dpiY = 0;

    private int scrollX = 0;
    private int scrollY = 0;
    private int caretCol = 0;
    private int caretLine = 0;

    private Arena arena;
    private MemorySegment charBuffer;

    public MonoFontTestFrame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "MonoFont Test";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        setLayout(layout);

        monoFont = new Font(getDisplay(), "Consolas", 12, SWT.NORMAL);
        arena = Arena.ofAuto();
        charBuffer = arena.allocate(ValueLayout.JAVA_CHAR);

        // Toolbar
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayout(new GridLayout(3, false));
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Button perfButton = new Button(toolbar, SWT.PUSH);
        perfButton.setText("Performance Test (10k chars)");
        perfButton.addListener(SWT.Selection, e -> runPerformanceTest());

        Button refreshButton = new Button(toolbar, SWT.PUSH);
        refreshButton.setText("Refresh");
        refreshButton.addListener(SWT.Selection, e -> {
            debugCanvas.redraw();
            scrollCanvas.redraw();
        });

        infoLabel = new Label(toolbar, SWT.NONE);
        infoLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        infoLabel.setText("Click Refresh or Performance Test");

        // SashForm
        SashForm sash = new SashForm(this, SWT.VERTICAL);
        sash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Top: Debug Canvas - ONE LINE
        debugCanvas = new Canvas(sash, SWT.DOUBLE_BUFFERED | SWT.BORDER | SWT.H_SCROLL);
        debugCanvas.setBackground(getDisplay().getSystemColor(SWT.COLOR_WHITE));
        debugCanvas.addListener(SWT.Paint, this::paintDebugCanvas);

        ScrollBar debugHBar = debugCanvas.getHorizontalBar();
        if (debugHBar != null) {
            debugHBar.addListener(SWT.Selection, e -> debugCanvas.redraw());
        }

        // Bottom: Scrollable Canvas
        scrollCanvas = new Canvas(sash, SWT.DOUBLE_BUFFERED | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
        scrollCanvas.setBackground(getDisplay().getSystemColor(SWT.COLOR_WHITE));
        scrollCanvas.addListener(SWT.Paint, this::paintScrollCanvas);
        scrollCanvas.addListener(SWT.MouseDown, this::onScrollCanvasClick);

        ScrollBar vBar = scrollCanvas.getVerticalBar();
        ScrollBar hBar = scrollCanvas.getHorizontalBar();
        if (vBar != null) {
            vBar.addListener(SWT.Selection, e -> {
                scrollY = vBar.getSelection();
                scrollCanvas.redraw();
            });
        }
        if (hBar != null) {
            hBar.addListener(SWT.Selection, e -> {
                scrollX = hBar.getSelection();
                scrollCanvas.redraw();
            });
        }
        scrollCanvas.addListener(SWT.Resize, e -> updateScrollBars());

        sash.setWeights(25, 75);

        addDisposeListener(e -> {
            if (monoFont != null && !monoFont.isDisposed()) {
                monoFont.dispose();
            }
        });

        log.info("MonoFontTestFrame created");
    }

    private void setupPenForDrawing(MemorySegment hdc, int r, int g, int b) {
        MemorySegment dcPen = GDI32.GetStockObject(GDI32.DC_PEN);
        GDI32.SelectObject(hdc, dcPen);
        GDI32.SetDCPenColor(hdc, GDI32.RGB(r, g, b));
    }

    private void drawGrid(MemorySegment hdc, int startX, int startY, int width, int height) {
        int cols = width / charWidth + 1;
        int rows = height / lineHeight + 1;

        // Vertical lines
        for (int col = 0; col <= cols; col++) {
            int x = startX + col * charWidth;
            GDI32.MoveToEx(hdc, x, startY);
            GDI32.LineTo(hdc, x, startY + height);
        }
        // Horizontal lines
        for (int row = 0; row <= rows; row++) {
            int y = startY + row * lineHeight;
            GDI32.MoveToEx(hdc, startX, y);
            GDI32.LineTo(hdc, startX + width, y);
        }
    }

    private void drawTextLine(MemorySegment hdc, String text, int startX, int startY) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            charBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
            int x = startX + i * charWidth;
            GDI32.ExtTextOutW(hdc, x, startY, charBuffer, 1);
        }
    }

    /**
     * Paint debug canvas - ONE LINE with grid overlay.
     */
    private void paintDebugCanvas(Event event) {
        GC gc = event.gc;
        gc.setFont(monoFont);

        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        // Measure
        try (Arena tempArena = Arena.ofConfined()) {
            MemorySegment buf = tempArena.allocate(ValueLayout.JAVA_CHAR);
            buf.set(ValueLayout.JAVA_CHAR, 0, 'M');
            GDI32.TextExtent ext = GDI32.GetTextExtentPoint32W(hdcSeg, buf, 1, tempArena);
            if (ext != null) {
                charWidth = ext.cx();
                lineHeight = ext.cy();
            }
        }

        dpiX = GDI32.GetDeviceCaps(hdcSeg, GDI32.LOGPIXELSX);
        dpiY = GDI32.GetDeviceCaps(hdcSeg, GDI32.LOGPIXELSY);

        // Get physical pixel dimensions
        int[] debugRect = User32.GetClientRect(debugCanvas.handle);
        int debugWidth = (debugRect != null) ? debugRect[2] : 800;
        int debugHeight = (debugRect != null) ? debugRect[3] : 200;
        int margin = 10;
        int y = margin;

        // Info line
        gc.setForeground(getDisplay().getSystemColor(SWT.COLOR_BLACK));
        String info = String.format("charWidth=%d, lineHeight=%d, DPI=%dx%d, Font=Consolas 12pt, Line length=%d chars",
                charWidth, lineHeight, dpiX, dpiY, DEBUG_LINE.length());
        gc.drawText(info, margin, y, true);
        y += lineHeight + 5;

        // Get scroll position
        ScrollBar hBar = debugCanvas.getHorizontalBar();
        int debugScrollX = (hBar != null) ? hBar.getSelection() : 0;

        // Update horizontal scrollbar
        if (hBar != null) {
            int contentWidth = margin * 2 + DEBUG_LINE.length() * charWidth;
            hBar.setMaximum(contentWidth);
            hBar.setThumb(debugWidth);
        }

        // Grid starting position (adjusted for scroll)
        int gridX = margin - (debugScrollX % charWidth);
        int gridY = y;

        // Draw grid covering visible area
        hdc = gc.prepareAndGetHandle(true);
        hdcSeg = MemorySegment.ofAddress(hdc);
        setupPenForDrawing(hdcSeg, 200, 200, 200);
        drawGrid(hdcSeg, gridX, gridY, debugWidth, lineHeight);

        // Draw the ONE LINE of text
        gc.setForeground(getDisplay().getSystemColor(SWT.COLOR_DARK_BLUE));
        hdc = gc.prepareAndGetHandle(true);
        hdcSeg = MemorySegment.ofAddress(hdc);

        int textX = margin - debugScrollX;
        for (int i = 0; i < DEBUG_LINE.length(); i++) {
            int x = textX + i * charWidth;
            if (x + charWidth < 0) continue;
            if (x > debugWidth) break;

            char c = DEBUG_LINE.charAt(i);
            charBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
            GDI32.ExtTextOutW(hdcSeg, x, gridY, charBuffer, 1);
        }
    }

    /**
     * Paint scrollable canvas - grid covers ALL visible area, text drawn for viewport.
     */
    private void paintScrollCanvas(Event event) {
        GC gc = event.gc;
        gc.setFont(monoFont);

        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        // Ensure measurements
        if (charWidth == 0 || lineHeight == 0) {
            try (Arena tempArena = Arena.ofConfined()) {
                MemorySegment buf = tempArena.allocate(ValueLayout.JAVA_CHAR);
                buf.set(ValueLayout.JAVA_CHAR, 0, 'M');
                GDI32.TextExtent ext = GDI32.GetTextExtentPoint32W(hdcSeg, buf, 1, tempArena);
                if (ext != null) {
                    charWidth = ext.cx();
                    lineHeight = ext.cy();
                }
            }
        }

        // Get physical pixel dimensions using WinAPI
        int[] rect = User32.GetClientRect(scrollCanvas.handle);
        int physicalWidth = (rect != null) ? rect[2] : 800;  // right - left, but left is always 0
        int physicalHeight = (rect != null) ? rect[3] : 600; // bottom - top, but top is always 0

        log.trace("paintScrollCanvas: physical={}x{}, charWidth={}, lineHeight={}, scrollX={}, scrollY={}",
                physicalWidth, physicalHeight, charWidth, lineHeight, scrollX, scrollY);

        // Grid covers ENTIRE visible area
        // Grid origin adjusted for scroll so lines align with text
        int gridOffsetX = -(scrollX % charWidth);
        int gridOffsetY = -(scrollY % lineHeight);

        // Draw grid - DARKER color for visibility
        hdc = gc.prepareAndGetHandle(true);
        hdcSeg = MemorySegment.ofAddress(hdc);
        setupPenForDrawing(hdcSeg, 180, 180, 180);  // Darker gray

        // Draw grid lines explicitly covering full visible area
        int cols = (physicalWidth / charWidth) + 2;
        int rows = (physicalHeight / lineHeight) + 2;

        log.trace("Drawing grid: cols={}, rows={}, offsetX={}, offsetY={}", cols, rows, gridOffsetX, gridOffsetY);

        // Vertical lines - full height of canvas
        for (int col = 0; col <= cols; col++) {
            int x = gridOffsetX + col * charWidth;
            GDI32.MoveToEx(hdcSeg, x, 0);
            GDI32.LineTo(hdcSeg, x, physicalHeight);
        }
        // Horizontal lines - full width of canvas
        for (int row = 0; row <= rows; row++) {
            int y = gridOffsetY + row * lineHeight;
            GDI32.MoveToEx(hdcSeg, 0, y);
            GDI32.LineTo(hdcSeg, physicalWidth, y);
        }

        // Draw visible text
        gc.setForeground(getDisplay().getSystemColor(SWT.COLOR_BLACK));
        hdc = gc.prepareAndGetHandle(true);
        hdcSeg = MemorySegment.ofAddress(hdc);

        int firstVisibleLine = scrollY / lineHeight;
        int lastVisibleLine = (scrollY + physicalHeight) / lineHeight + 1;

        for (int lineIdx = firstVisibleLine; lineIdx <= lastVisibleLine && lineIdx < CONTENT.length; lineIdx++) {
            String line = CONTENT[lineIdx];
            int y = lineIdx * lineHeight - scrollY;

            for (int col = 0; col < line.length(); col++) {
                int x = col * charWidth - scrollX;
                if (x + charWidth < 0) continue;
                if (x > physicalWidth) break;

                char c = line.charAt(col);
                charBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
                GDI32.ExtTextOutW(hdcSeg, x, y, charBuffer, 1);
            }
        }

        // Draw caret
        setupPenForDrawing(hdcSeg, 255, 0, 0);
        int caretX = caretCol * charWidth - scrollX;
        int caretY = caretLine * lineHeight - scrollY;
        GDI32.MoveToEx(hdcSeg, caretX, caretY);
        GDI32.LineTo(hdcSeg, caretX, caretY + lineHeight);
    }

    private void onScrollCanvasClick(Event event) {
        if (charWidth == 0 || lineHeight == 0) return;

        int clickX = event.x + scrollX;
        int clickY = event.y + scrollY;

        caretCol = Math.max(0, clickX / charWidth);
        caretLine = Math.max(0, clickY / lineHeight);
        caretLine = Math.min(caretLine, CONTENT.length - 1);
        caretCol = Math.min(caretCol, CONTENT[caretLine].length());

        scrollCanvas.redraw();
        log.debug("Caret at col={}, line={}", caretCol, caretLine);
    }

    private void updateScrollBars() {
        if (charWidth == 0 || lineHeight == 0) return;

        int contentHeight = CONTENT.length * lineHeight;
        int contentWidth = 0;
        for (String line : CONTENT) {
            int w = line.length() * charWidth;
            if (w > contentWidth) contentWidth = w;
        }

        // Get physical pixel dimensions
        int[] rect = User32.GetClientRect(scrollCanvas.handle);
        int physicalWidth = (rect != null) ? rect[2] : 800;
        int physicalHeight = (rect != null) ? rect[3] : 600;

        ScrollBar hBar = scrollCanvas.getHorizontalBar();
        if (hBar != null) {
            hBar.setMaximum(contentWidth);
            hBar.setThumb(physicalWidth);
            hBar.setPageIncrement(physicalWidth);
        }

        ScrollBar vBar = scrollCanvas.getVerticalBar();
        if (vBar != null) {
            vBar.setMaximum(contentHeight);
            vBar.setThumb(physicalHeight);
            vBar.setPageIncrement(physicalHeight);
        }
    }

    private void runPerformanceTest() {
        debugCanvas.redraw();
        debugCanvas.update();

        if (charWidth == 0 || lineHeight == 0) {
            infoLabel.setText("ERROR: Could not measure font");
            return;
        }

        var clientArea = debugCanvas.getClientArea();
        org.eclipse.swt.graphics.Image offscreen = new org.eclipse.swt.graphics.Image(
                getDisplay(), clientArea.width, clientArea.height);
        GC gc = new GC(offscreen);
        gc.setFont(monoFont);

        int charCount = 10000;
        String testChars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789<>\"'&;";

        long startTime = System.nanoTime();

        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        int cols = Math.max(1, clientArea.width / charWidth);
        for (int i = 0; i < charCount; i++) {
            char c = testChars.charAt(i % testChars.length());
            charBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
            int x = (i % cols) * charWidth;
            int y = (i / cols) * lineHeight;
            GDI32.ExtTextOutW(hdcSeg, x, y, charBuffer, 1);
        }

        long endTime = System.nanoTime();
        double ms = (endTime - startTime) / 1_000_000.0;

        gc.dispose();
        offscreen.dispose();

        String result = String.format("Drew %d chars in %.2f ms (%.0f chars/ms)", charCount, ms, charCount / ms);
        infoLabel.setText(result);
        log.info("Performance: {}", result);
    }
}
