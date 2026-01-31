package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.*;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.util.ast.Node;

public class MD_Parser_ContinuousSemanticBlock extends MD_Parser_StructuralBlock {

    protected SoftPar currentSoftPar;


    public MD_Parser_ContinuousSemanticBlock(MD_Parser parent, TextBlock textBlock, Node node) {
        super(parent, textBlock, node);
        if (!(textBlock instanceof ContinuousSemanticBlock)) {
            throw new RuntimeException();
        }
    }

    @Override
    public void parse() {
        currentSoftPar = new SoftPar((ContinuousSemanticBlock) textBlock);
        super.parse();
    }

    @Override
    public TextBlock parseChild(Node childNode) {
        TextBlock childTextBlock = null;

        ContinuousSemanticBlock csb = (ContinuousSemanticBlock) textBlock;

/*        if (childNode instanceof Paragraph) {
            childTextBlock = new HardPar(stb);
            MD_Parser p = new MD_Parser_ContinuousSemanticBlock(this, childTextBlock, childNode);
            p.parse();
        } else {*/
        String s = extractPlainText(childNode);
        //SoftPar softPar = new SoftPar(csb);
        SoftPar softPar = currentSoftPar;
        TextRun textRun = new TextRun(softPar);
        textRun.append(s);
        //}

        return childTextBlock;
    }
}
