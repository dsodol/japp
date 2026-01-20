package com.sodol.japp.apps;

import com.sodol.japp.core.BaseApp;
import com.sodol.japp.subapps.sputnik_ide.Sputnik_IDE_Subapp;

public class Sputnik_IDE_App extends BaseApp {

    @Override
    protected boolean isSubappAlwaysEnabled(String className) {
        return className.equalsIgnoreCase(Sputnik_IDE_Subapp.class.getName());
    }

    public static void main(String[] args) {
        new Sputnik_IDE_App().run(args);
    }
}
