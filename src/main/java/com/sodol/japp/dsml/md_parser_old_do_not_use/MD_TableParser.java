package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.ParsingContext;
import com.sodol.japp.dsml.Table;
import com.sodol.japp.dsml.TableColumn;
import com.sodol.japp.dsml.TableRow;
import com.vladsch.flexmark.ext.tables.TableBlock;
import com.vladsch.flexmark.ext.tables.TableBody;
import com.vladsch.flexmark.ext.tables.TableHead;
import com.vladsch.flexmark.ext.tables.TableSeparator;
import com.vladsch.flexmark.util.ast.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;

/**
 * Parses a Flexmark TableBlock into a DSML Table.
 *
 * <p>Two-pass parsing:
 * <ol>
 *   <li>Scan for TableSeparator to determine column count and alignment.</li>
 *   <li>Parse TableHead and TableBody sections into TableRows.</li>
 * </ol>
 *
 * <p>If no separator is found, column count is inferred from the first row.</p>
 */
public class MD_TableParser extends MD_StructuralBlockParser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void parse(Table table, Node node, ParsingContext ctx) {
        if (!(node instanceof TableBlock)) {
            log.warn("Expected TableBlock, got {}", node.getClass().getSimpleName());
            return;
        }

        List<TableColumn> columns = table.getColumns();

        // First pass: find column count and alignment from TableSeparator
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

        // If no separator found, try to determine column count from first row
        if (columns.isEmpty()) {
            int colCount = countColumnsFromFirstRow(node);
            for (int i = 0; i < colCount; i++) {
                columns.add(new TableColumn());
            }
        }

        // Second pass: parse rows
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof TableHead) {
                parseRowsFrom(child, ctx, true, table);
            } else if (child instanceof TableBody) {
                parseRowsFrom(child, ctx, false, table);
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

    private static void parseRowsFrom(Node sectionNode, ParsingContext ctx, boolean isHeader, Table table) {
        List<TableColumn> columns = table.getColumns();
        for (Node child = sectionNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof com.vladsch.flexmark.ext.tables.TableRow) {
                TableRow row = new TableRow(table, isHeader);
                MD_TableRowParser.parse(row, child, ctx, columns);
                table.getRows().add(row);
            }
        }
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

    private static TableColumn.Alignment convertAlignment(com.vladsch.flexmark.ext.tables.TableCell.Alignment flexAlignment) {
        if (flexAlignment == null) return TableColumn.Alignment.LEFT;
        return switch (flexAlignment) {
            case LEFT -> TableColumn.Alignment.LEFT;
            case CENTER -> TableColumn.Alignment.CENTER;
            case RIGHT -> TableColumn.Alignment.RIGHT;
        };
    }
}
