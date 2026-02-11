package com.sodol.japp.dsml.md_parser;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.core.cascading_text_style.CTS_BgStyleEnum;
import com.sodol.japp.dsml.core.cascading_text_style.CTS_FontTypeEnum;
import com.sodol.japp.dsml.core.cascading_text_style.CTS_SubSuperScriptEnum;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.dsml.core.ContinuousSemanticBlock;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.TextBlock;
import com.sodol.japp.dsml.core.TextRun;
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

        currentSoftPar = new SoftPar((ContinuousSemanticBlock) textBlock, null);
        ((ContinuousSemanticBlock) textBlock).add(currentSoftPar);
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
        String s = childNode.getChars().unescape();
        if (s.isEmpty()) return currentSoftPar;
        SoftPar softPar = currentSoftPar;
        TextRun textRun = new TextRun(softPar, null);
        softPar.addTextRun(textRun);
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
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.getFontStyle().setStrike(true);
            p.parse();
        } else if (childNode instanceof Subscript) {
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.setSubSuperScript(CTS_SubSuperScriptEnum.SUBSCRIPT);
            p.parse();
        } else if (childNode instanceof Superscript) {
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.setSubSuperScript(CTS_SubSuperScriptEnum.SUPERSCRIPT);
            p.parse();
        } else if (childNode instanceof Highlight) {
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.setBgStyle(CTS_BgStyleEnum.HIGHLIGHT);
            p.parse();

            // --- Links (recurse into link text) ---
        } else if (childNode instanceof Link) {
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.getFontStyle().setUnderline(true);
            p.cascadingTextStyle.setColor(GDI32.RGB(0, 0, 238));
            p.parse();
        } else if (childNode instanceof LinkRef) {
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.getFontStyle().setUnderline(true);
            p.cascadingTextStyle.setColor(GDI32.RGB(0, 0, 238));
            p.parse();
        } else if (childNode instanceof AutoLink al) {
            TextRun textRun = new TextRun(currentSoftPar, null);
            currentSoftPar.addTextRun(textRun);
            CascadingTextStyle style = buildTextStyle();
            style.getFontStyle().setUnderline(true);
            style.setColor(GDI32.RGB(0, 0, 238));
            textRun.setCascadingTextStyle(style);
            textRun.append(al.getText().unescape());
        } else if (childNode instanceof MailLink ml) {
            TextRun textRun = new TextRun(currentSoftPar, null);
            currentSoftPar.addTextRun(textRun);
            CascadingTextStyle style = buildTextStyle();
            style.getFontStyle().setUnderline(true);
            style.setColor(GDI32.RGB(0, 0, 238));
            textRun.setCascadingTextStyle(style);
            textRun.append(ml.getText().unescape());

            // --- Images (placeholder text) ---
        } else if (childNode instanceof Image img) {
            TextRun textRun = new TextRun(currentSoftPar, null);
            currentSoftPar.addTextRun(textRun);
            CascadingTextStyle style = buildTextStyle();
            style.getFontStyle().setItalic(true);
            style.setColor(GDI32.RGB(128, 128, 128));
            textRun.setCascadingTextStyle(style);
            textRun.append("[Image: " + img.getText().toString() + "]");
        } else if (childNode instanceof ImageRef ir) {
            TextRun textRun = new TextRun(currentSoftPar, null);
            currentSoftPar.addTextRun(textRun);
            CascadingTextStyle style = buildTextStyle();
            style.getFontStyle().setItalic(true);
            style.setColor(GDI32.RGB(128, 128, 128));
            textRun.setCascadingTextStyle(style);
            textRun.append("[Image: " + ir.getText().toString() + "]");

            // --- Code (leaf, literal text) ---
        } else if (childNode instanceof Code code) {
            String literal = code.getText().toString();
            if (!literal.isEmpty()) {
                TextRun textRun = new TextRun(currentSoftPar, null);
                currentSoftPar.addTextRun(textRun);
                CascadingTextStyle style = buildTextStyle();
                style.getFontStyle().setFontType(CTS_FontTypeEnum.MONO);
                style.setBgStyle(CTS_BgStyleEnum.CODE_BG);
                textRun.setCascadingTextStyle(style);
                textRun.append(literal);
            }

            // --- Footnote reference ---
        } else if (childNode instanceof Footnote fn) {
            FootnoteBlock fb = fn.getFootnoteBlock();
            String label = String.valueOf(fb != null ? fb.getFootnoteOrdinal() + 1 : 0);
            TextRun textRun = new TextRun(currentSoftPar, null);
            currentSoftPar.addTextRun(textRun);
            CascadingTextStyle style = buildTextStyle();
            style.setSubSuperScript(CTS_SubSuperScriptEnum.SUPERSCRIPT);
            style.getFontStyle().setUnderline(true);
            style.setColor(GDI32.RGB(0, 0, 238));
            textRun.setCascadingTextStyle(style);
            textRun.append(label);

            // --- Structure / whitespace ---
        } else if (childNode instanceof HardLineBreak) {
            currentSoftPar = new SoftPar((ContinuousSemanticBlock) textBlock, null);
            ((ContinuousSemanticBlock) textBlock).add(currentSoftPar);
        } else if (childNode instanceof SoftLineBreak) {
            TextRun tr = new TextRun(currentSoftPar, null);
            currentSoftPar.addTextRun(tr);
            tr.append(" ");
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
