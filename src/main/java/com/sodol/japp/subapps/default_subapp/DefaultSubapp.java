package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.App;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.default_subapp.snippets.SnippetsFrame;
import com.sodol.japp.ui.options.OptionsDlg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class DefaultSubapp extends Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected FileBrowser2Frame fileBrowserFrame;
    protected LogFrame logFrame;
    protected LogViewTabProducer logViewTabProducer;
    protected MCPInspectorFrame mcpInspectorFrame;
    protected IconGeneratorFrame iconGeneratorFrame;
    protected TOCFrame tocFrame;
    protected SnippetsFrame snippetsFrame;
    protected WebView2Frame webView2Frame;

    /*
    protected AppInfoFrame appInfoFrame;
    protected QuickViewFrame quickViewFrame;
    protected SnippetsFrame snippetsFrame;
    protected ReferenceSingletonContentFrame referenceFrame;
    protected CursorInfoFrame cursorInfoFrame;
    protected TestChatInputFrame testChatInputFrame;
    protected DiffViewerFrame diffViewerFrame;
*/

    public DefaultSubapp(App app) {
        super(app);
        fileBrowserFrame = new FileBrowser2Frame(this);
        logFrame = new LogFrame(this);
        mcpInspectorFrame = new MCPInspectorFrame(this);
        iconGeneratorFrame = new IconGeneratorFrame(this);
        tocFrame = new TOCFrame(this);
        snippetsFrame = new SnippetsFrame(this);
        webView2Frame = new WebView2Frame(this);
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

    public WebView2Frame getWebView2Frame() {
        return webView2Frame;
    }
}
