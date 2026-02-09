package com.sodol.japp.dsml.core;

import com.sodol.japp.dsml.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.ui.FontStyle;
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
        softPar.cascadingTextStyle = new CascadingTextStyle();
        softPar.cascadingTextStyle.getFontStyle().setSize(fontSize).setBold(true);
        softPar.pullParentTextStyleForced();
    }

    public SoftPar getSoftPar() {
        return softPar;
    }

    @Override
    protected String getHtmlTag() {
        return "h" + level;
    }

    public void parse(Element el, FontStyle fontStyle) {
        String text = el.text();
        new TextRun(softPar).append(text);
    }

    public void setText(String s) {
        softPar.setText(s);
    }
}
