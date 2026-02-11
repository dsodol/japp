package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.core.*;
import com.sodol.japp.dsml.dsml_md.Table;
import com.sodol.japp.dsml.dsml_md.TableCell;
import com.sodol.japp.dsml.dsml_md.TableColumn;
import com.sodol.japp.dsml.dsml_md.TableRow;
import com.vladsch.flexmark.ext.tables.TableBody;
import com.vladsch.flexmark.ext.tables.TableHead;
import com.vladsch.flexmark.ext.tables.TableSeparator;
import com.vladsch.flexmark.util.ast.Node;

import java.util.List;

/**
 * Parses a Flexmark TableBlock into a DSML Table.
 * <p>
 * Two-pass parsing:
 * 1. Scan for TableSeparator to determine column count and alignment.
 * 2. Parse TableHead and TableBody sections into TableRows.
 * <p>
 * If no separator is found, column count is inferred from the first row.
 * <p>
 * Flexmark's TableCell and TableRow are referenced by fully qualified name
 * to avoid collision with DSML's TableCell and TableRow.
 */
public class MD_Parser_Table extends MD_Parser_StructuralBlock {

    public MD_Parser_Table(MD_Parser parent, TextBlock textBlock, Node node) {
        super(parent, textBlock, node);
    }

    @Override
    public void parse() {
        Table table = (Table) textBlock;
        List<TableColumn> columns = table.getColumns();

        // Pass 1: find column count and alignment from TableSeparator
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof TableSeparator) {
                parseColumnAlignments(child, columns);
                break;
            }
            if (child instanceof TableHead) {
                for (Node headChild = child.getFirstChild(); headChild != null; headChild = headChild.getNext()) {
                    if (headChild instanceof TableSeparator) {
                        parseColumnAlignments(headChild, columns);
                        break;
                    }
                }
            }
        }

        // Fallback: infer column count from first row
        if (columns.isEmpty()) {
            int colCount = countColumnsFromFirstRow(node);
            for (int i = 0; i < colCount; i++) {
                columns.add(new TableColumn());
            }
        }

        // Pass 2: parse rows
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof TableHead) {
                parseRowsFrom(child, true, table);
            } else if (child instanceof TableBody) {
                parseRowsFrom(child, false, table);
            }
        }
    }

    private static void parseColumnAlignments(Node separatorNode, List<TableColumn> columns) {
        for (Node cell = separatorNode.getFirstChild(); cell != null; cell = cell.getNext()) {
            if (cell instanceof com.vladsch.flexmark.ext.tables.TableCell flexCell) {
                TableColumn col = new TableColumn();
                col.setAlignment(convertAlignment(flexCell.getAlignment()));
                columns.add(col);
            }
        }
    }

    private void parseRowsFrom(Node sectionNode, boolean isHeader, Table table) {
        List<TableColumn> columns = table.getColumns();
        for (Node child = sectionNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof com.vladsch.flexmark.ext.tables.TableRow) {
                TableRow row = new TableRow(table, null, isHeader);
                parseRow(row, child, columns);
                table.getRows().add(row);
            }
        }
    }

    private void parseRow(TableRow row, Node rowNode, List<TableColumn> columns) {
        int colIndex = 0;
        for (Node child = rowNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof com.vladsch.flexmark.ext.tables.TableCell flexCell) {
                TableCell cell = new TableCell(row, null, colIndex, row.isHeaderRow());
                if (colIndex < columns.size()) {
                    cell.setAlignment(columns.get(colIndex).getAlignment());
                }
                parseCell(cell, child);
                row.getCells().add(cell);
                colIndex++;
            }
        }
    }

    private void parseCell(TableCell cell, Node cellNode) {
        ContinuousSemanticBlock cellContent = new ContinuousSemanticBlock(cell, null);
        cell.add(cellContent);
        new MD_Parser_ContinuousSemanticBlock(this, cellContent, cellNode).parse();
    }

    private static int countColumnsFromFirstRow(Node tableNode) {
        for (Node child = tableNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof TableHead || child instanceof TableBody) {
                for (Node rowNode = child.getFirstChild(); rowNode != null; rowNode = rowNode.getNext()) {
                    if (rowNode instanceof com.vladsch.flexmark.ext.tables.TableRow) {
                        int count = 0;
                        for (Node cell = rowNode.getFirstChild(); cell != null; cell = cell.getNext()) {
                            if (cell instanceof com.vladsch.flexmark.ext.tables.TableCell) {
                                count++;
                            }
                        }
                        if (count > 0) return count;
                    }
                }
            }
        }
        return 0;
    }

    private static TableColumn.Alignment convertAlignment(
            com.vladsch.flexmark.ext.tables.TableCell.Alignment flexAlignment) {
        if (flexAlignment == null) return TableColumn.Alignment.LEFT;
        return switch (flexAlignment) {
            case LEFT -> TableColumn.Alignment.LEFT;
            case CENTER -> TableColumn.Alignment.CENTER;
            case RIGHT -> TableColumn.Alignment.RIGHT;
        };
    }
}
