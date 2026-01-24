package com.sodol.japp.subapps.poc;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.default_subapp.FileBrowser2Frame;
import com.sodol.japp.subapps.poc.dshtml_editor.DshtmlEditorPoc_Frame;
import com.sodol.japp.subapps.poc.literator.DOMSourceViewTestFrame;
import com.sodol.japp.subapps.poc.literator.LiteratorPoc_01_Frame;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.function.BiConsumer;

/**
 * Proof-of-concept subapp for testing experimental UI components.
 */
public class PocSubapp extends Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private MonoSpace_Poc_01_Frame monoSpaceFrame;
    protected LiteratorPoc_01_Frame literatorPoc_01_frame;
    private DOMSourceViewTestFrame domSourceViewTestFrame;
    private DS_Canvas_Poc_Frame dsCanvasPocFrame;
    private DshtmlEditorPoc_Frame dshtmlEditorPocFrame;

    // FileBrowser2 context menu integration
    private BiConsumer<Menu, Path> dshtmlContextMenuExtender;

    public PocSubapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        monoSpaceFrame = new MonoSpace_Poc_01_Frame(this);
        literatorPoc_01_frame = new LiteratorPoc_01_Frame(this);
        domSourceViewTestFrame = new DOMSourceViewTestFrame(this);
        dsCanvasPocFrame = new DS_Canvas_Poc_Frame(this);
        dshtmlEditorPocFrame = new DshtmlEditorPoc_Frame(this);

        // Register context menu extender for DSHTML renderer
        FileBrowser2Frame fb = getApp().getdefaultSubapp().getFileBrowserFrame();
        dshtmlContextMenuExtender = this::addDshtmlMenuItem;
        fb.addContextMenuExtender(dshtmlContextMenuExtender);

        // Frame starts in staging (hidden). Show via context menu "Show Hidden".
        log.info("PocSubapp initialized");
    }

    @Override
    public void stopSubapp() {
        // Unregister context menu extender
        if (dshtmlContextMenuExtender != null) {
            FileBrowser2Frame fb = getApp().getdefaultSubapp().getFileBrowserFrame();
            if (fb != null) {
                fb.removeContextMenuExtender(dshtmlContextMenuExtender);
            }
            dshtmlContextMenuExtender = null;
        }
        log.info("PocSubapp stopped");
    }

    @Override
    public ContentFrame getOrCreateFrame(String className, ObjectNode suffix) {
        return super.getOrCreateFrame(className, suffix);
    }

    public MonoSpace_Poc_01_Frame getMonoSpaceFrame() {
        return monoSpaceFrame;
    }

    /**
     * Add "Open in DSHTML Renderer" context menu item for supported file types.
     */
    private void addDshtmlMenuItem(Menu menu, Path path) {
        String name = path.getFileName().toString().toLowerCase();
        if (name.endsWith(".html") || name.endsWith(".xhtml") || name.endsWith(".md") || name.endsWith(".markdown")) {
            MenuItem item = new MenuItem(menu, SWT.PUSH);
            item.setText("Open in DSHTML Renderer");
            item.addListener(SWT.Selection, e -> {
                dshtmlEditorPocFrame.loadFile(path);
                getApp().showAndActivateFrame(dshtmlEditorPocFrame);
            });
        }
    }
}
