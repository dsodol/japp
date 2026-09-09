package com.sodol.japp.renderers;

import com.sodol.japp.core.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Standalone text display component with line numbers.
 *
 * Features:
 * - Left gutter with line numbers (right-aligned)
 * - Main content area with horizontal and vertical scrollbars
 * - Synchronized scrolling between gutter and content
 * - Read-only display (no editing, no caret)
 * - Monospace font
 *
 * Reusable in any context - knows nothing about QuickView or files.
 */
public class TextRenderer extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final StyledText gutter;
    private final StyledText content;
    private Font monoFont;
    private int lineCount = 0;

    // Colors
    private Color gutterBackground;
    private Color gutterForeground;

    protected final App app;

    public App getApp() {
        return app;
    }

    public TextRenderer(Composite parent, App app) {
        super(parent, SWT.NONE);
        this.app = app;

        GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.horizontalSpacing = 0;
        setLayout(layout);

        // Initialize colors
        gutterBackground = new Color(parent.getDisplay(), 240, 240, 240);
        gutterForeground = new Color(parent.getDisplay(), 128, 128, 128);

        // Create gutter (line numbers)
        gutter = new StyledText(this, SWT.MULTI | SWT.READ_ONLY);
        gutter.setEditable(false);
        gutter.setCaret(null);
        gutter.setBackground(gutterBackground);
        gutter.setForeground(gutterForeground);
        gutter.setWordWrap(false);

        // Gutter layout - will be resized based on line count
        GridData gutterData = new GridData(SWT.RIGHT, SWT.FILL, false, true);
        gutterData.widthHint = 40; // Initial width, will adjust
        gutter.setLayoutData(gutterData);

        // Create content area
        content = new StyledText(this, SWT.MULTI | SWT.READ_ONLY | SWT.H_SCROLL | SWT.V_SCROLL);
        content.setEditable(false);
        content.setCaret(null);
        content.setWordWrap(false);

        GridData contentData = new GridData(SWT.FILL, SWT.FILL, true, true);
        content.setLayoutData(contentData);

        // Synchronize scrolling: content scrolls -> gutter follows
        content.getVerticalBar().addListener(SWT.Selection, e -> syncGutterScroll());

        // Also sync on mouse wheel and keyboard navigation
        content.addListener(SWT.MouseWheel, e -> {
            getDisplay().asyncExec(this::syncGutterScroll);
        });
        content.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.ARROW_UP || e.keyCode == SWT.ARROW_DOWN ||
                e.keyCode == SWT.PAGE_UP || e.keyCode == SWT.PAGE_DOWN ||
                e.keyCode == SWT.HOME || e.keyCode == SWT.END) {
                getDisplay().asyncExec(this::syncGutterScroll);
            }
        });

        // Set default monospace font
        monoFont = this.getApp().createFont(parent.getDisplay(), "Consolas", 10, SWT.NORMAL);
        gutter.setFont(monoFont);
        content.setFont(monoFont);

        // Dispose resources
        addDisposeListener(e -> {
            if (monoFont != null && !monoFont.isDisposed()) {
                monoFont.dispose();
            }
            if (gutterBackground != null && !gutterBackground.isDisposed()) {
                gutterBackground.dispose();
            }
            if (gutterForeground != null && !gutterForeground.isDisposed()) {
                gutterForeground.dispose();
            }
        });

        log.trace("TextRenderer created");
    }

    /**
     * Set the text content to display.
     */
    public void setText(String text) {
        if (content.isDisposed()) return;

        content.setText(text);
        updateLineNumbers();
        syncGutterScroll();

        log.trace("Text set: {} lines", lineCount);
    }

    /**
     * Clear the display.
     */
    public void clear() {
        if (content.isDisposed()) return;

        content.setText("");
        gutter.setText("");
        lineCount = 0;

        log.trace("TextRenderer cleared");
    }

    /**
     * Set the font for both gutter and content.
     */
    @Override
    public void setFont(Font font) {
        if (gutter.isDisposed() || content.isDisposed()) return;
        if (font == null || font.isDisposed()) return;

        // Create new font FIRST (before disposing old) to avoid window where widgets have disposed font
        FontData fd = font.getFontData()[0];
        Font localFont = this.getApp().createFont(gutter.getDisplay(), fd.getName(), fd.getHeight(), fd.getStyle());

        // StyledText requires setRedraw(false) before font change when populated
        gutter.setRedraw(false);
        content.setRedraw(false);

        gutter.setFont(localFont);
        content.setFont(localFont);

        gutter.setRedraw(true);
        content.setRedraw(true);

        // NOW dispose old font - widgets already have new font
        if (monoFont != null && !monoFont.isDisposed()) {
            monoFont.dispose();
        }
        monoFont = localFont;

        // Recalculate gutter width
        updateGutterWidth();
        layout(true);
    }

    /**
     * Get the current scroll position (top visible line index).
     */
    public int getScrollPosition() {
        if (content.isDisposed()) return 0;
        return content.getTopIndex();
    }

    /**
     * Set the scroll position (top visible line index).
     */
    public void setScrollPosition(int topIndex) {
        if (content.isDisposed()) return;

        content.setTopIndex(topIndex);
        syncGutterScroll();
    }

    /** Select and reveal a 1-based source line, clamping references beyond the end of the file. */
    public void showLine(int line) {
        if (content.isDisposed() || line < 1) return;
        int row = Math.min(line, content.getLineCount()) - 1;
        int start = content.getOffsetAtLine(row);
        content.setSelection(start, start + content.getLine(row).length());
        content.showSelection();
        content.setTopIndex(Math.max(0, row - 3));
        syncGutterScroll();
        content.setFocus();
    }

    /** Get the total line count. */
    public int getLineCount() {
        return lineCount;
    }

    /**
     * Update line numbers in the gutter.
     */
    private void updateLineNumbers() {
        lineCount = content.getLineCount();
        StringBuilder sb = new StringBuilder();

        for (int i = 1; i <= lineCount; i++) {
            sb.append(i);
            if (i < lineCount) {
                sb.append("\n");
            }
        }

        gutter.setText(sb.toString());
        updateGutterWidth();
    }

    /**
     * Calculate and set gutter width based on line count.
     */
    private void updateGutterWidth() {
        if (gutter.isDisposed()) return;

        GC gc = new GC(gutter);
        gc.setFont(gutter.getFont());

        // Calculate width needed for largest line number + padding
        String maxLineNum = String.valueOf(Math.max(lineCount, 1));
        int charWidth = gc.stringExtent(maxLineNum).x;
        int padding = gc.stringExtent("  ").x; // Two spaces padding

        gc.dispose();

        GridData gd = (GridData) gutter.getLayoutData();
        gd.widthHint = charWidth + padding;

        layout(true);
    }

    /**
     * Synchronize gutter scroll with content scroll.
     */
    private void syncGutterScroll() {
        if (gutter.isDisposed() || content.isDisposed()) return;

        int topIndex = content.getTopIndex();
        gutter.setTopIndex(topIndex);
    }
}
