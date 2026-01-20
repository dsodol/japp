package com.sodol.dscw.subapps.texteditor;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for TextEditorFrame (multi-instance).
 *
 * Persists per-instance:
 * - Cursor position (line and column)
 * - Scroll position
 */
public class TextEditorFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected int cursorLine = 0;
    @DS_ORM protected int cursorColumn = 0;
    @DS_ORM protected int scrollPosition = 0;

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

    public int getCursorLine() { return cursorLine; }
    public void setCursorLine(int cursorLine) { this.cursorLine = cursorLine; }

    public int getCursorColumn() { return cursorColumn; }
    public void setCursorColumn(int cursorColumn) { this.cursorColumn = cursorColumn; }

    public int getScrollPosition() { return scrollPosition; }
    public void setScrollPosition(int scrollPosition) { this.scrollPosition = scrollPosition; }
}
