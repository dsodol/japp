package com.sodol.japp.subapps.file_viewer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import org.eclipse.swt.SWT;
import com.sodol.japp.subapps.default_subapp.FileBrowser2Frame;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Subapp managing FileViewerFrame instances.
 *
 * Handles:
 * - Double-click callback from FileBrowser2
 * - Deduplication (same file = activate existing)
 * - Restoration from persisted state
 */
public class FileViewerSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final App app;

    @Override
    public App getApp() {
        return app;
    }

    // filePath <-> FileViewerFrame
    private final Map<String, FileViewerFrame> openFrames = new HashMap<>();

    private Consumer<Path> doubleClickCallback;
    private MenuItem openMenuItem;

    // Settings
    private FileViewerSubappSettings subappSettings;

    public FileViewerSubapp(App app) {
        this.app = app;
    }

    @Override
    public void initSubapp() {
        subappSettings = new FileViewerSubappSettings();

        // Add menu item
        createMenuItem();

        // Register double-click callback with FileBrowser2
        FileBrowser2Frame fb = this.getApp().getdefaultSubapp().getFileBrowserFrame();
            doubleClickCallback = this::handleDoubleClick;
            fb.addOnDoubleClick(doubleClickCallback);
            log.debug("Registered double-click callback with FileBrowser2");

        log.debug("FileViewerSubapp initialized");
    }

    private void createMenuItem() {
        Menu fileMenu = this.getApp().getMenu().getFileMenu();

        // Insert after "New" submenu (index 1)
        openMenuItem = new MenuItem(fileMenu, SWT.PUSH, 1);
        openMenuItem.setText("Open in File &Viewer...");
        openMenuItem.addListener(SWT.Selection, e -> openFileDialog());
        log.debug("Added 'Open in File Viewer' menu item");
    }

    private void openFileDialog() {
        FileDialog dialog = new FileDialog(this.getApp().getShell(), SWT.OPEN);
        dialog.setText("Open in File Viewer");
        String selected = dialog.open();

        if (selected != null) {
            openFile(Path.of(selected));
        }
    }

    // =========================================================================
    // Double-Click Handler
    // =========================================================================

    /**
     * Handle double-click from FileBrowser2.
     * Only opens regular files (not directories).
     */
    private void handleDoubleClick(Path path) {
        if (path != null && Files.isRegularFile(path)) {
            openFile(path);
        }
    }

    // =========================================================================
    // File Opening
    // =========================================================================

    /**
     * Open a file in a FileViewer.
     * Handles deduplication.
     */
    public void openFile(Path path) {
        // Check for existing frame (deduplication)
        FileViewerFrame existing = openFrames.get(path.toString());
        if (existing != null) {
            this.getApp().showAndActivateFrame(existing);
            log.debug("Activated existing viewer for: {}", path.getFileName());
            return;
        }

        // Create and route new frame
        FileViewerFrame frame = createFrame(path);
        app.route(frame, frame.getDefaultPanel());
        log.debug("Opened new viewer for: {}", path.getFileName());
    }

    // =========================================================================
    // Frame Factory
    // =========================================================================

    /**
     * Create a new FileViewerFrame for a path.
     */
    private FileViewerFrame createFrame(Path path) {
        FileViewerFrame frame = new FileViewerFrame(this, path);
        frame.createContent();
        openFrames.put(path.toString(), frame);
        return frame;
    }

/*
    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        String filePath = frameId.getSuffix();
        Path path = Path.of(filePath);

        if (!Files.exists(path)) {
            log.warn("File no longer exists, skipping restoration: {}", filePath);
            return null;
        }

        FileViewerFrame frame = new FileViewerFrame(this);
        frame.setFilePath(path);
        this.getApp().getFrameManager().register(frame);
        openFrames.put(frameId, frame);
        return frame;
    }
*/

    // =========================================================================
    // Lifecycle
    // =========================================================================

/*
    @Override
    public void onFrameClosed(ContentFrame frame) {
        openFrames.remove(((FileViewerFrame) frame).getId());
        log.debug("Removed from tracking: {}", frame.getTitle());
    }
*/

    // =========================================================================
    // Options UI
    // =========================================================================

/*
    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        return null;  // No options for now
    }
*/

    // =========================================================================
    // Menu Integration
    // =========================================================================

    @Override
    public boolean canCreateNew() {
        return false;  // FileViewer opens existing files via double-click
    }

    @Override
    public String getMenuLabel() {
        return null;  // Not used since canCreateNew() returns false
    }

    // =========================================================================
    // Settings
    // =========================================================================

    public FileViewerSubappSettings getSubappSettings() {
        return subappSettings;
    }

    @Override
    public void saveSubapp() {
        if (subappSettings != null) {
            //AppSettings2.save(subappSettings);
        }
    }

    // =========================================================================
    // Stop
    // =========================================================================

    @Override
    public void stopSubapp() {
        log.debug("Stopping FileViewerSubapp");

        // Remove menu item
        if (openMenuItem != null && !openMenuItem.isDisposed()) {
            openMenuItem.dispose();
            openMenuItem = null;
        }

        // Unregister double-click callback
        if (doubleClickCallback != null) {
            FileBrowser2Frame fb = this.getApp().getdefaultSubapp().getFileBrowserFrame();
            if (fb != null) {
                fb.removeOnDoubleClick(doubleClickCallback);
            }
            doubleClickCallback = null;
        }

        // Close all frames
        for (FileViewerFrame frame : new ArrayList<>(openFrames.values())) {
            this.getApp().removeFrame(frame);
        }
        openFrames.clear();

        log.info("FileViewerSubapp stopped");
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        if (!frameClassName.endsWith("FileViewerFrame")) {
            return null;
        }
        if (suffix == null) {
            return null;
        }
        JsonNode filePathNode = suffix.get("filePath");
        if (filePathNode != null && !filePathNode.isNull()) {
            Path path = Path.of(filePathNode.asText());
            if (!Files.exists(path)) {
                log.warn("Cannot restore FileViewer frame - file not found: {}", path);
                return null;
            }
            openFile(path);
            return openFrames.get(path.toString());
        }
        return null;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof FileViewerFrame fvf) {
            Path path = fvf.getFilePath();
            if (path != null) {
                openFrames.remove(path.toString());
            }
            log.debug("FileViewer frame closed: {}", frame.getTitle());
        }
    }
}
