package com.sodol.japp.dsml;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.LogicalFontData;
import com.vladsch.flexmark.util.ast.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * A row in a table. Contains TableCell children laid out horizontally.
 *
 * This is the first block type in DSML that positions children along the X axis
 * rather than stacking vertically. Each cell gets its own RenderContext copy
 * so cells don't interfere with each other's Y tracking.
 *
 * Extends StructuralBlock directly (not SemanticBlock).
 */
public class TableRow extends StructuralBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected boolean isHeaderRow;
    protected List<TableCell> cells = new ArrayList<>();

    public TableRow(Table parent, boolean isHeaderRow) {
        super(parent);
        this.isHeaderRow = isHeaderRow;
        this.showBorder = false;
    }

    public void parseMarkdown(Node node, LogicalFontData fontData, List<TableColumn> columns) {
        int colIndex = 0;
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof com.vladsch.flexmark.ext.tables.TableCell flexCell) {
                TableCell cell = new TableCell(this, colIndex, isHeaderRow);
                if (colIndex < columns.size()) {
                    cell.setAlignment(columns.get(colIndex).getAlignment());
                }
                cell.parseMarkdown(child, fontData);
                cells.add(cell);
                colIndex++;
            }
        }
    }

    @Override
    protected void calcMinWidth(RenderContext rc) {
        Table table = (Table) parent;
        List<TableColumn> columns = table.getColumns();

        minWidth = (columns.size() + 1) * table.getBorderLineWidth();

        for (int i = 0; i < cells.size(); i++) {
            TableCell cell = cells.get(i);

            RenderContext cellRc = new RenderContext();
            cellRc.width = 10000;
            cell.calcMinWidth(cellRc);

            minWidth += cell.minWidth;

            if (i < columns.size()) {
                TableColumn col = columns.get(i);
                if (cell.minWidth > col.getMinWidth()) {
                    col.setMinWidth(cell.minWidth);
                }
            }
        }
    }

    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {
        Table table = (Table) parent;
        List<TableColumn> columns = table.getColumns();

        int totalWidth = 0;
        for (TableColumn col : columns) {
            totalWidth += col.getActualWidth();
        }
        totalWidth += (columns.size() + 1) * table.getBorderLineWidth();

        this.width = totalWidth;
        this.height = 0;

        // Layout each cell independently — copy rc per cell
        for (int i = 0; i < cells.size(); i++) {
            TableCell cell = cells.get(i);
            int columnWidth = (i < columns.size()) ? columns.get(i).getActualWidth() : 100;

            RenderContext cellRc = new RenderContext();
            cellRc.width = columnWidth;
            cellRc.height = rc.height;
            cellRc.y = 0;
            cellRc.mouseX = -1;
            cellRc.mouseY = -1;

            cell.doCalcDimensions(cellRc);

            if (cell.getHeight() > this.height) {
                this.height = cell.getHeight();
            }
        }

        // Equalize: all cells get the row height
        for (TableCell cell : cells) {
            cell.height = this.height;
        }

        rc.y += this.height;
        return rc;
    }

    @Override
    void render(RenderContext rc) {
        Table table = (Table) parent;
        List<TableColumn> columns = table.getColumns();
        int borderW = table.getBorderLineWidth();

        int startX = rc.x;
        if (!rc.leftIndent.isEmpty()) {
            startX += rc.leftIndent.peek();
        }

        int cellX = startX + borderW;
        int rowY = rc.y;

        for (int i = 0; i < cells.size(); i++) {
            TableCell cell = cells.get(i);
            int columnWidth = (i < columns.size()) ? columns.get(i).getActualWidth() : 100;

            RenderContext cellRc = new RenderContext();
            cellRc.width = columnWidth;
            cellRc.height = rc.height;
            cellRc.x = cellX;
            cellRc.y = rowY;
            cellRc.mouseX = rc.mouseX;
            cellRc.mouseY = rc.mouseY;

            cell.render(cellRc);

            cellX += columnWidth + borderW;
        }

        rc.y += this.height;
    }

    @Override
    protected String getHtmlTag() {
        return "tr";
    }

    public boolean isHeaderRow() {
        return isHeaderRow;
    }

    public List<TableCell> getCells() {
        return cells;
    }
}
