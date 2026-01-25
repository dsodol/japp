package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;

import java.util.ArrayList;
import java.util.List;

/*

    "Soft paragraph".

    Which is a single "semantic" text line, without line breaks set by the author.
    Can be split into several lines when word wrapping is on.

 */

public class SoftPar extends StructuralBlock {

    CharGrid.CharGridLine firstLine;

    public SoftPar(StructuralBlock parent) {
        super(parent);
        CharGrid.CharGridLine previousLine = getParent().getPreviousCharGridLine(this);
        if (previousLine == null) {
            firstLine = getCharGrid().add();
        }
        else {
            firstLine = previousLine.addSuccessor();
        }
        new EOL(this);
    }

    @Override
    protected String getHtmlTag() {
        return "div";
    }

    void onChildTextRunAddedCharBox(TextRun textRun, int pos, CharGrid.CharGridBox box) {
        firstLine.append(box);
    }

    @Override
    protected CharGrid.CharGridLine getLastCharGridLine() {
        return firstLine;
    }

    @Override
    protected void calcMinDimensions() {
        super.calcMinDimensions();
    }

    @Override
    public RenderContext calcDimensions(RenderContext rc) {
        int w = 0;
        CharGrid.CharGridBox box = firstLine.firstBox;
        while (box!=null) {
            w += box.getWidth();
            this.height = box.getHeight();
            box = box.getNext();
        }
        this.width = w;
        return rc;
    }

    @Override
    void render(RenderContext rc) {
        CharGrid.CharGridBox box = firstLine.firstBox;
        while (box!=null) {
            getDsCanvas().setTextColor(GDI32.RGB(0, 0, 0));
            getDsCanvas().setFont(box.fontRef);
            getDsCanvas().drawChar(rc.currentLeftIndent+box.getX(), rc.y, box.getCh());
            box = box.getNext();
        }

    }
}
