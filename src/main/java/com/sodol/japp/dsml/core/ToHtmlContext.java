package com.sodol.japp.dsml.core;

public class ToHtmlContext {
    protected StringBuilder sb;
    protected int depth;
    protected int indentSize;
    protected String indent;

    public ToHtmlContext(StringBuilder sb, int depth, int indentSize) {
        this.sb = sb;
        this.depth = depth;
        this.indentSize = indentSize;
    }

    public void push() {
        depth++;
        indent = " ".repeat(depth);
    }

    public void pop() {
        depth++;
        indent = " ".repeat(depth);
    }

}
