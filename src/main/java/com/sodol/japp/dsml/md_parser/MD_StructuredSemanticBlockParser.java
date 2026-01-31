package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.*;
import com.vladsch.flexmark.ast.BlockQuote;
import com.vladsch.flexmark.ast.BulletList;
import com.vladsch.flexmark.ast.FencedCodeBlock;
import com.vladsch.flexmark.ast.IndentedCodeBlock;
import com.vladsch.flexmark.ast.OrderedList;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.ast.ThematicBreak;
import com.vladsch.flexmark.ext.definition.DefinitionList;
import com.vladsch.flexmark.ext.tables.TableBlock;
import com.vladsch.flexmark.util.ast.Node;

public class MD_StructuredSemanticBlockParser extends MD_SemanticBlockParser {

    /**
     * Dispatch a single block-level Flexmark node, creating the appropriate DSML block
     * as a child of the given parent.
     */
    protected static void parseBlockChild(Node node, StructuralBlock parent, ParsingContext ctx) {
        if (node instanceof Paragraph) {
            MD_HardParParser.parse(new HardPar(parent), node, ctx);
        } else if (node instanceof com.vladsch.flexmark.ast.Heading h) {
            MD_HeadingParser.parse(new Heading(parent, h.getLevel()), node, ctx);
        } else if (node instanceof BlockQuote) {
            MD_BlockquoteParser.parse(new Blockquote(parent), node, ctx);
        } else if (node instanceof BulletList) {
            MD_ListBlockParser.parse(new BulletedList(parent), node, ctx);
        } else if (node instanceof OrderedList) {
            MD_ListBlockParser.parse(new NumberedList(parent), node, ctx);
        } else if (node instanceof FencedCodeBlock || node instanceof IndentedCodeBlock) {
            MD_CodeBlockParser.parse(new CodeBlock(parent), node, ctx);
        } else if (node instanceof TableBlock) {
            MD_TableParser.parse(new Table(parent), node, ctx);
        } else if (node instanceof DefinitionList) {
            MD_DefinitionListBlockParser.parse(new DefinitionListBlock(parent), node, ctx);
        } else if (node instanceof ThematicBreak) {
            new HorizontalRule(parent);
        } else {
            String text = extractPlainText(node);
            if (!text.isEmpty()) {
                HardPar.createWithText(parent, text, ctx.getFontData());
            }
        }
    }

    /**
     * Parse all block-level children of a Flexmark node into DSML blocks under the given parent.
     * Used by Blockquote and (indirectly) Document to eliminate dispatch duplication.
     */
    protected static void parseBlockChildren(Node parentNode, StructuralBlock parent, ParsingContext ctx) {
        for (Node child = parentNode.getFirstChild(); child != null; child = child.getNext()) {
            parseBlockChild(child, parent, ctx);
        }
    }
}
