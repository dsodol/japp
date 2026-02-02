package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;

/**
 * A horizontal rule parsed from markdown (---, ***, ___).
 *
 * Renders as a 1px gray line across the available width
 * with paragraph-equivalent vertical spacing.
 *
 * No children, no text content.
 */
public class HorizontalRule extends StructuralBlock {

    protected static final int LINE_THICKNESS = 2;
    protected static final int LINE_COLOR = GDI32.RGB(180, 180, 180);

    public HorizontalRule(StructuralBlock parent) {
        super(parent);
        int spacing = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.top = spacing;
        this.indents.bottom = spacing;
    }

    @Override
    protected void calcMinWidth(RenderContext rc) {
        minWidth = 0;
    }

    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {
        this.absoluteY = rc.y;

        width = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek() - 1;
        height = indents.top + LINE_THICKNESS + indents.bottom;
        rc.y += height;
        return rc;
    }

    @Override
    void render(RenderContext rc) {
        IDrawingSurface canvas = getDocument().getDrawingSurface();

        int x = rc.x;
        if (!rc.leftIndent.isEmpty()) {
            x += rc.leftIndent.peek();
        }

        int lineY = rc.y + indents.top;
        canvas.fillRect(x, lineY, width, LINE_THICKNESS, LINE_COLOR);

        rc.y += height;
    }

    @Override
    protected String getHtmlTag() {
        return "hr";
    }

    @Override
    protected void toHtml(StringBuilder sb, int depth, int indentSize) {
        String indent = " ".repeat(depth * indentSize);
        sb.append(indent).append("<hr />\n");
    }
}
