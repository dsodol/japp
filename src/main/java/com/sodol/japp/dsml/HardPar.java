package com.sodol.japp.dsml;

import com.sodol.japp.ui.FontStyle;
import com.vladsch.flexmark.ast.HardLineBreak;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class HardPar extends ContinuousSemanticBlock {
    public HardPar(StructuralBlock parent) {
        super(parent);
        this.indents.top = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.bottom = getFontRef().getCharacterBodyHeight() / 2;
    }

    public static HardPar createWithText(StructuralBlock parent, String text, FontStyle fontData) {
        HardPar hardPar = new HardPar(parent);
        SoftPar softPar = new SoftPar(hardPar);
        TextRun textRun = new TextRun(softPar);
        textRun.setLogicalFontData(fontData);
        textRun.append(text);
        return hardPar;
    }

    @Override
    protected String getHtmlTag() {
        return "p";
    }

    public void parse(Element el, FontStyle fontStyle) {
        SoftPar currentSoftPar = new SoftPar(this);

        for (Node node : el.childNodes()) {
            if (node instanceof Element child && child.tagName().equals("br")) {
                // br starts a new SoftPar
                currentSoftPar = new SoftPar(this);
            } else {
                currentSoftPar.parseNode(node, fontStyle);
            }
        }
    }

    @Override
    public void parseMarkdown(com.vladsch.flexmark.util.ast.Node node, ParsingContext ctx) {
        SoftPar currentSoftPar = new SoftPar(this);

        for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof HardLineBreak) {
                currentSoftPar = new SoftPar(this);
            } else {
                currentSoftPar.parseMarkdownNode(child, ctx);
            }
        }
    }
}
