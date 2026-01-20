package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for FileBrowser2Frame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code currentDirectory} — current directory path</li>
 *   <li>{@code sortColumn} — sort column name</li>
 *   <li>{@code sortAscending} — sort direction</li>
 *   <li>{@code nameColumnWidth}, {@code sizeColumnWidth}, {@code modifiedColumnWidth} — column widths</li>
 * </ul>
 */
public class FileBrowser2FrameSettings implements DS_SingleRowSettings {

    private static final String DEFAULT_DIRECTORY = System.getProperty("user.home");

    @DS_ORM protected String currentDirectory = DEFAULT_DIRECTORY;
    @DS_ORM protected String sortColumn = "name";
    @DS_ORM protected boolean sortAscending = true;
    @DS_ORM protected int nameColumnWidth = 200;
    @DS_ORM protected int sizeColumnWidth = 80;
    @DS_ORM protected int modifiedColumnWidth = 140;

    /**
     * Validate and fix directory after load.
     * Call this after AppSettings2.load() to ensure directory exists.
     */
    public void validateDirectory() {
        if (currentDirectory == null || currentDirectory.isEmpty()
                || !new java.io.File(currentDirectory).isDirectory()) {
            currentDirectory = DEFAULT_DIRECTORY;
        }
    }

    public String getCurrentDirectory() { return currentDirectory; }
    public void setCurrentDirectory(String currentDirectory) { this.currentDirectory = currentDirectory; }

    public String getSortColumn() { return sortColumn; }
    public void setSortColumn(String sortColumn) { this.sortColumn = sortColumn; }

    public boolean isSortAscending() { return sortAscending; }
    public void setSortAscending(boolean sortAscending) { this.sortAscending = sortAscending; }

    public int getNameColumnWidth() { return nameColumnWidth; }
    public void setNameColumnWidth(int nameColumnWidth) { this.nameColumnWidth = nameColumnWidth; }

    public int getSizeColumnWidth() { return sizeColumnWidth; }
    public void setSizeColumnWidth(int sizeColumnWidth) { this.sizeColumnWidth = sizeColumnWidth; }

    public int getModifiedColumnWidth() { return modifiedColumnWidth; }
    public void setModifiedColumnWidth(int modifiedColumnWidth) { this.modifiedColumnWidth = modifiedColumnWidth; }
}
