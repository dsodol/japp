package com.sodol.japp.subapps.default_subapp;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.default_subapp.snippets.SnippetsFrame;
import com.sodol.japp.ui.options.OptionsDlg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;

public class DefaultSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected FileBrowser2Frame fileBrowserFrame;
    protected LogFrame logFrame;
    protected LogViewTabProducer logViewTabProducer;
    protected MCPInspectorFrame mcpInspectorFrame;
    protected IconGeneratorFrame iconGeneratorFrame;
    protected TOCFrame tocFrame;
    protected SnippetsFrame snippetsFrame;

    /*
    protected AppInfoFrame appInfoFrame;
    protected QuickViewFrame quickViewFrame;
    protected SnippetsFrame snippetsFrame;
    protected ReferenceSingletonContentFrame referenceFrame;
    protected CursorInfoFrame cursorInfoFrame;
    protected TestChatInputFrame testChatInputFrame;
    protected DiffViewerFrame diffViewerFrame;
*/

    protected final App app;

    protected final Map<String, ContentFrame> frames = new HashMap<>();

    protected void addFrame(ContentFrame frame) {
        frames.put(frame.getClass().getName(), frame);
    }

    public DefaultSubapp(App app) {
        this.app = app;

        fileBrowserFrame = new FileBrowser2Frame(this);
        addFrame(fileBrowserFrame);

        logFrame = new LogFrame(this);
        addFrame(logFrame);

        mcpInspectorFrame = new MCPInspectorFrame(this);
        addFrame(mcpInspectorFrame);


        iconGeneratorFrame = new IconGeneratorFrame(this);
        addFrame(iconGeneratorFrame);

        tocFrame = new TOCFrame(this);
        addFrame(tocFrame);

        snippetsFrame = new SnippetsFrame(this);
        addFrame(snippetsFrame);
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        ContentFrame frame = frames.get(frameClassName);
        if (frame != null && suffix != null) {
            frame.loadPersistenceSuffix(suffix);
        }
        return frame;
    }

    @Override
    public void initSubapp() {
        logViewTabProducer = new LogViewTabProducer(logFrame, () -> getApp().getAppClasses());
        OptionsDlg.addTabProducer(logViewTabProducer);

        // Add Options menu item for Log View
        MenuItem logViewItem = new MenuItem(app.getMenu().getOptionsMenu(), SWT.PUSH);
        logViewItem.setText("Log &View...");
        logViewItem.addListener(SWT.Selection, e -> {
            OptionsDlg dialog = new OptionsDlg(app.getShell(), logViewTabProducer);
            dialog.open();
        });
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {

    }

    @Override
    public boolean canCreateNew() {
        return false;
    }

    @Override
    public String getMenuLabel() {
        return "";
    }

    @Override
    public void stopSubapp() {

    }

    @Override
    public App getApp() {
        return app;
    }

    public LogViewTabProducer getLogViewTabProducer() {
        return logViewTabProducer;
    }

    public FileBrowser2Frame getFileBrowserFrame() {
        return fileBrowserFrame;
    }

    public TOCFrame getTocFrame() {
        return this.tocFrame;
    }

    public SnippetsFrame getSnippetsFrame() {
        return snippetsFrame;
    }
}
