package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.ParsingContext;
import com.sodol.japp.dsml.TableCell;
import com.sodol.japp.dsml.TableColumn;
import com.sodol.japp.dsml.TableRow;
import com.vladsch.flexmark.util.ast.Node;

import java.util.List;

public class MD_TableRowParser extends MD_StructuralBlockParser {

    public static void parse(TableRow row, Node node, ParsingContext ctx, List<TableColumn> columns) {
        int colIndex = 0;
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof com.vladsch.flexmark.ext.tables.TableCell flexCell) {
                TableCell cell = new TableCell(row, colIndex, row.isHeaderRow());
                if (colIndex < columns.size()) {
                    cell.setAlignment(columns.get(colIndex).getAlignment());
                }
                MD_TableCellParser.parse(cell, child, ctx);
                row.getCells().add(cell);
                colIndex++;
            }
        }
    }
}
