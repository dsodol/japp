package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class BaseApp extends BaseApp_GUI_Foundation implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Layout switcher (initialized in onFrameManagerReady)
    private Combo layoutCombo;



    public static void main(String[] args) {
        new BaseApp().run(args);
    }

    @Override
    protected void init(String[] args) {
        super.init(args);

        toolbar.setText("Toolbar");
        statusBar.setText("Status");

/*
        // Label "A" in toolbar left section
        Label toolbarLabel = new Label(toolbar.getLeftSection(), SWT.NONE);
        toolbarLabel.setText("A");
        toolbarLabel.setFont(toolbar.font);

        // Label "A" in status bar left section
        Label statusLabel = new Label(statusBar.getLeftSection(), SWT.NONE);
        statusLabel.setText("A");
        statusLabel.setFont(statusBar.font);

        Composite rightSection = toolbar.getRightSection();
        layoutCombo = new Combo(rightSection, SWT.DROP_DOWN | SWT.READ_ONLY);
        layoutCombo.setFont(toolbar.font);
        layoutCombo.add("Test Item");
        layoutCombo.select(0);

        Button testBtn = new Button(rightSection, SWT.PUSH);
        testBtn.setText("Test");
        testBtn.setFont(toolbar.font);

        toolbar.layout(true, true);
        statusBar.layout(true, true);
*/
    }

}
