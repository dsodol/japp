package com.sodol.japp.dsml.dsml_md;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextBlockFromDocumentPoint;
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

    public Table(StructuralBlock parent, String id) {
        super(parent, id);
        this.indents.top = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.bottom = getFontRef().getCharacterBodyHeight() / 2;
    }

    // --- Layout ---

    @Override
    public void calcMinWidth() {
        // Reset column min widths
        for (TableColumn col : columns) {
            col.setMinWidth(0);
        }

        // Each row's calcMinWidth updates the column minWidths
        for (TableRow row : rows) {
            row.calcMinWidth();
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
    public void calcContentAreaDimensions() {
        int y = clientArea.getTop();

        // Top border line
        y += BORDER_LINE_WIDTH;
        clientArea.actualHeight += BORDER_LINE_WIDTH;

        for (TableRow row : rows) {
            row.outerArea.top = y;
            row.outerArea.left = clientArea.left;
            row.outerArea.right = clientArea.right;

            row.doCalcDimensions();

            clientArea.actualHeight += row.outerArea.getHeight();
            y += row.outerArea.getHeight();

            // Border line after each row
            y += BORDER_LINE_WIDTH;
            clientArea.actualHeight += BORDER_LINE_WIDTH;
        }
    }

    // --- Rendering ---

    @Override
    public boolean renderClientArea() {
        IDrawingSurface canvas = getDocument().getDrawingSurface();

        int startX = renderClientArea.getLeft();
        int startY = renderClientArea.getTop();

        // Total table width from columns + border lines
        int tableWidth = (columns.size() + 1) * BORDER_LINE_WIDTH;
        for (TableColumn col : columns) {
            tableWidth += col.getActualWidth();
        }

        int y = startY;

        // Top border
        canvas.drawLine(startX, y, startX + tableWidth, y, BORDER_COLOR);
        y += BORDER_LINE_WIDTH;

        for (TableRow row : rows) {
            // Header background
            if (row.isHeaderRow()) {
                canvas.fillRect(startX + BORDER_LINE_WIDTH, y,
                        tableWidth - 2 * BORDER_LINE_WIDTH, row.getOuterArea().getHeight(),
                        HEADER_BG_COLOR);
            }

            row.render();

            y += row.getOuterArea().getHeight();

            // Horizontal line after row
            canvas.drawLine(startX, y, startX + tableWidth, y, BORDER_COLOR);
            y += BORDER_LINE_WIDTH;
        }

        // Vertical lines at column boundaries
        int tableBottom = y;
        int colX = startX;

        // Left border
        canvas.drawLine(colX, startY, colX, tableBottom, BORDER_COLOR);
        colX += BORDER_LINE_WIDTH;

        for (TableColumn col : columns) {
            colX += col.getActualWidth();
            canvas.drawLine(colX, startY, colX, tableBottom, BORDER_COLOR);
            colX += BORDER_LINE_WIDTH;
        }

        return true;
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

    // ── Nearest CharBox search ────────────────────────────────────

    @Override
    public TextBlockFromDocumentPoint searchForNearestCharBoxByDocPoint(int docX, int docY) {
        if (docY < outerArea.top || docY > outerArea.getBottom()) return null;
        if (docX < outerArea.left || docX > outerArea.getRight()) return null;
        if (rows.isEmpty()) return null;

        // Find row containing docY (linear scan — tables have few rows)
        int hitIndex = -1;
        for (int i = 0; i < rows.size(); i++) {
            TableRow row = rows.get(i);
            if (docY >= row.outerArea.getTop() && docY < row.outerArea.getBottom()) {
                hitIndex = i;
                break;
            }
        }

        if (hitIndex == -1) {
            // Gap (border line between rows)
            int belowIndex = rows.size();
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).outerArea.getTop() > docY) {
                    belowIndex = i;
                    break;
                }
            }
            return searchRowSiblings(docX, docY, belowIndex - 1, belowIndex);
        }

        TextBlockFromDocumentPoint result = rows.get(hitIndex).searchForNearestCharBoxByDocPoint(docX, docY);
        if (result != null && result.charBox() != null) {
            return result;
        }

        return searchRowSiblings(docX, docY, hitIndex - 1, hitIndex + 1);
    }

    private TextBlockFromDocumentPoint searchRowSiblings(int docX, int docY, int startUp, int startDown) {
        TextBlockFromDocumentPoint upResult = null;
        TextBlockFromDocumentPoint downResult = null;

        for (int i = startUp; i >= 0; i--) {
            upResult = rows.get(i).searchNearestCharBoxUp(docX, docY);
            if (upResult != null) break;
        }

        for (int i = startDown; i < rows.size(); i++) {
            downResult = rows.get(i).searchNearestCharBoxDown(docX, docY);
            if (downResult != null) break;
        }

        if (upResult != null && downResult != null) {
            return closer(docX, docY, upResult, downResult);
        }
        if (upResult != null) return upResult;
        if (downResult != null) return downResult;
        return null;
    }

    @Override
    public TextBlockFromDocumentPoint searchNearestCharBoxUp(int docX, int docY) {
        for (int i = rows.size() - 1; i >= 0; i--) {
            TextBlockFromDocumentPoint result = rows.get(i).searchNearestCharBoxUp(docX, docY);
            if (result != null) return result;
        }
        return null;
    }

    @Override
    public TextBlockFromDocumentPoint searchNearestCharBoxDown(int docX, int docY) {
        for (int i = 0; i < rows.size(); i++) {
            TextBlockFromDocumentPoint result = rows.get(i).searchNearestCharBoxDown(docX, docY);
            if (result != null) return result;
        }
        return null;
    }
}
