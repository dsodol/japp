package com.sodol.japp.dsml;

import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import com.vladsch.flexmark.ast.HardLineBreak;
import com.vladsch.flexmark.ast.SoftLineBreak;
import org.eclipse.swt.graphics.FontData;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class HardPar extends StructuralBlock {
    public HardPar(StructuralBlock parent) {
        super(parent);
        this.indents.top = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.bottom = getFontRef().getCharacterBodyHeight() / 2;
    }

    public static HardPar createWithText(StructuralBlock parent, String text, LogicalFontData fontData) {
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

    public void parse(Element el, LogicalFontData logicalFontData) {
        SoftPar currentSoftPar = new SoftPar(this);

        for (Node node : el.childNodes()) {
            if (node instanceof Element child && child.tagName().equals("br")) {
                // br starts a new SoftPar
                currentSoftPar = new SoftPar(this);
            } else {
                currentSoftPar.parseNode(node, logicalFontData);
            }
        }
    }

    @Override
    public void parseMarkdown(com.vladsch.flexmark.util.ast.Node node, LogicalFontData fontData) {
        SoftPar currentSoftPar = new SoftPar(this);

        for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof HardLineBreak || child instanceof SoftLineBreak) {
                currentSoftPar = new SoftPar(this);
            } else {
                currentSoftPar.parseMarkdownNode(child, fontData);
            }
        }
    }
}
