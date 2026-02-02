package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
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

        this.backgroundColor = GDI32.RGB(245, 245, 245);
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
        boolean result = super.renderClientArea();

        IDrawingSurface canvas = getDocument().getDrawingSurface();
        canvas.drawRect(
                renderClientArea.getLeft(), renderClientArea.getTop(),
                clientArea.getActualWidth(), renderClientArea.getActualHeight(),
                1, GDI32.RGB(100, 100, 100));

        return result;
    }

}
