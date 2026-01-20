package com.sodol.dscw.subapps.texteditor;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Text Editor subapp - reference implementation for stateful, multi-frame subapps.
 *
 * Demonstrates:
 * - File-based frame IDs
 * - Content persistence
 * - Dirty state tracking
 * - Save prompt on close
 * - Frame restoration from file path
 */
public class TextEditorSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final App app;

    @Override
    public App getApp() {
        return app;
    }

    private final Map<Path, TextEditorFrame> openFrames = new HashMap<>();

    private Button toolbarButton;
    private MenuItem menuItem;

    // Settings
    private TextEditorSubappSettings subappSettings;

    public TextEditorSubapp(App app) {
        this.app = app;
    }

    @Override
    public void initSubapp() {
        subappSettings = AppSettings2.load(new TextEditorSubappSettings());

        createToolbarButton();
        createMenuItem();
        log.debug("TextEditorSubapp initialized");
    }

    // =========================================================================
    // UI Registration
    // =========================================================================

    private void createToolbarButton() {
        Composite section = this.getApp().getToolbar().getSection(0);
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);
        toolbarButton.setText("T");  // TODO: Add proper icon
        toolbarButton.setToolTipText("New Text File (Ctrl+Shift+T)");
        toolbarButton.addListener(SWT.Selection, e -> createNew());
        this.getApp().getToolbar().layout(true);
        log.debug("Added TextEditor button to toolbar");
    }

    private void createMenuItem() {
        Menu newMenu = this.getApp().getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Text File\tCtrl+Shift+T");
        menuItem.setAccelerator(SWT.CTRL | SWT.SHIFT | 'T');
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("Added TextEditor menu item");
    }

    // =========================================================================
    // Frame Creation
    // =========================================================================

    /**
     * Create a new empty text file.
     */
    public TextEditorFrame createNew() {
        return createFrame(null);
    }

    /**
     * Open an existing file.
     */
    public TextEditorFrame openFile(Path path) {
        // Check for existing frame
        TextEditorFrame existing = openFrames.get(path);
        if (existing != null) {
            this.getApp().getFrameManager().showAndActivate(existing.getId());
            return existing;
        }

        return createFrame(path);
    }

    private TextEditorFrame createFrame(Path path) {
        FrameManager fm = this.getApp().getFrameManager();

        TextEditorFrame frame = new TextEditorFrame(this);
        frame.setFilePath(path);
        fm.register(frame);
        frame.setPinned(true);  // Stateful = persist by default

        if (path != null) {
            openFrames.put(path, frame);
        }

        fm.route(frame.getId(), frame.getDefaultPanel());

        log.info("Created TextEditor frame: {}", frame.getId());
        return frame;
    }

    /**
     * Called when a frame's path changes (e.g., Save As).
     */
    void onPathChanged(TextEditorFrame frame, Path oldPath, Path newPath) {
        if (oldPath != null) {
            openFrames.remove(oldPath);
        }
        if (newPath != null) {
            openFrames.put(newPath, frame);
        }
    }

    // =========================================================================
    // Subapp Interface
    // =========================================================================

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        String suffix = frameId.getSuffix();

        if (suffix.startsWith("new:")) {
            // Untitled file - can't restore
            return null;
        }

        Path path = Path.of(suffix);
        if (!java.nio.file.Files.exists(path)) {
            log.warn("Cannot restore TextEditor frame - file not found: {}", path);
            return null;
        }

        return openFile(path);
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        for (TextEditorFrame frame : openFrames.values()) {
            if (frame.getId().equals(frameId)) {
                return frame;
            }
        }
        return null;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof TextEditorFrame tef) {
            Path path = tef.getFilePath();
            if (path != null) {
                openFrames.remove(path);
            }
            log.debug("TextEditor frame closed: {}", frame.getId());
        }
    }

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        return null;  // No options for now
    }

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "Text File";
    }

    // =========================================================================
    // Settings
    // =========================================================================

    public TextEditorSubappSettings getSubappSettings() {
        return subappSettings;
    }

    @Override
    public void saveSubapp() {
        if (subappSettings != null) {
            AppSettings2.save(subappSettings);
        }
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping TextEditorSubapp");

        // Close all frames
        for (TextEditorFrame frame : new ArrayList<>(openFrames.values())) {
            this.getApp().getFrameManager().removeFrame(frame);
        }
        openFrames.clear();

        // Remove toolbar button
        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            this.getApp().getToolbar().layout(true);
        }

        // Remove menu item
        if (menuItem != null && !menuItem.isDisposed()) {
            menuItem.dispose();
            menuItem = null;
        }

        log.info("TextEditorSubapp disposed");
    }
}
