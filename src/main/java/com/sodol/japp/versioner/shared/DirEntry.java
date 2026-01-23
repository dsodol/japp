package com.sodol.japp.versioner.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Represents a directory in the Versioner file hierarchy.
 * Maps to the 'dirs' table.
 */
public class DirEntry implements DS_Cfg {

    @DS_ORM
    protected int dirId;

    @DS_ORM
    protected int rootId;

    @DS_ORM
    protected Integer parentId;  // null for root-level directories

    @DS_ORM
    protected String name;

    @DS_ORM
    protected boolean isDeleted;

    @DS_ORM
    protected String createdAt;

    public DirEntry() {
    }

    public DirEntry(int rootId, Integer parentId, String name) {
        this.rootId = rootId;
        this.parentId = parentId;
        this.name = name;
    }

    // Getters and setters

    public int getDirId() {
        return dirId;
    }

    public void setDirId(int dirId) {
        this.dirId = dirId;
    }

    public int getRootId() {
        return rootId;
    }

    public void setRootId(int rootId) {
        this.rootId = rootId;
    }

    public Integer getParentId() {
        return parentId;
    }

    public void setParentId(Integer parentId) {
        this.parentId = parentId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isDeleted() {
        return isDeleted;
    }

    public void setDeleted(boolean deleted) {
        isDeleted = deleted;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public String toString() {
        return "DirEntry{dirId=" + dirId + ", name='" + name + "', parentId=" + parentId + "}";
    }
}
