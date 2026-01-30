package com.sodol.japp.dsml;

import com.sodol.japp.ui.LogicalFontData;
import com.vladsch.flexmark.util.ast.Node;
import org.jsoup.nodes.Element;

public class Heading extends HardPar {

    protected int level;
    protected SoftPar softPar;

    public Heading(StructuralBlock parent) {
        this(parent, 1);
    }

    public Heading(StructuralBlock parent, int level) {
        super(parent);
        this.level = level;
        softPar = new SoftPar(this);
        int fontSize = switch (level) {
            case 1 -> 20;
            case 2 -> 16;
            case 3 -> 14;
            default -> 12;
        };
        softPar.setLogicalFontData(new LogicalFontData("Segoe UI", fontSize).setBold(true));
    }

    @Override
    protected String getHtmlTag() {
        return "h" + level;
    }

    public void parse(Element el, LogicalFontData logicalFontData) {
        String text = el.text();
        new TextRun(softPar).append(text);
    }

    @Override
    public void parseMarkdown(Node node, LogicalFontData fontData) {
        LogicalFontData headingFont = softPar.getLogicalFontData();
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            softPar.parseMarkdownNode(child, headingFont);
        }
    }

}
