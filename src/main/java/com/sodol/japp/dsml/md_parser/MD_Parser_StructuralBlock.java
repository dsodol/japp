package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.HardPar;
import com.sodol.japp.dsml.StructuralBlock;
import com.sodol.japp.dsml.TextBlock;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.util.ast.Node;

public class MD_Parser_StructuralBlock extends MD_Parser {

    public MD_Parser_StructuralBlock(MD_Parser parent, TextBlock textBlock, Node node) {
        super(parent, textBlock, node);
        if (!(textBlock instanceof StructuralBlock)) {
            throw new RuntimeException("Not a structural block");
        }
    }

    @Override
    public TextBlock parseChild(Node childNode) {
        return super.parseChild(childNode);
    }
}
