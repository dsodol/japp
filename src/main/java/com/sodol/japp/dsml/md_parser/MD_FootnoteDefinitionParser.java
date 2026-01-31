package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.*;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.util.ast.Node;

/**
 * Parses a Flexmark FootnoteBlock into a DSML FootnoteDefinition.
 *
 * <p>The first Paragraph gets a numeric label prepended (e.g. "1. ") with its
 * inline content following. Subsequent Paragraphs become plain HardPars.
 * If no Paragraph children exist at all, a single HardPar with just the label is created.</p>
 */
public class MD_FootnoteDefinitionParser extends MD_StructuredSemanticBlockParser {

    public static void parse(FootnoteDefinition def, Node node, ParsingContext ctx) {
        String label = def.getLabel() + ". ";
        boolean first = true;

        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Paragraph) {
                if (first) {
                    // Prepend label into the first paragraph
                    HardPar hardPar = new HardPar(def);
                    SoftPar softPar = new SoftPar(hardPar);
                    new TextRun(softPar).append(label);
                    for (Node inlineNode = child.getFirstChild(); inlineNode != null; inlineNode = inlineNode.getNext()) {
                        MD_SoftParParser.parse(softPar, inlineNode, ctx);
                    }
                    first = false;
                } else {
                    HardPar hardPar = new HardPar(def);
                    MD_HardParParser.parse(hardPar, child, ctx);
                }
            } else {
                String text = extractPlainText(child);
                if (!text.isEmpty()) {
                    HardPar.createWithText(def, text, ctx.getFontData());
                }
            }
        }

        if (first) {
            // No Paragraph children — show label alone
            HardPar.createWithText(def, label, ctx.getFontData());
        }
    }
}
