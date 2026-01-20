package com.sodol.dscw;

import com.sodol.dscw.layouts.DSLayout;
import com.sodol.dscw.layouts.LayoutName;
import org.eclipse.swt.graphics.Font;

import java.util.List;

public interface FrameManager {

    public void showAndActivate(FrameId frameId);

    void activate(FrameId frameId);

    public DSLayout getLayout();

    public void route(FrameId frameId, PanelName targetPanelName);

    /**
     * Route a frame to a panel with optional persistence.
     *
     * @param frameId Frame identifier
     * @param targetPanelName Target panel
     * @param persist If true, saves location to settings. Use false during restoration.
     */
    public void route(FrameId frameId, PanelName targetPanelName, boolean persist);

    public void hide(FrameId frameId);

    public PanelName getLocation(FrameId frameId);

    public List<ContentFrame> getAllFrames();

    public void setTabOrder(PanelName panelName, List<FrameId> frameIds);

    public void register(ContentFrame frame);

    public void removeFrame(ContentFrame frame);

    public <T extends ContentFrame> T getFrameByType(Class<T> type);

    /**
     * Add a listener to be notified when a file is selected.
     */
    public void addFileSelectionListener(FileSelectionListener listener);

    /**
     * Remove a file selection listener.
     */
    public void removeFileSelectionListener(FileSelectionListener listener);

    /**
     * Notify all frames that the global app font has changed.
     */
    public void notifyGlobalFontChanged(Font font);

    /**
     * Notify all frames that the chat input font has changed.
     */
    public void notifyChatInputFontChanged(Font font);

    /**
     * Switch to a different layout.
     */
    public void switchLayout(LayoutName name);

    /**
     * Save current layout name to settings.
     */
    public void saveCurrentLayout();
}
