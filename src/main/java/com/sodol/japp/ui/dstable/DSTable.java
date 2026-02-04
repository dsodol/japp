package com.sodol.japp.ui.dstable;


import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CCombo;
import org.eclipse.swt.custom.TableEditor;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Custom table control with typed columns, inline editing, and sorting.
 * Wraps SWT Table with a cleaner API.
 *
 * @param <T> The type of data objects displayed in rows
 */
public class DSTable<T> extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Table table;
    private final List<DSColumn> columns = new ArrayList<>();
    private DSTableModel<T> model;
    private Control activeEditor;
    private TableEditor tableEditor;

    // Sorting state
    private int sortColumnIndex = -1;
    private boolean sortAscending = true;

    // Grab-extra-space column index (-1 = none)
    private int grabColumnIndex = -1;

    public DSTable(Composite parent, int style) {
        super(parent, SWT.NONE);
        setLayout(new FillLayout());

        table = new Table(this, style | SWT.FULL_SELECTION);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);

        tableEditor = new TableEditor(table);
        tableEditor.horizontalAlignment = SWT.LEFT;
        tableEditor.grabHorizontal = true;

        // Single click for combo/checkbox editing
        table.addListener(SWT.MouseDown, this::handleMouseDown);

        // Double click for text editing
        table.addListener(SWT.MouseDoubleClick, this::handleDoubleClick);

        // Header click for sorting
        table.addListener(SWT.Selection, e -> {
            if (e.item instanceof TableColumn) {
                handleHeaderClick((TableColumn) e.item);
            }
        });

        // Dispose editor on focus out
        table.addListener(SWT.FocusOut, e -> disposeActiveEditor());
    }

    /**
     * Add a column to the table.
     */
    public void addColumn(DSColumn col) {
        columns.add(col);
    }

    /**
     * Set the data model and populate the table.
     */
    public void setModel(DSTableModel<T> model) {
        this.model = model;

        // Create table columns if not already created
        if (table.getColumnCount() == 0) {
            for (DSColumn col : columns) {
                TableColumn tc = new TableColumn(table, SWT.NONE);
                tc.setText(col.getName());
                tc.setWidth(col.getWidth());
                tc.setData(col);

                // Enable sorting via header click
                tc.addListener(SWT.Selection, e -> handleHeaderClick(tc));
            }

            // Set up grab-extra-space column if any
            setupGrabColumn();
        }

        refresh();
    }

    /**
     * Refresh the table from the model.
     */
    public void refresh() {
        if (model == null) return;

        disposeActiveEditor();
        table.removeAll();

        List<T> items = model.getItems();

        // Sort if needed
        if (sortColumnIndex >= 0 && sortColumnIndex < columns.size()) {
            items = new ArrayList<>(items);
            sortItems(items);
        }

        for (T item : items) {
            TableItem tableItem = new TableItem(table, SWT.NONE);
            tableItem.setData(item);
            updateTableItem(tableItem, item);
        }
    }

    /**
     * Update a single table item from the model.
     * Subclasses can override to customize rendering (e.g., per-row coloring).
     */
    protected void updateTableItem(TableItem tableItem, T item) {
        for (int i = 0; i < columns.size(); i++) {
            DSColumn col = columns.get(i);
            Object value = model.getValue(item, col.getId());

            if (col.getType() == DSColumnType.CHECKBOX) {
                tableItem.setText(i, Boolean.TRUE.equals(value) ? "\u2611" : "\u2610");
            } else {
                tableItem.setText(i, value != null ? value.toString() : "");
            }
        }
    }

    /**
     * Handle mouse down for combo/checkbox editing.
     */
    private void handleMouseDown(Event e) {
        Point pt = new Point(e.x, e.y);
        TableItem item = table.getItem(pt);
        if (item == null) return;

        int colIndex = findColumnAt(item, pt);
        if (colIndex < 0 || colIndex >= columns.size()) return;

        DSColumn col = columns.get(colIndex);
        if (!col.isEditable()) return;

        // Check per-cell editability
        @SuppressWarnings("unchecked")
        T dataItem = (T) item.getData();
        if (!model.isCellEditable(dataItem, col.getId())) return;

        if (col.getType() == DSColumnType.COMBO) {
            createComboEditor(item, colIndex);
        } else if (col.getType() == DSColumnType.CHECKBOX) {
            toggleCheckbox(item, colIndex);
        }
    }

    /**
     * Handle double click for text editing.
     */
    private void handleDoubleClick(Event e) {
        Point pt = new Point(e.x, e.y);
        TableItem item = table.getItem(pt);
        if (item == null) return;

        int colIndex = findColumnAt(item, pt);
        if (colIndex < 0 || colIndex >= columns.size()) return;

        DSColumn col = columns.get(colIndex);
        if (!col.isEditable()) return;

        // Check per-cell editability
        @SuppressWarnings("unchecked")
        T dataItem = (T) item.getData();
        if (!model.isCellEditable(dataItem, col.getId())) return;

        if (col.getType() == DSColumnType.TEXT || col.getType() == DSColumnType.INTEGER) {
            createTextEditor(item, colIndex);
        }
    }

    /**
     * Find which column was clicked.
     */
    private int findColumnAt(TableItem item, Point pt) {
        for (int i = 0; i < columns.size(); i++) {
            Rectangle bounds = item.getBounds(i);
            if (bounds.contains(pt)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Create combo editor for dropdown selection.
     */
    private void createComboEditor(TableItem item, int colIndex) {
        disposeActiveEditor();

        DSColumn col = columns.get(colIndex);
        if (col.getComboItems() == null) return;

        CCombo combo = new CCombo(table, SWT.READ_ONLY);
        combo.setItems(col.getComboItems());
        combo.setText(item.getText(colIndex));
        combo.setFocus();

        // Open dropdown after a brief delay (allows focus)
        getDisplay().asyncExec(() -> {
            if (!combo.isDisposed()) {
                combo.setListVisible(true);
            }
        });

        // Commit on selection
        combo.addListener(SWT.Selection, e -> {
            commitValue(item, colIndex, combo.getText());
            disposeActiveEditor();
        });

        // Cancel on focus lost
        combo.addListener(SWT.FocusOut, e -> {
            // Delay to allow selection event to fire first
            getDisplay().asyncExec(this::disposeActiveEditor);
        });

        // Cancel on Escape
        combo.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.ESC) {
                disposeActiveEditor();
            }
        });

        tableEditor.setEditor(combo, item, colIndex);
        activeEditor = combo;
    }

    /**
     * Create text editor for text/integer input.
     */
    private void createTextEditor(TableItem item, int colIndex) {
        disposeActiveEditor();

        DSColumn col = columns.get(colIndex);
        Text text = new Text(table, SWT.BORDER);
        text.setText(item.getText(colIndex));
        text.selectAll();
        text.setFocus();

        // Commit on Enter
        text.addListener(SWT.DefaultSelection, e -> {
            String value = text.getText();
            if (col.getType() == DSColumnType.INTEGER) {
                if (!isValidInteger(value)) {
                    // Invalid input, restore original
                    disposeActiveEditor();
                    return;
                }
            }
            commitValue(item, colIndex, value);
            disposeActiveEditor();
        });

        // Cancel on Escape, commit on focus out
        text.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.ESC) {
                disposeActiveEditor();
            }
        });

        text.addListener(SWT.FocusOut, e -> {
            String value = text.getText();
            if (col.getType() == DSColumnType.INTEGER && !isValidInteger(value)) {
                disposeActiveEditor();
                return;
            }
            commitValue(item, colIndex, value);
            disposeActiveEditor();
        });

        tableEditor.setEditor(text, item, colIndex);
        activeEditor = text;
    }

    /**
     * Toggle checkbox value.
     */
    private void toggleCheckbox(TableItem item, int colIndex) {
        @SuppressWarnings("unchecked")
        T dataItem = (T) item.getData();
        DSColumn col = columns.get(colIndex);
        Object currentValue = model.getValue(dataItem, col.getId());
        boolean newValue = !Boolean.TRUE.equals(currentValue);

        model.setValue(dataItem, col.getId(), newValue);
        item.setText(colIndex, newValue ? "\u2611" : "\u2610");
    }

    /**
     * Commit a value to the model and update display.
     */
    private void commitValue(TableItem item, int colIndex, Object value) {
        @SuppressWarnings("unchecked")
        T dataItem = (T) item.getData();

        DSColumn col = columns.get(colIndex);
        if (col.getType() == DSColumnType.INTEGER) {
            try {
                value = Integer.parseInt(value.toString());
            } catch (NumberFormatException e) {
                return;
            }
        }

        model.setValue(dataItem, col.getId(), value);
        item.setText(colIndex, value.toString());
    }

    /**
     * Dispose the active editor if any.
     */
    private void disposeActiveEditor() {
        if (activeEditor != null && !activeEditor.isDisposed()) {
            activeEditor.dispose();
        }
        activeEditor = null;
    }

    /**
     * Handle header click for sorting.
     */
    private void handleHeaderClick(TableColumn tc) {
        int colIndex = -1;
        TableColumn[] tableColumns = table.getColumns();
        for (int i = 0; i < tableColumns.length; i++) {
            if (tableColumns[i] == tc) {
                colIndex = i;
                break;
            }
        }

        if (colIndex < 0) return;

        if (sortColumnIndex == colIndex) {
            sortAscending = !sortAscending;
        } else {
            sortColumnIndex = colIndex;
            sortAscending = true;
        }

        updateSortIndicators();
        refresh();
    }

    /**
     * Update sort indicators in column headers.
     */
    private void updateSortIndicators() {
        TableColumn[] tableColumns = table.getColumns();
        for (int i = 0; i < tableColumns.length; i++) {
            TableColumn tc = tableColumns[i];
            DSColumn col = columns.get(i);
            String name = col.getName();

            if (i == sortColumnIndex) {
                tc.setText(name + (sortAscending ? " \u25B2" : " \u25BC"));
            } else {
                tc.setText(name);
            }
        }
    }

    /**
     * Sort items by the current sort column.
     */
    private void sortItems(List<T> items) {
        DSColumn col = columns.get(sortColumnIndex);
        Comparator<Object> customComp = col.getComparator();

        items.sort((a, b) -> {
            Object va = model.getValue(a, col.getId());
            Object vb = model.getValue(b, col.getId());

            int result;
            if (customComp != null) {
                result = customComp.compare(va, vb);
            } else {
                result = compareValues(va, vb);
            }

            return sortAscending ? result : -result;
        });
    }

    /**
     * Default comparison for values.
     */
    @SuppressWarnings("unchecked")
    private int compareValues(Object a, Object b) {
        if (a == null && b == null) return 0;
        if (a == null) return -1;
        if (b == null) return 1;

        if (a instanceof Comparable && b instanceof Comparable) {
            return ((Comparable<Object>) a).compareTo(b);
        }

        return a.toString().compareToIgnoreCase(b.toString());
    }

    /**
     * Check if string is a valid integer.
     */
    private boolean isValidInteger(String s) {
        try {
            Integer.parseInt(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Append a single row without rebuilding the table.
     */
    public void addRow(T row) {
        TableItem tableItem = new TableItem(table, SWT.NONE);
        tableItem.setData(row);
        updateTableItem(tableItem, row);
    }

    /**
     * Find the grab-extra-space column and attach resize listeners.
     */
    private void setupGrabColumn() {
        grabColumnIndex = -1;
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).isGrabExtraSpace()) {
                grabColumnIndex = i;
                break;
            }
        }

        if (grabColumnIndex < 0) return;

        // Re-layout when the inner table resizes (after FillLayout runs)
        table.addListener(SWT.Resize, this::handleGrabColumnResize);

        // Re-layout when any non-grab column is resized (user dragging column border)
        TableColumn[] tableColumns = table.getColumns();
        for (int i = 0; i < tableColumns.length; i++) {
            if (i != grabColumnIndex) {
                tableColumns[i].addListener(SWT.Resize, this::handleGrabColumnResize);
            }
        }
    }

    private void handleGrabColumnResize(Event e) {
        adjustGrabColumn();
    }

    /**
     * Resize the grab column to fill remaining space.
     */
    private void adjustGrabColumn() {
        if (grabColumnIndex < 0) return;
        TableColumn[] tableColumns = table.getColumns();
        if (grabColumnIndex >= tableColumns.length) return;

        int tableWidth = table.getClientArea().width;
        int usedWidth = 0;
        for (int i = 0; i < tableColumns.length; i++) {
            if (i != grabColumnIndex) {
                usedWidth += tableColumns[i].getWidth();
            }
        }

        int grabWidth = Math.max(100, tableWidth - usedWidth);
        tableColumns[grabColumnIndex].setWidth(grabWidth);
    }

    /**
     * Get the underlying SWT Table (for layout purposes).
     */
    public Table getTable() {
        return table;
    }

    /**
     * Get the current selection.
     */
    public T getSelection() {
        TableItem[] selection = table.getSelection();
        if (selection.length == 0) return null;
        @SuppressWarnings("unchecked")
        T item = (T) selection[0].getData();
        return item;
    }
}
