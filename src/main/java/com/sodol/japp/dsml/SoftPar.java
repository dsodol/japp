package com.sodol.japp.dsml;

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
}
