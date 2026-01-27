package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.IDrawingSurface;

public class StructuralBlock extends TextBlock {

    // the border is functional and not just for debugging.
    protected boolean showBorder = true;

    public StructuralBlock(StructuralBlock parent) {
        super(parent);
        //calcMinDimensions();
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


    @Override
    void render(RenderContext rc) {
        if (showBorder) {
            drawBlockBorder(rc);
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
            rc.pushLeft(getDocument().getBorderLineThickness()+ getDocument().getLeftBorderMargin());
            rc.pushRight(getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin());
        }

        for (TextBlock child:children) {
            child.render(rc);
        }

        if (showBorder) {
            rc.leftIndent.pop();
            rc.rightIndent.pop();
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBottomBorderMargin();
        }
    }

    public void drawBlockBorder(RenderContext rc) {
        //int x = offsetX - scrollX;
        //int y = offsetY - scrollY;

        int x = rc.leftIndent.peek();

        int y = rc.y;

        int w = this.getWidth();
        int h = this.getHeight();

        IDrawingSurface canvas = this.getDocument().getDrawingSurface();

        String label = this.getClass().getSimpleName();
        int labelHeight = getDocument().getiFontRefProvider().getOrCreateFontRef(this.getLogicalFontData()).getHeight();

        // Light gray border (draw 4 lines)
        //int borderColor = GDI32.RGB(200, 200, 200);
        int borderColor = GDI32.RGB(0, 0, 255);
        canvas.drawLine(x, y, x + w, y, borderColor);           // top
        canvas.drawLine(x, y + h, x + w, y + h, borderColor);   // bottom
        canvas.drawLine(x, y, x, y + h, borderColor);           // left
        canvas.drawLine(x + w, y, x + w, y + h, borderColor);   // right

        // Title bar: full width, light yellow background
        if (label != null && !label.isEmpty()) {
            int titleBarColor = GDI32.RGB(255, 255, 224);  // Light yellow
            // Fill full width of block, height = labelHeight (inside border)
            canvas.fillRect(x + 1, y + 1, w - 1, labelHeight - 10, titleBarColor);

            // Label text (left-aligned in title bar)
                canvas.setFont(getDocument().borderTitleFontRef);
                canvas.setTextColor(GDI32.RGB(100, 100, 100));  // Dark gray text
                canvas.drawText(x + 4, y + 2, label+"  #"+getId());

        }
    }

    @Override
    public RenderContext calcDimensions(RenderContext rc) {

        calcMinDimensions();

        int w = rc.width - rc.leftIndent.peek() -rc.rightIndent.peek() -1;

        if (w < minWidth) {
            w = minWidth;
        }

        this.width = w;

        this.height = 0;

        if (showBorder) {
            rc.pushLeft(getDocument().getBorderLineThickness()+ getDocument().getLeftBorderMargin());
            rc.pushRight(getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin());
        }

        int contentMinWidth = 0;

        for (TextBlock child:children) {
            child.calcDimensions(rc);
            if (child.minWidth>contentMinWidth) {
                contentMinWidth = child.minWidth;
            }
            height += child.getHeight();
        }

        minWidth = minWidth + contentMinWidth;

        if (width<minWidth) {
            width = minWidth;
        }

        if (showBorder) {
            this.height += getBorderH();
            rc.leftIndent.pop();
            rc.rightIndent.pop();
        }

        return rc;
    }

    protected int getBorderW() {
        return getDocument().getBorderLineThickness()*2  + getDocument().getLeftBorderMargin() + getDocument().getRightBorderMargin();
    }

    protected int getBorderH() {
        return getDocument().getBorderLineThickness()*2 + getDocument().getBorderTitleHeight() + getDocument().getBottomBorderMargin();
    }

    protected void calcMinWidth() {
        if (showBorder) {
            minWidth = minChildWidth + getBorderW();
        }
        else {
            minWidth = minChildWidth;
        }
    }


    @Override
    protected void calcMinDimensions() {
        super.calcMinDimensions();

        if (showBorder) {
            minHeight += getBorderH();
        }

        calcMinWidth();
    }

}
