package com.sodol.japp.subapps.ds_md_editor.poc;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.IFontRefProvider;
import com.sodol.japp.ui.LogicalFontData;

/**
 * Magnifier drawing logic for a self-contained control.
 *
 * <p>Draws THREE regions on a single surface:</p>
 * <ol>
 *   <li>TEXT: Renders "[id] sampleText" at 1x scale</li>
 *   <li>GRID: Magnified pixel grid from captured image</li>
 *   <li>METRICS: Font metrics and character positions as text</li>
 * </ol>
 *
 * <p>The control (MagnifierControlA or MagnifierControlB) owns an instance,
 * provides captured pixel data, and calls {@link #draw(IDrawingSurface, int, int)}.</p>
 */
class MagnifierComponent {

    private final int id;
    private LogicalFontData fontData;
    private String sampleText = "Ag";
    private IFontRef fontRef;
    private int magnification = 8;

    // Captured pixel data (set by control after Robot capture)
    private int[] capturedPixels;
    private int captureWidth;
    private int captureHeight;

    // Layout constants
    private static final int TEXT_REGION_HEIGHT = 100;
    private static final int METRICS_REGION_HEIGHT = 70;
    private static final int GRID_LINE_COLOR = 0x404040;

    MagnifierComponent(int id, LogicalFontData initialFont) {
        this.id = id;
        this.fontData = initialFont;
    }

    void setFontData(LogicalFontData fontData) {
        this.fontData = fontData;
        this.fontRef = null;  // Invalidate cached fontRef
    }

    void setSampleText(String text) {
        this.sampleText = text;
    }

    String getSampleText() {
        return sampleText;
    }

    int getId() {
        return id;
    }

    void setMagnification(int mag) {
        this.magnification = mag;
    }

    int getMagnification() {
        return magnification;
    }

    /**
     * Sets captured pixel data for the grid display.
     * Called by the control after Robot.createScreenCapture().
     */
    void setCapturedPixels(int[] pixels, int width, int height) {
        this.capturedPixels = pixels;
        this.captureWidth = width;
        this.captureHeight = height;
    }

    /**
     * Returns the height of the text region (for capture bounds).
     */
    int getTextRegionHeight() {
        return TEXT_REGION_HEIGHT;
    }

    /**
     * Returns the display text with id suffix.
     */
    String getDisplayText() {
        return sampleText + id;
    }

    /**
     * Draws all three regions on the surface.
     *
     * @param surface the drawing surface
     * @param totalWidth total width of the control
     * @param totalHeight total height of the control
     */
    void draw(IDrawingSurface surface, int totalWidth, int totalHeight) {
        IFontRefProvider provider = (IFontRefProvider) surface;
        fontRef = provider.getOrCreateFontRef(fontData);

        // Calculate region bounds
        int textY = 0;
        int gridY = TEXT_REGION_HEIGHT;
        int gridHeight = totalHeight - TEXT_REGION_HEIGHT - METRICS_REGION_HEIGHT;
        int metricsY = totalHeight - METRICS_REGION_HEIGHT;

        // Clear background
        surface.setBackgroundColor(255, 255, 255);
        surface.fillBackground();

        // Region 1: TEXT
        drawTextRegion(surface, textY, totalWidth);

        // Region 2: GRID
        drawGridRegion(surface, gridY, totalWidth, gridHeight);

        // Region 3: METRICS
        drawMetricsRegion(surface, metricsY, totalWidth);
    }

    private void drawTextRegion(IDrawingSurface surface, int y, int width) {
        // Draw separator line at bottom
        surface.setLineColor(200, 200, 200);
        surface.drawLine(0, y + TEXT_REGION_HEIGHT - 1, width, y + TEXT_REGION_HEIGHT - 1);

        // Draw text
        surface.setFont(fontRef);
        surface.setTextColor(0, 0, 0);
        surface.drawText(4, y + 4, getDisplayText());
    }

    private void drawGridRegion(IDrawingSurface surface, int y, int width, int height) {
        if (capturedPixels == null || captureWidth == 0 || captureHeight == 0) {
            // No capture yet - show placeholder
            surface.setTextColor(128, 128, 128);
            surface.drawText(4, y + 4, "(awaiting capture)");
            return;
        }

        // Calculate how many source pixels we can show
        int visibleSourceW = Math.min(captureWidth, width / magnification);
        int visibleSourceH = Math.min(captureHeight, height / magnification);

        // Draw magnified pixels
        for (int sy = 0; sy < visibleSourceH; sy++) {
            for (int sx = 0; sx < visibleSourceW; sx++) {
                int pixelIndex = sy * captureWidth + sx;
                if (pixelIndex < capturedPixels.length) {
                    int rgb = capturedPixels[pixelIndex];
                    int r = (rgb >> 16) & 0xFF;
                    int g = (rgb >> 8) & 0xFF;
                    int b = rgb & 0xFF;

                    int dx = sx * magnification;
                    int dy = y + sy * magnification;

                    surface.setFillColor(r, g, b);
                    surface.fillRect(dx, dy, magnification, magnification);
                }
            }
        }

        // Draw grid lines across full width
        if (magnification >= 4) {
            surface.setLineColor((GRID_LINE_COLOR >> 16) & 0xFF,
                    (GRID_LINE_COLOR >> 8) & 0xFF,
                    GRID_LINE_COLOR & 0xFF);

            // Vertical lines (extend to full width)
            for (int dx = 0; dx <= width; dx += magnification) {
                surface.drawLine(dx, y, dx, y + height);
            }

            // Horizontal lines (extend to full width)
            for (int dy = y; dy <= y + height; dy += magnification) {
                surface.drawLine(0, dy, width, dy);
            }
        }

        // Draw baseline indicator if we have font metrics
        if (fontRef != null && magnification >= 4) {
            int baseline = fontRef.getAscent();
            int baselineY = y + baseline * magnification;
            surface.setLineColor(255, 0, 0);
            surface.drawLine(0, baselineY, width, baselineY);
        }
    }

    private void drawMetricsRegion(IDrawingSurface surface, int y, int width) {
        // Draw separator line at top
        surface.setLineColor(200, 200, 200);
        surface.drawLine(0, y, width, y);

        if (fontRef == null) {
            surface.setTextColor(128, 128, 128);
            surface.drawText(4, y + 4, "No font");
            return;
        }

        // Build metrics text
        int[] positions = fontRef.getCharacterPositions(sampleText);
        StringBuilder posStr = new StringBuilder("[");
        for (int i = 0; i < positions.length; i++) {
            if (i > 0) posStr.append(", ");
            posStr.append(positions[i]);
        }
        posStr.append("]");

        StringBuilder widthsStr = new StringBuilder();
        for (int i = 0; i < sampleText.length(); i++) {
            if (i > 0) widthsStr.append("  ");
            int charWidth = (i < positions.length - 1) ? positions[i + 1] - positions[i] : 0;
            widthsStr.append(sampleText.charAt(i)).append("=").append(charWidth);
        }

        // Use a small fixed font for metrics display
        LogicalFontData metricsFont = new LogicalFontData("Consolas", 9);
        IFontRef metricsFontRef = ((IFontRefProvider) surface).getOrCreateFontRef(metricsFont);
        surface.setFont(metricsFontRef);
        surface.setTextColor(0, 0, 0);

        int lineHeight = 12;
        surface.drawText(4, y + 4, String.format("%s %dpt%s%s",
                fontRef.getName(), fontData.getSize(),
                fontRef.isBold() ? " B" : "",
                fontRef.isItalic() ? " I" : ""));
        surface.drawText(4, y + 4 + lineHeight, String.format("Cell:%d  A:%d  D:%d  Gap:%d",
                fontRef.getCellHeight(), fontRef.getAscent(), fontRef.getDescent(), fontRef.getLineGap()));
        surface.drawText(4, y + 4 + lineHeight * 2, "W: " + widthsStr);
        surface.drawText(4, y + 4 + lineHeight * 3, "Pos: " + posStr);
    }
}
