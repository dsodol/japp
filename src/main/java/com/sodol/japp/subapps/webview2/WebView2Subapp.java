package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Subapp for WebView2 browser control experimentation and development.
 * This is a project on its own — see docs/ds_webview2.md for evolution history.
 */
public class WebView2Subapp extends Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected VW_03_Frame vw03Frame;
    // protected DshtmlEditorPocFrame dshtmlEditorPocFrame;
    protected VW_Interop_Test_01 interopTest01;
    protected VW_Interop_Test_02 interopTest02;
    protected VW_Interop_Test_03 interopTest03;
    protected VW_Interop_Test_04 interopTest04;

    protected LiteratorPoc_01_Frame literatorPoc_01_frame;
    protected MonoFontTestFrame monoFontTestFrame;

    // Multi-instance frames for MD Editor
    private final Map<Path, MdEditorFrame> mdEditorFrames = new HashMap<>();

    public WebView2Subapp(App app) {
        super(app);

        literatorPoc_01_frame = new LiteratorPoc_01_Frame(this);
        monoFontTestFrame = new MonoFontTestFrame(this);
/*
        vw03Frame = new VW_03_Frame(this);
        dshtmlEditorPocFrame = new DshtmlEditorPocFrame(this);
        interopTest01 = new VW_Interop_Test_01(this);
        interopTest02 = new VW_Interop_Test_02(this);
        interopTest03 = new VW_Interop_Test_03(this);
        interopTest04 = new VW_Interop_Test_04(this);
*/
    }

    @Override
    public void initSubapp() {
        log.info("Initializing WebView2Subapp");

        // Register context menu extender for .md files
        getApp().getdefaultSubapp().getFileBrowserFrame()
                .addContextMenuExtender(this::extendContextMenu);
    }

    @Override
    public void stopSubapp() {
        log.info("Stopping WebView2Subapp");

        // Remove context menu extender
        getApp().getdefaultSubapp().getFileBrowserFrame()
                .removeContextMenuExtender(this::extendContextMenu);

        // Close all MD editor frames
        for (MdEditorFrame frame : mdEditorFrames.values()) {
            if (!frame.isDisposed()) {
                frame.dispose();
            }
        }
        mdEditorFrames.clear();
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof MdEditorFrame mdf) {
            mdEditorFrames.remove(mdf.getFilePath());
            log.debug("MD Editor frame closed: {}", mdf.getFilePath());
        }
    }

    // ========== MonoFont Test ==========

    /**
     * Shows the MonoFont test frame.
     */
    public void showMonoFontTestFrame() {
        getApp().showAndActivateFrame(monoFontTestFrame);
    }

    public MonoFontTestFrame getMonoFontTestFrame() {
        return monoFontTestFrame;
    }

    // ========== MD Editor ==========

    /**
     * Opens a markdown file in MD Editor.
     * If already open, activates the existing frame.
     */
    public void openMdFile(Path path) {
        path = path.toAbsolutePath().normalize();

        // Check if already open
        if (mdEditorFrames.containsKey(path)) {
            getApp().activate(mdEditorFrames.get(path));
            log.debug("Activated existing MD Editor: {}", path);
            return;
        }

        // Create new frame
        MdEditorFrame frame = new MdEditorFrame(this, path);
        mdEditorFrames.put(path, frame);
        getApp().route(frame, PanelName.CENTER_LEFT);
        log.info("Opened MD Editor: {}", path);
    }

    /**
     * Context menu extender for FileBrowser2.
     * Adds "Open in MD Editor" for .md files.
     */
    private void extendContextMenu(Menu menu, Path path) {
        if (path == null) return;

        String name = path.getFileName().toString().toLowerCase();
        if (!name.endsWith(".md")) return;

        MenuItem item = new MenuItem(menu, SWT.PUSH);
        item.setText("Open in MD Editor");
        item.addListener(SWT.Selection, e -> openMdFile(path));
    }

}
