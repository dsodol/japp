package com.sodol.japp.subapps.poc;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.poc.literator.DOMSourceViewTestFrame;
import com.sodol.japp.subapps.poc.literator.LiteratorPoc_01_Frame;
import com.sodol.japp.subapps.poc.literator.custom_caret.CustomCaretPoc_Frame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Proof-of-concept subapp for testing experimental UI components.
 */
public class PocSubapp extends Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private MonoSpace_Poc_01_Frame monoSpaceFrame;
    protected LiteratorPoc_01_Frame literatorPoc_01_frame;
    private DOMSourceViewTestFrame domSourceViewTestFrame;
    private DS_Canvas_Poc_Frame dsCanvasPocFrame;
    private CustomCaretPoc_Frame customCaretPocFrame;

    public PocSubapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        monoSpaceFrame = new MonoSpace_Poc_01_Frame(this);
        literatorPoc_01_frame = new LiteratorPoc_01_Frame(this);
        domSourceViewTestFrame = new DOMSourceViewTestFrame(this);
        dsCanvasPocFrame = new DS_Canvas_Poc_Frame(this);
        customCaretPocFrame = new CustomCaretPoc_Frame(this);

        // Frame starts in staging (hidden). Show via context menu "Show Hidden".
        log.info("PocSubapp initialized");
    }

    @Override
    public void stopSubapp() {
        log.info("PocSubapp stopped");
    }

    @Override
    public ContentFrame getOrCreateFrame(String className, ObjectNode suffix) {
        return super.getOrCreateFrame(className, suffix);
    }

    public MonoSpace_Poc_01_Frame getMonoSpaceFrame() {
        return monoSpaceFrame;
    }
}
