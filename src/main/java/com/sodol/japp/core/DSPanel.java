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
import java.util.List;

/**
 * Panel container for content frames.
 * Extends CTabFolder because content frames become tabs with close buttons.
 * Self-describing - panel knows its own name.
 *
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
    private FrameId draggedFrameId;

    //protected final App app;

/*
    public App getApp() {
        return app;
    }
*/

    /**
     * Create a panel.
     * @param parent Parent composite (typically a SashForm)
     * @param name Panel identifier (required, use STAGING for hidden panels)
     */
    public DSPanel(Composite parent, PanelName name) {
        super(parent, SWT.BORDER | SWT.CLOSE);
        this.name = name;
        //this.app = app;

        setRenderer(new DSCTabFolderRenderer(this));

        //setupSelectionListener();
        setupCloseListener();
        setupContextMenu();
        setupDragSource();
        setupDropTarget();
    }

    /**
     * Set the frame manager reference.
     * Called by FrameManager when layout is created.
     */
/*
    public void setFrameManager(FrameManager frameManager) {
        this.frameManager = frameManager;
    }
*/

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
        item.setData("frameId", frame.getId());  // Store FrameId object

        frame.setTabItem(item);

        log.trace("Added frame {} to panel {}", frame.getId(), name);
        return item;
    }

    /**
     * Get a frame by ID.
     *
     * @param frameId Frame identifier
     * @return The frame, or null if not in this panel
     */
    public ContentFrame getFrame(FrameId frameId) {
        for (CTabItem item : getItems()) {
            FrameId itemFrameId = (FrameId) item.getData("frameId");
            if (frameId.equals(itemFrameId)) {
                return (ContentFrame) item.getControl();
            }
        }
        return null;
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

    /**
     * Remove a frame from this panel.
     * Disposes the CTabItem but not the control.
     */
    public void removeFrame(FrameId frameId) {
        for (CTabItem item : getItems()) {
            FrameId itemFrameId = (FrameId) item.getData("frameId");
            if (frameId.equals(itemFrameId)) {
                // Detach control before disposing CTabItem
                item.setControl(null);
                item.dispose();
                log.trace("Removed frame {} from panel {}", frameId, name);
                return;
            }
        }
    }

    /**
     * Set the tab order to match the given frame IDs.
     * Frames not in the list are ignored.
     */
    public void setTabOrder(List<FrameId> frameIds) {
        CTabItem[] currentItems = getItems();
        if (currentItems.length == 0) return;

        // Build map of frameId -> CTabItem
        java.util.Map<FrameId, CTabItem> itemMap = new java.util.HashMap<>();
        for (CTabItem item : currentItems) {
            FrameId fid = (FrameId) item.getData("frameId");
            if (fid != null) {
                itemMap.put(fid, item);
            }
        }

        // Reorder: dispose all and recreate in order
        // Store control references first
        List<TabItemData> ordered = new ArrayList<>();
        for (FrameId frameId : frameIds) {
            CTabItem item = itemMap.remove(frameId);
            if (item != null && !item.isDisposed()) {
                ordered.add(new TabItemData(frameId, item.getText(), item.getControl()));
            }
        }

        // Add any remaining items not in the list
        for (CTabItem item : itemMap.values()) {
            if (!item.isDisposed()) {
                FrameId fid = (FrameId) item.getData("frameId");
                ordered.add(new TabItemData(fid, item.getText(), item.getControl()));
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
            newItem.setControl(data.control);
            newItem.setData("frameId", data.frameId);

            // Update the frame's tabItem reference
            if (data.control instanceof ContentFrame) {
                ((ContentFrame) data.control).setTabItem(newItem);
            }
        }
    }

    private static class TabItemData {
        final FrameId frameId;
        final String title;
        final Control control;

        TabItemData(FrameId frameId, String title, Control control) {
            this.frameId = frameId;
            this.title = title;
            this.control = control;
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
        FrameId frameId = (FrameId) source.getData("frameId");
        org.eclipse.swt.graphics.Image image = source.getImage();

        // Dispose source (detach control first to prevent disposal)
        source.setControl(null);
        source.dispose();

        // Create new tab at target position
        // When moving right: disposing source shifts indices down, but inserting at targetIndex
        // places the tab correctly (the shift is offset by the gap left by disposal)
        // When moving left: no index shift affects the target, so targetIndex is correct
        CTabItem newItem = new CTabItem(this, SWT.NONE, targetIndex);
        newItem.setText(text);
        newItem.setControl(control);
        newItem.setData("frameId", frameId);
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

/*
    private void setupSelectionListener() {
        addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {

                CTabItem selection = getSelection();
                if (selection != null) {
                    FrameId frameId = (FrameId) selection.getData("frameId");
                    if (frameId != null) {
                        getApp().getFrameManager().activate(frameId);
                    }
                }
            }
        });
    }
*/

    // =========================================================================
    // Close Listener
    // =========================================================================

    private void setupCloseListener() {
        addCTabFolder2Listener(new CTabFolder2Adapter() {
            @Override
            public void close(CTabFolderEvent event) {
                CTabItem item = (CTabItem) event.item;
                FrameId frameId = (FrameId) item.getData("frameId");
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
                    removeFrame(frameId);
                }
            }
        });
    }

    // =========================================================================
    // Context Menu
    // =========================================================================

    private void setupContextMenu() {
/*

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

                FrameId frameId = (FrameId) clickedTab.getData("frameId");

                // "Move to" submenu
                MenuItem moveToItem = new MenuItem(contextMenu, SWT.CASCADE);
                moveToItem.setText("Move to");
                Menu moveToMenu = new Menu(moveToItem);
                moveToItem.setMenu(moveToMenu);

                // Add available panels (excluding current)
                DSLayout layout = getApp().getFrameManager().getLayout();
                if (layout != null) {
                    for (PanelName pn : layout.getAvailablePanels()) {
                        if (pn != name) {
                            MenuItem panelItem = new MenuItem(moveToMenu, SWT.PUSH);
                            panelItem.setText(pn.name());
                            final PanelName targetPanel = pn;
                            final FrameId fid = frameId;
                            panelItem.addListener(SWT.Selection, ev -> {
                                getApp().getFrameManager().route(fid, targetPanel);
                            });
                        }
                    }
                }

                // Pin/Unpin toggle
                ContentFrame frame = (ContentFrame) clickedTab.getControl();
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
                final FrameId fid = frameId;
                hideItem.addListener(SWT.Selection, ev -> {
                    getApp().getFrameManager().hide(fid);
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

                    for (ContentFrame hiddenFrame : hiddenFrames) {
                        MenuItem item = new MenuItem(showHiddenMenu, SWT.PUSH);
                        item.setText(hiddenFrame.getTitle());
                        final DSPanel targetPanel = DSPanel.this;
                        item.addListener(SWT.Selection, ev -> {
                            getApp().getFrameManager().route(hiddenFrame.getId(), targetPanel.getName());
                        });
                    }
                }
            }
        });
*/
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
/*
        DSPanel staging = (DSPanel) this.getApp().getStaging();
        List<ContentFrame> hiddenFrames = staging.getFrames();

        if (hiddenFrames.isEmpty()) {
            MenuItem noHidden = new MenuItem(menu, SWT.PUSH);
            noHidden.setText("(No hidden frames)");
            noHidden.setEnabled(false);
            return;
        }

        for (ContentFrame frame : hiddenFrames) {
            MenuItem item = new MenuItem(menu, SWT.PUSH);
            item.setText("Show: " + frame.getTitle());
            final DSPanel targetPanel = this;
            item.addListener(SWT.Selection, e -> {
                this.getApp().getFrameManager().route(frame.getId(), targetPanel.getName());
            });
        }
*/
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
                draggedFrameId = (FrameId) item.getData("frameId");
                if (draggedFrameId == null) {
                    event.doit = false;
                    return;
                }
                log.trace("Drag started: {} from {}", draggedFrameId, name);
            }

            @Override
            public void dragSetData(DragSourceEvent event) {
                if (TextTransfer.getInstance().isSupportedType(event.dataType)) {
                    // Use toString() just for transfer mechanism - actual FrameId is in field
                    event.data = draggedFrameId.toString();
                }
            }

            @Override
            public void dragFinished(DragSourceEvent event) {
                draggedFrameId = null;
            }
        });
    }

    private void setupDropTarget() {
/*
        DropTarget target = new DropTarget(this, DND.DROP_MOVE);
        target.setTransfer(TextTransfer.getInstance());

        target.addDropListener(new DropTargetAdapter() {
            @Override
            public void dragOver(DropTargetEvent event) {
                event.feedback = DND.FEEDBACK_SELECT | DND.FEEDBACK_SCROLL;
            }

            @Override
            public void drop(DropTargetEvent event) {
                // Get FrameId from the frame's control (more reliable than parsing string)
                String transferData = (String) event.data;
                if (transferData == null) return;

                // Find the frame by looking through all panels
                FrameManager fm = getApp().getFrameManager();
                ContentFrame frame = findFrameByTransferData(transferData, fm);
                if (frame == null) return;

                FrameId frameId = frame.getId();
                PanelName sourcePanel = fm.getLocation(frameId);

                if (sourcePanel == name) {
                    // Same panel - reorder tabs
                    handleTabReorder(frameId, event);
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

                    log.debug("Drop: moving {} from {} to {} at index {}", frameId, sourcePanel, name, targetIndex);
                    fm.route(frameId, name);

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
*/
    }

    /**
     * Find a frame by the transfer data string (toString() output).
     * Used during drag/drop to locate the actual frame.
     */
    private ContentFrame findFrameByTransferData(String transferData, FrameManager fm) {
        for (ContentFrame frame : fm.getAllFrames()) {
            if (frame.getId().toString().equals(transferData)) {
                return frame;
            }
        }
        return null;
    }

    /**
     * Handle tab reordering within the same panel.
     * Uses index-based moveTab() which shifts data without disposing tabs.
     */
    private void handleTabReorder(FrameId draggedFrameId, DropTargetEvent event) {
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
            FrameId fid = (FrameId) items[i].getData("frameId");
            if (draggedFrameId.equals(fid)) {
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
}
