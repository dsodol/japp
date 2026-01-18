package com.sodol.japp.ui.options;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;

/**
 * UI building block for startable/stoppable services.
 * Contains Start/Stop buttons and Auto-start checkbox.
 * Creator wires all events and manages state.
 */
public class StartableStoppableServiceCfgUI extends CfgUI {

    private final Button startBtn;
    private final Button stopBtn;
    private final Button autoStartCheck;

    public StartableStoppableServiceCfgUI(Composite parent) {
        super(new Composite(parent, SWT.NONE));
        RowLayout layout = new RowLayout(SWT.HORIZONTAL);
        layout.center = true;
        getPanel().setLayout(layout);
        getPanel().setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        startBtn = new Button(getPanel(), SWT.PUSH);
        startBtn.setText("Start");

        stopBtn = new Button(getPanel(), SWT.PUSH);
        stopBtn.setText("Stop");

        autoStartCheck = new Button(getPanel(), SWT.CHECK);
        autoStartCheck.setText("Auto-start on launch");
    }

    public Button getStartButton() {
        return startBtn;
    }

    public Button getStopButton() {
        return stopBtn;
    }

    public boolean isAutoStart() {
        return autoStartCheck.getSelection();
    }

    public void setAutoStart(boolean v) {
        autoStartCheck.setSelection(v);
    }
}
