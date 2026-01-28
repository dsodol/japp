package com.sodol.japp.dsml;

import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import org.eclipse.swt.graphics.FontData;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class HardPar extends StructuralBlock {
    public HardPar(StructuralBlock parent) {
        super(parent);
        this.indents.top = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.bottom = getFontRef().getCharacterBodyHeight() / 2;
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
}
