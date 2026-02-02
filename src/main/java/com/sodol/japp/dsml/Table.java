package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * A table block parsed from markdown.
 * <p>
 * Owns a list of TableColumn objects (column metadata) and TableRow children.
 * Coordinates a two-pass layout:
 * 1. calcMinWidth — determine per-column minimum widths from cell content
 * 2. doCalcDimensions — compute actual column widths, layout rows
 * <p>
 * Draws grid lines (thin gray borders around all cells).
 * <p>
 * Extends StructuralBlock directly (not SemanticBlock).
 */
public class Table extends StructuralBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected static final int BORDER_LINE_WIDTH = 1;
    protected static final int BORDER_COLOR = GDI32.RGB(180, 180, 180);
    protected static final int HEADER_BG_COLOR = GDI32.RGB(240, 240, 240);

    protected List<TableColumn> columns = new ArrayList<>();
    protected List<TableRow> rows = new ArrayList<>();

    public Table(StructuralBlock parent) {
        super(parent);
        this.indents.top = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.bottom = getFontRef().getCharacterBodyHeight() / 2;
    }

    // --- Layout ---

    @Override
    protected void calcMinWidth(RenderContext rc) {
        // Reset column min widths
        for (TableColumn col : columns) {
            col.setMinWidth(0);
        }

        // Each row's calcMinWidth updates the column minWidths
        for (TableRow row : rows) {
            row.calcMinWidth(rc);
        }

        // Compute column actual widths and table min width
        minWidth = (columns.size() + 1) * BORDER_LINE_WIDTH;
        for (TableColumn col : columns) {
            col.computeActualWidth();
            minWidth += col.getActualWidth();
        }

        minWidth += indents.left + indents.right;
    }

    @Override
    public void calcClientAreaDimensions(RenderContext rc) {
/*
        this.absoluteY = rc.y;

        int availableWidth = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek() - 1;
        if (availableWidth < minWidth) {
            availableWidth = minWidth;
        }
        this.width = availableWidth;

        rc.y += indents.top;

        this.height = indents.top + indents.bottom;

        // Top border line
        this.height += BORDER_LINE_WIDTH;
        rc.y += BORDER_LINE_WIDTH;

        for (TableRow row : rows) {
            row.doCalcDimensions(rc);
            this.height += row.getHeight();
            // Border line after each row
            this.height += BORDER_LINE_WIDTH;
            rc.y += BORDER_LINE_WIDTH;
        }

        rc.y += indents.bottom;

        return rc;
*/
    }

    // --- Rendering ---

    @Override
    void render(RenderContext rc) {
        IDrawingSurface canvas = getDocument().getDrawingSurface();

        int startX = rc.x;
        if (!rc.leftIndent.isEmpty()) {
            startX += rc.leftIndent.peek();
        }

        rc.y += indents.top;

        int tableTop = rc.y;

        // Compute total table width from columns
        int tableWidth = (columns.size() + 1) * BORDER_LINE_WIDTH;
        for (TableColumn col : columns) {
            tableWidth += col.getActualWidth();
        }

        // Top border
        canvas.drawLine(startX, rc.y, startX + tableWidth, rc.y, BORDER_COLOR);
        rc.y += BORDER_LINE_WIDTH;

        for (TableRow row : rows) {
            // Header background
            if (row.isHeaderRow()) {
                canvas.fillRect(startX + BORDER_LINE_WIDTH, rc.y,
                        tableWidth - 2 * BORDER_LINE_WIDTH, row.getOuterArea().getHeight(),
                        HEADER_BG_COLOR);
            }

            row.render(rc);

            // Horizontal line after row
            canvas.drawLine(startX, rc.y, startX + tableWidth, rc.y, BORDER_COLOR);
            rc.y += BORDER_LINE_WIDTH;
        }

        // Vertical lines at column boundaries
        int tableBottom = rc.y;
        int colX = startX;
        // Left border
        canvas.drawLine(colX, tableTop, colX, tableBottom, BORDER_COLOR);
        colX += BORDER_LINE_WIDTH;

        for (TableColumn col : columns) {
            colX += col.getActualWidth();
            canvas.drawLine(colX, tableTop, colX, tableBottom, BORDER_COLOR);
            colX += BORDER_LINE_WIDTH;
        }

        rc.y += indents.bottom;
    }

    @Override
    protected String getHtmlTag() {
        return "table";
    }

    // --- Accessors ---

    public List<TableColumn> getColumns() {
        return columns;
    }

    public List<TableRow> getRows() {
        return rows;
    }

    public int getBorderLineWidth() {
        return BORDER_LINE_WIDTH;
    }
}
