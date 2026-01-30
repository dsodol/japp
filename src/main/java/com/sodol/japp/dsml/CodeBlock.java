package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.LogicalFontData;

public class CodeBlock extends ContinuousSemanticBlock {

    protected String language;  // e.g., "python", "java" — for future use

    public CodeBlock(StructuralBlock parent) {
        super(parent);
        this.logicalFontData = new LogicalFontData("Consolas", 12);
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

    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {
        super.doCalcDimensions(rc);
        width = minWidth;
        return rc;
    }

    @Override
    void render(RenderContext rc) {

        int y = rc.y + getEffectiveTopIndent();

        super.render(rc);

        int x = rc.leftIndent.peek() + getEffectiveLeftIndent();
        int w = this.width;
        int h = this.getHeight() - getEffectiveTopIndent() - getEffectiveBottomIndent();

        IDrawingSurface canvas = getDocument().getDrawingSurface();
        //canvas.fillRect(x, y, w, h, );
        canvas.drawRect(x, y, w + 1, h + 5, 1, GDI32.RGB(100, 100, 100));

    }

    @Override
    public void parseMarkdown(com.vladsch.flexmark.util.ast.Node node, ParsingContext ctx) {
        String content;
        if (node instanceof com.vladsch.flexmark.ast.FencedCodeBlock fcb) {
            content = fcb.getContentChars().toString();
            this.language = fcb.getInfo().toString();  // language hint
        } else if (node instanceof com.vladsch.flexmark.ast.IndentedCodeBlock icb) {
            content = icb.getContentChars().toString();
        } else {
            content = extractPlainText(node);
        }

        // Split by lines, create SoftPar per line
        String[] lines = content.split("\n");
        for (String line : lines) {
            SoftPar softPar = new SoftPar(this);
            if (!line.isEmpty()) {
                new TextRun(softPar).append(line);
            }
        }
    }
}
