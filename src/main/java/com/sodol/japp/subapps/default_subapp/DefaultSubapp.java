package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.options.OptionsDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.MenuItem;

public class DefaultSubapp implements Subapp {

    protected FileBrowser2Frame fileBrowserFrame;
    protected LogFrame logFrame;
    protected LogViewTabProducer logViewTabProducer;
    protected MCPInspectorFrame mcpInspectorFrame;

    /*
    protected AppInfoFrame appInfoFrame;
    protected QuickViewFrame quickViewFrame;
    protected SnippetsFrame snippetsFrame;
    protected ReferenceSingletonContentFrame referenceFrame;
    protected CursorInfoFrame cursorInfoFrame;
    protected IconGeneratorFrame iconGeneratorFrame;
    protected TestChatInputFrame testChatInputFrame;
    protected TOCFrame tocFrame;
    protected DiffViewerFrame diffViewerFrame;
*/

    protected final App app;

    public DefaultSubapp(App app) {
        this.app = app;
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, String id) {
        // Extract simple name if fully qualified
        String simpleName = frameClassName.contains(".")
            ? frameClassName.substring(frameClassName.lastIndexOf('.') + 1)
            : frameClassName;

        return switch (simpleName) {
            case "FileBrowser2Frame" -> fileBrowserFrame;
            case "LogFrame" -> logFrame;
            default -> null;
        };
    }

/*
    @Override
    public ContentFrame findExistingFrame(Class<? extends ContentFrame> frameClass, String id) {
        // Singletons: just check if it's our frame class
        if (frameClass == FileBrowser2Frame.class) {
            return fileBrowserFrame;
        }
        if (frameClass == LogFrame.class) {
            return logFrame;
        }
        return null;
    }
*/

    @Override
    public void initSubapp() {
        fileBrowserFrame = new FileBrowser2Frame(this);
        logFrame = new LogFrame(this);
        logViewTabProducer = new LogViewTabProducer(logFrame, () -> getApp().getAppClasses());
        OptionsDialog.addTabProducer(logViewTabProducer);

        // Add Options menu item for Log View
        MenuItem logViewItem = new MenuItem(app.getMenu().getOptionsMenu(), SWT.PUSH);
        logViewItem.setText("Log &View...");
        logViewItem.addListener(SWT.Selection, e -> {
            OptionsDialog dialog = new OptionsDialog(app.getShell(), logViewTabProducer);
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
}
