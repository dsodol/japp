package com.sodol.japp.dsml.extended;

import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextBlockFromDocumentPoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * A row in a table. Contains TableCell children laid out horizontally.
 * <p>
 * This is the first block type in DSML that positions children along the X axis
 * rather than stacking vertically.
 * <p>
 * Extends StructuralBlock directly (not SemanticBlock).
 */
public class TableRow extends StructuralBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected boolean isHeaderRow;
    protected List<TableCell> cells = new ArrayList<>();

    public TableRow(Table parent, boolean isHeaderRow) {
        super(parent);
        this.isHeaderRow = isHeaderRow;
    }

    @Override
    public void calcMinWidth() {
        Table table = (Table) parent;
        List<TableColumn> columns = table.getColumns();

        minWidth = (columns.size() + 1) * table.getBorderLineWidth();

        for (int i = 0; i < cells.size(); i++) {
            TableCell cell = cells.get(i);
            cell.calcMinWidth();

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
    public void calcContentAreaDimensions() {
        Table table = (Table) parent;
        List<TableColumn> columns = table.getColumns();
        int borderW = table.getBorderLineWidth();

        int cellX = clientArea.getLeft() + borderW;
        int maxCellHeight = 0;

        for (int i = 0; i < cells.size(); i++) {
            TableCell cell = cells.get(i);
            int columnWidth = (i < columns.size()) ? columns.get(i).getActualWidth() : 100;

            cell.outerArea.top = clientArea.getTop();
            cell.outerArea.left = cellX;
            cell.outerArea.setRight(cellX + columnWidth);

            cell.doCalcDimensions();

            if (cell.outerArea.getHeight() > maxCellHeight) {
                maxCellHeight = cell.outerArea.getHeight();
            }

            cellX += columnWidth + borderW;
        }

        // Equalize: all cells get the maximum height
        for (TableCell cell : cells) {
            cell.outerArea.setHeight(maxCellHeight);
        }

        clientArea.setActualHeight(maxCellHeight);
    }

    @Override
    public boolean renderClientArea() {
        for (TableCell cell : cells) {
            cell.render();
        }
        return true;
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

    // ── Plain text extraction ───────────────────────────────────────

    @Override
    public void getPlainText(StringBuilder sb) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) sb.append('\t');
            cells.get(i).getPlainText(sb);
        }
    }

    @Override
    public void getSelectionPlainText(StringBuilder sb) {
        boolean first = true;
        for (int i = 0; i < cells.size(); i++) {
            TableCell cell = cells.get(i);
            if (cell.inSelection) {
                if (!first) sb.append('\t');
                cell.getPlainText(sb);
                first = false;
            } else if (cell.containsSelectionStart || cell.containsSelectionEnd) {
                if (!first) sb.append('\t');
                cell.getSelectionPlainText(sb);
                first = false;
            }
        }
    }

    // ── Nearest CharBox search ────────────────────────────────────

    @Override
    public TextBlockFromDocumentPoint searchForNearestCharBoxByDocPoint(int docX, int docY) {
        if (docY < outerArea.top || docY > outerArea.getBottom()) return null;
        if (docX < outerArea.left || docX > outerArea.getRight()) return null;
        if (cells.isEmpty()) return null;

        // Find cell containing docX (linear scan — rows have few cells)
        int hitIndex = -1;
        for (int i = 0; i < cells.size(); i++) {
            TableCell cell = cells.get(i);
            if (docX >= cell.outerArea.left && docX < cell.outerArea.getRight()) {
                hitIndex = i;
                break;
            }
        }

        if (hitIndex == -1) {
            // Gap (border line between cells)
            int rightIndex = cells.size();
            for (int i = 0; i < cells.size(); i++) {
                if (cells.get(i).outerArea.left > docX) {
                    rightIndex = i;
                    break;
                }
            }
            return searchCellSiblings(docX, docY, rightIndex - 1, rightIndex);
        }

        TextBlockFromDocumentPoint result = cells.get(hitIndex).searchForNearestCharBoxByDocPoint(docX, docY);
        if (result != null && result.charBox() != null) {
            return result;
        }

        return searchCellSiblings(docX, docY, hitIndex - 1, hitIndex + 1);
    }

    private TextBlockFromDocumentPoint searchCellSiblings(int docX, int docY, int startLeft, int startRight) {
        TextBlockFromDocumentPoint leftResult = null;
        TextBlockFromDocumentPoint rightResult = null;

        for (int i = startLeft; i >= 0; i--) {
            leftResult = cells.get(i).searchNearestCharBoxUp(docX, docY);
            if (leftResult != null) break;
        }

        for (int i = startRight; i < cells.size(); i++) {
            rightResult = cells.get(i).searchNearestCharBoxDown(docX, docY);
            if (rightResult != null) break;
        }

        if (leftResult != null && rightResult != null) {
            return closer(docX, docY, leftResult, rightResult);
        }
        if (leftResult != null) return leftResult;
        if (rightResult != null) return rightResult;
        return null;
    }

    @Override
    public TextBlockFromDocumentPoint searchNearestCharBoxUp(int docX, int docY) {
        if (cells.isEmpty()) return null;

        // Find the cell closest to docX and delegate
        int cellIndex = findCellIndexByDocX(docX);
        TextBlockFromDocumentPoint result = cells.get(cellIndex).searchNearestCharBoxUp(docX, docY);
        if (result != null) return result;

        // Expand to neighboring cells
        return searchCellSiblings(docX, docY, cellIndex - 1, cellIndex + 1);
    }

    @Override
    public TextBlockFromDocumentPoint searchNearestCharBoxDown(int docX, int docY) {
        if (cells.isEmpty()) return null;

        // Find the cell closest to docX and delegate
        int cellIndex = findCellIndexByDocX(docX);
        TextBlockFromDocumentPoint result = cells.get(cellIndex).searchNearestCharBoxDown(docX, docY);
        if (result != null) return result;

        // Expand to neighboring cells
        return searchCellSiblings(docX, docY, cellIndex - 1, cellIndex + 1);
    }

    private int findCellIndexByDocX(int docX) {
        for (int i = 0; i < cells.size(); i++) {
            TableCell cell = cells.get(i);
            if (docX >= cell.outerArea.left && docX < cell.outerArea.getRight()) {
                return i;
            }
        }
        // Past the right edge — return last cell
        return cells.size() - 1;
    }
}
