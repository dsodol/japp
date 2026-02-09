package com.sodol.japp.dsml.extended;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.core.BlockWithOwnHeight;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.ui.IDrawingSurface;

/**
 * A horizontal rule parsed from markdown (---, ***, ___).
 * <p>
 * Renders as a 1px gray line across the available width
 * with paragraph-equivalent vertical spacing.
 * <p>
 * No children, no text content.
 */
public class HorizontalRule extends BlockWithOwnHeight {

    protected static final int LINE_THICKNESS = 4;
    protected static final int LINE_COLOR = GDI32.RGB(180, 180, 180);

    public HorizontalRule(StructuralBlock parent) {
        super(parent);
        int spacing = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.top = spacing;
        this.indents.bottom = spacing;
    }

    public HorizontalRule(StructuralBlock parent, boolean autoAdd) {
        super(parent, autoAdd);
        int spacing = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.top = spacing;
        this.indents.bottom = spacing;
    }

    @Override
    protected void calcMinWidth() {
        minWidth = 0;
    }

    @Override
    public void calcContentAreaDimensions() {

        clientArea.setActualWidth(clientArea.getAvailableWidth());
        clientArea.setActualHeight(LINE_THICKNESS);

    }

    @Override
    public boolean renderClientArea() {
        IDrawingSurface canvas = getDocument().getDrawingSurface();

        int x = renderClientArea.getLeft();

        int lineY = renderClientArea.getTop();
        canvas.fillRect(x, lineY, renderClientArea.getActualWidth(), LINE_THICKNESS, LINE_COLOR);
        return true;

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
