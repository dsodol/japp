package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.App;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Subapp for WebView2 browser control experimentation and development.
 * This is a project on its own — see docs/ds_webview2.md for evolution history.
 */
public class WebView2Subapp extends Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected VW_01_Frame vw01Frame;
    protected VW_02_Frame vw02Frame;

    public WebView2Subapp(App app) {
        super(app);
        vw01Frame = new VW_01_Frame(this);
        vw02Frame = new VW_02_Frame(this);
    }

    @Override
    public void initSubapp() {
        log.info("Initializing WebView2Subapp");
    }

    @Override
    public void stopSubapp() {
        log.info("Stopping WebView2Subapp");
    }

}
