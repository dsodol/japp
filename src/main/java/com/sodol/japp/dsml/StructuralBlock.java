package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;

public class StructuralBlock extends TextBlock {

    // the border is functional and not just for debugging.
    protected boolean showBorder = true;

    protected int indent;

    public StructuralBlock(StructuralBlock parent) {
        super(parent);
        //calcMinDimensions();
    }

    @Override
    protected TextBlock add(TextBlock child) {
        super.add(child);

        return child;
    }


    @Override
    void render(RenderContext rc) {

        int childIndent = indent;

        if (showBorder) {
            drawBlockBorder(rc);
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
            childIndent = childIndent + getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin();
            rc.pushLeft(childIndent);
            rc.pushRight(getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin());
        } else {
            if (indent > 0) {
                rc.pushLeft(indent);
            }
        }

        for (TextBlock child : children) {
            child.render(rc);
        }

        if (showBorder) {
            rc.leftIndent.pop();
            rc.rightIndent.pop();
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBottomBorderMargin();
        } else {
            if (indent > 0) {
                rc.leftIndent.pop();
            }
        }
    }

    public void drawBlockBorder(RenderContext rc) {
        //int x = offsetX - scrollX;
        //int y = offsetY - scrollY;


        int x = rc.x;

        if (!rc.leftIndent.isEmpty()) {
            x += rc.leftIndent.peek();
        }

        int y = rc.y;

        int w = this.getWidth();
        int h = this.getHeight();

        IDrawingSurface canvas = this.getDocument().getDrawingSurface();

        String label = this.getClass().getSimpleName();
        int labelHeight = getDocument().getDrawingSurface().getOrCreateFontRef(this.getLogicalFontData()).getCellHeight();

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
/*
            canvas.setFont(getDocument().borderTitleFontRef);
            canvas.setTextColor(GDI32.RGB(100, 100, 100));  // Dark gray text
            */
            canvas.drawText(x + 4, y + 2, label + "  #" + getId(), GDI32.RGB(100, 100, 100), getDocument().borderTitleFontRef);

        }
    }


    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {

        int w = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek() - 1;

        if (w < minWidth) {
            w = minWidth;
        }

        this.width = w;

        this.height = 0;

        // Save rc.y so the parent's rc.y += child.getHeight() is the sole advancement.
        // Internally we use rc.y for position tracking (hitTestMouse needs it),
        // but restore before returning to avoid double-counting.
        int savedY = rc.y;

        int childIndent = indent;

        if (showBorder) {
            childIndent = childIndent + getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin();
            rc.pushLeft(childIndent);
            rc.pushRight(getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin());
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
        } else {
            if (indent > 0) {
                rc.pushLeft(indent);
            }
        }

        for (TextBlock child : children) {
            int childStartY = rc.y;
            child.doCalcDimensions(rc);
            height += child.getHeight();

            if (rc.mouseY >= 0 && rc.mouseY >= childStartY && rc.mouseY < childStartY + child.getHeight()) {
                rc.mousePath.add(child);
            }

            rc.y += child.getHeight();
        }

        if (showBorder) {
            this.height += getBorderH();
            rc.leftIndent.pop();
            rc.rightIndent.pop();
        } else {
            if (indent > 0) {
                rc.leftIndent.pop();
            }
        }

        rc.y = savedY;

        return rc;
    }

    protected int getBorderW() {
        return getDocument().getBorderLineThickness() * 2 + getDocument().getLeftBorderMargin() + getDocument().getRightBorderMargin();
    }

    protected int getBorderH() {
        return getDocument().getBorderLineThickness() * 2 + getDocument().getBorderTitleHeight() + getDocument().getBottomBorderMargin();
    }

    @Override
    protected void calcMinWidth(RenderContext rc) {

        minWidth = indent;

        for (TextBlock child : children) {
            child.calcMinWidth(rc);
            if (child.minWidth > minWidth) {
                minWidth = child.minWidth;
            }
        }

        if (showBorder) {
            minWidth += getBorderW();
        }


    }


/*
    @Override
    protected void calcMinDimensions() {
        super.calcMinDimensions();

        if (showBorder) {
            minHeight += getBorderH();
        }

        calcMinWidth();
    }
*/

}
