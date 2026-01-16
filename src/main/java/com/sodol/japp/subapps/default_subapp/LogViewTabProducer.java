package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.DS_LoggingLevel;
import com.sodol.japp.core.LogFrameViewClassLevelRowCfg;
import com.sodol.japp.core.LogFrameViewClassLevelsCfg;
import com.sodol.japp.core.LogFrameViewCfg;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.ui.dstree.DSTree;
import com.sodol.japp.ui.dstree.DSTreeColumn;
import com.sodol.japp.ui.dstree.DSTreeColumnType;
import com.sodol.japp.ui.dstree.DSTreeModel;
import com.sodol.japp.ui.options.CfgEditInfo;
import com.sodol.japp.ui.options.OptionsDlgTabProducer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tab producer for LogFrame view settings.
 * Shows display options (checkboxes), buffer limit, and per-class view level tree.
 */
public class LogViewTabProducer implements OptionsDlgTabProducer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final LogFrame logFrame;

    // Pending changes (applied on OK)
    private boolean pendingShowTimestamp;
    private boolean pendingShowLevel;
    private boolean pendingShowClass;
    private boolean pendingShowMethod;
    private boolean pendingShowLine;
    private boolean pendingUseFullClass;
    private int pendingBufferLimit;
    private final Map<String, DS_LoggingLevel> pendingClassLevels = new HashMap<>();

    // UI components
    private Button showTimestampCheck;
    private Button showLevelCheck;
    private Button showClassCheck;
    private Button showMethodCheck;
    private Button showLineCheck;
    private Button useFullClassCheck;
    private Spinner bufferLimitSpinner;
    private DSTree<ViewLevelTreeNode> tree;
    private Text filterText;
    private ViewLevelTreeNode rootNode;

    // Column IDs
    private enum Col { NAME, LEVEL, EFFECTIVE }

    public LogViewTabProducer(LogFrame logFrame) {
        this.logFrame = logFrame;
    }

    @Override
    public String getTabName() {
        return "Log View";
    }

    @Override
    public DS_Cfg getCfg() {
        return null; // Custom UI
    }

    @Override
    public boolean hasCustomUI() {
        return true;
    }

    @Override
    public void createContent(Composite parent, CfgEditInfo editInfo) {
        // Initialize pending values from current config
        LogFrameViewCfg viewCfg = logFrame.getViewCfg();
        pendingShowTimestamp = viewCfg.isShowTimestamp();
        pendingShowLevel = viewCfg.isShowLevel();
        pendingShowClass = viewCfg.isShowClass();
        pendingShowMethod = viewCfg.isShowMethod();
        pendingShowLine = viewCfg.isShowLine();
        pendingUseFullClass = viewCfg.isUseFullClass();
        pendingBufferLimit = viewCfg.getMaxRecords();
        pendingClassLevels.clear();

        // Change layout to single column
        parent.setLayout(new GridLayout(1, false));

        // Display options group
        Group displayGroup = new Group(parent, SWT.NONE);
        displayGroup.setText("Display Fields");
        displayGroup.setLayout(new GridLayout(3, true));
        displayGroup.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        showTimestampCheck = new Button(displayGroup, SWT.CHECK);
        showTimestampCheck.setText("Timestamp");
        showTimestampCheck.setSelection(pendingShowTimestamp);
        showTimestampCheck.addListener(SWT.Selection, e -> pendingShowTimestamp = showTimestampCheck.getSelection());

        showLevelCheck = new Button(displayGroup, SWT.CHECK);
        showLevelCheck.setText("Level");
        showLevelCheck.setSelection(pendingShowLevel);
        showLevelCheck.addListener(SWT.Selection, e -> pendingShowLevel = showLevelCheck.getSelection());

        showClassCheck = new Button(displayGroup, SWT.CHECK);
        showClassCheck.setText("Class");
        showClassCheck.setSelection(pendingShowClass);
        showClassCheck.addListener(SWT.Selection, e -> pendingShowClass = showClassCheck.getSelection());

        showMethodCheck = new Button(displayGroup, SWT.CHECK);
        showMethodCheck.setText("Method");
        showMethodCheck.setSelection(pendingShowMethod);
        showMethodCheck.addListener(SWT.Selection, e -> pendingShowMethod = showMethodCheck.getSelection());

        showLineCheck = new Button(displayGroup, SWT.CHECK);
        showLineCheck.setText("Line Number");
        showLineCheck.setSelection(pendingShowLine);
        showLineCheck.addListener(SWT.Selection, e -> pendingShowLine = showLineCheck.getSelection());

        useFullClassCheck = new Button(displayGroup, SWT.CHECK);
        useFullClassCheck.setText("Full Class Name");
        useFullClassCheck.setSelection(pendingUseFullClass);
        useFullClassCheck.addListener(SWT.Selection, e -> pendingUseFullClass = useFullClassCheck.getSelection());

        // Buffer limit row
        Composite bufferRow = new Composite(parent, SWT.NONE);
        bufferRow.setLayout(new GridLayout(2, false));
        bufferRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label bufferLabel = new Label(bufferRow, SWT.NONE);
        bufferLabel.setText("Buffer Limit (records):");

        bufferLimitSpinner = new Spinner(bufferRow, SWT.BORDER);
        bufferLimitSpinner.setMinimum(100);
        bufferLimitSpinner.setMaximum(1000000);
        bufferLimitSpinner.setIncrement(1000);
        bufferLimitSpinner.setPageIncrement(10000);
        bufferLimitSpinner.setSelection(pendingBufferLimit);
        bufferLimitSpinner.addListener(SWT.Selection, e -> pendingBufferLimit = bufferLimitSpinner.getSelection());

        // Separator
        Label sep = new Label(parent, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Per-class view levels section
        Label treeLabel = new Label(parent, SWT.NONE);
        treeLabel.setText("Per-Class View Levels (filter what is displayed):");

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

        // Build tree data from logged classes
        buildTreeData();

        // Create tree
        tree = new DSTree<>(parent, SWT.BORDER | SWT.FULL_SELECTION);
        tree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        String[] levelItems = Arrays.stream(DS_LoggingLevel.values())
                .map(Enum::name)
                .toArray(String[]::new);

        tree.addColumn(new DSTreeColumn(Col.NAME, "Package/Class", DSTreeColumnType.TREE, 300).editable(false));
        tree.addColumn(new DSTreeColumn(Col.LEVEL, "View Level", DSTreeColumnType.COMBO, 100).comboItems(levelItems));
        tree.addColumn(new DSTreeColumn(Col.EFFECTIVE, "Effective", DSTreeColumnType.TEXT, 100).editable(false));

        tree.setModel(new ViewLevelTreeModel());
        tree.setChangeListener(this::onLevelChanged);

        updateEffectiveLevels();
    }

    /**
     * Build tree structure from classes that have logged.
     */
    private void buildTreeData() {
        rootNode = new ViewLevelTreeNode("", "");

        // Get classes from the class levels config (classes that have settings)
        LogFrameViewClassLevelsCfg classLevelsCfg = logFrame.getClassLevelsCfg();
        Set<String> classNames = new HashSet<>(classLevelsCfg.getRows().keySet());

        // Also include classes from the app's class list if available
        // For now, we use what's in the config + any classes seen in logs

        for (String className : classNames) {
            addClassToTree(className);
        }

        // Sort children at each level
        sortChildren(rootNode);
    }

    private void addClassToTree(String className) {
        String[] parts = className.split("\\.");
        ViewLevelTreeNode current = rootNode;
        StringBuilder pathBuilder = new StringBuilder();

        for (int i = 0; i < parts.length; i++) {
            if (pathBuilder.length() > 0) pathBuilder.append(".");
            pathBuilder.append(parts[i]);

            String part = parts[i];
            String fullPath = pathBuilder.toString();
            boolean isClass = (i == parts.length - 1);

            ViewLevelTreeNode child = current.findChild(part);
            if (child == null) {
                child = new ViewLevelTreeNode(part, fullPath);
                child.isClass = isClass;
                child.parent = current;
                current.children.add(child);
            }
            current = child;
        }
    }

    private void sortChildren(ViewLevelTreeNode node) {
        node.children.sort(Comparator.comparing((ViewLevelTreeNode n) -> n.name));
        for (ViewLevelTreeNode child : node.children) {
            sortChildren(child);
        }
    }

    /**
     * Called when user changes a level in the tree.
     */
    private void onLevelChanged(ViewLevelTreeNode node, Enum<?> columnId) {
        if (columnId == Col.LEVEL) {
            DS_LoggingLevel newLevel = DS_LoggingLevel.valueOf(node.level);
            if (newLevel == DS_LoggingLevel.DEFAULT) {
                pendingClassLevels.remove(node.fullPath);
            } else {
                pendingClassLevels.put(node.fullPath, newLevel);
            }
            updateEffectiveLevels();
        }
    }

    /**
     * Update effective level display for all nodes.
     */
    private void updateEffectiveLevels() {
        tree.visitAllItems((item, node) -> {
            DS_LoggingLevel effective = computeEffectiveLevel(node);
            node.effectiveLevel = effective == DS_LoggingLevel.DEFAULT ? "TRACE" : effective.name();
            item.setText(2, node.effectiveLevel);

            // Gray out if inherited
            boolean inherited = node.level.equals("DEFAULT");
            tree.setItemGrayed(item, 2, inherited);
        });
    }

    /**
     * Compute effective level by walking up the tree.
     */
    private DS_LoggingLevel computeEffectiveLevel(ViewLevelTreeNode node) {
        // Check pending changes first
        DS_LoggingLevel level = pendingClassLevels.get(node.fullPath);
        if (level != null && level != DS_LoggingLevel.DEFAULT) {
            return level;
        }

        // Check original config
        LogFrameViewClassLevelsCfg classLevelsCfg = logFrame.getClassLevelsCfg();
        LogFrameViewClassLevelRowCfg row = classLevelsCfg.getRows().get(node.fullPath);
        if (row != null && row.getViewLevel() != DS_LoggingLevel.DEFAULT) {
            // But may be overridden by pending change to DEFAULT
            if (!pendingClassLevels.containsKey(node.fullPath)) {
                return row.getViewLevel();
            }
        }

        // Walk up to parent
        if (node.parent != null && !node.parent.fullPath.isEmpty()) {
            return computeEffectiveLevel(node.parent);
        }

        // Root level - show all by default
        return DS_LoggingLevel.DEFAULT;
    }

    /**
     * Get the configured level for a node (from pending or original).
     */
    private String getConfiguredLevel(ViewLevelTreeNode node) {
        // Check pending changes
        if (pendingClassLevels.containsKey(node.fullPath)) {
            DS_LoggingLevel level = pendingClassLevels.get(node.fullPath);
            return level != null ? level.name() : "DEFAULT";
        }

        // Check original config
        LogFrameViewClassLevelsCfg classLevelsCfg = logFrame.getClassLevelsCfg();
        LogFrameViewClassLevelRowCfg row = classLevelsCfg.getRows().get(node.fullPath);
        if (row != null) {
            return row.getViewLevel().name();
        }

        return "DEFAULT";
    }

    @Override
    public void onConfigUpdated() {
        // Build map for LogFrame
        Map<String, DS_LoggingLevel> newLevels = new HashMap<>();

        // Start with existing config
        LogFrameViewClassLevelsCfg classLevelsCfg = logFrame.getClassLevelsCfg();
        for (Map.Entry<String, LogFrameViewClassLevelRowCfg> entry : classLevelsCfg.getRows().entrySet()) {
            newLevels.put(entry.getKey(), entry.getValue().getViewLevel());
        }

        // Apply pending changes
        for (Map.Entry<String, DS_LoggingLevel> entry : pendingClassLevels.entrySet()) {
            if (entry.getValue() == DS_LoggingLevel.DEFAULT) {
                newLevels.remove(entry.getKey());
            } else {
                newLevels.put(entry.getKey(), entry.getValue());
            }
        }

        // Apply to LogFrame
        logFrame.applyViewSettings(
            pendingShowTimestamp,
            pendingShowLevel,
            pendingShowClass,
            pendingShowMethod,
            pendingShowLine,
            pendingUseFullClass,
            pendingBufferLimit
        );
        logFrame.applyClassViewLevels(newLevels);

        log.info("Log view settings updated: {} class-level changes", pendingClassLevels.size());
    }

    // =========================================================================
    // Tree node class
    // =========================================================================

    static class ViewLevelTreeNode {
        String name;
        String fullPath;
        ViewLevelTreeNode parent;
        List<ViewLevelTreeNode> children = new ArrayList<>();
        boolean isClass;

        // Current values (for display)
        String level = "DEFAULT";
        String effectiveLevel = "";

        ViewLevelTreeNode(String name, String fullPath) {
            this.name = name;
            this.fullPath = fullPath;
        }

        ViewLevelTreeNode findChild(String name) {
            for (ViewLevelTreeNode child : children) {
                if (child.name.equals(name)) return child;
            }
            return null;
        }
    }

    // =========================================================================
    // Tree model implementation
    // =========================================================================

    private class ViewLevelTreeModel implements DSTreeModel<ViewLevelTreeNode> {

        @Override
        public List<ViewLevelTreeNode> getRoots() {
            return rootNode.children;
        }

        @Override
        public List<ViewLevelTreeNode> getChildren(ViewLevelTreeNode parent) {
            return parent.children;
        }

        @Override
        public Object getValue(ViewLevelTreeNode node, Enum<?> columnId) {
            if (columnId == Col.NAME) {
                return node.name;
            } else if (columnId == Col.LEVEL) {
                // Initialize from config if not set
                if (node.level.equals("DEFAULT") && !pendingClassLevels.containsKey(node.fullPath)) {
                    node.level = getConfiguredLevel(node);
                }
                return node.level;
            } else if (columnId == Col.EFFECTIVE) {
                return node.effectiveLevel;
            }
            return null;
        }

        @Override
        public void setValue(ViewLevelTreeNode node, Enum<?> columnId, Object value) {
            if (columnId == Col.LEVEL) {
                node.level = value.toString();
            }
        }

        @Override
        public String getNodeText(ViewLevelTreeNode node) {
            return node.name;
        }

        @Override
        public boolean matchesFilter(ViewLevelTreeNode node, String filter) {
            if (filter == null || filter.isEmpty()) return true;
            if (node.fullPath.toLowerCase().contains(filter)) return true;
            for (ViewLevelTreeNode child : node.children) {
                if (matchesFilter(child, filter)) return true;
            }
            return false;
        }
    }
}
