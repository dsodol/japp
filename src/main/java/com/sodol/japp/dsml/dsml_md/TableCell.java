package com.sodol.japp.dsml.dsml_md;


import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * A single cell in a table row.
 * <p>
 * Contains a SoftPar with inline content (text, bold, italic, code, links).
 * Word wrap is enabled — cells have fixed width from their column.
 * <p>
 * Extends StructuralBlock directly (not SemanticBlock).
 */
public class TableCell extends StructuralBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected static final int CELL_PADDING = 4;

    protected boolean isHeader;
    protected int columnIndex;
    protected TableColumn.Alignment alignment;

    protected SoftPar softPar;

    public TableCell(TableRow parent, String id, int columnIndex, boolean isHeader) {
        super(parent, id);
        this.columnIndex = columnIndex;
        this.isHeader = isHeader;
        this.alignment = TableColumn.Alignment.LEFT;
        this.wordWrapEnabled = true;

        this.contentIndents.left = CELL_PADDING;
        this.contentIndents.right = CELL_PADDING;
        this.contentIndents.top = CELL_PADDING;
        this.contentIndents.bottom = CELL_PADDING;
    }

    @Override
    protected String getHtmlTag() {
        return isHeader ? "th" : "td";
    }

    public boolean isHeader() {
        return isHeader;
    }

    public int getColumnIndex() {
        return columnIndex;
    }

    public TableColumn.Alignment getAlignment() {
        return alignment;
    }

    public void setAlignment(TableColumn.Alignment alignment) {
        this.alignment = alignment;
    }
}
