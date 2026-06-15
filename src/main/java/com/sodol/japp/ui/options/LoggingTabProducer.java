package com.sodol.japp.ui.options;

import com.sodol.japp.core.DS_LoggingLevel;
import com.sodol.japp.core.LoggingClassLevelsRowCfg;
import com.sodol.japp.core.LoggingCfg;
import com.sodol.japp.ui.dstree.DSTree;
import com.sodol.japp.ui.dstree.DSTreeColumn;
import com.sodol.japp.ui.dstree.DSTreeColumnType;
import com.sodol.japp.ui.dstree.DSTreeModel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.*;
import java.util.function.Supplier;

/**
 * Tab producer for logging configuration.
 * Shows default logging level and per-class/package level tree.
 */
public class LoggingTabProducer implements OptionsDlgTabProducer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final LoggingCfg loggingCfg;
    private final Map<String, LoggingClassLevelsRowCfg> loggingClassLevels;
    private final Supplier<List<String>> appClassesSupplier;

    // Pending changes (applied on OK)
    private DS_LoggingLevel pendingDefaultLevel;
    private final Map<String, DS_LoggingLevel> pendingChanges = new HashMap<>();

    // UI components
    private Combo defaultLevelCombo;
    private DSTree<LoggingTreeNode> tree;
    private Text filterText;
    private Text searchText;
    private LoggingTreeNode rootNode;

    // Optional initial filter (set before opening dialog, cleared after use)
    private String initialFilter;

    // Column IDs
    private enum Col { NAME, LEVEL, EFFECTIVE }

    public LoggingTabProducer(LoggingCfg loggingCfg,
                               Map<String, LoggingClassLevelsRowCfg> loggingClassLevels,
                               Supplier<List<String>> appClassesSupplier) {
        this.loggingCfg = loggingCfg;
        this.loggingClassLevels = loggingClassLevels;
        this.appClassesSupplier = appClassesSupplier;
    }

    /**
     * Set an initial filter to pre-populate the filter field when the dialog opens.
     * Consumed on next dialog open, then cleared.
     */
    public void setInitialFilter(String filter) {
        this.initialFilter = filter;
    }

    @Override
    public String getOptionsDlgTabName() {
        return "Logging";
    }

    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        // Reset pending changes
        pendingDefaultLevel = loggingCfg.getLoggingLevel();
        pendingChanges.clear();

        // Change layout to single column
        parent.setLayout(new GridLayout(1, false));

        // Default level row
        Composite defaultRow = new Composite(parent, SWT.NONE);
        defaultRow.setLayout(new GridLayout(2, false));
        defaultRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label defaultLabel = new Label(defaultRow, SWT.NONE);
        defaultLabel.setText("Default Logging Level:");

        defaultLevelCombo = new Combo(defaultRow, SWT.DROP_DOWN | SWT.READ_ONLY);
        for (DS_LoggingLevel level : DS_LoggingLevel.values()) {
            if (level != DS_LoggingLevel.DEFAULT) {
                defaultLevelCombo.add(level.name());
            }
        }
        defaultLevelCombo.setText(pendingDefaultLevel.name());
        defaultLevelCombo.addListener(SWT.Selection, e -> {
            pendingDefaultLevel = DS_LoggingLevel.valueOf(defaultLevelCombo.getText());
            updateEffectiveLevels();
        });

        // Separator
        Label sep = new Label(parent, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Filter row
        Composite filterRow = new Composite(parent, SWT.NONE);
        filterRow.setLayout(new GridLayout(2, false));
        filterRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label filterLabel = new Label(filterRow, SWT.NONE);
        filterLabel.setText("Filter:");

        filterText = new Text(filterRow, SWT.BORDER | SWT.SEARCH | SWT.ICON_SEARCH | SWT.ICON_CANCEL);
        filterText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        filterText.addListener(SWT.Modify, e -> {
            tree.setFilter(filterText.getText());
            updateEffectiveLevels();
        });

        // Search row: jump the selection to the next matching node (unlike Filter, which hides).
        Composite searchRow = new Composite(parent, SWT.NONE);
        searchRow.setLayout(new GridLayout(3, false));
        searchRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label searchLabel = new Label(searchRow, SWT.NONE);
        searchLabel.setText("Find class:");

        searchText = new Text(searchRow, SWT.BORDER | SWT.SEARCH | SWT.ICON_SEARCH | SWT.ICON_CANCEL);
        searchText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        searchText.addListener(SWT.DefaultSelection, e -> findNext()); // Enter

        Button findNextButton = new Button(searchRow, SWT.PUSH);
        findNextButton.setText("Find Next");
        findNextButton.addListener(SWT.Selection, e -> findNext());

        // Build tree data
        buildTreeData();

        // Create tree
        tree = new DSTree<>(parent, SWT.BORDER | SWT.FULL_SELECTION);
        tree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        String[] levelItems = Arrays.stream(DS_LoggingLevel.values())
                .map(Enum::name)
                .toArray(String[]::new);

        tree.addColumn(new DSTreeColumn(Col.NAME, "Package/Class", DSTreeColumnType.TREE, 300).editable(false));
        tree.addColumn(new DSTreeColumn(Col.LEVEL, "Level", DSTreeColumnType.COMBO, 100).comboItems(levelItems));
        tree.addColumn(new DSTreeColumn(Col.EFFECTIVE, "Effective", DSTreeColumnType.TEXT, 100).editable(false));

        tree.setModel(new LoggingTreeModel());
        tree.setChangeListener(this::onLevelChanged);

        updateEffectiveLevels();

        // Apply initial filter if set, then clear it
        if (initialFilter != null && !initialFilter.isEmpty()) {
            filterText.setText(initialFilter);
            initialFilter = null;
        }

        // Return CfgUI that applies pending changes
        return new CfgUI(parent) {
            @Override
            public void apply() {
                // Update default level
                loggingCfg.setLoggingLevel(pendingDefaultLevel);

                // Apply pending changes (direct map access)
                for (Map.Entry<String, DS_LoggingLevel> entry : pendingChanges.entrySet()) {
                    String path = entry.getKey();
                    DS_LoggingLevel level = entry.getValue();

                    if (level == DS_LoggingLevel.DEFAULT) {
                        loggingClassLevels.remove(path);
                    } else {
                        LoggingClassLevelsRowCfg row = loggingClassLevels.get(path);
                        if (row == null) {
                            row = new LoggingClassLevelsRowCfg(path, level);
                            loggingClassLevels.put(path, row);
                        } else {
                            row.setLoggingLevel(level);
                        }
                    }
                }

                log.info("Logging config updated: default={}, {} class-level changes",
                        pendingDefaultLevel, pendingChanges.size());
            }
        };
    }

    /**
     * Build tree structure from class names.
     */
    private void buildTreeData() {
        rootNode = new LoggingTreeNode("", "");

        List<String> classes = appClassesSupplier.get();
        if (classes == null) classes = Collections.emptyList();

        for (String className : classes) {
            String[] parts = className.split("\\.");
            LoggingTreeNode current = rootNode;
            StringBuilder pathBuilder = new StringBuilder();

            for (int i = 0; i < parts.length; i++) {
                if (pathBuilder.length() > 0) pathBuilder.append(".");
                pathBuilder.append(parts[i]);

                String part = parts[i];
                String fullPath = pathBuilder.toString();
                boolean isClass = (i == parts.length - 1);

                LoggingTreeNode child = current.findChild(part);
                if (child == null) {
                    child = new LoggingTreeNode(part, fullPath);
                    child.isClass = isClass;
                    child.parent = current;
                    current.children.add(child);
                }
                current = child;
            }
        }

        // Sort children at each level
        sortChildren(rootNode);
    }

    private void sortChildren(LoggingTreeNode node) {
        node.children.sort(Comparator.comparing((LoggingTreeNode n) -> n.name));
        for (LoggingTreeNode child : node.children) {
            sortChildren(child);
        }
    }

    /**
     * Called when user changes a level in the tree.
     */
    private void onLevelChanged(LoggingTreeNode node, Enum<?> columnId) {
        if (columnId == Col.LEVEL) {
            DS_LoggingLevel newLevel = DS_LoggingLevel.valueOf(node.level);
            // Always record the choice, including DEFAULT. apply() relies on a pending
            // DEFAULT to remove an existing override from loggingClassLevels; and keeping
            // the key present stops getValue()'s lazy re-init from snapping the combo back.
            pendingChanges.put(node.fullPath, newLevel);
            updateEffectiveLevels();
        }
    }

    /**
     * Select and reveal the next tree node whose full path contains the search term
     * (case-insensitive). Scans in visual order from after the current selection and wraps
     * around; beeps when nothing matches. Repeated calls advance through successive matches
     * because the selection is the anchor.
     */
    private void findNext() {
        String term = searchText.getText().trim().toLowerCase();
        if (term.isEmpty()) return;

        Tree swt = tree.getTree();
        List<TreeItem> items = new ArrayList<>();
        tree.visitAllItems((item, node) -> items.add(item));
        if (items.isEmpty()) return;

        int start = 0;
        TreeItem[] selection = swt.getSelection();
        if (selection.length > 0) {
            int idx = items.indexOf(selection[0]);
            if (idx >= 0) start = idx + 1;
        }

        int count = items.size();
        for (int offset = 0; offset < count; offset++) {
            TreeItem item = items.get((start + offset) % count);
            LoggingTreeNode node = (LoggingTreeNode) item.getData();
            if (node != null && node.fullPath.toLowerCase().contains(term)) {
                swt.setSelection(item);
                swt.showItem(item);
                return;
            }
        }

        swt.getDisplay().beep();
    }

    /**
     * Update effective level display for all nodes.
     */
    private void updateEffectiveLevels() {
        tree.visitAllItems((item, node) -> {
            DS_LoggingLevel effective = computeEffectiveLevel(node);
            node.effectiveLevel = effective.name();
            item.setText(2, node.effectiveLevel);

            // Gray out if inherited
            boolean inherited = node.level.equals("DEFAULT");
            tree.setItemGrayed(item, 2, inherited);
        });
    }

    /**
     * Compute effective level by walking up the tree.
     */
    private DS_LoggingLevel computeEffectiveLevel(LoggingTreeNode node) {
        // Check pending changes first
        DS_LoggingLevel level = pendingChanges.get(node.fullPath);
        if (level != null && level != DS_LoggingLevel.DEFAULT) {
            return level;
        }

        // Check original config (direct map access)
        LoggingClassLevelsRowCfg row = loggingClassLevels.get(node.fullPath);
        if (row != null && row.getLoggingLevel() != DS_LoggingLevel.DEFAULT) {
            // But may be overridden by pending change to DEFAULT
            if (!pendingChanges.containsKey(node.fullPath)) {
                return row.getLoggingLevel();
            }
        }

        // Walk up to parent
        if (node.parent != null && !node.parent.fullPath.isEmpty()) {
            return computeEffectiveLevel(node.parent);
        }

        // Root level
        return pendingDefaultLevel;
    }

    /**
     * Get the configured level for a node (from pending or original).
     */
    private String getConfiguredLevel(LoggingTreeNode node) {
        // Check pending changes
        if (pendingChanges.containsKey(node.fullPath)) {
            DS_LoggingLevel level = pendingChanges.get(node.fullPath);
            return level != null ? level.name() : "DEFAULT";
        }

        // Check original config (direct map access)
        LoggingClassLevelsRowCfg row = loggingClassLevels.get(node.fullPath);
        if (row != null) {
            return row.getLoggingLevel().name();
        }

        return "DEFAULT";
    }

    // =========================================================================
    // Tree node class
    // =========================================================================

    static class LoggingTreeNode {
        String name;
        String fullPath;
        LoggingTreeNode parent;
        List<LoggingTreeNode> children = new ArrayList<>();
        boolean isClass;

        // Current values (for display)
        String level = "DEFAULT";
        String effectiveLevel = "";

        LoggingTreeNode(String name, String fullPath) {
            this.name = name;
            this.fullPath = fullPath;
        }

        LoggingTreeNode findChild(String name) {
            for (LoggingTreeNode child : children) {
                if (child.name.equals(name)) return child;
            }
            return null;
        }
    }

    // =========================================================================
    // Tree model implementation
    // =========================================================================

    private class LoggingTreeModel implements DSTreeModel<LoggingTreeNode> {

        @Override
        public List<LoggingTreeNode> getRoots() {
            return rootNode.children;
        }

        @Override
        public List<LoggingTreeNode> getChildren(LoggingTreeNode parent) {
            return parent.children;
        }

        @Override
        public Object getValue(LoggingTreeNode node, Enum<?> columnId) {
            if (columnId == Col.NAME) {
                return node.name;
            } else if (columnId == Col.LEVEL) {
                // Initialize from config if not set
                if (node.level.equals("DEFAULT") && !pendingChanges.containsKey(node.fullPath)) {
                    node.level = getConfiguredLevel(node);
                }
                return node.level;
            } else if (columnId == Col.EFFECTIVE) {
                return node.effectiveLevel;
            }
            return null;
        }

        @Override
        public void setValue(LoggingTreeNode node, Enum<?> columnId, Object value) {
            if (columnId == Col.LEVEL) {
                node.level = value.toString();
            }
        }

        @Override
        public String getNodeText(LoggingTreeNode node) {
            return node.name;
        }

        @Override
        public boolean matchesFilter(LoggingTreeNode node, String filter) {
            if (filter == null || filter.isEmpty()) return true;
            if (node.fullPath.toLowerCase().contains(filter)) return true;
            for (LoggingTreeNode child : node.children) {
                if (matchesFilter(child, filter)) return true;
            }
            return false;
        }
    }
}
