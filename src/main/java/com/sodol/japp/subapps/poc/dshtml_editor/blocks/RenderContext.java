package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.subapps.poc.dshtml_editor.Char;
import com.sodol.japp.subapps.poc.dshtml_editor.Line;
import com.sodol.japp.ui.DS_Canvas;

import java.util.List;

/**
 * Context passed through the block tree during rendering.
 *
 * <p>Wraps DS_Canvas (pure drawing surface), tracks translation offset,
 * and provides drawing methods that apply the offset.
 *
 * <p>Holds reference to canonical line list so SoftParagraphBlocks can
 * draw their chars from it using index ranges.
 *
 * <p>RenderContext only needs drawing primitives — no business knowledge.
 */
public class RenderContext {

    private final DS_Canvas canvas;
    private final List<Line> canonicalLines;
    private final int offsetX;
    private final int offsetY;
    private final boolean showBlockBorders;
    private final boolean showCharBoxes;
    private final int scrollX;
    private final int scrollY;

    public RenderContext(DS_Canvas canvas, List<Line> canonicalLines,
                         boolean showBlockBorders, boolean showCharBoxes,
                         int scrollX, int scrollY) {
        this(canvas, canonicalLines, 0, 0, showBlockBorders, showCharBoxes, scrollX, scrollY);
    }

    private RenderContext(DS_Canvas canvas, List<Line> canonicalLines,
                          int offsetX, int offsetY,
                          boolean showBlockBorders, boolean showCharBoxes,
                          int scrollX, int scrollY) {
        this.canvas = canvas;
        this.canonicalLines = canonicalLines;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.showBlockBorders = showBlockBorders;
        this.showCharBoxes = showCharBoxes;
        this.scrollX = scrollX;
        this.scrollY = scrollY;
    }

    /**
     * Create new context translated by (dx, dy).
     */
    public RenderContext translated(int dx, int dy) {
        return new RenderContext(canvas, canonicalLines, offsetX + dx, offsetY + dy,
                showBlockBorders, showCharBoxes, scrollX, scrollY);
    }

    /**
     * Get canonical lines for SoftParagraphBlock to draw from.
     */
    public List<Line> getCanonicalLines() {
        return canonicalLines;
    }

    /**
     * Draw a character using ABSOLUTE position (from canonical list).
     * Only applies scroll offset, not translation offset.
     *
     * <p>ExtTextOutW uses TA_TOP by default, so Y must be the TOP of the text cell,
     * not the baseline. We calculate: top = baseline - ascent.
     *
     * @param c the Char from canonical list (has absolute x position)
     * @param baseline absolute baseline Y position
     */
    public void drawCharAbsolute(Char c, int baseline) {
        int screenX = c.x - scrollX;
        int screenY = baseline - c.ascent - scrollY;  // TOP of text cell, not baseline
        canvas.setFont(c.font);
        canvas.drawChar(screenX, screenY, c.codepoint);
    }

    /**
     * Draw a character box using ABSOLUTE position (from canonical list).
     * Only applies scroll offset, not translation offset.
     */
    public void drawCharBoxAbsolute(Char c, int baseline) {
        int top = baseline - c.ascent - scrollY;
        int x = c.x - scrollX;
        int height = c.ascent + c.descent;
        int color = GDI32.RGB(255, 0, 0);  // RED for visibility

        // Draw 2-pixel thick lines for visibility
        canvas.drawLine(x, top, x + c.width, top, color);                        // top
        canvas.drawLine(x, top + 1, x + c.width, top + 1, color);                // top (thick)
        canvas.drawLine(x, top + height, x + c.width, top + height, color);      // bottom
        canvas.drawLine(x, top + height - 1, x + c.width, top + height - 1, color); // bottom (thick)
        canvas.drawLine(x, top, x, top + height, color);                          // left
        canvas.drawLine(x + 1, top, x + 1, top + height, color);                  // left (thick)
        canvas.drawLine(x + c.width, top, x + c.width, top + height, color);     // right
        canvas.drawLine(x + c.width - 1, top, x + c.width - 1, top + height, color); // right (thick)
    }

    /**
     * Check if block borders should be shown.
     */
    public boolean isShowBlockBorders() {
        return showBlockBorders;
    }

    /**
     * Check if character boxes should be shown (debug).
     */
    public boolean isShowCharBoxes() {
        return showCharBoxes;
    }

    /**
     * Draw a character at the given position.
     *
     * @param x         X position (relative to current block)
     * @param baseline  Y baseline position
     * @param codepoint character to draw
     * @param font      font reference
     */
    public void drawChar(int x, int baseline, char codepoint, DS_Canvas.FontRef font) {
        int screenX = offsetX + x - scrollX;
        int screenY = offsetY + baseline - scrollY;
        canvas.setFont(font);
        canvas.drawChar(screenX, screenY, codepoint);
    }

    /**
     * Draw a block border with label.
     *
     * @param block     block to draw border for
     * @param label     label to show in corner
     * @param labelFont font for the label (from block's parent chain)
     */
    public void drawBlockBorder(Block block, String label, DS_Canvas.FontRef labelFont) {
        // Get label height from block if it's a StructuralBlock
        int labelHeight = 16;  // default
        if (block instanceof StructuralBlock sb) {
            labelHeight = sb.getLabelFontHeight();
        }
        drawBlockBorder(block, label, labelFont, labelHeight);
    }

    /**
     * Draw a block border with full-width title bar.
     *
     * @param block       block to draw border for
     * @param label       label to show in title bar
     * @param labelFont   font for the label
     * @param labelHeight height of the title bar
     */
    public void drawBlockBorder(Block block, String label, DS_Canvas.FontRef labelFont, int labelHeight) {
        int x = offsetX - scrollX;
        int y = offsetY - scrollY;
        int w = block.getWidth();
        int h = block.getHeight();

        // Light gray border (draw 4 lines)
        int borderColor = GDI32.RGB(200, 200, 200);
        canvas.drawLine(x, y, x + w, y, borderColor);           // top
        canvas.drawLine(x, y + h, x + w, y + h, borderColor);   // bottom
        canvas.drawLine(x, y, x, y + h, borderColor);           // left
        canvas.drawLine(x + w, y, x + w, y + h, borderColor);   // right

        // Title bar: full width, light yellow background
        if (label != null && !label.isEmpty()) {
            int titleBarColor = GDI32.RGB(255, 255, 224);  // Light yellow
            // Fill full width of block, height = labelHeight (inside border)
            canvas.fillRect(x + 1, y + 1, w - 1, labelHeight - 1, titleBarColor);

            // Label text (left-aligned in title bar)
            if (labelFont != null) {
                canvas.setFont(labelFont);
                canvas.setTextColor(GDI32.RGB(100, 100, 100));  // Dark gray text
                canvas.drawText(x + 4, y + 2, label);
            }
        }
    }

    /**
     * Fill a rectangle.
     *
     * @param x     X position (relative to current block)
     * @param y     Y position (relative to current block)
     * @param w     width
     * @param h     height
     * @param color RGB color
     */
    public void fillRect(int x, int y, int w, int h, int color) {
        int screenX = offsetX + x - scrollX;
        int screenY = offsetY + y - scrollY;
        canvas.fillRect(screenX, screenY, w, h, color);
    }

    /**
     * Draw a line.
     *
     * @param x1    start X (relative to current block)
     * @param y1    start Y
     * @param x2    end X
     * @param y2    end Y
     * @param color RGB color
     */
    public void drawLine(int x1, int y1, int x2, int y2, int color) {
        int screenX1 = offsetX + x1 - scrollX;
        int screenY1 = offsetY + y1 - scrollY;
        int screenX2 = offsetX + x2 - scrollX;
        int screenY2 = offsetY + y2 - scrollY;
        canvas.drawLine(screenX1, screenY1, screenX2, screenY2, color);
    }

    /**
     * Set text color for subsequent drawChar/drawText calls.
     */
    public void setTextColor(int r, int g, int b) {
        canvas.setTextColor(r, g, b);
    }

    /**
     * Set text color from RGB int.
     */
    public void setTextColor(int rgb) {
        canvas.setTextColor((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    /**
     * Get current offset X.
     */
    public int getOffsetX() {
        return offsetX;
    }

    /**
     * Get current offset Y.
     */
    public int getOffsetY() {
        return offsetY;
    }
}
