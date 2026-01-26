package com.sodol.japp.dsml;

import java.util.ArrayList;
import java.util.List;

public class TextRun extends TextBlock {
    private final List<CharGrid.CharGridLine.CharGridBox> boxes = new ArrayList<>();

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
        StringBuilder sb2 = new StringBuilder();
        for (CharGrid.CharGridLine.CharGridBox box:boxes) {
                sb2.append(box.ch);
        }

        sb.append(escapeHtml(sb2.toString()));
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
        for (int i = 0; i<s.length(); i++) {
            append(s.charAt(i));
        }
    }

    public void append(char ch) {
/*
        CharGrid.CharGridLine.CharGridBox box = new CharGrid.CharGridLine.CharGridBox(ch, this.getFontRef());
        boxes.add(box);
        getParent().onChildTextRunAddedCharBox(this, boxes.size()-1, box);
*/
    }

    @Override
    public SoftPar getParent() {
        return (SoftPar)parent;
    }
}
