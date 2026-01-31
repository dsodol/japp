package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.*;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.util.ast.Node;

public class MD_Parser_StructuredSemanticBlock extends MD_Parser_StructuralBlock {
    public MD_Parser_StructuredSemanticBlock(MD_Parser parent, TextBlock textBlock, Node node) {
        super(parent, textBlock, node);
        if (!(textBlock instanceof StructuredSemanticBlock)) {
            throw new RuntimeException();
        }
    }

    @Override
    public TextBlock parseChild(Node childNode) {
        TextBlock childTextBlock = null;

        StructuredSemanticBlock stb = (StructuredSemanticBlock) textBlock;

        if (childNode instanceof Paragraph) {
            childTextBlock = new HardPar(stb);
            MD_Parser p = new MD_Parser_ContinuousSemanticBlock(this, childTextBlock, childNode);
            p.parse();
        } else if (childNode instanceof com.vladsch.flexmark.ast.Heading h) {
            Heading heading = new Heading(stb);
            String s = h.getText().unescape();
            heading.setText(s);
            childTextBlock = heading;
        } else {
            String s = extractPlainText(childNode);
            childTextBlock = HardPar.createWithText((StructuralBlock) textBlock, s);
        }

        return childTextBlock;
    }
}
