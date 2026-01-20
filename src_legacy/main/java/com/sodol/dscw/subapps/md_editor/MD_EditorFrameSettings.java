package com.sodol.dscw.subapps.md_editor;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Per-instance settings for MD_EditorFrame.
 * Stores font size and other editor preferences per frame instance.
 */
public class MD_EditorFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected int fontSize = 14;  // Default 14px

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() {
        return instanceId;
    }

    public void setInstanceId(String id) {
        this.instanceId = id;
    }

    public int getFontSize() {
        return fontSize;
    }

    public void setFontSize(int size) {
        this.fontSize = size;
    }
}
