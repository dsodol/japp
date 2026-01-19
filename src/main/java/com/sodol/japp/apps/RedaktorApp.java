package com.sodol.japp.apps;

import com.sodol.japp.core.BaseApp;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.mayak.MayakSubapp;
import com.sodol.japp.subapps.redaktor.RedaktorMcpSubapp;

public class RedaktorApp extends BaseApp {

    @Override
    protected boolean isSubappAlwaysEnabled(String className) {
        if (className.equalsIgnoreCase(RedaktorMcpSubapp.class.getName())) {
            return true;
        }
        return false;
    }

    @Override
    protected void initSubapp(Subapp subapp) {
        if (subapp instanceof RedaktorMcpSubapp mayakSubapp) {
            mayakSubapp.setAutoStart(true);
        }
        super.initSubapp(subapp);
    }

    public static void main(String[] args) {
        new RedaktorApp().run(args);
    }

}
