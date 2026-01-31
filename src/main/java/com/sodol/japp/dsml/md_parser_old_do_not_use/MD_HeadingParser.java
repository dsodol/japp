package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.Heading;
import com.sodol.japp.dsml.ParsingContext;
import com.vladsch.flexmark.util.ast.Node;

public class MD_HeadingParser extends MD_HardParParser {

    public static void parse(Heading heading, Node node, ParsingContext ctx) {
        // ctx.push(heading.getSoftPar().getLogicalFontData());
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            MD_SoftParParser.parse(heading.getSoftPar(), child, ctx);
        }
        // ctx.pop();
    }
}
