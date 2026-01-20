package com.sodol.dscw.subapps.gitwatch;

import com.sodol.dscw.settings2.DS_MultiRowCollection;

import java.util.ArrayList;
import java.util.List;

/**
 * Collection class for GitWatch repos persistence.
 * Holds all watched repositories as a list.
 */
public class GitWatchReposSettings implements DS_MultiRowCollection {

    private List<GitWatchRepoRow> rows = new ArrayList<>();

    @Override
    public Class<?> getRowClass() {
        return GitWatchRepoRow.class;
    }

    @Override
    public String[] getKeyFields() {
        return new String[] {"path"};
    }

    @Override
    public String getCollectionField() {
        return "rows";
    }

    public List<GitWatchRepoRow> getRows() { return rows; }
    public void setRows(List<GitWatchRepoRow> rows) { this.rows = rows; }
}
