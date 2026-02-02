package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.FontStyle;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class Blockquote extends StructuredSemanticBlock {
    public Blockquote(StructuralBlock parent) {
        super(parent);
        //this.backgroundColor = GDI32.RGB(200, 200, 200);
        this.indents.left = getFontRef().getTextWidth("W");
    }

    @Override
    public boolean render() {

        int x = clientArea.getLeft();
        int y = clientArea.getTop();
        int w = getFontRef().getTextWidth("a");
        int h = clientArea.getActualHeight();

        getDocument().getDrawingSurface().fillRect(x, y, w, h, GDI32.RGB(200, 200, 200));

        super.render();

        return true;
    }

    public void parse(Element bqElem, FontStyle fontData) {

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

}
