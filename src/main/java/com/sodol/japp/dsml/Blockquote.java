package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.LogicalFontData;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class Blockquote extends StructuralBlock {
    public Blockquote(StructuralBlock parent) {
        super(parent);
        this.backgroundColor = GDI32.RGB(200, 200, 200);
        this.indents.left = getFontRef().getTextWidth("WW");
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
                        // Unknown block element - create HardPar with single SoftPar, flatten text
                        String text = el.text();
                        if (!text.isEmpty()) {
                            HardPar hardPar = new HardPar(this);
                            SoftPar softPar = new SoftPar(hardPar);
                            TextRun textRun = new TextRun(softPar);
                            textRun.setLogicalFontData(fontData);
                            textRun.append(text);
                        }
                    }

                }

            }


        }
    }

}
