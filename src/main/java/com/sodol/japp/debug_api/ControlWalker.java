package com.sodol.japp.debug_api;

import com.sodol.japp.core.App;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;

/**
 * Control walking utilities for Debug API.
 * Provides methods to enumerate SWT controls as flat lists or tree structures.
 */
public class ControlWalker {

    // ========== Control Info Builders ==========

    /**
     * Build standard control info map with bounds and center point.
     */
    public static java.util.Map<String, Object> buildControlInfo(
            String type, String text, int x, int y, int width, int height) {

        var info = new java.util.LinkedHashMap<String, Object>();
        info.put("type", type);
        if (text != null && !text.isEmpty()) {
            info.put("text", text);
        }
        info.put("x", x);
        info.put("y", y);
        info.put("width", width);
        info.put("height", height);
        info.put("centerX", x + width / 2);
        info.put("centerY", y + height / 2);
        return info;
    }

    /**
     * Build standard control info map from a Rectangle.
     */
    public static java.util.Map<String, Object> buildControlInfo(String type, String text, Rectangle bounds) {
        return buildControlInfo(type, text, bounds.x, bounds.y, bounds.width, bounds.height);
    }

    /**
     * Build control info from item bounds with screen position conversion.
     * Normalizes SWT logical coordinates to Debug API standard.
     */
    public static java.util.Map<String, Object> buildItemInfo(
            App app, String type, String text, Control parent, Rectangle bounds) {

        Point screenPos = parent.toDisplay(bounds.x, bounds.y);
        Rectangle physical = MouseHelpers.normalize(app, screenPos, bounds);
        return buildControlInfo(type, text, physical.x, physical.y, physical.width, physical.height);
    }

    /**
     * Get text from a control if it has a getText() method.
     */
    public static String getControlText(Control control) {
        if (control instanceof Button) {
            return ((Button) control).getText();
        } else if (control instanceof Label) {
            return ((Label) control).getText();
        } else if (control instanceof Text) {
            return ((Text) control).getText();
        } else if (control instanceof Combo) {
            return ((Combo) control).getText();
        }
        return null;
    }

    // ========== Control Walking (Flat List) ==========

    /**
     * Recursively walk all controls in a composite and collect their info.
     * Must be called from display thread.
     */
    public static void walkControls(App app, Composite parent, java.util.List<java.util.Map<String, Object>> results) {
        for (Control control : parent.getChildren()) {
            if (control.isDisposed() || !control.isVisible()) {
                continue;
            }

            Point screenPos = control.toDisplay(0, 0);
            Rectangle physical = MouseHelpers.normalize(app, screenPos, control.getBounds());
            results.add(buildControlInfo(control.getClass().getSimpleName(), getControlText(control), physical));

            if (control instanceof CTabFolder folder) {
                // For CTabFolder, only walk the selected tab's content, not all tabs
                walkCTabItems(app, folder, results);
                CTabItem selected = folder.getSelection();
                if (selected != null && selected.getControl() != null) {
                    Control tabContent = selected.getControl();
                    if (!tabContent.isDisposed() && tabContent.isVisible()) {
                        walkControls(app, (Composite) tabContent, results);
                    }
                }
            } else if (control instanceof TabFolder folder) {
                walkTabItems(app, folder, results);
                int selIndex = folder.getSelectionIndex();
                if (selIndex >= 0) {
                    TabItem selected = folder.getItem(selIndex);
                    if (selected.getControl() != null) {
                        Control tabContent = selected.getControl();
                        if (!tabContent.isDisposed() && tabContent.isVisible() && tabContent instanceof Composite) {
                            walkControls(app, (Composite) tabContent, results);
                        }
                    }
                }
            } else if (control instanceof Composite) {
                walkControls(app, (Composite) control, results);
            }

            if (control instanceof Table) {
                walkTableItems(app, (Table) control, results);
            } else if (control instanceof Tree) {
                walkTreeItems(app, (Tree) control, results);
            } else if (control instanceof ToolBar) {
                walkToolItems(app, (ToolBar) control, results);
            }
        }
    }

    public static void walkCTabItems(App app, CTabFolder folder, java.util.List<java.util.Map<String, Object>> results) {
        for (CTabItem item : folder.getItems()) {
            results.add(buildItemInfo(app, "CTabItem", item.getText(), folder, item.getBounds()));
        }
    }

    public static void walkTabItems(App app, TabFolder folder, java.util.List<java.util.Map<String, Object>> results) {
        for (TabItem item : folder.getItems()) {
            results.add(buildItemInfo(app, "TabItem", item.getText(), folder, item.getBounds()));
        }
    }

    public static void walkTableItems(App app, Table table, java.util.List<java.util.Map<String, Object>> results) {
        for (int i = 0; i < table.getItemCount(); i++) {
            TableItem item = table.getItem(i);
            var info = buildItemInfo(app, "TableItem", item.getText(), table, item.getBounds());
            info.put("index", i);
            results.add(info);
        }
    }

    public static void walkTreeItems(App app, Tree tree, java.util.List<java.util.Map<String, Object>> results) {
        walkTreeItemsRecursive(app, tree, tree.getItems(), results);
    }

    private static void walkTreeItemsRecursive(App app, Tree tree, TreeItem[] items, java.util.List<java.util.Map<String, Object>> results) {
        for (TreeItem item : items) {
            var info = buildItemInfo(app, "TreeItem", item.getText(), tree, item.getBounds());
            info.put("expanded", item.getExpanded());
            results.add(info);
            if (item.getExpanded()) {
                walkTreeItemsRecursive(app, tree, item.getItems(), results);
            }
        }
    }

    public static void walkToolItems(App app, ToolBar toolbar, java.util.List<java.util.Map<String, Object>> results) {
        for (ToolItem item : toolbar.getItems()) {
            results.add(buildItemInfo(app, "ToolItem", item.getText(), toolbar, item.getBounds()));
        }
    }

    // ========== Control Walking (Tree) ==========

    /**
     * Build a tree representation of controls starting from root.
     * Must be called from display thread.
     */
    public static java.util.Map<String, Object> walkControlsAsTree(App app, Control control) {
        Rectangle physical;
        if (control instanceof Shell) {
            physical = MouseHelpers.normalize(app, control.getBounds());
        } else {
            Point screenPos = control.toDisplay(0, 0);
            physical = MouseHelpers.normalize(app, screenPos, control.getBounds());
        }

        var node = buildControlInfo(control.getClass().getSimpleName(), getControlText(control), physical);

        java.util.List<java.util.Map<String, Object>> children = new java.util.ArrayList<>();

        if (control instanceof Shell) {
            Shell shellControl = (Shell) control;
            Menu menuBar = shellControl.getMenuBar();
            if (menuBar != null) {
                children.add(MenuWalker.walkMenuAsTree(shellControl, menuBar));
            }
        }

        if (control instanceof CTabFolder folder) {
            addCTabItemsToChildren(app, folder, children);
            // Only walk selected tab's content
            CTabItem selected = folder.getSelection();
            if (selected != null && selected.getControl() != null) {
                Control tabContent = selected.getControl();
                if (!tabContent.isDisposed() && tabContent.isVisible()) {
                    children.add(walkControlsAsTree(app, tabContent));
                }
            }
        } else if (control instanceof TabFolder folder) {
            addTabItemsToChildren(app, folder, children);
            int selIndex = folder.getSelectionIndex();
            if (selIndex >= 0) {
                TabItem selected = folder.getItem(selIndex);
                if (selected.getControl() != null) {
                    Control tabContent = selected.getControl();
                    if (!tabContent.isDisposed() && tabContent.isVisible()) {
                        children.add(walkControlsAsTree(app, tabContent));
                    }
                }
            }
        } else if (control instanceof Composite) {
            for (Control child : ((Composite) control).getChildren()) {
                if (!child.isDisposed() && child.isVisible()) {
                    children.add(walkControlsAsTree(app, child));
                }
            }
        }

        if (control instanceof Table) {
            addTableItemsToChildren(app, (Table) control, children);
        } else if (control instanceof Tree) {
            addTreeItemsToChildren(app, (Tree) control, children);
        } else if (control instanceof ToolBar) {
            addToolItemsToChildren(app, (ToolBar) control, children);
        }

        node.put("children", children);
        return node;
    }

    private static void addCTabItemsToChildren(App app, CTabFolder folder, java.util.List<java.util.Map<String, Object>> children) {
        for (CTabItem item : folder.getItems()) {
            var node = buildItemInfo(app, "CTabItem", item.getText(), folder, item.getBounds());
            node.put("children", new java.util.ArrayList<>());
            children.add(node);
        }
    }

    private static void addTabItemsToChildren(App app, TabFolder folder, java.util.List<java.util.Map<String, Object>> children) {
        for (TabItem item : folder.getItems()) {
            var node = buildItemInfo(app, "TabItem", item.getText(), folder, item.getBounds());
            node.put("children", new java.util.ArrayList<>());
            children.add(node);
        }
    }

    private static void addTableItemsToChildren(App app, Table table, java.util.List<java.util.Map<String, Object>> children) {
        for (int i = 0; i < table.getItemCount(); i++) {
            TableItem item = table.getItem(i);
            var node = buildItemInfo(app, "TableItem", item.getText(), table, item.getBounds());
            node.put("index", i);
            node.put("children", new java.util.ArrayList<>());
            children.add(node);
        }
    }

    private static void addTreeItemsToChildren(App app, Tree tree, java.util.List<java.util.Map<String, Object>> children) {
        addTreeItemsRecursive(app, tree, tree.getItems(), children);
    }

    private static void addTreeItemsRecursive(App app, Tree tree, TreeItem[] items, java.util.List<java.util.Map<String, Object>> parentChildren) {
        for (TreeItem item : items) {
            var node = buildItemInfo(app, "TreeItem", item.getText(), tree, item.getBounds());
            node.put("expanded", item.getExpanded());
            java.util.List<java.util.Map<String, Object>> itemChildren = new java.util.ArrayList<>();
            if (item.getExpanded()) {
                addTreeItemsRecursive(app, tree, item.getItems(), itemChildren);
            }
            node.put("children", itemChildren);
            parentChildren.add(node);
        }
    }

    private static void addToolItemsToChildren(App app, ToolBar toolbar, java.util.List<java.util.Map<String, Object>> children) {
        for (ToolItem item : toolbar.getItems()) {
            var node = buildItemInfo(app, "ToolItem", item.getText(), toolbar, item.getBounds());
            node.put("children", new java.util.ArrayList<>());
            children.add(node);
        }
    }

    // ========== Control Search ==========

    /**
     * Find controls matching type and/or text criteria.
     * Only walks into the selected tab's content for CTabFolder/TabFolder.
     */
    public static void findMatchingControls(Control control, String type, String text, java.util.List<Control> matches) {
        boolean typeMatches = (type == null) || control.getClass().getSimpleName().equalsIgnoreCase(type);
        boolean textMatches = (text == null) || text.equalsIgnoreCase(getControlText(control));

        if (typeMatches && textMatches && control.isVisible()) {
            matches.add(control);
        }

        if (control instanceof CTabFolder folder) {
            // Only recurse into the selected tab's content
            CTabItem selected = folder.getSelection();
            if (selected != null && selected.getControl() != null) {
                findMatchingControls(selected.getControl(), type, text, matches);
            }
        } else if (control instanceof TabFolder folder) {
            int selIndex = folder.getSelectionIndex();
            if (selIndex >= 0) {
                TabItem selected = folder.getItem(selIndex);
                if (selected.getControl() != null) {
                    findMatchingControls(selected.getControl(), type, text, matches);
                }
            }
        } else if (control instanceof Composite) {
            for (Control child : ((Composite) control).getChildren()) {
                findMatchingControls(child, type, text, matches);
            }
        }
    }

    /**
     * Match result containing bounds and metadata for clickable items.
     */
    public static class MatchResult {
        public final String type;
        public final String text;
        public final int x, y, width, height;

        public MatchResult(String type, String text, int x, int y, int width, int height) {
            this.type = type;
            this.text = text;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        /**
         * Create MatchResult from SWT Item, normalizing coordinates.
         */
        public static MatchResult from(App app, String type, String text, Control parent, Rectangle bounds) {
            Rectangle physical = MouseHelpers.normalize(app, parent.toDisplay(bounds.x, bounds.y), bounds);
            return new MatchResult(type, text, physical.x, physical.y, physical.width, physical.height);
        }

        public int centerX() { return x + width / 2; }
        public int centerY() { return y + height / 2; }
    }

    /**
     * Find Items (CTabItem, TabItem, ToolItem, etc.) matching type and/or text criteria.
     * Items are not Controls, so they need separate handling.
     */
    public static void findMatchingItems(App app, Control control, String type, String text, java.util.List<MatchResult> matches) {
        if (control instanceof CTabFolder folder) {
            for (CTabItem item : folder.getItems()) {
                if (matchesTypeAndText("CTabItem", item.getText(), type, text)) {
                    matches.add(MatchResult.from(app, "CTabItem", item.getText(), folder, item.getBounds()));
                }
            }
        } else if (control instanceof TabFolder folder) {
            for (TabItem item : folder.getItems()) {
                if (matchesTypeAndText("TabItem", item.getText(), type, text)) {
                    matches.add(MatchResult.from(app, "TabItem", item.getText(), folder, item.getBounds()));
                }
            }
        } else if (control instanceof ToolBar toolbar) {
            for (ToolItem item : toolbar.getItems()) {
                if (matchesTypeAndText("ToolItem", item.getText(), type, text)) {
                    matches.add(MatchResult.from(app, "ToolItem", item.getText(), toolbar, item.getBounds()));
                }
            }
        } else if (control instanceof Table table) {
            for (int i = 0; i < table.getItemCount(); i++) {
                TableItem item = table.getItem(i);
                if (matchesTypeAndText("TableItem", item.getText(), type, text)) {
                    matches.add(MatchResult.from(app, "TableItem", item.getText(), table, item.getBounds()));
                }
            }
        } else if (control instanceof Tree tree) {
            findMatchingTreeItems(app, tree, tree.getItems(), type, text, matches);
        }

        // Recurse into children (respecting tab selection)
        if (control instanceof CTabFolder folder) {
            CTabItem selected = folder.getSelection();
            if (selected != null && selected.getControl() != null) {
                findMatchingItems(app, selected.getControl(), type, text, matches);
            }
        } else if (control instanceof TabFolder folder) {
            int selIndex = folder.getSelectionIndex();
            if (selIndex >= 0) {
                TabItem selected = folder.getItem(selIndex);
                if (selected.getControl() != null) {
                    findMatchingItems(app, selected.getControl(), type, text, matches);
                }
            }
        } else if (control instanceof Composite) {
            for (Control child : ((Composite) control).getChildren()) {
                if (!child.isDisposed() && child.isVisible()) {
                    findMatchingItems(app, child, type, text, matches);
                }
            }
        }
    }

    private static void findMatchingTreeItems(App app, Tree tree, TreeItem[] items, String type, String text, java.util.List<MatchResult> matches) {
        for (TreeItem item : items) {
            if (matchesTypeAndText("TreeItem", item.getText(), type, text)) {
                matches.add(MatchResult.from(app, "TreeItem", item.getText(), tree, item.getBounds()));
            }
            if (item.getExpanded()) {
                findMatchingTreeItems(app, tree, item.getItems(), type, text, matches);
            }
        }
    }

    private static boolean matchesTypeAndText(String actualType, String actualText, String wantType, String wantText) {
        boolean typeMatches = (wantType == null) || actualType.equalsIgnoreCase(wantType);
        boolean textMatches = (wantText == null) || wantText.equalsIgnoreCase(actualText);
        return typeMatches && textMatches;
    }
}
