package com.sodol.japp.subapps.poc.literator.dom_batch_tree.old;

/**
 * Start and end line indices for an element's lines in the formatted view.
 * Both indices are inclusive.
 */
public class LineRange {

    protected int startLine;
    protected int endLine;

    public LineRange(int startLine, int endLine) {
        this.startLine = startLine;
        this.endLine = endLine;
    }

    public int getStartLine() {
        return startLine;
    }

    public int getEndLine() {
        return endLine;
    }

    public int getLineCount() {
        return endLine - startLine + 1;
    }

    @Override
    public String toString() {
        return "LineRange[" + startLine + "-" + endLine + "]";
    }
}
