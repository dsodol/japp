package com.sodol.japp.ui.dstree;

import java.util.List;

/**
 * Data model interface for DSTree.
 * Provides hierarchical data binding.
 *
 * @param <T> The type of data objects (tree nodes)
 */
public interface DSTreeModel<T> {

    /**
     * Get root nodes of the tree.
     */
    List<T> getRoots();

    /**
     * Get children of a node.
     * @param parent The parent node
     * @return List of children, empty list if leaf
     */
    List<T> getChildren(T parent);

    /**
     * Check if node has children.
     * @param node The node to check
     * @return true if node can be expanded
     */
    default boolean hasChildren(T node) {
        return !getChildren(node).isEmpty();
    }

    /**
     * Get value for a specific cell.
     * @param node The tree node
     * @param columnId The column id enum
     * @return The cell value
     */
    Object getValue(T node, Enum<?> columnId);

    /**
     * Set value for a specific cell.
     * @param node The tree node
     * @param columnId The column id enum
     * @param value The new value
     */
    void setValue(T node, Enum<?> columnId, Object value);

    /**
     * Get display text for the tree column (node name).
     * @param node The tree node
     * @return Text to display in tree column
     */
    String getNodeText(T node);

    /**
     * Check if node matches filter.
     * @param node The tree node
     * @param filter The filter text (lowercase)
     * @return true if node matches or has matching descendants
     */
    default boolean matchesFilter(T node, String filter) {
        if (filter == null || filter.isEmpty()) {
            return true;
        }
        if (getNodeText(node).toLowerCase().contains(filter)) {
            return true;
        }
        for (T child : getChildren(node)) {
            if (matchesFilter(child, filter)) {
                return true;
            }
        }
        return false;
    }
}
