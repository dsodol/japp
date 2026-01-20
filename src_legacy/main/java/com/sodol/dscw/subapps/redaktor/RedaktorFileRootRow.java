package com.sodol.dscw.subapps.redaktor;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_Settings;

/**
 * Row class for Redaktor file roots.
 *
 * Each row represents a sandboxed directory that MCP clients can access.
 *
 * @see RedaktorFileRootsSettings Collection class
 */
public class RedaktorFileRootRow implements DS_Settings {

    @DS_ORM protected String alias = "";
    @DS_ORM protected String path = "";

    public RedaktorFileRootRow() {}

    public RedaktorFileRootRow(String alias, String path) {
        this.alias = alias;
        this.path = path;
    }

    public String getAlias() { return alias; }
    public void setAlias(String alias) { this.alias = alias; }

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
}
