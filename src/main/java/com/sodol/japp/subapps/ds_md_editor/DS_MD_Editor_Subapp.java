package com.sodol.japp.subapps.ds_md_editor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import org.eclipse.swt.widgets.Button;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public class DS_MD_Editor_Subapp extends Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<Path, DS_MD_Editor_Frame> frames = new HashMap<>();

    Button newFrameButton;

    public DS_MD_Editor_Subapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        newFrameButton = getApp().getToolbar().getSubappsSection().addButton(
                "MD",
                "New DS MD Editor",
                this::createNewFrame
        );

    }

    public DS_MD_Editor_Frame createNewFrame() {
        DS_MD_Editor_Frame frame = null;
        try {
            frame = new DS_MD_Editor_Frame(this);
            this.getApp().route(frame, frame.getDefaultPanel());
            //frames.put()
            return frame;
        } catch (Exception e) {
            log.error("Cannot create frame", e);
        }
        return null;
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        // Only handle TextEditorFrame
        if (!frameClassName.equals(DS_MD_Editor_Frame.class.getName())) {
            return null;
        }

        if (suffix == null) {
            return null;
        }

        /*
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
        */
        // Untitled frames (have untitledNumber but no filePath) - don't restore
        return createNewFrame();
    }


    @Override
    public void stopSubapp() {

    }


}
