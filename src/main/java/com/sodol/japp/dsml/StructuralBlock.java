package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;

public class StructuralBlock extends TextBlock {

    protected int absoluteY;

    // the border is functional and not just for debugging.
    protected boolean showBorder = true;

    protected int backgroundColor = GDI32.CLR_INVALID;

    //protected int indent;

    protected Indents indents = new Indents();
    protected Indents contentIndents = new Indents();

    public StructuralBlock(StructuralBlock parent) {
        super(parent);
        //calcMinDimensions();
    }

    @Override
    protected TextBlock add(TextBlock child) {
        super.add(child);

        return child;
    }

    protected int getBorderLeftW() {
        if (showBorder) {
            return getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin();
        } else {
            return 0;
        }
    }

    protected int getBorderRightW() {
        if (showBorder) {
            return getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin();
        } else {
            return 0;
        }
    }

    protected int getBorderTopH() {
        if (showBorder) {
            return getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
        } else {
            return 0;
        }
    }

    protected int getBorderBottomH() {
        if (showBorder) {
            return getDocument().getBorderLineThickness() + getDocument().getBottomBorderMargin();
        } else {
            return 0;
        }
    }

    protected int getEffectiveLeftIndent() {
        return indents.left + getBorderLeftW();
    }

    protected int getEffectiveRightIndent() {
        return indents.right + getBorderRightW();
    }

    protected int getEffectiveTopIndent() {
        return indents.top + getBorderTopH();
    }

    protected int getEffectiveBottomIndent() {
        return indents.bottom + getBorderBottomH();
    }


    @Override
    protected void calcMinWidth(RenderContext rc) {
        pullParentTextStyle();

        minWidth = getEffectiveLeftIndent() + getEffectiveRightIndent() + contentIndents.left + contentIndents.right;

        for (TextBlock child : children) {
            child.calcMinWidth(rc);

            int w = child.minWidth + contentIndents.left + contentIndents.right;

            if (w > minWidth) {
                minWidth = w;
            }
        }

    }

    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {
        this.absoluteY = rc.y;

        // that's the available width as specified by the parent
        int w = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek() - 1;

        if (w < minWidth) {
            w = minWidth;
        }

        this.width = w;

        this.height = 0;

        int leftIndent = getEffectiveLeftIndent();
        int rightIndent = getEffectiveRightIndent();

        rc.pushLeft(leftIndent + contentIndents.left);
        rc.pushRight(rightIndent + contentIndents.right);

        rc.y += getEffectiveTopIndent();
        this.height += getEffectiveTopIndent();

        for (TextBlock child : children) {
            child.doCalcDimensions(rc);
            height += child.getHeight();
        }

        this.height += getEffectiveBottomIndent();
        rc.y += getEffectiveBottomIndent();

        rc.leftIndent.pop();
        rc.rightIndent.pop();

        return rc;
    }

    @Override
    public void processMouseInput(MouseInputData inputData) {
        if (inputData.mouseY < absoluteY || inputData.mouseY >= absoluteY + height) {
            return;
        }
        for (TextBlock child : children) {
            child.processMouseInput(inputData);
        }
    }

    @Override
    void render(RenderContext rc) {

        if (backgroundColor != GDI32.CLR_INVALID) {
            fillBlockBackground(rc);
        }

        if (showBorder) {
            drawBlockBorder(rc);
        }

        int leftIndent = getEffectiveLeftIndent();
        int rightIndent = getEffectiveRightIndent();

        rc.pushLeft(leftIndent + contentIndents.left);
        rc.pushRight(rightIndent + contentIndents.right);

        rc.y += getEffectiveTopIndent();

        for (TextBlock child : children) {
            child.render(rc);
        }

        rc.y += getEffectiveBottomIndent();

        rc.leftIndent.pop();
        rc.rightIndent.pop();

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
        //int labelHeight = getDocument().getDrawingSurface().getOrCreateFontRef(this.getLogicalFontData()).getCellHeight();
        int labelHeight = getDocument().getBorderTitleFontRef().getCellHeight();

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


    public void fillBlockBackground(RenderContext rc) {
        int x = rc.x + getEffectiveLeftIndent();

        int y = rc.y + getEffectiveTopIndent();
        int w = this.getWidth();
        int h = this.getHeight();

        IDrawingSurface canvas = this.getDocument().getDrawingSurface();
        canvas.fillRect(x, y, w, h, backgroundColor);
    }

    protected int getBorderW() {
        return getBorderLeftW() + getBorderRightW();
    }

    protected int getBorderH() {
        return getBorderTopH() + getBorderBottomH();
    }


}
