package com.sodol.japp.dsml;

import java.util.ArrayList;
import java.util.List;

public class TextRun extends TextBlock {
    private final StringBuilder stringBuilder = new StringBuilder();

    public TextRun(SoftPar parent) {
        super(parent);
    }

    @Override
    protected String getHtmlTag() {
        return "span";
    }

    @Override
    protected void generateHtmlOpenTag(StringBuilder sb, int depth, int indentSize) {
        super.generateHtmlOpenTag(sb, depth, indentSize);
        sb.setLength(sb.length() - 1);  // remove trailing newline
    }

    @Override
    protected void generateHtmlBody(StringBuilder sb, int depth, int indentSize) {
        sb.append(escapeHtml(stringBuilder.toString()));
    }

    @Override
    protected void generateHtmlCloseTag(StringBuilder sb, int depth, int indentSize) {
        sb.append("</span>\n");
    }

    @Override
    public TextRun getFirstTextRun() {
        return this;
    }

    public void append(String s) {
        for (int i = 0; i < s.length(); i++) {
            append(s.charAt(i));
        }
    }

    public void append(char ch) {
        stringBuilder.append(ch);
        getParent().onChildTextRunAddedCharBox(this, stringBuilder.length() - 1, ch);
    }

    @Override
    public SoftPar getParent() {
        return (SoftPar) parent;
    }

    public void createCharBoxes(CharGrid.Line line) {
        for (int i = 0; i < stringBuilder.length(); i++) {
            char ch = stringBuilder.charAt(i);
            CharGrid.Line.Box box = line.addBox(ch, this.getDocument().getiFontRefProvider().getOrCreateFontRef(this.getLogicalFontData()));
        }
    }

    public int getLength() {
        return stringBuilder.length();
    }

    public StringBuilder getStringBuilder() {
        return stringBuilder;
    }
}
