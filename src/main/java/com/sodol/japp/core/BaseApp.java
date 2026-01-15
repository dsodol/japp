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

        statusBar.setText("Status");

        // Left section content
        Label leftLabel = new Label(toolbar.getSectionLeft(), SWT.NONE);
        leftLabel.setText("Left");
        Button leftBtn = new Button(toolbar.getSectionLeft(), SWT.PUSH);
        leftBtn.setText("Btn");
        Combo leftCombo = new Combo(toolbar.getSectionLeft(), SWT.DROP_DOWN | SWT.READ_ONLY);
        leftCombo.add("Option 1");
        leftCombo.select(0);

        // Center section content
        Label centerLabel = new Label(toolbar.getSectionCenter(), SWT.NONE);
        centerLabel.setText("Center");
        Button centerBtn = new Button(toolbar.getSectionCenter(), SWT.PUSH);
        centerBtn.setText("Btn");
        Combo centerCombo = new Combo(toolbar.getSectionCenter(), SWT.DROP_DOWN | SWT.READ_ONLY);
        centerCombo.add("Option 1");
        centerCombo.select(0);

        // Right section content
        Label rightLabel = new Label(toolbar.getSectionRight(), SWT.NONE);
        rightLabel.setText("Right");
        Button rightBtn = new Button(toolbar.getSectionRight(), SWT.PUSH);
        rightBtn.setText("Btn");
        Combo rightCombo = new Combo(toolbar.getSectionRight(), SWT.DROP_DOWN | SWT.READ_ONLY);
        rightCombo.add("Option 1");
        rightCombo.select(0);

        toolbar.requestLayout();
    }

}
