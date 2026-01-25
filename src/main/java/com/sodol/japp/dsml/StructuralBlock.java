package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.DS_Canvas;

public class StructuralBlock extends TextBlock {

    protected boolean showBorder;

    public StructuralBlock(StructuralBlock parent) {
        super(parent);
        calcMinDimensions();
    }

    @Override
    protected TextBlock add(TextBlock child) {
        super.add(child);

        minHeight += child.minHeight;

        if (child.minWidth>minChildWidth) {
            minChildWidth = child.minWidth;
            calcMinWidth();
        }

        return child;
    }

    protected void calcMinWidth() {
        if (showBorder) {
            minWidth = minChildWidth + getDocument().getBorderLineThickness()*2  + getDocument().getLeftBorderMargin() + getDocument().getRightBorderMargin();
        }
        else {
            minWidth = minChildWidth;
        }

    }

    @Override
    protected void calcMinDimensions() {
        super.calcMinDimensions();

        if (showBorder) {
            minHeight += getDocument().getBorderLineThickness()*2 + getDocument().getBorderTitleHeight() + getDocument().getBottomBorderMargin();
        }

        calcMinWidth();
    }

    @Override
    void render() {

    }

    public void drawBlockBorder() {
        //int x = offsetX - scrollX;
        //int y = offsetY - scrollY;

        int x = 0;

        int y = 0;

        int w = this.getWidth();
        int h = this.getHeight();

        DS_Canvas canvas = this.getDocument().getDsCanvas();

        String label = this.getClass().getSimpleName();
        int labelHeight = this.getFontRef().getMetrics().height();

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
                canvas.setFont(getDocument().borderTitleFontRef);
                canvas.setTextColor(GDI32.RGB(100, 100, 100));  // Dark gray text
                canvas.drawText(x + 4, y + 2, label);
        }
    }

}
