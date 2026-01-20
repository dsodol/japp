package com.sodol.dscw.options_dlg;

import com.sodol.dscw.FrameId;
import com.sodol.dscw.PanelName;

/**
 * Data model for frame-to-panel mapping in the Layouts page.
 */
public class FrameMappingRow {
    private FrameId frameId;
    private String frameTitle;
    private PanelName panel;
    private PanelName originalPanel;

    public FrameMappingRow(FrameId frameId, String frameTitle, PanelName panel) {
        this.frameId = frameId;
        this.frameTitle = frameTitle;
        this.panel = panel;
        this.originalPanel = panel;
    }

    public FrameId getFrameId() {
        return frameId;
    }

    public String getFrameTitle() {
        return frameTitle;
    }

    public PanelName getPanel() {
        return panel;
    }

    public void setPanel(PanelName panel) {
        this.panel = panel;
    }

    public PanelName getOriginalPanel() {
        return originalPanel;
    }

    public boolean hasChanged() {
        return panel != originalPanel;
    }
}
