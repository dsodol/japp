package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.*;
import com.sodol.japp.dsml.cascading_text_style.CTS_Field_Enum;
import com.sodol.japp.dsml.cascading_text_style.CascadingTextStyle;
import com.vladsch.flexmark.ast.Emphasis;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.ast.StrongEmphasis;
import com.vladsch.flexmark.ast.Text;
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


    protected TextBlock createTextRun(Node childNode) {
        String s = extractPlainText(childNode);
        //SoftPar softPar = new SoftPar(csb);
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

        if (childNode instanceof Text text) {
            createTextRun(childNode);
        } else if (childNode instanceof Emphasis) {
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.getFontStyle().setItalic(true);
            p.parse();
        } else if (childNode instanceof StrongEmphasis) {
            MD_Parser_ContinuousSemanticBlock p = new MD_Parser_ContinuousSemanticBlock(this, textBlock, childNode, currentSoftPar);
            p.cascadingTextStyle.getFontStyle().setBold(true);
            p.parse();
        } else {
            createTextRun(childNode);
        }

        return childTextBlock;
    }
}
