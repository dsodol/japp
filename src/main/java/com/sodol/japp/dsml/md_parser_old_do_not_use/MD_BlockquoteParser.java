package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.Blockquote;
import com.sodol.japp.dsml.ParsingContext;
import com.vladsch.flexmark.util.ast.Node;

public class MD_BlockquoteParser extends MD_StructuredSemanticBlockParser {

    public static void parse(Blockquote blockquote, Node node, ParsingContext ctx) {
        parseBlockChildren(node, blockquote, ctx);
    }
}
