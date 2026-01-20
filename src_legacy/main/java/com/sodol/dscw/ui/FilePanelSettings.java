package com.sodol.dscw.ui;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for a FilePanel instance.
 * Keyed by panelId (the settingsKeyPrefix).
 */
public class FilePanelSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String panelId;
    @DS_ORM protected String path = "";
    @DS_ORM protected String sortColumn = "name";
    @DS_ORM protected boolean sortAscending = true;
    @DS_ORM protected int nameWidth = 200;
    @DS_ORM protected int sizeWidth = 80;
    @DS_ORM protected int dateWidth = 120;

    @Override
    public String[] getKeyFields() {
        return new String[] {"panelId"};
    }

    public String getPanelId() { return panelId; }
    public void setPanelId(String id) { this.panelId = id; }

    public String getPath() { return path; }
    public void setPath(String p) { this.path = p; }

    public String getSortColumn() { return sortColumn; }
    public void setSortColumn(String c) { this.sortColumn = c; }

    public boolean isSortAscending() { return sortAscending; }
    public void setSortAscending(boolean asc) { this.sortAscending = asc; }

    public int getNameWidth() { return nameWidth; }
    public void setNameWidth(int w) { this.nameWidth = w; }

    public int getSizeWidth() { return sizeWidth; }
    public void setSizeWidth(int w) { this.sizeWidth = w; }

    public int getDateWidth() { return dateWidth; }
    public void setDateWidth(int w) { this.dateWidth = w; }
}
