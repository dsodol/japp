package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.Document;
import com.sodol.japp.dsml.FootnoteDefinition;
import com.sodol.japp.dsml.ParsingContext;
import com.vladsch.flexmark.ast.Reference;
import com.vladsch.flexmark.ext.footnotes.FootnoteBlock;
import com.vladsch.flexmark.util.ast.Node;

/**
 * Parses block-level children of the Flexmark document root into a DSML Document.
 *
 * <p>Handles two Document-specific node types (FootnoteBlock, Reference) and
 * delegates all others to the shared block dispatch in
 * {@link MD_StructuredSemanticBlockParser#parseBlockChild}.</p>
 */
public class MD_DocumentParser extends MD_StructuredSemanticBlockParser {

    public static void parse(Document document, Node rootNode, ParsingContext ctx) {
        for (Node child = rootNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof FootnoteBlock fb) {
                FootnoteDefinition def = new FootnoteDefinition(document, fb);
                MD_FootnoteDefinitionParser.parse(def, child, ctx);
            } else if (child instanceof Reference) {
                // Link reference definition — metadata, no visible output
            } else {
                parseBlockChild(child, document, ctx);
            }
        }
    }
}
