package com.sodol.japp.subapps.default_subapp;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.default_subapp.snippets.SnippetsFrame;
import com.sodol.japp.ui.options.OptionsDlg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

public class DefaultSubapp extends Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected FileBrowser2Frame fileBrowserFrame;
    protected LogFrame logFrame;
    protected LogViewTabProducer logViewTabProducer;
    protected MCPInspectorFrame mcpInspectorFrame;
    protected IconGeneratorFrame iconGeneratorFrame;
    protected TOCFrame tocFrame;
    protected SnippetsFrame snippetsFrame;
    protected CursorInfoFrame cursorInfoFrame;
    protected TypeSimFrame typeSimFrame;
    protected TokenCounterFrame tokenCounterFrame;
    protected McpProcessesFrame mcpProcessesFrame;
    protected WebBrowserFavorites browserFavorites;

    public DefaultSubapp(App app) {
        super(app);
        fileBrowserFrame = new FileBrowser2Frame(this);
        logFrame = new LogFrame(this);
        mcpInspectorFrame = new MCPInspectorFrame(this);
        iconGeneratorFrame = new IconGeneratorFrame(this);
        tocFrame = new TOCFrame(this);
        snippetsFrame = new SnippetsFrame(this);
        cursorInfoFrame = new CursorInfoFrame(this);
        typeSimFrame = new TypeSimFrame(this);
        tokenCounterFrame = new TokenCounterFrame(this);
        mcpProcessesFrame = new McpProcessesFrame(this);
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

        // Add context menu item for token counting
        fileBrowserFrame.addContextMenuExtender(this::addTokenCountMenuItem);

        browserFavorites = new WebBrowserFavorites();
        browserFavorites.loadCfg();
        MenuItem browserItem = new MenuItem(app.getMenu().getNewMenu(), SWT.PUSH);
        browserItem.setText("Web Browser");
        browserItem.addListener(SWT.Selection, e -> openBrowser(WebBrowserFrame.DEFAULT_URL));
        app.getToolbar().getSubappsSection().addButton("WB", "New Web Browser tab",
                () -> openBrowser(WebBrowserFrame.DEFAULT_URL));
    }

    /** Open a new WebView2 browser tab at the given URL; every call creates another tab. */
    public WebBrowserFrame openBrowser(String url) {
        WebBrowserFrame frame = new WebBrowserFrame(this, url);
        app.route(frame, frame.getDefaultPanel());
        app.showAndActivateFrame(frame);
        return frame;
    }

    public WebBrowserFavorites getBrowserFavorites() {
        return browserFavorites;
    }

    /**
     * Persist the favorites and rebuild the favorites bar of every open browser tab, including tabs of
     * other subapps whose browser frames extend WebBrowserFrame.
     */
    public void browserFavoritesChanged() {
        browserFavorites.saveCfg();
        for (ContentFrame frame : app.getAllFrames()) {
            if (frame instanceof WebBrowserFrame browser && !browser.isDisposed()) browser.rebuildFavoritesBar();
        }
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        if (frameClassName.equals(WebBrowserFrame.class.getName())) {
            return openBrowser(suffix == null ? null : suffix.path("url").asText(null));
        }
        return super.getOrCreateFrame(frameClassName, suffix);
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        frames.remove(frame);
    }

    private void addTokenCountMenuItem(Menu menu, Path path) {
        if (path == null) {
            return;
        }
        MenuItem item = new MenuItem(menu, SWT.PUSH);
        item.setText("Count Tokens");
        item.addListener(SWT.Selection, e -> tokenCounterFrame.countTokens(path));
    }

    @Override
    public void stopSubapp() {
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

    public CursorInfoFrame getCursorInfoFrame() {
        return cursorInfoFrame;
    }

    public LogFrame getLogFrame() {
        return logFrame;
    }

    public TokenCounterFrame getTokenCounterFrame() {
        return tokenCounterFrame;
    }

    public McpProcessesFrame getMcpProcessesFrame() {
        return mcpProcessesFrame;
    }
}
