package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.FrameId;
import com.sodol.japp.core.Subapp;

public class DefaultSubapp implements Subapp {

    protected FileBrowser2Frame fileBrowserFrame;
/*
    protected AppInfoFrame appInfoFrame;
    protected LogFrame logFrame;
    protected QuickViewFrame quickViewFrame;
    protected SnippetsFrame snippetsFrame;
    protected MCPInspectorFrame mcpInspectorFrame;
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
    public ContentFrame getOrCreateFrameFromId(FrameId frameId) {
        return switch(frameId.getFrameClass().getSimpleName()) {

            case "FileBrowser2Frame" -> fileBrowserFrame;

            default -> null;
        };
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        return null;
    }

    @Override
    public void initSubapp() {
        fileBrowserFrame = new FileBrowser2Frame(this);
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
}
