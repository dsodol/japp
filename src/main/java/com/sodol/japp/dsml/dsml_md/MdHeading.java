package com.sodol.japp.dsml.dsml_md;

import com.sodol.japp.dsml.core.HardPar;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextRun;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.ui.FontStyle;
import org.jsoup.nodes.Element;

public class MdHeading extends HardPar {

    protected int level;
    protected SoftPar softPar;

    public MdHeading(StructuralBlock parent, String id, int level) {
        super(parent, id);
        this.level = level;
        softPar = new SoftPar(this, null);
        add(softPar);
        int fontSize = switch (level) {
            case 1 -> 20;
            case 2 -> 16;
            case 3 -> 14;
            default -> 12;
        };
        CascadingTextStyle style = new CascadingTextStyle();
        style.getFontStyle().setSize(fontSize).setBold(true);
        softPar.setCascadingTextStyle(style);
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
        TextRun tr = new TextRun(softPar, null);
        softPar.addTextRun(tr);
        tr.append(text);
    }

    public void setText(String s) {
        softPar.setText(s);
    }
}
