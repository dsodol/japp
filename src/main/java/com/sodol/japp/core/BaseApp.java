package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_SingleRowCfg;

public class BaseApp extends BaseApp_GUI_Foundation implements DS_SingleRowCfg {
    public static void main(String[] args) {
        new BaseApp().run(args);
    }
}
