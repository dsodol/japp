package com.sodol.japp.subapps.redaktor;

import java.util.ArrayList;
import java.util.List;

/**
 * Collection class for Redaktor file roots.
 *
 * Stores the list of sandboxed directories that MCP clients can access.
 *
 * @see RedaktorFileRootRow Row class
 */
public class RedaktorFileRootsSettings  {

    private List<RedaktorFileRootRow> rows = new ArrayList<>();

    public Class<?> getRowClass() { return RedaktorFileRootRow.class; }

    public String[] getKeyFields() { return new String[] {"alias"}; }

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
