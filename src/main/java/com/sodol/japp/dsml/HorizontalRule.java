package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;

/**
 * A horizontal rule parsed from markdown (---, ***, ___).
 * <p>
 * Renders as a 1px gray line across the available width
 * with paragraph-equivalent vertical spacing.
 * <p>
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
    public void calcClientAreaDimensions(RenderContext rc) {

        clientArea.setActualWidth(clientArea.getAvailableWidth());
        clientArea.setActualHeight(LINE_THICKNESS);

    }

    @Override
    void render(RenderContext rc) {
        IDrawingSurface canvas = getDocument().getDrawingSurface();

        int x = clientArea.getLeft();

        int lineY = clientArea.getTop();
        canvas.fillRect(x, lineY, clientArea.getActualWidth(), LINE_THICKNESS, LINE_COLOR);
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
