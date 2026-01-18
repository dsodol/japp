package com.sodol.japp.ui.options;

import com.sodol.dscw.mcp.generic.McpSettingsCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;

/**
 * Self-contained UI for MCP server configuration.
 * Handles layout, button wiring, and enable/disable state.
 * Caller provides callbacks for start/stop actions.
 */
public class McpServerCfgUI extends CfgUI {

    private final StartableStoppableServiceCfgUI serviceUI;
    private final CfgUI settingsUI;

    public McpServerCfgUI(Composite parent, McpSettingsCfg settings,
                          boolean running, boolean autoStart,
                          Runnable onStart, Runnable onStop) {
        super(new Composite(parent, SWT.NONE));
        getPanel().setLayout(new GridLayout(1, false));
        getPanel().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Service control
        serviceUI = new StartableStoppableServiceCfgUI(getPanel());
        serviceUI.setAutoStart(autoStart);
        serviceUI.getStartButton().setEnabled(!running);
        serviceUI.getStopButton().setEnabled(running);

        // Settings panel
        settingsUI = CfgEditUtils.generateUIFromCfg(getPanel(), "MCP Settings", settings);
        settingsUI.getPanel().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        settingsUI.setEnabled(!running);

        // Wire buttons
        serviceUI.getStartButton().addListener(SWT.Selection, e -> {
            serviceUI.getStartButton().setEnabled(false);
            serviceUI.getStopButton().setEnabled(true);
            settingsUI.setEnabled(false);
            onStart.run();
        });

        serviceUI.getStopButton().addListener(SWT.Selection, e -> {
            serviceUI.getStartButton().setEnabled(true);
            serviceUI.getStopButton().setEnabled(false);
            settingsUI.setEnabled(true);
            onStop.run();
        });
    }

    public boolean isAutoStart() {
        return serviceUI.isAutoStart();
    }

    @Override
    public void apply() {
        settingsUI.apply();
    }
}
