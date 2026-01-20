package com.sodol.japp.debug_api;

import com.sodol.japp.core.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.internal.win32.OS;
import org.eclipse.swt.internal.win32.RECT;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;

/**
 * Menu walking utilities for Debug API.
 * Provides methods to enumerate menu items and find their screen positions.
 */
public class MenuWalker {

    // ========== Menu Item Rect Helper ==========

    /**
     * Get MenuItem bounds from Win32 API as a Rectangle.
     * @param hwnd Window handle (use shell.handle for menu bar items, 0 for popup menu items)
     * @param hmenu Menu handle
     * @param index Index of menu item
     * @return Rectangle with screen coordinates, or empty rectangle if failed
     */
    private static Rectangle getMenuItemRect(long hwnd, long hmenu, int index) {
        RECT rect = new RECT();
        OS.GetMenuItemRect(hwnd, hmenu, index, rect);
        return new Rectangle(rect.left, rect.top, rect.right - rect.left, rect.bottom - rect.top);
    }

    // ========== Menu Walking (Flat List) ==========

    /**
     * Walk menu bar items and collect their info using Win32 API.
     * Must be called from display thread.
     */
    public static void walkMenuBar(Shell shell, Menu menuBar, java.util.List<java.util.Map<String, Object>> results) {
        long hwnd = shell.handle;
        long hmenu = menuBar.handle;

        MenuItem[] items = menuBar.getItems();
        for (int i = 0; i < items.length; i++) {
            MenuItem item = items[i];
            String text = item.getText().replace("&", "");
            if (text.isEmpty()) continue;

            Rectangle bounds = getMenuItemRect(hwnd, hmenu, i);
            results.add(ControlWalker.buildControlInfo("MenuItem", text, bounds.x, bounds.y, bounds.width, bounds.height));

            Menu subMenu = item.getMenu();
            if (subMenu != null) {
                walkSubMenu(hwnd, subMenu, results);
            }
        }
    }

    public static void walkSubMenu(long hwnd, Menu menu, java.util.List<java.util.Map<String, Object>> results) {
        long hmenu = menu.handle;
        MenuItem[] items = menu.getItems();

        for (int i = 0; i < items.length; i++) {
            MenuItem item = items[i];
            if ((item.getStyle() & SWT.SEPARATOR) != 0) {
                continue;
            }

            String text = item.getText().replace("&", "");
            if (text.isEmpty()) continue;

            Rectangle bounds = getMenuItemRect(0, hmenu, i);
            if (bounds.width == 0 && bounds.height == 0) {
                continue;
            }

            var info = ControlWalker.buildControlInfo("MenuItem", text, bounds.x, bounds.y, bounds.width, bounds.height);
            info.put("parentMenu", true);
            results.add(info);

            Menu nestedMenu = item.getMenu();
            if (nestedMenu != null) {
                walkSubMenu(hwnd, nestedMenu, results);
            }
        }
    }

    // ========== Menu Walking (Tree) ==========

    /**
     * Build menu bar as a tree structure.
     * Must be called from display thread.
     */
    public static java.util.Map<String, Object> walkMenuAsTree(Shell shell, Menu menuBar) {
        java.util.Map<String, Object> node = new java.util.LinkedHashMap<>();

        long hwnd = shell.handle;
        long hmenu = menuBar.handle;

        MenuItem[] items = menuBar.getItems();

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = 0, maxY = 0;

        java.util.List<java.util.Map<String, Object>> children = new java.util.ArrayList<>();

        for (int i = 0; i < items.length; i++) {
            java.util.Map<String, Object> itemNode = walkMenuItemAsTree(hwnd, hmenu, items[i], i);
            children.add(itemNode);

            int ix = (int) itemNode.get("x");
            int iy = (int) itemNode.get("y");
            int iw = (int) itemNode.get("width");
            int ih = (int) itemNode.get("height");
            if (ix < minX) minX = ix;
            if (iy < minY) minY = iy;
            if (ix + iw > maxX) maxX = ix + iw;
            if (iy + ih > maxY) maxY = iy + ih;
        }

        int width = maxX - minX;
        int height = maxY - minY;
        if (width < 0) width = 0;
        if (height < 0) height = 0;

        node.put("type", "MenuBar");
        node.put("x", minX);
        node.put("y", minY);
        node.put("width", width);
        node.put("height", height);
        node.put("centerX", minX + width / 2);
        node.put("centerY", minY + height / 2);
        node.put("children", children);

        return node;
    }

    public static java.util.Map<String, Object> walkMenuItemAsTree(long hwnd, long hmenu, MenuItem item, int index) {
        String text = item.getText().replace("&", "");
        Rectangle bounds = getMenuItemRect(hwnd, hmenu, index);

        // Build node - use buildControlInfo but handle empty text specially
        var node = ControlWalker.buildControlInfo("MenuItem", text.isEmpty() ? null : text,
                bounds.x, bounds.y, bounds.width, bounds.height);

        java.util.List<java.util.Map<String, Object>> children = new java.util.ArrayList<>();
        Menu subMenu = item.getMenu();
        if (subMenu != null) {
            long subHmenu = subMenu.handle;
            MenuItem[] subItems = subMenu.getItems();
            for (int i = 0; i < subItems.length; i++) {
                MenuItem subItem = subItems[i];
                if ((subItem.getStyle() & SWT.SEPARATOR) != 0) {
                    continue;
                }
                java.util.Map<String, Object> subNode = walkMenuItemAsTree(0, subHmenu, subItem, i);
                int subWidth = (int) subNode.get("width");
                int subHeight = (int) subNode.get("height");
                if (subWidth > 0 || subHeight > 0) {
                    children.add(subNode);
                }
            }
        }
        node.put("children", children);

        return node;
    }

    // ========== Menu Item Finding ==========

    /**
     * Find menu item at cursor position by checking visible dropdown menus.
     * Must be called from display thread.
     */
    public static java.util.Map<String, Object> findMenuItemAtCursor(App app, int cursorX, int cursorY) {
        Menu menuBar = app.getShell().getMenuBar();
        if (menuBar == null) return null;

        for (MenuItem barItem : menuBar.getItems()) {
            Menu subMenu = barItem.getMenu();
            if (subMenu == null || !subMenu.getVisible()) continue;

            java.util.Map<String, Object> found = checkMenuItems(subMenu, cursorX, cursorY);
            if (found != null) return found;
        }
        return null;
    }

    public static java.util.Map<String, Object> checkMenuItems(Menu menu, int cursorX, int cursorY) {
        long hmenu = menu.handle;
        MenuItem[] items = menu.getItems();

        for (int i = 0; i < items.length; i++) {
            MenuItem item = items[i];
            if ((item.getStyle() & SWT.SEPARATOR) != 0) continue;

            Rectangle bounds = getMenuItemRect(0, hmenu, i);
            if (bounds.width <= 0 || bounds.height <= 0) continue;

            if (cursorX >= bounds.x && cursorX < bounds.x + bounds.width &&
                    cursorY >= bounds.y && cursorY < bounds.y + bounds.height) {
                String text = item.getText().replace("&", "");
                return ControlWalker.buildControlInfo("MenuItem", text.isEmpty() ? null : text,
                        bounds.x, bounds.y, bounds.width, bounds.height);
            }

            Menu nested = item.getMenu();
            if (nested != null && nested.getVisible()) {
                var found = checkMenuItems(nested, cursorX, cursorY);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * Find a menu item in any currently visible dropdown menu.
     * Must be called from display thread.
     */
    public static MenuItem findVisibleMenuItem(App app, String text) {
        for (Shell s : app.getDisplay().getShells()) {
            Menu menu = s.getMenu();
            if (menu != null && menu.isVisible()) {
                MenuItem found = findMenuItemByText(menu, text);
                if (found != null) return found;
            }
        }
        Menu menuBar = app.getShell().getMenuBar();
        if (menuBar != null) {
            for (MenuItem mi : menuBar.getItems()) {
                Menu dropdown = mi.getMenu();
                if (dropdown != null && dropdown.isVisible()) {
                    MenuItem found = findMenuItemByText(dropdown, text);
                    if (found != null) return found;
                }
            }
        }
        return null;
    }

    public static MenuItem findMenuItemByText(Menu menu, String text) {
        for (MenuItem mi : menu.getItems()) {
            String itemText = mi.getText().replace("&", "");
            if (itemText.contains("\t")) itemText = itemText.substring(0, itemText.indexOf("\t"));
            if (text.equalsIgnoreCase(itemText.trim())) {
                return mi;
            }
            Menu submenu = mi.getMenu();
            if (submenu != null && submenu.isVisible()) {
                MenuItem found = findMenuItemByText(submenu, text);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * Get bounds of a MenuItem in screen coordinates.
     */
    public static Rectangle getMenuItemBounds(App app, MenuItem item) {
        Shell shell = app.getShell();
        Menu parent = item.getParent();
        int index = -1;
        for (int i = 0; i < parent.getItemCount(); i++) {
            if (parent.getItem(i) == item) {
                index = i;
                break;
            }
        }

        if ((parent.getStyle() & SWT.BAR) != 0) {
            Rectangle shellBounds = shell.getBounds();
            int x = shellBounds.x + 8;
            int y = shellBounds.y + 31;
            int itemWidth = 32;
            int itemHeight = 19;

            for (int i = 0; i < index; i++) {
                MenuItem mi = parent.getItem(i);
                String text = mi.getText().replace("&", "");
                itemWidth = text.length() * 8 + 16;
                x += itemWidth;
            }
            String text = item.getText().replace("&", "");
            itemWidth = text.length() * 8 + 16;

            return new Rectangle(x, y, itemWidth, itemHeight);
        }

        Rectangle bounds = getMenuItemRect(shell.handle, parent.handle, index);
        if (bounds.width > 0 || bounds.height > 0) {
            return bounds;
        }

        // Fallback: estimate position if Win32 API returned empty bounds
        Rectangle shellBounds = shell.getBounds();
        int x = shellBounds.x + 8;
        int y = shellBounds.y + 50 + index * 22;
        int itemWidth = 150;
        int itemHeight = 22;
        return new Rectangle(x, y, itemWidth, itemHeight);
    }
}
