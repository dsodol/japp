package com.sodol.japp.subapps.dsml_editor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.dsml.properties_ui.DsmlPropertiesFrame;
import com.sodol.japp.subapps.default_subapp.FileBrowser2Frame;
import com.sodol.japp.ui.ToolbarButton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

public class DsmlEditorSubapp extends Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<String, DsmlEditorFrame> openFrames = new HashMap<>();

    private ToolbarButton newFrameButton;
    private Consumer<Path> doubleClickCallback;
    private DsmlPropertiesFrame propertiesFrame;

    public DsmlEditorSubapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        newFrameButton = getApp().getToolbar().getSubappsSection().addButton(
                "DSML",
                "New DSML Editor",
                this::createNewFrameFromUI
        );

        doubleClickCallback = this::handleDoubleClick;
        FileBrowser2Frame fb = getApp().getdefaultSubapp().getFileBrowserFrame();
        fb.addOnDoubleClick(doubleClickCallback);
        log.debug("Registered double-click callback with FileBrowser2");

        propertiesFrame = new DsmlPropertiesFrame(this);
        propertiesFrame.createContent();
    }

    private void handleDoubleClick(Path path) {
        if (path == null || !Files.isRegularFile(path)) return;
        String name = path.getFileName().toString().toLowerCase();
        if (name.endsWith(".dsml")) {
            openFile(path);
        }
    }

    public void openFile(Path path) {
        DsmlEditorFrame existing = openFrames.get(path.toString());
        if (existing != null) {
            getApp().showAndActivateFrame(existing);
            log.debug("Activated existing editor for: {}", path.getFileName());
            return;
        }

        DsmlEditorFrame frame = createFrame(path);
        frame.createContent();
        getApp().route(frame, frame.getDefaultPanel());
        log.info("Opened editor for: {}", path.getFileName());
    }

    public void createNewFrameFromUI() {
        DsmlEditorFrame frame = createNewFrame();
        frame.setFocus();
    }

    public DsmlEditorFrame createNewFrame() {
        try {
            DsmlEditorFrame frame = createFrame(null);
            frame.createContent();
            getApp().route(frame, frame.getDefaultPanel());
            return frame;
        } catch (Exception e) {
            log.error("Cannot create frame", e);
        }
        return null;
    }

    private DsmlEditorFrame createFrame(Path path) {
        DsmlEditorFrame frame = new DsmlEditorFrame(this, path);
        if (path != null) {
            openFrames.put(path.toString(), frame);
        }
        return frame;
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        if (frameClassName.equals(DsmlPropertiesFrame.class.getName())) {
            return propertiesFrame;
        }
        if (!frameClassName.equals(DsmlEditorFrame.class.getName())) {
            return null;
        }
        if (suffix == null) {
            return createNewFrame();
        }
        JsonNode filePathNode = suffix.get("filePath");
        if (filePathNode != null && !filePathNode.isNull()) {
            Path path = Path.of(filePathNode.asText());
            if (!Files.exists(path)) {
                log.warn("Cannot restore frame - file not found: {}", path);
                return null;
            }
            openFile(path);
            DsmlEditorFrame frame = openFrames.get(path.toString());
            if (frame != null) {
                frame.loadPersistenceSuffix(suffix);
            }
            return frame;
        }
        return createNewFrame();
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof DsmlEditorFrame dsmlFrame) {
            Path path = dsmlFrame.getFilePath();
            if (path != null) {
                openFrames.remove(path.toString());
            }
            log.debug("Frame closed: {}", frame.getTitle());
        }
    }

    public void updateFramePath(DsmlEditorFrame frame, Path oldPath, Path newPath) {
        if (oldPath != null) {
            openFrames.remove(oldPath.toString());
        }
        if (newPath != null) {
            openFrames.put(newPath.toString(), frame);
        }
    }

    public DsmlPropertiesFrame getPropertiesFrame() {
        return propertiesFrame;
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping DsmlEditorSubapp");

        if (newFrameButton != null && !newFrameButton.isDisposed()) {
            newFrameButton.dispose();
            newFrameButton = null;
            getApp().getToolbar().requestLayout();
        }

        if (doubleClickCallback != null) {
            FileBrowser2Frame fb = getApp().getdefaultSubapp().getFileBrowserFrame();
            if (fb != null) {
                fb.removeOnDoubleClick(doubleClickCallback);
            }
            doubleClickCallback = null;
        }

        if (propertiesFrame != null && !propertiesFrame.isDisposed()) {
            getApp().removeFrame(propertiesFrame);
            propertiesFrame = null;
        }

        for (DsmlEditorFrame frame : new ArrayList<>(openFrames.values())) {
            getApp().removeFrame(frame);
        }
        openFrames.clear();

        log.info("DsmlEditorSubapp stopped");
    }
}
