package com.sodol.japp.versioner.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Represents a file in the Versioner file hierarchy.
 * Maps to the 'files' table.
 * Does not contain file content - just metadata and pointer to latest version.
 */
public class FileInfo implements DS_Cfg {

    @DS_ORM
    protected int fileId;

    @DS_ORM
    protected int dirId;

    @DS_ORM
    protected String name;

    @DS_ORM
    protected Long lastVersionId;  // null until first version uploaded

    @DS_ORM
    protected boolean isDeleted;

    @DS_ORM
    protected String createdAt;

    public FileInfo() {
    }

    public FileInfo(int dirId, String name) {
        this.dirId = dirId;
        this.name = name;
    }

    // Getters and setters

    public int getFileId() {
        return fileId;
    }

    public void setFileId(int fileId) {
        this.fileId = fileId;
    }

    public int getDirId() {
        return dirId;
    }

    public void setDirId(int dirId) {
        this.dirId = dirId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Long getLastVersionId() {
        return lastVersionId;
    }

    public void setLastVersionId(Long lastVersionId) {
        this.lastVersionId = lastVersionId;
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
        return "FileInfo{fileId=" + fileId + ", name='" + name + "', dirId=" + dirId + "}";
    }
}
