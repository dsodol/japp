package com.sodol.japp.dsml;

import com.sodol.japp.ui.LogicalFontData;
import com.vladsch.flexmark.ast.BulletListItem;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class UnorderedList extends StructuralBlock {

    public UnorderedList(StructuralBlock parent) {
        super(parent);
        this.indents.left = getFontRef().getTextWidth("WW");
    }

    protected void parse(Element el, LogicalFontData fontData) {

        for (Node node : el.childNodes()) {
            HtmlWhitespaceNormalizer.normalizeBlock(el);
            Item item = new Item(this);

            if (node instanceof Element element) {
                item.setText(element.text());
            }

        }

    }


    @Override
    public void parseMarkdown(com.vladsch.flexmark.util.ast.Node node, LogicalFontData fontData) {
        for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof BulletListItem) {
                Item item = new Item(this);
                item.setText(extractPlainText(child));
            }
        }
    }

    public class Item extends HardPar {
        protected SoftPar softPar;

        public Item(StructuralBlock parent) {
            super(parent);
            softPar = new SoftPar(this);
            new TextRun(softPar).append("• ");
        }

        public void setText(String text) {
            new TextRun(softPar).append(text);
        }
    }

}
