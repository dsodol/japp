package com.sodol.japp.dsml.extended;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.core.BlockWithOwnHeight;
import com.sodol.japp.dsml.core.ContinuousSemanticBlock;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.ui.IDrawingSurface;

public class CodeBlock extends ContinuousSemanticBlock {

    protected String language;  // e.g., "python", "java" — for future use

    public CodeBlock(StructuralBlock parent) {
        super(parent);
        //this.fontStyle = new FontStyle("Consolas", 12);
        this.wordWrapEnabled = false;
        this.indents.left = getFontRef().getTextWidth("WW");
        this.indents.top = 4;
        this.indents.bottom = 4;
        this.indents.right = 8;

        this.contentIndents.left = getFontRef().getTextWidth("W");
        this.contentIndents.right = getFontRef().getTextWidth("W");

        //this.backgroundColor = GDI32.RGB(245, 245, 245);
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    @Override
    public void calcContentAreaDimensions() {
        super.calcContentAreaDimensions();
        clientArea.setActualWidth(minWidth);
    }

    @Override
    public boolean renderClientArea() {

        int x = renderClientArea.getLeft();
        int y = renderClientArea.getTop();
        int w = clientArea.getActualWidth();
        int h = renderClientArea.getActualHeight();

        IDrawingSurface canvas = getDocument().getDrawingSurface();
        canvas.drawRect(x, y, w, h, 1, GDI32.RGB(100, 100, 100));

        canvas.fillRect(x + 1, y + 1, w - 2, h - 2, GDI32.RGB(245, 245, 245));

        boolean result = super.renderClientArea();

        return result;
    }

    // ── Plain text extraction ───────────────────────────────────────

    @Override
    public void getPlainText(StringBuilder sb) {
        StringBuilder childText = new StringBuilder();
        for (int i = 0; i < children.size(); i++) {
            if (i > 0) childText.append('\n');
            children.get(i).getPlainText(childText);
        }
        indentLines(sb, childText, "    ");
    }

    @Override
    public void getSelectionPlainText(StringBuilder sb) {
        StringBuilder childText = new StringBuilder();
        boolean first = true;
        for (int i = 0; i < children.size(); i++) {
            BlockWithOwnHeight child = children.get(i);
            if (child.inSelection) {
                if (!first) childText.append('\n');
                child.getPlainText(childText);
                first = false;
            } else if (child.containsSelectionStart || child.containsSelectionEnd) {
                if (!first) childText.append('\n');
                child.getSelectionPlainText(childText);
                first = false;
            }
        }
        indentLines(sb, childText, "    ");
    }

    private void indentLines(StringBuilder sb, StringBuilder source, String indent) {
        String[] lines = source.toString().split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) sb.append('\n');
            sb.append(indent).append(lines[i]);
        }
    }

}
