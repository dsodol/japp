package com.sodol.japp.dsml;

import com.sodol.japp.ui.LogicalFontData;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class Heading extends HardPar {

    protected SoftPar softPar;

    public Heading(StructuralBlock parent) {
        super(parent);
        softPar = new SoftPar(this);
        softPar.setLogicalFontData(new LogicalFontData("Segoe UI", 20).setBold(true));
    }

    public void parse(Element el, LogicalFontData logicalFontData) {
        String text = el.text();
        new TextRun(softPar).append(text);
        
    }

}
