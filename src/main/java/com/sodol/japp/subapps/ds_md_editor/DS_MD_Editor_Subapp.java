package com.sodol.japp.subapps.ds_md_editor;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.ToolbarButton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public class DS_MD_Editor_Subapp extends Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<Path, DS_MD_Editor_Frame> frames = new HashMap<>();

    ToolbarButton newFrameButton;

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
        if (frameClassName.equals(DS_MD_Editor_Frame.class.getName())) {
            DS_MD_Editor_Frame frame = createNewFrame();
            if (frame != null && suffix != null) {
                frame.loadPersistenceSuffix(suffix);
            }
            return frame;
        }

        return super.getOrCreateFrame(frameClassName, suffix);
    }


    @Override
    public void stopSubapp() {

    }


}
