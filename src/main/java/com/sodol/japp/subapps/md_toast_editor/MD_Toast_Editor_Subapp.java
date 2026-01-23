package com.sodol.japp.subapps.md_toast_editor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.IconCache;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.default_subapp.FileBrowser2Frame;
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
import java.util.function.Consumer;

/**
 * Subapp managing MD_Toast_Editor_Frame instances.
 *
 * Phase 1: Skeleton with DS_WebView2, focusing on accelerator key handling.
 * Phase 2: Full Toast UI Editor integration.
 */
public class MD_Toast_Editor_Subapp extends Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<String, MD_Toast_Editor_Frame> openFrames = new HashMap<>();
    private Consumer<Path> doubleClickCallback;
    private BiConsumer<Menu, Path> contextMenuExtender;
    private MenuItem menuItem;
    private Button toolbarButton;

    public MD_Toast_Editor_Subapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        createToolbarButton();
        createMenuItem();
        registerDoubleClickHandler();
        registerContextMenuExtender();
        log.info("MD_Toast_Editor_Subapp initialized");
    }

    private void createToolbarButton() {
        Composite section = app.getToolbar().getSectionLeft();
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);
        Image icon = app.getIconCache().get(IconCache.MD_EDITOR);
        if (icon != null) {
            toolbarButton.setImage(icon);
        } else {
            toolbarButton.setText("MD");
        }
        toolbarButton.setToolTipText("New Markdown Editor (Ctrl+Shift+M)");
        toolbarButton.addListener(SWT.Selection, e -> createNew());
        app.getToolbar().requestLayout();
        log.debug("Added Markdown Editor button to toolbar");
    }

    private void createMenuItem() {
        Menu newMenu = app.getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Markdown Editor (Toast)\tCtrl+Shift+M");
        menuItem.setAccelerator(SWT.CTRL | SWT.SHIFT | 'M');
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("Added Markdown Editor menu item");
    }

    private void registerDoubleClickHandler() {
        FileBrowser2Frame fb = app.getdefaultSubapp().getFileBrowserFrame();
        doubleClickCallback = this::handleDoubleClick;
        fb.addOnDoubleClick(doubleClickCallback);
        log.debug("Registered double-click handler with FileBrowser2");
    }

    private void registerContextMenuExtender() {
        contextMenuExtender = (menu, path) -> {
            if (path == null || !Files.isRegularFile(path)) return;
            String filename = path.getFileName().toString().toLowerCase();
            if (filename.endsWith(".md") || filename.endsWith(".markdown")) {
                new MenuItem(menu, SWT.SEPARATOR);
                MenuItem editItem = new MenuItem(menu, SWT.PUSH);
                editItem.setText("Edit in Markdown Editor");
                editItem.addListener(SWT.Selection, e -> openFile(path));
            }
        };
        FileBrowser2Frame fb = app.getdefaultSubapp().getFileBrowserFrame();
        fb.addContextMenuExtender(contextMenuExtender);
        log.debug("Registered context menu extender with FileBrowser2");
    }

    private void handleDoubleClick(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return;
        }
        String filename = path.getFileName().toString().toLowerCase();
        if (filename.endsWith(".md") || filename.endsWith(".markdown")) {
            openFile(path);
        }
    }

    /**
     * Open a file in the Markdown Editor.
     * Handles deduplication.
     */
    public void openFile(Path path) {
        MD_Toast_Editor_Frame existing = openFrames.get(path.toString());
        if (existing != null) {
            app.showAndActivateFrame(existing);
            log.debug("Activated existing editor for: {}", path.getFileName());
            return;
        }

        MD_Toast_Editor_Frame frame = createFrame(path);
        app.route(frame, frame.getDefaultPanel());
        log.info("Opened editor for: {}", path.getFileName());
    }

    /**
     * Create a new untitled document.
     */
    public MD_Toast_Editor_Frame createNew() {
        MD_Toast_Editor_Frame frame = createFrame(null);
        app.route(frame, frame.getDefaultPanel());
        log.info("Created new untitled document");
        return frame;
    }

    private MD_Toast_Editor_Frame createFrame(Path path) {
        MD_Toast_Editor_Frame frame = new MD_Toast_Editor_Frame(this, path);
        frame.createContent();
        if (path != null) {
            openFrames.put(path.toString(), frame);
        }
        return frame;
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        if (!frameClassName.endsWith("MD_Toast_Editor_Frame")) {
            return null;
        }
        if (suffix == null) {
            return null;
        }
        JsonNode filePathNode = suffix.get("filePath");
        if (filePathNode != null && !filePathNode.isNull()) {
            Path path = Path.of(filePathNode.asText());
            if (!Files.exists(path)) {
                log.warn("Cannot restore frame - file not found: {}", path);
                return null;
            }
            openFile(path);
            return openFrames.get(path.toString());
        }
        return null;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof MD_Toast_Editor_Frame mdf) {
            Path path = mdf.getFilePath();
            if (path != null) {
                openFrames.remove(path.toString());
            }
            log.debug("Frame closed: {}", frame.getTitle());
        }
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping MD_Toast_Editor_Subapp");

        // Dispose toolbar button
        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            app.getToolbar().requestLayout();
        }

        // Dispose menu item
        if (menuItem != null && !menuItem.isDisposed()) {
            menuItem.dispose();
            menuItem = null;
        }

        // Remove double-click handler
        if (doubleClickCallback != null) {
            FileBrowser2Frame fb = app.getdefaultSubapp().getFileBrowserFrame();
            if (fb != null) {
                fb.removeOnDoubleClick(doubleClickCallback);
            }
            doubleClickCallback = null;
        }

        // Remove context menu extender
        if (contextMenuExtender != null) {
            FileBrowser2Frame fb = app.getdefaultSubapp().getFileBrowserFrame();
            if (fb != null) {
                fb.removeContextMenuExtender(contextMenuExtender);
            }
            contextMenuExtender = null;
        }

        // Close all frames
        for (MD_Toast_Editor_Frame frame : new ArrayList<>(openFrames.values())) {
            app.removeFrame(frame);
        }
        openFrames.clear();

        log.info("MD_Toast_Editor_Subapp stopped");
    }
}
