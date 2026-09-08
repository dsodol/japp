package com.sodol.japp.apps;

import com.sodol.japp.core.BaseApp;
import com.sodol.japp.subapps.dir_sync.DirSyncSubapp;

/**
 * A japp shell dedicated to DirSync, for running the directory syncs on their own.
 *
 * <p>The subapp works in any japp application; this only forces it on, so that the window is
 * useful the moment it opens.
 */
public class DirSyncApp extends BaseApp {

    @Override
    protected boolean isSubappAlwaysEnabled(String className) {
        return className.equalsIgnoreCase(DirSyncSubapp.class.getName());
    }

    public static void main(String[] args) {
        new DirSyncApp().run(args);
    }

}
