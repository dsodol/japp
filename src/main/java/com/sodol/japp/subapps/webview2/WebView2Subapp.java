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

    protected VW_03_Frame vw03Frame;
    protected DshtmlEditorPocFrame dshtmlEditorPocFrame;
    protected VW_Interop_Test_01 interopTest01;
    protected VW_Interop_Test_02 interopTest02;
    protected VW_Interop_Test_03 interopTest03;
    protected VW_Interop_Test_04 interopTest04;

    public WebView2Subapp(App app) {
        super(app);
        vw03Frame = new VW_03_Frame(this);
        dshtmlEditorPocFrame = new DshtmlEditorPocFrame(this);
        interopTest01 = new VW_Interop_Test_01(this);
        interopTest02 = new VW_Interop_Test_02(this);
        interopTest03 = new VW_Interop_Test_03(this);
        interopTest04 = new VW_Interop_Test_04(this);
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
