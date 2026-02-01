package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.*;
import com.sodol.japp.dsml.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.dsml.flexmark.Highlight;
import com.vladsch.flexmark.ast.*;
import com.vladsch.flexmark.ext.footnotes.Footnote;
import com.vladsch.flexmark.ext.footnotes.FootnoteBlock;
import com.vladsch.flexmark.ext.gfm.strikethrough.Strikethrough;
import com.vladsch.flexmark.ext.gfm.strikethrough.Subscript;
import com.vladsch.flexmark.ext.superscript.Superscript;
import com.vladsch.flexmark.util.ast.Node;

public class MD_Parser_ContinuousSemanticBlock extends MD_Parser_StructuralBlock {

    protected SoftPar currentSoftPar;

    public MD_Parser_ContinuousSemanticBlock(MD_Parser parent, TextBlock textBlock, Node node) {
        super(parent, textBlock, node);
        if (!(textBlock instanceof ContinuousSemanticBlock)) {
            throw new RuntimeException();
        }

        currentSoftPar = new SoftPar((ContinuousSemanticBlock) textBlock);
    }

    public MD_Parser_ContinuousSemanticBlock(MD_Parser parent, TextBlock textBlock, Node node, SoftPar softPar) {
        super(parent, textBlock, node);
        if (!(textBlock instanceof ContinuousSemanticBlock)) {
            throw new RuntimeException();
        }

        currentSoftPar = softPar;
    }


    @Override
    public void parse() {

        super.parse();
    }


    protected void parseChildrenInline(Node childNode) {
        MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
        p.parse();
    }

    protected TextBlock createTextRun(Node childNode) {
        String s = extractPlainText(childNode);
        if (s.isEmpty()) return currentSoftPar;
        SoftPar softPar = currentSoftPar;
        TextRun textRun = new TextRun(softPar);
        if (!cascadingTextStyle.isEmpty()) {
            CascadingTextStyle newStyle = buildTextStyle();
            textRun.setCascadingTextStyle(newStyle);
        }
        textRun.append(s);
        return textRun;
    }

    @Override
    public TextBlock parseChild(Node childNode) {
        TextBlock childTextBlock = currentSoftPar;

        ContinuousSemanticBlock csb = (ContinuousSemanticBlock) textBlock;

        if (childNode instanceof Text) {
            createTextRun(childNode);

        // --- Inline formatting (recurse with style) ---
        } else if (childNode instanceof Emphasis) {
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.getFontStyle().setItalic(true);
            p.parse();
        } else if (childNode instanceof StrongEmphasis) {
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.getFontStyle().setBold(true);
            p.parse();
        } else if (childNode instanceof Strikethrough) {
            parseChildrenInline(childNode);
        } else if (childNode instanceof Subscript) {
            parseChildrenInline(childNode);
        } else if (childNode instanceof Superscript) {
            parseChildrenInline(childNode);
        } else if (childNode instanceof Highlight) {
            parseChildrenInline(childNode);

        // --- Links (recurse into link text) ---
        } else if (childNode instanceof Link) {
            parseChildrenInline(childNode);
        } else if (childNode instanceof LinkRef) {
            parseChildrenInline(childNode);
        } else if (childNode instanceof AutoLink al) {
            new TextRun(currentSoftPar).append(al.getText().unescape());
        } else if (childNode instanceof MailLink ml) {
            new TextRun(currentSoftPar).append(ml.getText().unescape());

        // --- Images (placeholder text) ---
        } else if (childNode instanceof Image img) {
            new TextRun(currentSoftPar).append("[Image: " + img.getText().toString() + "]");
        } else if (childNode instanceof ImageRef ir) {
            new TextRun(currentSoftPar).append("[Image: " + ir.getText().toString() + "]");

        // --- Code (leaf, literal text) ---
        } else if (childNode instanceof Code code) {
            String literal = code.getText().toString();
            if (!literal.isEmpty()) {
                new TextRun(currentSoftPar).append(literal);
            }

        // --- Footnote reference ---
        } else if (childNode instanceof Footnote fn) {
            FootnoteBlock fb = fn.getFootnoteBlock();
            String label = String.valueOf(fb != null ? fb.getFootnoteOrdinal() + 1 : 0);
            new TextRun(currentSoftPar).append(label);

        // --- Structure / whitespace ---
        } else if (childNode instanceof HardLineBreak) {
            currentSoftPar = new SoftPar((ContinuousSemanticBlock) textBlock);
        } else if (childNode instanceof SoftLineBreak) {
            new TextRun(currentSoftPar).append(" ");
        } else if (childNode instanceof TextBase) {
            parseChildrenInline(childNode);
        } else if (childNode instanceof com.vladsch.flexmark.ext.attributes.AttributesNode) {
            // Metadata node ({#id .class}) — no visible output

        // --- Fallback ---
        } else {
            createTextRun(childNode);
        }

        return childTextBlock;
    }
}
