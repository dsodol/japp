package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.FrameId;
import com.sodol.japp.core.Subapp;

public class DefaultSubapp implements Subapp {
    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        return null;
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        return null;
    }

    @Override
    public void initSubapp() {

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
        return null;
    }
}
