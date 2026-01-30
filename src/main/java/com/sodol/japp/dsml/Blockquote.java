package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.LogicalFontData;
import com.vladsch.flexmark.ast.*;
import com.vladsch.flexmark.ext.definition.DefinitionList;
import com.vladsch.flexmark.ext.tables.TableBlock;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class Blockquote extends StructuredSemanticBlock {
    public Blockquote(StructuralBlock parent) {
        super(parent);
        //this.backgroundColor = GDI32.RGB(200, 200, 200);
        this.indents.left = getFontRef().getTextWidth("W");
    }

    @Override
    void render(RenderContext rc) {

        int x = rc.leftIndent.peek();
        int y = rc.y;
        int w = getFontRef().getTextWidth("a");
        int h = height;

        getDocument().getDrawingSurface().fillRect(x, y, w, h, GDI32.RGB(200, 200, 200));

        super.render(rc);

    }

    public void parse(Element bqElem, LogicalFontData fontData) {

        for (Node node : bqElem.childNodes()) {

            if (node instanceof Element el) {
                switch (el.tagName()) {
                    case "p" -> {
                        HtmlWhitespaceNormalizer.normalizeBlock(el);
                        HardPar hardPar = new HardPar(this);
                        hardPar.parse(el, fontData);
                    }
                    default -> {
                        String text = el.text();
                        if (!text.isEmpty()) {
                            HardPar.createWithText(this, text, fontData);
                        }
                    }

                }

            }


        }
    }

    @Override
    public void parseMarkdown(com.vladsch.flexmark.util.ast.Node node, LogicalFontData fontData) {
        for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Paragraph) {
                HardPar hardPar = new HardPar(this);
                hardPar.parseMarkdown(child, fontData);
            } else if (child instanceof com.vladsch.flexmark.ast.Heading h) {
                Heading heading = new Heading(this, h.getLevel());
                heading.parseMarkdown(child, fontData);
            } else if (child instanceof BlockQuote) {
                Blockquote nested = new Blockquote(this);
                nested.parseMarkdown(child, fontData);
            } else if (child instanceof BulletList) {
                BulletedList list = new BulletedList(this);
                list.parseMarkdown(child, fontData);
            } else if (child instanceof OrderedList) {
                NumberedList list = new NumberedList(this);
                list.parseMarkdown(child, fontData);
            } else if (child instanceof FencedCodeBlock || child instanceof IndentedCodeBlock) {
                CodeBlock codeBlock = new CodeBlock(this);
                codeBlock.parseMarkdown(child, fontData);
            } else if (child instanceof TableBlock) {
                Table table = new Table(this);
                table.parseMarkdown(child, fontData);
            } else if (child instanceof DefinitionList) {
                DefinitionListBlock defList = new DefinitionListBlock(this);
                defList.parseMarkdown(child, fontData);
            } else if (child instanceof ThematicBreak) {
                new HorizontalRule(this);
            } else {
                String text = extractPlainText(child);
                if (!text.isEmpty()) {
                    HardPar.createWithText(this, text, fontData);
                }
            }
        }
    }

}
