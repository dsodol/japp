package com.sodol.dscw.subapps.md_editor;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.subapps.defaultsubapp.FileBrowser2Frame;
import com.sodol.dscw.ui.IconCache;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Subapp managing MD_EditorFrame instances.
 *
 * Handles:
 * - Context menu "Edit in Markdown Editor" for .md/.markdown files in FileBrowser2
 * - File menu "New Markdown Editor"
 * - Deduplication (same file = activate existing)
 * - Restoration from persisted state
 *
 * Uses Toast UI Editor for WYSIWYG/source dual-mode editing.
 */
public class MD_EditorSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final App app;
    private final Map<Path, MD_EditorFrame> openFramesByPath = new HashMap<>();
    private final Map<FrameId, MD_EditorFrame> openFramesById = new HashMap<>();
    private int newDocumentCounter = 0;

    // UI elements for disposal
    private Button toolbarButton;
    private MenuItem menuItem;
    private BiConsumer<Menu, Path> contextMenuExtender;

    public MD_EditorSubapp(App app) {
        this.app = app;
    }

    @Override
    public App getApp() {
        return app;
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {
        createToolbarButton();
        createMenuItem();
        registerContextMenuExtender();
        log.debug("MD_EditorSubapp initialized");
    }

    /**
     * Create the Markdown Editor toolbar button.
     */
    private void createToolbarButton() {
        Composite section = app.getToolbar().getSection(0);
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);

        // Use article/document icon
        Image icon = app.getIconCache().get(IconCache.MD_EDITOR);
        if (icon != null) {
            toolbarButton.setImage(icon);
        } else {
            toolbarButton.setText("MD");
        }
        toolbarButton.setToolTipText("New Markdown Editor (Ctrl+Shift+M)");
        toolbarButton.addListener(SWT.Selection, e -> createNew());
        app.getToolbar().layout(true);
        log.debug("Added Markdown Editor button to toolbar");
    }

    /**
     * Create the menu item (File -> New -> Markdown Editor).
     */
    private void createMenuItem() {
        Menu newMenu = app.getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Markdown Editor\tCtrl+Shift+M");
        menuItem.setAccelerator(SWT.CTRL | SWT.SHIFT | 'M');
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("Added Markdown Editor menu item");
    }

    /**
     * Register context menu extender for .md/.markdown files.
     */
    private void registerContextMenuExtender() {
        contextMenuExtender = (menu, path) -> {
            if (path == null || !Files.isRegularFile(path)) {
                return;
            }
            String filename = path.getFileName().toString().toLowerCase();
            if (filename.endsWith(".md") || filename.endsWith(".markdown")) {
                new MenuItem(menu, SWT.SEPARATOR);
                MenuItem editItem = new MenuItem(menu, SWT.PUSH);
                editItem.setText("Edit in Markdown Editor");
                editItem.addListener(SWT.Selection, e -> openFile(path));
            }
        };

        FileBrowser2Frame fb = app.getFrameManager().getFrameByType(FileBrowser2Frame.class);
        if (fb != null) {
            fb.addContextMenuExtender(contextMenuExtender);
            log.debug("Registered context menu extender with FileBrowser2");
        }
    }

    // =========================================================================
    // File Opening
    // =========================================================================

    /**
     * Open a file in a Markdown Editor.
     * Handles deduplication.
     */
    public MD_EditorFrame openFile(Path path) {
        // Check for existing frame (deduplication)
        MD_EditorFrame existing = openFramesByPath.get(path);
        if (existing != null) {
            app.getFrameManager().showAndActivate(existing.getId());
            log.debug("Activated existing editor for: {}", path.getFileName());
            return existing;
        }

        // Create and route new frame
        return createFrame(path);
    }

    /**
     * Create a new untitled document.
     */
    public MD_EditorFrame createNew() {
        return createFrame(null);
    }

    // =========================================================================
    // Frame Factory
    // =========================================================================

    /**
     * Create a new MD_EditorFrame.
     *
     * @param path File path, or null for new untitled document
     */
    private MD_EditorFrame createFrame(Path path) {
        FrameManager fm = app.getFrameManager();

        MD_EditorFrame frame = new MD_EditorFrame(this, path);
        if (path == null) {
            frame.setNewDocumentId(System.currentTimeMillis() + "_" + (++newDocumentCounter));
        }

        fm.register(frame);

        // Track by both path and ID
        if (path != null) {
            openFramesByPath.put(path, frame);
        }
        openFramesById.put(frame.getId(), frame);

        fm.route(frame.getId(), frame.getDefaultPanel());

        if (path != null) {
            log.info("Opened editor for: {}", path.getFileName());
        } else {
            log.info("Created new untitled document");
        }
        return frame;
    }

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        String suffix = frameId.getSuffix();

        // Skip restoration of untitled documents
        if (suffix.startsWith("new:")) {
            log.debug("Skipping restoration of untitled document: {}", suffix);
            return null;
        }

        // File-based frame
        Path path = Path.of(suffix);
        if (!Files.exists(path)) {
            log.warn("File no longer exists, skipping restoration: {}", path);
            return null;
        }

        MD_EditorFrame frame = new MD_EditorFrame(this, path);
        app.getFrameManager().register(frame);

        openFramesByPath.put(path, frame);
        openFramesById.put(frame.getId(), frame);

        log.info("Restored editor for: {}", path.getFileName());
        return frame;
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        return openFramesById.get(frameId);
    }

    // =========================================================================
    // Frame Events
    // =========================================================================

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof MD_EditorFrame mdf) {
            Path path = mdf.getFilePath();
            if (path != null) {
                openFramesByPath.remove(path);
            }
            openFramesById.remove(frame.getId());
            log.debug("Closed editor: {}", frame.getTitle());
        }
    }

    /**
     * Called when a frame's path changes (after Save As).
     * Updates tracking map with new path.
     */
    public void onFramePathChanged(MD_EditorFrame frame, Path oldPath, Path newPath) {
        if (oldPath != null) {
            openFramesByPath.remove(oldPath);
        }
        if (newPath != null) {
            openFramesByPath.put(newPath, frame);
        }
        // Update ID tracking
        openFramesById.remove(frame.getId());
        openFramesById.put(frame.getId(), frame);
        log.debug("Updated frame tracking: {} -> {}", oldPath, newPath);
    }

    // =========================================================================
    // Policies
    // =========================================================================

    @Override
    public int getCleanupAgeDays() {
        return 30;
    }

    // =========================================================================
    // Options UI
    // =========================================================================

    @Override
    public DS_Settings getOptionsSettings() {
        return null;  // No settings yet
    }

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        return null;  // No options page yet
    }

    // =========================================================================
    // Menu Integration
    // =========================================================================

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "Markdown Editor";
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void stopSubapp() {
        log.debug("Stopping MD_EditorSubapp");

        // Remove context menu extender
        if (contextMenuExtender != null) {
            FileBrowser2Frame fb = app.getFrameManager().getFrameByType(FileBrowser2Frame.class);
            if (fb != null) {
                fb.removeContextMenuExtender(contextMenuExtender);
            }
            contextMenuExtender = null;
        }

        // Close all open frames
        for (MD_EditorFrame frame : new ArrayList<>(openFramesById.values())) {
            app.getFrameManager().removeFrame(frame);
        }
        openFramesByPath.clear();
        openFramesById.clear();

        // Dispose toolbar button
        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            app.getToolbar().layout(true);
        }

        // Dispose menu item
        if (menuItem != null && !menuItem.isDisposed()) {
            menuItem.dispose();
            menuItem = null;
        }

        log.info("MD_EditorSubapp disposed");
    }
}
