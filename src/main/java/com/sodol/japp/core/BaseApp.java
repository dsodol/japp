package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Combo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class BaseApp extends BaseApp_GUI_Foundation implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private Combo layoutCombo;

    public static void main(String[] args) {
        new BaseApp().run(args);
    }

    @Override
    protected void init(String[] args) {
        super.init(args);

        //statusBar.populateDemo();
        //toolbar.populateDemo();

        layoutCombo = new Combo(toolbar.getSectionRight(), SWT.DROP_DOWN | SWT.READ_ONLY);
        toolbar.requestLayout();

    }

}
