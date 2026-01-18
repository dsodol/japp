package com.sodol.japp.subapps.texteditor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.*;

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

    public TextEditorSubapp(App app) {
        this.app = app;
    }

    @Override
    public void initSubapp() {
        createToolbarButton();
        createMenuItem();
        log.debug("TextEditorSubapp initialized");
    }

    // =========================================================================
    // UI Registration
    // =========================================================================

    private void createToolbarButton() {
/*
        Composite section = this.getApp().getToolbar().getSection(0);
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);
        toolbarButton.setText("T");  // TODO: Add proper icon
        toolbarButton.setToolTipText("New Text File (Ctrl+Shift+T)");
        toolbarButton.addListener(SWT.Selection, e -> createNew());
        this.getApp().getToolbar().layout(true);
        log.debug("Added TextEditor button to toolbar");
*/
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
            this.getApp().showAndActivateFrame(existing);
            return existing;
        }

        return createFrame(path);
    }

    private TextEditorFrame createFrame(Path path) {
        TextEditorFrame frame = new TextEditorFrame(this, path);
        frame.createContent();
        // pinned defaults to false - user pins explicitly if desired

        if (path != null) {
            openFrames.put(path, frame);
        }

        this.getApp().route(frame, frame.getDefaultPanel());

        log.info("Created TextEditor frame: {}", frame);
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
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        // Only handle TextEditorFrame
        if (!frameClassName.endsWith("TextEditorFrame")) {
            return null;
        }

        if (suffix == null) {
            return null;
        }

        // Extract filePath from suffix
        JsonNode filePathNode = suffix.get("filePath");
        if (filePathNode != null && !filePathNode.isNull()) {
            Path path = Path.of(filePathNode.asText());
            if (!java.nio.file.Files.exists(path)) {
                log.warn("Cannot restore TextEditor frame - file not found: {}", path);
                return null;
            }
            return openFile(path);
        }

        // Untitled frames (have untitledNumber but no filePath) - don't restore
        return null;
    }

/*
    @Override
    public ContentFrame findExistingFrame(Class<? extends ContentFrame> frameClass, String id) {
        if (frameClass != TextEditorFrame.class) {
            return null;
        }
        if (id == null) {
            return null;  // TextEditorFrame always has an id
        }
        // For file-based frames, check by path
        if (!id.startsWith("new:")) {
            Path path = Path.of(id);
            return openFrames.get(path);
        }
        // For untitled frames, search by id
        for (TextEditorFrame frame : openFrames.values()) {
            if (id.equals(frame.getPersistenceSuffix())) {
                return frame;
            }
        }
        return null;
    }
*/

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof TextEditorFrame tef) {
            Path path = tef.getFilePath();
            if (path != null) {
                openFrames.remove(path);
            }
            log.debug("TextEditor frame closed: {}", frame);
        }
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

    @Override
    public void saveSubapp() {
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping TextEditorSubapp");

        // Close all frames
        for (TextEditorFrame frame : new ArrayList<>(openFrames.values())) {
            this.getApp().removeFrame(frame);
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
