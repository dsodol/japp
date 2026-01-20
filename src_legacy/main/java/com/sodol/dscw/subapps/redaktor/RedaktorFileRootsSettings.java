package com.sodol.dscw.subapps.redaktor;

import com.sodol.dscw.settings2.DS_MultiRowCollection;

import java.util.ArrayList;
import java.util.List;

/**
 * Collection class for Redaktor file roots.
 *
 * Stores the list of sandboxed directories that MCP clients can access.
 *
 * @see RedaktorFileRootRow Row class
 */
public class RedaktorFileRootsSettings implements DS_MultiRowCollection {

    private List<RedaktorFileRootRow> rows = new ArrayList<>();

    @Override
    public Class<?> getRowClass() { return RedaktorFileRootRow.class; }

    @Override
    public String[] getKeyFields() { return new String[] {"alias"}; }

    @Override
    public String getCollectionField() { return "rows"; }

    public List<RedaktorFileRootRow> getRows() { return rows; }
    public void setRows(List<RedaktorFileRootRow> rows) { this.rows = rows; }

    // Business methods

    public void add(RedaktorFileRootRow row) {
        rows.add(row);
    }

    public void remove(String alias) {
        rows.removeIf(row -> row.getAlias().equals(alias));
    }

    public RedaktorFileRootRow find(String alias) {
        return rows.stream()
            .filter(row -> row.getAlias().equals(alias))
            .findFirst()
            .orElse(null);
    }

    public boolean containsAlias(String alias) {
        return find(alias) != null;
    }
}
