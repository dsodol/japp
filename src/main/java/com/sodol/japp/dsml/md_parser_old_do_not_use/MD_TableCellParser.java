package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.ParsingContext;
import com.sodol.japp.dsml.SoftPar;
import com.sodol.japp.dsml.TableCell;
import com.vladsch.flexmark.util.ast.Node;

public class MD_TableCellParser extends MD_StructuralBlockParser {

    public static void parse(TableCell cell, Node node, ParsingContext ctx) {
        // if (cell.isHeader()) ctx.pushBold();

        SoftPar softPar = new SoftPar(cell);

        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            MD_SoftParParser.parse(softPar, child, ctx);
        }

        // if (cell.isHeader()) ctx.pop();
    }
}
