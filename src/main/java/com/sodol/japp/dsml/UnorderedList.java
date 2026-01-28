package com.sodol.japp.dsml;

import com.sodol.japp.ui.LogicalFontData;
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
