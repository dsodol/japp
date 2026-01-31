package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.*;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.ext.definition.DefinitionItem;
import com.vladsch.flexmark.ext.definition.DefinitionTerm;
import com.vladsch.flexmark.util.ast.Node;

/**
 * Parses a Flexmark DefinitionList into a DSML DefinitionListBlock.
 *
 * <p>DefinitionTerm children render as bold HardPars.
 * DefinitionItem children render as indented DefinitionContent blocks.</p>
 */
public class MD_DefinitionListBlockParser extends MD_StructuredSemanticBlockParser {

    public static void parse(DefinitionListBlock defList, Node node, ParsingContext ctx) {
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof DefinitionTerm) {
                parseTerm(defList, child, ctx);
            } else if (child instanceof DefinitionItem) {
                parseItem(defList, child, ctx);
            }
        }
    }

    private static void parseTerm(DefinitionListBlock defList, Node termNode, ParsingContext ctx) {
        HardPar hardPar = new HardPar(defList);
        SoftPar softPar = new SoftPar(hardPar);
        // ctx.pushBold();
        for (Node child = termNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Paragraph) {
                for (Node inline = child.getFirstChild(); inline != null; inline = inline.getNext()) {
                    MD_SoftParParser.parse(softPar, inline, ctx);
                }
            } else {
                MD_SoftParParser.parse(softPar, child, ctx);
            }
        }
        // ctx.pop();
    }

    private static void parseItem(DefinitionListBlock defList, Node itemNode, ParsingContext ctx) {
        DefinitionListBlock.DefinitionContent content = new DefinitionListBlock.DefinitionContent(defList);
        for (Node child = itemNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Paragraph) {
                HardPar hardPar = new HardPar(content);
                MD_HardParParser.parse(hardPar, child, ctx);
            } else {
                String text = extractPlainText(child);
                if (!text.isEmpty()) {
                    HardPar.createWithText(content, text);
                }
            }
        }
    }
}
