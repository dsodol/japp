package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.HardPar;
import com.sodol.japp.dsml.ParsingContext;
import com.sodol.japp.dsml.SoftPar;
import com.vladsch.flexmark.ast.HardLineBreak;
import com.vladsch.flexmark.util.ast.Node;

public class MD_HardParParser extends MD_ContinuousSemanticBlockParser {

    public static void parse(HardPar hardPar, Node node, ParsingContext ctx) {
        SoftPar currentSoftPar = new SoftPar(hardPar);

        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof HardLineBreak) {
                currentSoftPar = new SoftPar(hardPar);
            } else {
                MD_SoftParParser.parse(currentSoftPar, child, ctx);
            }
        }
    }
}
