package com.sodol.japp.ui.dstree;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CCombo;
import org.eclipse.swt.custom.TreeEditor;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Custom tree control with typed columns, inline editing, and filtering.
 * Wraps SWT Tree with a cleaner API.
 *
 * @param <T> The type of data objects (tree nodes)
 */
public class DSTree<T> extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Tree tree;
    private final List<DSTreeColumn> columns = new ArrayList<>();
    private DSTreeModel<T> model;
    private Control activeEditor;
    private TreeEditor treeEditor;
    private String filterText = "";
    private Color grayColor;

    private BiConsumer<T, Enum<?>> changeListener;

    public DSTree(Composite parent, int style) {
        super(parent, SWT.NONE);
        setLayout(new FillLayout());

        tree = new Tree(this, style | SWT.FULL_SELECTION);
        tree.setHeaderVisible(true);
        tree.setLinesVisible(true);

        treeEditor = new TreeEditor(tree);
        treeEditor.horizontalAlignment = SWT.LEFT;
        treeEditor.grabHorizontal = true;

        grayColor = getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY);

        // Single click for combo/checkbox editing
        tree.addListener(SWT.MouseDown, this::handleMouseDown);

        // Double click for text editing
        tree.addListener(SWT.MouseDoubleClick, this::handleDoubleClick);

        // Dispose editor on focus out
        tree.addListener(SWT.FocusOut, e -> disposeActiveEditor());
    }

    /**
     * Add a column to the tree.
     */
    public void addColumn(DSTreeColumn col) {
        columns.add(col);
    }

    /**
     * Set callback for value changes.
     */
    public void setChangeListener(BiConsumer<T, Enum<?>> listener) {
        this.changeListener = listener;
    }

    /**
     * Set the data model and populate the tree.
     */
    public void setModel(DSTreeModel<T> model) {
        this.model = model;

        // Create tree columns if not already created
        if (tree.getColumnCount() == 0) {
            for (DSTreeColumn col : columns) {
                TreeColumn tc = new TreeColumn(tree, SWT.NONE);
                tc.setText(col.getName());
                tc.setWidth(col.getWidth());
                tc.setData(col);
            }
        }

        refresh();
    }

    /**
     * Set filter text and refresh display.
     */
    public void setFilter(String filter) {
        this.filterText = filter != null ? filter.toLowerCase().trim() : "";
        refresh();
    }

    /**
     * Refresh the tree from the model.
     */
    public void refresh() {
        if (model == null) return;

        disposeActiveEditor();
        tree.removeAll();

        for (T root : model.getRoots()) {
            if (matchesFilter(root)) {
                createTreeItem(null, root);
            }
        }
    }

    /**
     * Check if node or any descendant matches filter.
     */
    private boolean matchesFilter(T node) {
        return model.matchesFilter(node, filterText);
    }

    /**
     * Create a tree item for a node and its children.
     */
    private void createTreeItem(TreeItem parentItem, T node) {
        TreeItem item;
        if (parentItem == null) {
            item = new TreeItem(tree, SWT.NONE);
        } else {
            item = new TreeItem(parentItem, SWT.NONE);
        }
        item.setData(node);
        updateTreeItem(item, node);

        // Add children
        for (T child : model.getChildren(node)) {
            if (matchesFilter(child)) {
                createTreeItem(item, child);
            }
        }

        // Expand if filter is active
        if (!filterText.isEmpty()) {
            item.setExpanded(true);
        }
    }

    /**
     * Update a single tree item from the model.
     */
    private void updateTreeItem(TreeItem item, T node) {
        for (int i = 0; i < columns.size(); i++) {
            DSTreeColumn col = columns.get(i);

            if (col.getType() == DSTreeColumnType.TREE) {
                item.setText(i, model.getNodeText(node));
            } else if (col.getType() == DSTreeColumnType.CHECKBOX) {
                Object value = model.getValue(node, col.getId());
                item.setText(i, Boolean.TRUE.equals(value) ? "\u2611" : "\u2610");
            } else {
                Object value = model.getValue(node, col.getId());
                item.setText(i, value != null ? value.toString() : "");
            }
        }
    }

    /**
     * Update item styling (e.g., grayed for inherited values).
     */
    public void setItemGrayed(TreeItem item, int columnIndex, boolean grayed) {
        if (grayed) {
            item.setForeground(columnIndex, grayColor);
        } else {
            item.setForeground(columnIndex, null);
        }
    }

    /**
     * Handle mouse down for combo/checkbox editing.
     */
    private void handleMouseDown(Event e) {
        Point pt = new Point(e.x, e.y);
        TreeItem item = tree.getItem(pt);
        if (item == null) return;

        int colIndex = findColumnAt(item, pt);
        if (colIndex < 0 || colIndex >= columns.size()) return;

        DSTreeColumn col = columns.get(colIndex);
        if (!col.isEditable()) return;

        if (col.getType() == DSTreeColumnType.COMBO) {
            createComboEditor(item, colIndex);
        } else if (col.getType() == DSTreeColumnType.CHECKBOX) {
            toggleCheckbox(item, colIndex);
        }
    }

    /**
     * Handle double click for text editing.
     */
    private void handleDoubleClick(Event e) {
        Point pt = new Point(e.x, e.y);
        TreeItem item = tree.getItem(pt);
        if (item == null) return;

        int colIndex = findColumnAt(item, pt);
        if (colIndex < 0 || colIndex >= columns.size()) return;

        DSTreeColumn col = columns.get(colIndex);
        if (!col.isEditable()) return;

        if (col.getType() == DSTreeColumnType.TEXT || col.getType() == DSTreeColumnType.INTEGER) {
            createTextEditor(item, colIndex);
        }
    }

    /**
     * Find which column was clicked.
     */
    private int findColumnAt(TreeItem item, Point pt) {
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
    private void createComboEditor(TreeItem item, int colIndex) {
        disposeActiveEditor();

        DSTreeColumn col = columns.get(colIndex);
        if (col.getComboItems() == null) return;

        CCombo combo = new CCombo(tree, SWT.READ_ONLY);
        combo.setItems(col.getComboItems());
        combo.setText(item.getText(colIndex));
        combo.setFocus();

        // Open dropdown after a brief delay
        getDisplay().asyncExec(() -> {
            if (!combo.isDisposed()) {
                combo.setListVisible(true);
            }
        });

        // Commit on selection
        combo.addListener(SWT.Selection, ev -> {
            commitValue(item, colIndex, combo.getText());
            disposeActiveEditor();
        });

        // Cancel on focus lost
        combo.addListener(SWT.FocusOut, ev -> {
            getDisplay().asyncExec(this::disposeActiveEditor);
        });

        // Cancel on Escape
        combo.addListener(SWT.KeyDown, ev -> {
            if (ev.keyCode == SWT.ESC) {
                disposeActiveEditor();
            }
        });

        treeEditor.setEditor(combo, item, colIndex);
        activeEditor = combo;
    }

    /**
     * Create text editor for text/integer input.
     */
    private void createTextEditor(TreeItem item, int colIndex) {
        disposeActiveEditor();

        DSTreeColumn col = columns.get(colIndex);
        Text text = new Text(tree, SWT.BORDER);
        text.setText(item.getText(colIndex));
        text.selectAll();
        text.setFocus();

        // Commit on Enter
        text.addListener(SWT.DefaultSelection, ev -> {
            String value = text.getText();
            if (col.getType() == DSTreeColumnType.INTEGER && !isValidInteger(value)) {
                disposeActiveEditor();
                return;
            }
            commitValue(item, colIndex, value);
            disposeActiveEditor();
        });

        // Cancel on Escape
        text.addListener(SWT.KeyDown, ev -> {
            if (ev.keyCode == SWT.ESC) {
                disposeActiveEditor();
            }
        });

        // Commit on focus out
        text.addListener(SWT.FocusOut, ev -> {
            String value = text.getText();
            if (col.getType() == DSTreeColumnType.INTEGER && !isValidInteger(value)) {
                disposeActiveEditor();
                return;
            }
            commitValue(item, colIndex, value);
            disposeActiveEditor();
        });

        treeEditor.setEditor(text, item, colIndex);
        activeEditor = text;
    }

    /**
     * Toggle checkbox value.
     */
    private void toggleCheckbox(TreeItem item, int colIndex) {
        @SuppressWarnings("unchecked")
        T node = (T) item.getData();
        DSTreeColumn col = columns.get(colIndex);
        Object currentValue = model.getValue(node, col.getId());
        boolean newValue = !Boolean.TRUE.equals(currentValue);

        model.setValue(node, col.getId(), newValue);
        item.setText(colIndex, newValue ? "\u2611" : "\u2610");

        if (changeListener != null) {
            changeListener.accept(node, col.getId());
        }
    }

    /**
     * Commit a value to the model and update display.
     */
    private void commitValue(TreeItem item, int colIndex, Object value) {
        @SuppressWarnings("unchecked")
        T node = (T) item.getData();

        DSTreeColumn col = columns.get(colIndex);
        if (col.getType() == DSTreeColumnType.INTEGER) {
            try {
                value = Integer.parseInt(value.toString());
            } catch (NumberFormatException e) {
                return;
            }
        }

        model.setValue(node, col.getId(), value);
        item.setText(colIndex, value.toString());

        if (changeListener != null) {
            changeListener.accept(node, col.getId());
        }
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
     * Get the underlying SWT Tree.
     */
    public Tree getTree() {
        return tree;
    }

    /**
     * Get all tree items (for updating styles).
     */
    public void visitAllItems(java.util.function.BiConsumer<TreeItem, T> visitor) {
        visitItems(tree.getItems(), visitor);
    }

    private void visitItems(TreeItem[] items, java.util.function.BiConsumer<TreeItem, T> visitor) {
        for (TreeItem item : items) {
            @SuppressWarnings("unchecked")
            T node = (T) item.getData();
            visitor.accept(item, node);
            visitItems(item.getItems(), visitor);
        }
    }

    /**
     * Expand all nodes.
     */
    public void expandAll() {
        visitAllItems((item, node) -> item.setExpanded(true));
    }

    /**
     * Collapse all nodes.
     */
    public void collapseAll() {
        visitAllItems((item, node) -> item.setExpanded(false));
    }
}
