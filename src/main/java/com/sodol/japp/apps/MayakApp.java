package com.sodol.japp.apps;

import com.sodol.japp.core.BaseApp;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.mayak.MayakSubapp;

public class MayakApp extends BaseApp {

    @Override
    protected boolean isSubappAlwaysEnabled(String className) {
        if (className.equalsIgnoreCase(MayakSubapp.class.getName())) {
            return true;
        }
        return false;
    }

    @Override
    protected void initSubapp(Subapp subapp) {
        if (subapp instanceof MayakSubapp mayakSubapp) {
            mayakSubapp.setAutoStart(true);
        }
        super.initSubapp(subapp);
    }

    public static void main(String[] args) {
        new MayakApp().run(args);
    }

}
