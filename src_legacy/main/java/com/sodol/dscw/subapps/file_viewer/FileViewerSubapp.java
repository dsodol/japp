package com.sodol.dscw.subapps.file_viewer;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import org.eclipse.swt.SWT;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.subapps.defaultsubapp.FileBrowser2Frame;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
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

    private final Map<FrameId, FileViewerFrame> openFrames = new HashMap<>();
    private Consumer<Path> doubleClickCallback;
    private MenuItem openMenuItem;

    // Settings
    private FileViewerSubappSettings subappSettings;

    public FileViewerSubapp(App app) {
        this.app = app;
    }

    @Override
    public void initSubapp() {
        subappSettings = AppSettings2.load(new FileViewerSubappSettings());

        // Add menu item
        createMenuItem();

        // Register double-click callback with FileBrowser2
        FileBrowser2Frame fb = this.getApp().getFrameManager().getFrameByType(FileBrowser2Frame.class);
        if (fb != null) {
            doubleClickCallback = this::handleDoubleClick;
            fb.addOnDoubleClick(doubleClickCallback);
            log.debug("Registered double-click callback with FileBrowser2");
        } else {
            log.warn("FileBrowser2Frame not found - double-click to open files won't work");
        }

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
        FrameId frameId = FrameId.of(FileViewerSubapp.class, FileViewerFrame.class, path.toString());

        // Check for existing frame (deduplication)
        ContentFrame existing = findExistingFrame(frameId);
        if (existing != null) {
            this.getApp().getFrameManager().showAndActivate(frameId);
            log.debug("Activated existing viewer for: {}", path.getFileName());
            return;
        }

        // Create and route new frame
        FileViewerFrame frame = createFrame(path);
        FrameManager fm = this.getApp().getFrameManager();
        fm.register(frame);
        fm.route(frame.getId(), frame.getDefaultPanel());
        log.debug("Opened new viewer for: {}", path.getFileName());
    }

    // =========================================================================
    // Frame Factory
    // =========================================================================

    /**
     * Create a new FileViewerFrame for a path.
     * Note: createContent() is called by FrameManager.register(), not here.
     */
    private FileViewerFrame createFrame(Path path) {
        FileViewerFrame frame = new FileViewerFrame(this);
        frame.setFilePath(path);
        openFrames.put(frame.getId(), frame);
        return frame;
    }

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

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        return openFrames.get(frameId);
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void onFrameClosed(ContentFrame frame) {
        openFrames.remove(((FileViewerFrame) frame).getId());
        log.debug("Removed from tracking: {}", frame.getTitle());
    }

    // =========================================================================
    // Options UI
    // =========================================================================

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        return null;  // No options for now
    }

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
            AppSettings2.save(subappSettings);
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
            FileBrowser2Frame fb = this.getApp().getFrameManager().getFrameByType(FileBrowser2Frame.class);
            if (fb != null) {
                fb.removeOnDoubleClick(doubleClickCallback);
            }
            doubleClickCallback = null;
        }

        // Close all frames
        for (FileViewerFrame frame : new ArrayList<>(openFrames.values())) {
            this.getApp().getFrameManager().removeFrame(frame);
        }
        openFrames.clear();

        log.info("FileViewerSubapp stopped");
    }
}
