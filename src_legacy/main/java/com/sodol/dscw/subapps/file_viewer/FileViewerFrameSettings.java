package com.sodol.dscw.subapps.file_viewer;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for FileViewerFrame (multi-instance).
 *
 * Persists per-instance:
 * - View mode (RENDERED or SOURCE for HTML/Markdown)
 * - Image zoom mode
 */
public class FileViewerFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected boolean showingSource = false;
    @DS_ORM protected String imageZoomMode = "FIT";

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

    public boolean isShowingSource() { return showingSource; }
    public void setShowingSource(boolean showingSource) { this.showingSource = showingSource; }

    public String getImageZoomMode() { return imageZoomMode; }
    public void setImageZoomMode(String imageZoomMode) { this.imageZoomMode = imageZoomMode; }
}
