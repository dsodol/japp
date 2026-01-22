package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A single formatted line in the DOM source view.
 * Each line belongs to exactly one element.
 */
public class Line {

    protected final List<StyledRun> runs = new ArrayList<>();
    protected int indentLevel;
    protected String elementId;
    protected LineType type;

    public Line(String elementId, LineType type, int indentLevel) {
        this.elementId = elementId;
        this.type = type;
        this.indentLevel = indentLevel;
    }

    public void addRun(StyledRun run) {
        runs.add(run);
    }

    public void addRun(String text, SyntaxStyle style) {
        runs.add(new StyledRun(text, style));
    }

    public List<StyledRun> getRuns() {
        return Collections.unmodifiableList(runs);
    }

    public int getIndentLevel() {
        return indentLevel;
    }

    public String getElementId() {
        return elementId;
    }

    public LineType getType() {
        return type;
    }

    /**
     * Returns the total character length of all runs (excluding indent).
     */
    public int getTextLength() {
        int len = 0;
        for (StyledRun run : runs) {
            len += run.length();
        }
        return len;
    }

    /**
     * Returns the plain text content of this line (excluding indent).
     */
    public String getPlainText() {
        StringBuilder sb = new StringBuilder();
        for (StyledRun run : runs) {
            sb.append(run.getText());
        }
        return sb.toString();
    }
}
