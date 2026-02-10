package com.sodol.japp.dsml.core;

public class ToHtmlContext {
    protected final StringBuilder sb;
    protected int depth;
    protected final int indentSize;

    public ToHtmlContext(StringBuilder sb, int depth, int indentSize) {
        this.sb = sb;
        this.depth = depth;
        this.indentSize = indentSize;
    }

    public void push() {
        depth++;
    }

    public void pop() {
        depth--;
    }

    public String getIndent() {
        return " ".repeat(depth * indentSize);
    }

    /**
     * Appends indent + s + newline. For complete lines of block-level output.
     */
    public void line(String s) {
        sb.append(getIndent()).append(s).append("\n");
    }

    /**
     * Appends indent + s (no newline). For starting a line that continues with inline content.
     */
    public void start(String s) {
        sb.append(getIndent()).append(s);
    }

    /**
     * Appends s only. For inline content or continuing a line.
     */
    public void append(String s) {
        sb.append(s);
    }

    public void append(char ch) {
        sb.append(ch);
    }
}
