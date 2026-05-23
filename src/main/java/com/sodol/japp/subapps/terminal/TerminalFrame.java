package com.sodol.japp.subapps.terminal;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.layout.FillLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Step 1: minimal terminal frame.
 *
 * Hosts a single TerminalCanvas filling the frame. Multi-instance numbering and
 * everything else (ConPTY, persistence) comes in later steps.
 */
public class TerminalFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final int instanceNumber;
    private TerminalCanvas canvas;

    public TerminalFrame(Subapp owner, int instanceNumber) {
        super(owner);
        this.instanceNumber = instanceNumber;
    }

    @Override
    public String getTitle() {
        return "Terminal #" + instanceNumber;
    }

    public int getInstanceNumber() {
        return instanceNumber;
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        log.info("Creating TerminalFrame #{} content (step 1)", instanceNumber);
        setLayout(new FillLayout());

        // Use the app's configured monospaced font, sized in points, and the app's
        // DPI scale so the canvas renders at the correct physical size on any display.
        canvas = new TerminalCanvas(this, monospacedFontStyle(),
                getApp().getDpiScaleX(), getApp().getDpiScaleY());
    }

    /**
     * Read the app's current default monospaced font as a FontStyle.
     * Single source of truth for both initial creation and config-change updates.
     */
    private FontStyle monospacedFontStyle() {
        FontDataCfg fontCfg = getApp().getDefaultMonospacedFontDataCfg();
        return new FontStyle(fontCfg.getName(), fontCfg.getHeight());
    }

    /**
     * Called when app configuration changes (e.g. user edits the default
     * monospaced font in Options). Re-read the font and update the canvas.
     */
    @Override
    public void onAppConfigChanged() {
        if (canvas != null && !canvas.isDisposed()) {
            canvas.setFontStyle(monospacedFontStyle());
        }
    }
}
