package com.sodol.dscw.ui;

import ch.qos.logback.classic.Level;
// SQLite settings removed - these classes no longer exist
import com.sodol.dscw.App;
import com.sodol.infra.AppLogger;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Custom-drawn tree for log level configuration.
 * Uses owner-draw (SWT.PaintItem) instead of TreeEditor widgets for performance.
 *
 * Used by both LoggingOptionsDialog (generation levels) and LogViewSettingsDialog (view levels).
 * The settingsPrefix determines which settings keys are used.
 *
 * Features:
 * - Hierarchical package/class display
 * - Level column with dropdown popup (click to select)
 * - Lock column with toggle icon
 * - Inheritance support (children inherit parent level)
 * - Filter/search support
 */
public class LogLevelTree extends Composite {

    /**
     * Record for class log level configuration (inline since sqlite package removed).
     */
    public record ClassLogLevel(String className, String level, boolean explicit, boolean locked) {}
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final App app;

    public App getApp() {
        return app;
    }

    // Log levels
    private static final String[] LOG_LEVEL_NAMES = {"TRACE", "DEBUG", "INFO", "WARN", "ERROR", "OFF"};
    private static final Level[] LOG_LEVELS = {Level.TRACE, Level.DEBUG, Level.INFO, Level.WARN, Level.ERROR, Level.OFF};

    // Tree and columns
    private Tree tree;
    private TreeColumn nameColumn;
    private TreeColumn levelColumn;
    private TreeColumn lockColumn;

    // Settings key prefix (default: "logging." for LoggingOptionsDialog)
    private String settingsPrefix = "logging.";

    // Whether to apply levels to AppLogger on save (only for generation levels)
    private boolean applyToLogger = true;

    // Data model
    private LogTreeNode rootNode;
    private Map<String, LogTreeNode> nodesByPath = new HashMap<>();

    // Colors
    private Color inheritedColor;

    // Current filter
    private String currentFilter = "";

    // Active popup menu (for dismissal)
    private Menu activePopup;

    // =========================================================================
    // Data Model
    // =========================================================================

    /**
     * Node in the package hierarchy tree.
     */
    public static class LogTreeNode {
        String name;              // Simple name ("dscw" or "AppLogger")
        String fullPath;          // Full path ("com.sodol.dscw" or FQN for classes)
        boolean isClass;          // true = leaf (class), false = package
        Level explicitLevel;      // Level set explicitly, or null if inherited
        boolean locked;           // If true, "Set All" skips this node
        Map<String, LogTreeNode> children = new LinkedHashMap<>();
        LogTreeNode parent;
        TreeItem treeItem;        // UI reference

        LogTreeNode(String name, String fullPath, boolean isClass) {
            this.name = name;
            this.fullPath = fullPath;
            this.isClass = isClass;
        }

        /**
         * Get effective level (explicit or inherited from parent).
         */
        public Level getEffectiveLevel() {
            if (explicitLevel != null) return explicitLevel;
            if (parent != null) return parent.getEffectiveLevel();
            return Level.INFO; // Ultimate default
        }

        /**
         * Check if this node's level is inherited (not explicit).
         */
        public boolean isInherited() {
            return explicitLevel == null;
        }

        /**
         * Count classes in this subtree.
         */
        public int countClasses() {
            if (isClass) return 1;
            int count = 0;
            for (LogTreeNode child : children.values()) {
                count += child.countClasses();
            }
            return count;
        }
    }

    // =========================================================================
    // Constructor
    // =========================================================================

    public LogLevelTree(Composite parent, int style, App app) {
        super(parent, SWT.NONE);
        this.app = app;
        setLayout(new FillLayout());

        // Create color
        inheritedColor = new Color(getDisplay(), 128, 128, 128);

        // Create tree
        tree = new Tree(this, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL | style);
        tree.setHeaderVisible(true);

        // Columns
        nameColumn = new TreeColumn(tree, SWT.NONE);
        nameColumn.setText("Package / Class");
        nameColumn.setWidth(350);

        levelColumn = new TreeColumn(tree, SWT.NONE);
        levelColumn.setText("Level");
        levelColumn.setWidth(100);

        lockColumn = new TreeColumn(tree, SWT.CENTER);
        lockColumn.setText("");
        lockColumn.setWidth(30);
        lockColumn.setToolTipText("Lock to preserve during Set All");

        // Owner-draw events
        tree.addListener(SWT.PaintItem, this::onPaintItem);
        tree.addListener(SWT.MouseDown, this::onMouseDown);

        // Dispose listener
        addDisposeListener(e -> {
            if (inheritedColor != null && !inheritedColor.isDisposed()) {
                inheritedColor.dispose();
            }
        });
    }

    // =========================================================================
    // Public API
    // =========================================================================

    /**
     * Set the settings key prefix.
     * Default is "logging." for LoggingOptionsDialog (generation levels).
     * Use "logView." for LogViewSettingsDialog (view levels).
     */
    public void setSettingsPrefix(String prefix) {
        this.settingsPrefix = prefix;
    }

    /**
     * Set whether to apply levels to AppLogger on save.
     * Default is true for generation levels, should be false for view levels.
     */
    public void setApplyToLogger(boolean apply) {
        this.applyToLogger = apply;
    }

    /**
     * Set the list of classes to display.
     * Builds the package hierarchy tree.
     */
    public void setClasses(List<String> classNames) {
        if (classNames == null || classNames.isEmpty()) {
            log.warn("No classes provided");
            return;
        }

        // Create root node
        rootNode = new LogTreeNode("", "", false);
        nodesByPath.clear();
        nodesByPath.put("", rootNode);

        for (String className : classNames) {
            String[] parts = className.split("\\.");
            StringBuilder pathBuilder = new StringBuilder();
            LogTreeNode currentParent = rootNode;

            for (int i = 0; i < parts.length; i++) {
                String part = parts[i];
                boolean isLast = (i == parts.length - 1);

                if (pathBuilder.length() > 0) pathBuilder.append(".");
                pathBuilder.append(part);
                String fullPath = pathBuilder.toString();

                LogTreeNode existing = nodesByPath.get(fullPath);
                if (existing == null) {
                    LogTreeNode node = new LogTreeNode(part, fullPath, isLast);
                    node.parent = currentParent;
                    currentParent.children.put(part, node);
                    nodesByPath.put(fullPath, node);
                    currentParent = node;
                } else {
                    currentParent = existing;
                }
            }
        }

        log.debug("Built tree with {} nodes from {} classes", nodesByPath.size(), classNames.size());
    }

    /**
     * Load class levels from a map of class levels.
     * Settings persistence removed - this is a simplified version.
     */
    public void loadSettings(Map<String, ClassLogLevel> classLevels) {
        for (LogTreeNode node : nodesByPath.values()) {
            if (!node.isClass) continue;

            String className = node.fullPath;
            ClassLogLevel cll = classLevels.get(className);
            if (cll != null) {
                node.explicitLevel = cll.explicit() ? Level.toLevel(cll.level(), null) : null;
                node.locked = cll.locked();
            }
        }

        // Populate tree UI
        populateTree();
    }

    /**
     * Initialize tree with default levels (no persistence).
     */
    public void loadDefaults() {
        // Just populate with current node state (all defaults)
        populateTree();
    }

    /**
     * Get all class levels as ClassLogLevel records.
     * Used by LoggingOptionsDialog to build LoggingSettings for saving,
     * and by LogViewSettingsDialog to build LogViewSettings for saving.
     */
    public List<ClassLogLevel> getClassLevels() {
        List<ClassLogLevel> result = new ArrayList<>();
        for (LogTreeNode node : nodesByPath.values()) {
            if (!node.isClass) continue;

            Level effectiveLevel = node.getEffectiveLevel();
            boolean explicit = node.explicitLevel != null;
            result.add(new ClassLogLevel(
                node.fullPath,
                effectiveLevel.toString(),
                explicit,
                node.locked
            ));
        }
        return result;
    }

    /**
     * Set all unlocked classes to the specified level.
     */
    public void setAllLevels(Level level) {
        int count = 0;
        for (LogTreeNode node : nodesByPath.values()) {
            if (node.isClass && !node.locked) {
                node.explicitLevel = level;
                count++;
            }
        }
        tree.redraw();
        log.debug("Set {} unlocked classes to {}", count, level);
    }

    /**
     * Get the effective level for a class.
     * Used by LogFrame for per-class view filtering.
     */
    public Level getClassLevel(String className) {
        LogTreeNode node = nodesByPath.get(className);
        if (node == null) {
            return Level.TRACE; // Unknown class - show everything
        }
        return node.getEffectiveLevel();
    }

    /**
     * Check if a class is locked.
     */
    public boolean isClassLocked(String className) {
        LogTreeNode node = nodesByPath.get(className);
        return node != null && node.locked;
    }

    /**
     * Filter the tree to show only matching nodes.
     */
    public void setFilter(String filter) {
        this.currentFilter = filter == null ? "" : filter.toLowerCase().trim();
        populateTree();
    }

    /**
     * Set enabled state for the tree.
     */
    public void setTreeEnabled(boolean enabled) {
        tree.setEnabled(enabled);
    }

    /**
     * Select a class by its simple name (extracted from log line).
     * If exactly one class matches, it is selected and scrolled into view.
     * If multiple classes match, the filter is set to show all matches.
     * If no match is found, nothing happens.
     *
     * @param simpleName the simple class name (e.g., "LogFrame", not "com.sodol.dscw.LogFrame")
     */
    public void selectBySimpleName(String simpleName) {
        if (simpleName == null || simpleName.isBlank()) return;

        // Find all FQCNs that end with ".simpleName" or equal simpleName
        String suffix = "." + simpleName;
        List<LogTreeNode> matches = new ArrayList<>();
        for (Map.Entry<String, LogTreeNode> entry : nodesByPath.entrySet()) {
            LogTreeNode node = entry.getValue();
            if (!node.isClass) continue;
            String fqcn = entry.getKey();
            if (fqcn.equals(simpleName) || fqcn.endsWith(suffix)) {
                matches.add(node);
            }
        }

        if (matches.isEmpty()) {
            log.debug("No class found matching simple name: {}", simpleName);
            return;
        }

        if (matches.size() == 1) {
            // Single match: select and scroll into view
            LogTreeNode node = matches.get(0);
            if (node.treeItem != null && !node.treeItem.isDisposed()) {
                // Expand all parent nodes
                expandParents(node.treeItem);
                // Select and show
                tree.setSelection(node.treeItem);
                tree.showItem(node.treeItem);
                log.debug("Selected class: {}", node.fullPath);
            }
        } else {
            // Multiple matches: use filter to show all
            setFilter(simpleName);
            log.debug("Multiple classes match '{}', showing {} matches via filter", simpleName, matches.size());
        }
    }

    /**
     * Expand all parent tree items to make the given item visible.
     */
    private void expandParents(TreeItem item) {
        TreeItem parent = item.getParentItem();
        while (parent != null) {
            parent.setExpanded(true);
            parent = parent.getParentItem();
        }
    }

    // =========================================================================
    // Tree Population
    // =========================================================================

    private void populateTree() {
        if (rootNode == null) return;

        tree.removeAll();

        if (currentFilter.isEmpty()) {
            // Show all
            for (LogTreeNode child : rootNode.children.values()) {
                populateTreeNode(child, null);
            }
            // Expand top levels
            for (TreeItem item : tree.getItems()) {
                item.setExpanded(true);
                for (TreeItem child : item.getItems()) {
                    child.setExpanded(true);
                }
            }
        } else {
            // Show filtered
            for (LogTreeNode child : rootNode.children.values()) {
                populateFilteredNode(child, null);
            }
            expandAll(tree.getItems());
        }
    }

    private void populateTreeNode(LogTreeNode node, TreeItem parentItem) {
        TreeItem item;
        if (parentItem == null) {
            item = new TreeItem(tree, SWT.NONE);
        } else {
            item = new TreeItem(parentItem, SWT.NONE);
        }
        node.treeItem = item;
        item.setData(node);

        // Set text
        String displayText = node.name;
        if (!node.isClass) {
            int classCount = node.countClasses();
            displayText += " (" + classCount + " class" + (classCount != 1 ? "es" : "") + ")";
        }
        item.setText(0, displayText);

        // Recurse for children (packages first, then classes)
        List<LogTreeNode> packages = new ArrayList<>();
        List<LogTreeNode> classNodes = new ArrayList<>();
        for (LogTreeNode child : node.children.values()) {
            if (child.isClass) {
                classNodes.add(child);
            } else {
                packages.add(child);
            }
        }
        packages.sort(Comparator.comparing(n -> n.name));
        classNodes.sort(Comparator.comparing(n -> n.name));

        for (LogTreeNode pkg : packages) {
            populateTreeNode(pkg, item);
        }
        for (LogTreeNode cls : classNodes) {
            populateTreeNode(cls, item);
        }
    }

    private boolean populateFilteredNode(LogTreeNode node, TreeItem parentItem) {
        boolean matches = node.fullPath.toLowerCase().contains(currentFilter);
        boolean hasMatchingDescendant = false;

        List<LogTreeNode> matchingChildren = new ArrayList<>();
        for (LogTreeNode child : node.children.values()) {
            if (nodeMatchesFilter(child)) {
                matchingChildren.add(child);
                hasMatchingDescendant = true;
            }
        }

        if (!matches && !hasMatchingDescendant) {
            return false;
        }

        TreeItem item;
        if (parentItem == null) {
            item = new TreeItem(tree, SWT.NONE);
        } else {
            item = new TreeItem(parentItem, SWT.NONE);
        }
        node.treeItem = item;
        item.setData(node);

        String displayText = node.name;
        if (!node.isClass) {
            int classCount = node.countClasses();
            displayText += " (" + classCount + " class" + (classCount != 1 ? "es" : "") + ")";
        }
        item.setText(0, displayText);

        for (LogTreeNode child : matchingChildren) {
            populateFilteredNode(child, item);
        }

        return true;
    }

    private boolean nodeMatchesFilter(LogTreeNode node) {
        if (node.fullPath.toLowerCase().contains(currentFilter)) return true;
        for (LogTreeNode child : node.children.values()) {
            if (nodeMatchesFilter(child)) return true;
        }
        return false;
    }

    private void expandAll(TreeItem[] items) {
        for (TreeItem item : items) {
            item.setExpanded(true);
            expandAll(item.getItems());
        }
    }

    // =========================================================================
    // Owner-Draw Handlers
    // =========================================================================

    private void onPaintItem(Event e) {
        TreeItem item = (TreeItem) e.item;
        LogTreeNode node = (LogTreeNode) item.getData();
        if (node == null) return;

        GC gc = e.gc;

        if (e.index == 1) { // Level column - draw as combobox
            int padding = 2;
            int arrowWidth = 18;

            int x = e.x + padding;
            int y = e.y + padding;
            int w = e.width - (padding * 2) - 1;
            int h = e.height - (padding * 2) - 1;

            // Background
            Color bgColor = getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND);
            gc.setBackground(bgColor);
            gc.fillRectangle(x, y, w, h);

            // Border
            Color borderColor = getDisplay().getSystemColor(SWT.COLOR_WIDGET_NORMAL_SHADOW);
            gc.setForeground(borderColor);
            gc.drawRectangle(x, y, w, h);

            // Separator before arrow
            int sepX = x + w - arrowWidth;
            gc.drawLine(sepX, y + 1, sepX, y + h - 1);

            // Text
            String text = node.isInherited()
                ? "(inherited)"
                : node.getEffectiveLevel().toString();
            Color textColor = node.isInherited()
                ? inheritedColor
                : getDisplay().getSystemColor(SWT.COLOR_LIST_FOREGROUND);
            gc.setForeground(textColor);
            gc.drawString(text, x + 4, y + 2, true);

            // Arrow (centered in button area)
            gc.setForeground(getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
            int arrowX = sepX + (arrowWidth / 2) - 3;
            gc.drawString("\u25BC", arrowX, y + 2, true);
        }
        else if (e.index == 2 && node.isClass && node.locked) { // Lock column
            Image lockIcon = this.getApp().getIconCache().get(IconCache.LOCK, 16);
            if (lockIcon != null) {
                gc.drawImage(lockIcon, e.x + 6, e.y + 2);
            } else {
                gc.drawString("\uD83D\uDD12", e.x + 4, e.y + 2, true);
            }
        }
    }

    private void onMouseDown(Event e) {
        // Right-click closes any open popup
        if (e.button == 3) {
            closeActivePopup();
            return;
        }

        TreeItem item = tree.getItem(new Point(e.x, e.y));
        if (item == null) {
            closeActivePopup();
            return;
        }

        LogTreeNode node = (LogTreeNode) item.getData();
        if (node == null) {
            closeActivePopup();
            return;
        }

        int column = getColumnAtX(e.x);

        if (column == 1) {
            // Level column - show popup menu
            showLevelPopup(node, e.x, e.y);
        }
        else if (column == 2 && node.isClass) {
            // Lock column - toggle
            closeActivePopup();
            node.locked = !node.locked;
            tree.redraw();
        }
        else {
            closeActivePopup();
        }
    }

    private void closeActivePopup() {
        if (activePopup != null && !activePopup.isDisposed()) {
            activePopup.setVisible(false);
            activePopup.dispose();
            activePopup = null;
        }
    }

    private int getColumnAtX(int x) {
        int cumWidth = 0;
        for (int i = 0; i < tree.getColumnCount(); i++) {
            cumWidth += tree.getColumn(i).getWidth();
            if (x < cumWidth) return i;
        }
        return -1;
    }

    // =========================================================================
    // Level Popup Menu
    // =========================================================================

    private void showLevelPopup(LogTreeNode node, int x, int y) {
        // Close any existing popup first
        closeActivePopup();

        Menu popup = new Menu(tree);
        activePopup = popup;

        // Clear reference when menu hides
        popup.addListener(SWT.Hide, ev -> {
            if (activePopup == popup) {
                activePopup = null;
            }
        });

        // Add "(inherited)" option if has parent
        if (node.parent != null && node.parent != rootNode) {
            MenuItem inheritedItem = new MenuItem(popup, SWT.PUSH);
            inheritedItem.setText("(inherited)");
            if (node.isInherited()) {
                inheritedItem.setEnabled(false);
            }
            inheritedItem.addListener(SWT.Selection, ev -> {
                node.explicitLevel = null;
                tree.redraw();
            });
            new MenuItem(popup, SWT.SEPARATOR);
        }

        // Add level options
        for (int i = 0; i < LOG_LEVEL_NAMES.length; i++) {
            final Level level = LOG_LEVELS[i];
            MenuItem levelItem = new MenuItem(popup, SWT.PUSH);
            levelItem.setText(LOG_LEVEL_NAMES[i]);
            // Disable if already selected explicitly
            if (!node.isInherited() && level.equals(node.explicitLevel)) {
                levelItem.setEnabled(false);
            }
            levelItem.addListener(SWT.Selection, ev -> {
                node.explicitLevel = level;
                tree.redraw();
            });
        }

        // Position below the clicked cell
        Point pt = tree.toDisplay(x, y + 16);
        popup.setLocation(pt);
        popup.setVisible(true);
    }
}
