package com.sodol.japp.core;

import com.sodol.japp.core.layouts.DSLayout;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabFolder2Adapter;
import org.eclipse.swt.custom.CTabFolderEvent;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.dnd.*;
import org.eclipse.swt.events.MenuAdapter;
import org.eclipse.swt.events.MenuEvent;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Panel container for content frames.
 * Extends CTabFolder because content frames become tabs with close buttons.
 * Self-describing - panel knows its own name.
 * <p>
 * Provides:
 * - Tab management (add/remove frames)
 * - Close buttons on tabs (hide frame on click)
 * - Context menu (Move to, Hide)
 * - Drag and drop between panels
 * - Selection tracking for activation
 */
public class DSPanel extends CTabFolder {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final PanelName name;
    private Menu contextMenu;
    private ContentFrame draggedFrame;

    protected final App app;

    // null for STAGING
    protected DSLayout dsLayout;

    protected ContentFrame activeFrame;

    public App getApp() {
        return app;
    }

    /**
     * Create a panel.
     *
     * @param parent Parent composite (typically a SashForm)
     * @param name   Panel identifier (required, use STAGING for hidden panels)
     */
    public DSPanel(DSLayout dsLayout, Composite parent, PanelName name) {
        super(parent, SWT.BORDER | SWT.CLOSE);
        this.name = name;
        this.app = Globals.getApp();
        this.dsLayout = dsLayout;

        setRenderer(new DSCTabFolderRenderer(this));

        setupSelectionListener();
        setupCloseListener();
        setupContextMenu();
        setupDragSource();
        setupDropTarget();

        addListener(SWT.Activate, event -> onActivate2(event));
        addListener(SWT.Deactivate, event -> onDeactivate2(event));
    }

    protected void onDeactivate2(Event event) {
        // keep commented.
        // the active panel on layout is the last activated
        //        if (dsLayout != null) {
//            dsLayout.setActivePanel(null);
//        }
    }

    protected void onActivate2(Event event) {

        updateActiveFrame();

        if (dsLayout != null) {
            dsLayout.setActivePanel(this);
        }
    }

    // =========================================================================
    // Tab Management
    // =========================================================================

    /**
     * Add a frame as a tab.
     * Creates CTabItem, sets control, and calls frame.setTabItem().
     *
     * @param frame The content frame to add
     * @return The created CTabItem
     */
    public CTabItem addFrame(ContentFrame frame) {
        CTabItem item = new CTabItem(this, SWT.NONE);
        item.setText(frame.getTitle());
        item.setControl(frame);
        // Store frame reference directly - no need for separate "frameId" data

        frame.setTabItem(item);

        updateActiveFrame();

        frame.doUpdateFrameState();

        log.trace("Added frame {} to panel {}", frame, name);
        return item;
    }

    /**
     * CTabFolder.setSelection fires no SWT.Selection when called from code, so the
     * selection listener never sees route(), activate() or pinned-frame restore.
     * Frame states would stay stale until a focus Activate happened to correct them.
     * setSelection(CTabItem) and the internal notify variant both land here.
     */
    @Override
    public void setSelection(int index) {
        super.setSelection(index);

        // Staging has no selection and its frames are always STAGING.
        if (dsLayout == null) {
            return;
        }

        updateActiveFrame();
        // The previously selected frame may not be the active frame, so re-check all of them.
        for (ContentFrame frame : getFrames()) {
            frame.doUpdateFrameState();
        }
    }

    protected void updateActiveFrame() {
        if (getSelection() != null) {
            if (getSelection().getControl() instanceof ContentFrame contentFrame) {
                this.setActiveFrame(contentFrame);
            }
        } else {
            this.setActiveFrame(null);
        }
    }

    /**
     * Get all frames in this panel.
     *
     * @return List of frames (in tab order)
     */
    public List<ContentFrame> getFrames() {
        List<ContentFrame> result = new ArrayList<>();
        for (CTabItem item : getItems()) {
            Control control = item.getControl();
            if (control instanceof ContentFrame) {
                result.add((ContentFrame) control);
            }
        }
        return result;
    }

    public void removeFrame(ContentFrame frame) {

        for (CTabItem item : getItems()) {
            if (item.getControl() == frame) {
                // Clear foreground tracking if this was the foreground frame
                //if (frame == currentForegroundFrame) {
                //    currentForegroundFrame = null;
                //}

                // Detach control before disposing CTabItem
                item.setControl(null);
                item.dispose();
                log.trace("Removed frame {} from panel {}", frame, name);

                updateActiveFrame();
                return;
            }
        }
    }

    /**
     * Set the tab order to match the given frames.
     * Frames not in the list are appended at the end.
     */
    public void setTabOrder(List<ContentFrame> frames) {
        CTabItem[] currentItems = getItems();
        if (currentItems.length == 0) return;

        // Build map of frame -> CTabItem
        java.util.Map<ContentFrame, CTabItem> itemMap = new java.util.IdentityHashMap<>();
        for (CTabItem item : currentItems) {
            Control ctrl = item.getControl();
            if (ctrl instanceof ContentFrame f) {
                itemMap.put(f, item);
            }
        }

        // Reorder: dispose all and recreate in order
        // Store control references first
        List<TabItemData> ordered = new ArrayList<>();
        for (ContentFrame frame : frames) {
            CTabItem item = itemMap.remove(frame);
            if (item != null && !item.isDisposed()) {
                ordered.add(new TabItemData(frame, item.getText(), item.getImage()));
            }
        }

        // Add any remaining items not in the list
        for (var entry : itemMap.entrySet()) {
            CTabItem item = entry.getValue();
            if (!item.isDisposed()) {
                ordered.add(new TabItemData(entry.getKey(), item.getText(), item.getImage()));
            }
        }

        // Dispose all current items (detach controls first)
        for (CTabItem item : currentItems) {
            if (!item.isDisposed()) {
                item.setControl(null);
                item.dispose();
            }
        }

        // Recreate in new order
        for (TabItemData data : ordered) {
            CTabItem newItem = new CTabItem(this, SWT.NONE);
            newItem.setText(data.title);
            newItem.setControl(data.frame);
            newItem.setImage(data.image);

            // Update the frame's tabItem reference
            data.frame.setTabItem(newItem);
        }
    }

    private static class TabItemData {
        final ContentFrame frame;
        final String title;
        final org.eclipse.swt.graphics.Image image;

        TabItemData(ContentFrame frame, String title, org.eclipse.swt.graphics.Image image) {
            this.frame = frame;
            this.title = title;
            this.image = image;
        }
    }

    /**
     * Move a tab from one position to another.
     * Disposes the source tab and recreates it at the target position.
     *
     * @param sourceIndex Index of the tab being moved
     * @param targetIndex Index where the tab should end up
     */
    public void moveTab(int sourceIndex, int targetIndex) {
        if (sourceIndex == targetIndex) return;

        CTabItem[] items = getItems();
        if (sourceIndex < 0 || sourceIndex >= items.length) return;
        if (targetIndex < 0 || targetIndex >= items.length) return;

        // Save source tab's data
        CTabItem source = items[sourceIndex];
        String text = source.getText();
        Control control = source.getControl();
        org.eclipse.swt.graphics.Image image = source.getImage();

        // Dispose source (detach control first to prevent disposal)
        source.setControl(null);
        source.dispose();

        // Create new tab at target position
        CTabItem newItem = new CTabItem(this, SWT.NONE, targetIndex);
        newItem.setText(text);
        newItem.setControl(control);
        newItem.setImage(image);

        // Update frame's tabItem reference
        if (control instanceof ContentFrame frame) {
            frame.setTabItem(newItem);
        }

        // Select the moved tab
        setSelection(newItem);

        log.debug("Moved tab from index {} to {} in panel {}", sourceIndex, targetIndex, name);
    }

    // =========================================================================
    // Selection Listener
    // =========================================================================

    /**
     * Tracks the currently selected frame in this panel for foreground state management
     */
    //private ContentFrame currentForegroundFrame = null;
    private void setupSelectionListener() {
        addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                CTabItem selection = getSelection();
                if (selection == null) {
                    return;
                }

                Control ctrl = selection.getControl();
                if (!(ctrl instanceof ContentFrame newFrame)) {
                    return;
                }

                setActiveFrame(newFrame);

                //ContentFrame oldForeground = currentForegroundFrame;
                //currentForegroundFrame = newFrame;

                // updateFrameState() computes correct state from actual conditions:
                // old frame sees it's no longer the visible tab → ROUTED_BACKGROUND
                // new frame sees it's visible → ROUTED_FOREGROUND (or ACTIVE_FOCUS if focused)
                //if (oldForeground != null && oldForeground != newFrame) {
                //    oldForeground.updateFrameState();
                //}

                getApp().activate(newFrame);
            }
        });
    }

    // =========================================================================
    // Close Listener
    // =========================================================================

    private void setupCloseListener() {
        addCTabFolder2Listener(new CTabFolder2Adapter() {
            @Override
            public void close(CTabFolderEvent event) {
                CTabItem item = (CTabItem) event.item;
                ContentFrame frame = (ContentFrame) item.getControl();

                // Clicking close on pinned tab unpins it (doesn't close)
                // Check this BEFORE canClose() to avoid unnecessary save prompts
                if (frame != null && frame.isPinned()) {
                    frame.setPinned(false);
                    event.doit = false;
                    redraw();  // Update icon from pin to X
                    return;
                }

                // Check if close is allowed (may prompt for unsaved changes)
                if (frame != null && !frame.canClose()) {
                    event.doit = false;
                    return;
                }

                event.doit = false;  // Prevent default disposal, let frame handle it

                // Frame decides whether to hide (singleton) or dispose (subapp instance)
                frame.handleCloseRequest();

                // If frame disposed itself, remove the tab
                if (frame.isDisposed()) {
                    removeFrame(frame);
                }
            }
        });
    }

    // =========================================================================
    // Context Menu
    // =========================================================================

    private void setupContextMenu() {

        contextMenu = new Menu(this);
        setMenu(contextMenu);

        contextMenu.addMenuListener(new MenuAdapter() {
            @Override
            public void menuShown(MenuEvent e) {
                // Clear old items
                for (MenuItem item : contextMenu.getItems()) {
                    item.dispose();
                }

                // Find clicked tab
                Point pt = toControl(getDisplay().getCursorLocation());
                CTabItem clickedTab = getTabItemAt(pt);
                if (clickedTab == null) {
                    // Empty area clicked - show hidden frames menu
                    buildHiddenFramesMenu(contextMenu);
                    return;
                }

                ContentFrame frame = (ContentFrame) clickedTab.getControl();

                // "Move to" submenu
                MenuItem moveToItem = new MenuItem(contextMenu, SWT.CASCADE);
                moveToItem.setText("Move to");
                Menu moveToMenu = new Menu(moveToItem);
                moveToItem.setMenu(moveToMenu);

                // Add available panels (excluding current)
                DSLayout layout = getApp().getLayout();
                if (layout != null) {
                    for (PanelName pn : layout.getAvailablePanels()) {
                        if (pn != name) {
                            MenuItem panelItem = new MenuItem(moveToMenu, SWT.PUSH);
                            panelItem.setText(pn.name());
                            final PanelName targetPanel = pn;
                            final ContentFrame targetFrame = frame;
                            panelItem.addListener(SWT.Selection, ev -> {
                                getApp().route(targetFrame, targetPanel);
                            });
                        }
                    }
                }

                // Pin/Unpin toggle
                new MenuItem(contextMenu, SWT.SEPARATOR);
                MenuItem pinItem = new MenuItem(contextMenu, SWT.PUSH);
                boolean isPinned = frame != null && frame.isPinned();
                pinItem.setText(isPinned ? "Unpin" : "Pin");
                pinItem.addListener(SWT.Selection, ev -> {
                    if (frame != null) {
                        frame.setPinned(!frame.isPinned());
                    }
                });

                // "Hide" item
                new MenuItem(contextMenu, SWT.SEPARATOR);
                MenuItem hideItem = new MenuItem(contextMenu, SWT.PUSH);
                hideItem.setText("Hide");
                final ContentFrame hideFrame = frame;
                hideItem.addListener(SWT.Selection, ev -> {
                    getApp().hide(hideFrame);
                });

                // "Show Hidden" submenu (only if there are hidden frames)
                DSPanel staging = (DSPanel) getApp().getStaging();
                List<ContentFrame> hiddenFrames = staging.getFrames();
                if (!hiddenFrames.isEmpty()) {
                    new MenuItem(contextMenu, SWT.SEPARATOR);

                    MenuItem showHiddenItem = new MenuItem(contextMenu, SWT.CASCADE);
                    showHiddenItem.setText("Show Hidden");
                    Menu showHiddenMenu = new Menu(contextMenu);
                    showHiddenItem.setMenu(showHiddenMenu);

                    buildHiddenFramesMenuGroupedBySubapp(showHiddenMenu, DSPanel.this.getName());
                }
            }
        });

    }

    /**
     * Get the CTabItem at the given point (relative to this control).
     */
    private CTabItem getTabItemAt(Point pt) {
        CTabItem[] items = getItems();
        for (CTabItem item : items) {
            Rectangle bounds = item.getBounds();
            if (bounds.contains(pt)) {
                return item;
            }
        }
        return null;
    }

    /**
     * Build a menu showing hidden frames.
     * Used when right-clicking on empty tab area.
     */
    private void buildHiddenFramesMenu(Menu menu) {
        buildHiddenFramesMenuGroupedBySubapp(menu, this.getName());
    }

    /**
     * Build a two-level menu of hidden frames grouped by subapp.
     *
     * @param parentMenu  The menu to populate
     * @param targetPanel Panel to route frames to when selected
     */
    private void buildHiddenFramesMenuGroupedBySubapp(Menu parentMenu, PanelName targetPanel) {
        DSPanel staging = (DSPanel) getApp().getStaging();
        List<ContentFrame> hiddenFrames = staging.getFrames();

        if (hiddenFrames.isEmpty()) {
            MenuItem noHidden = new MenuItem(parentMenu, SWT.PUSH);
            noHidden.setText("(No hidden frames)");
            noHidden.setEnabled(false);
            return;
        }

        // Group frames by subapp
        Map<Subapp, List<ContentFrame>> framesBySubapp = new HashMap<>();
        for (ContentFrame frame : hiddenFrames) {
            Subapp subapp = frame.getOwnerSubapp();
            framesBySubapp.computeIfAbsent(subapp, k -> new ArrayList<>()).add(frame);
        }

        // Sort subapps by class name
        List<Subapp> sortedSubapps = new ArrayList<>(framesBySubapp.keySet());
        sortedSubapps.sort(Comparator.comparing(s -> s.getClass().getSimpleName()));

        // Create subapp submenus
        for (Subapp subapp : sortedSubapps) {
            List<ContentFrame> frames = framesBySubapp.get(subapp);

            // Sort frames by title
            frames.sort(Comparator.comparing(ContentFrame::getTitle));

            // Subapp cascade menu
            MenuItem subappItem = new MenuItem(parentMenu, SWT.CASCADE);
            subappItem.setText(subapp.getClass().getSimpleName());
            Menu subappMenu = new Menu(parentMenu);
            subappItem.setMenu(subappMenu);

            // Frame items under subapp
            for (ContentFrame frame : frames) {
                MenuItem frameItem = new MenuItem(subappMenu, SWT.PUSH);
                frameItem.setText(frame.getTitle());
                frameItem.addListener(SWT.Selection, ev -> {
                    getApp().route(frame, targetPanel);
                });
            }
        }
    }

    // =========================================================================
    // Drag and Drop
    // =========================================================================

    private void setupDragSource() {
        DragSource source = new DragSource(this, DND.DROP_MOVE);
        source.setTransfer(TextTransfer.getInstance());

        source.addDragListener(new DragSourceAdapter() {
            @Override
            public void dragStart(DragSourceEvent event) {
                Point pt = toControl(getDisplay().getCursorLocation());
                CTabItem item = getTabItemAt(pt);
                if (item == null) {
                    event.doit = false;
                    return;
                }
                Control ctrl = item.getControl();
                if (!(ctrl instanceof ContentFrame)) {
                    event.doit = false;
                    return;
                }
                draggedFrame = (ContentFrame) ctrl;
                log.trace("Drag started: {} from {}", draggedFrame, name);
            }

            @Override
            public void dragSetData(DragSourceEvent event) {
                if (TextTransfer.getInstance().isSupportedType(event.dataType)) {
                    // Use identity hash code for runtime transfer identification
                    String transferId = draggedFrame.getClass().getName() + ":" + System.identityHashCode(draggedFrame);
                    event.data = transferId;
                }
            }

            @Override
            public void dragFinished(DragSourceEvent event) {
                draggedFrame = null;
            }
        });
    }

    private void setupDropTarget() {

        DropTarget target = new DropTarget(this, DND.DROP_MOVE);
        target.setTransfer(TextTransfer.getInstance());

        target.addDropListener(new DropTargetAdapter() {
            @Override
            public void dragOver(DropTargetEvent event) {
                event.feedback = DND.FEEDBACK_SELECT | DND.FEEDBACK_SCROLL;
            }

            @Override
            public void drop(DropTargetEvent event) {
                // Get transfer data
                String transferData = (String) event.data;
                if (transferData == null) return;

                // Find the frame by looking through all panels
                ContentFrame frame = findFrameByTransferData(transferData, getApp());
                if (frame == null) return;

                PanelName sourcePanel = frame.getPanel().getName();

                if (sourcePanel == name) {
                    // Same panel - reorder tabs
                    handleTabReorder(frame, event);
                } else {
                    // Different panel - move frame to target position
                    Point pt = toControl(new Point(event.x, event.y));
                    CTabItem targetItem = getTabItemAt(pt);
                    int targetIndex = -1;
                    if (targetItem != null) {
                        CTabItem[] items = getItems();
                        for (int i = 0; i < items.length; i++) {
                            if (items[i] == targetItem) {
                                targetIndex = i;
                                break;
                            }
                        }
                    }

                    log.debug("Drop: moving {} from {} to {} at index {}", frame, sourcePanel, name, targetIndex);
                    app.route(frame, name);

                    // If dropped on a specific tab, move to that position
                    if (targetIndex >= 0) {
                        int newTabIndex = getItemCount() - 1; // Frame was added at end
                        if (newTabIndex != targetIndex) {
                            moveTab(newTabIndex, targetIndex);
                        }
                    }
                }
            }
        });

    }

    /**
     * Find a frame by the transfer data string.
     * Used during drag/drop to locate the actual frame.
     */
    private ContentFrame findFrameByTransferData(String transferData, App app) {
        for (ContentFrame frame : app.getAllFrames()) {
            String frameTransferId = frame.getClass().getName() + ":" + System.identityHashCode(frame);
            if (frameTransferId.equals(transferData)) {
                return frame;
            }
        }
        return null;
    }

    /**
     * Handle tab reordering within the same panel.
     * Uses index-based moveTab() which shifts data without disposing tabs.
     */
    private void handleTabReorder(ContentFrame draggedFrame, DropTargetEvent event) {
        Point pt = toControl(new Point(event.x, event.y));
        CTabItem targetItem = getTabItemAt(pt);

        if (targetItem == null) {
            return;
        }

        // Find source and target indices
        CTabItem[] items = getItems();
        int sourceIndex = -1;
        int targetIndex = -1;

        for (int i = 0; i < items.length; i++) {
            if (items[i].getControl() == draggedFrame) {
                sourceIndex = i;
            }
            if (items[i] == targetItem) {
                targetIndex = i;
            }
        }

        if (sourceIndex < 0 || targetIndex < 0 || sourceIndex == targetIndex) {
            return;
        }

        log.debug("Tab reorder in {}: moving index {} to {}", name, sourceIndex, targetIndex);
        moveTab(sourceIndex, targetIndex);
    }

    // =========================================================================
    // Overrides
    // =========================================================================

    /**
     * Override computeSize to allow collapsing in SashForm.
     * Returns (0,0) so SashForm allows dragging to minimum size.
     * TabFolder chrome results in ~20px minimum, which is acceptable.
     */
    @Override
    public Point computeSize(int wHint, int hHint, boolean changed) {
        return new Point(0, 0);
    }

    /**
     * Get the panel's name.
     */
    public PanelName getName() {
        return name;
    }

    /**
     * Check if the given frame is visible (its tab is selected).
     * Staging panel always returns false - frames in staging are never visible.
     */
    public boolean isFrameVisible(ContentFrame frame) {
        if (name == PanelName.STAGING) {
            return false;
        }

        if (getItemCount() == 1) {
            return true;
        }

        CTabItem selection = getSelection();
        if (selection == null) {
            return false;
        }
        return selection.getControl() == frame;
    }

    /**
     * Allow subclassing of TabFolder.
     */
    @Override
    protected void checkSubclass() {
        // Allow subclassing
    }

    @Override
    public void dispose() {
        if (contextMenu != null && !contextMenu.isDisposed()) {
            contextMenu.dispose();
        }
        super.dispose();
    }

    @Override
    public String toString() {
        return "DSPanel{" +
                "name=" + name +
                '}';
    }

    public ContentFrame getActiveFrame() {
        return activeFrame;
    }

    public void setActiveFrame(ContentFrame activeFrame) {
        if (this.activeFrame == activeFrame) {
            return;
        }
        ContentFrame oldActive = this.activeFrame;
        log.trace("FCSS {} active -> {}", this, activeFrame);
        this.activeFrame = activeFrame;

        if (oldActive != null) {
            oldActive.doUpdateFrameState();
        }

        if (activeFrame != null) {
            activeFrame.doUpdateFrameState();
        }

        dsLayout.onPanelActiveFrameChange(this);
    }


}
