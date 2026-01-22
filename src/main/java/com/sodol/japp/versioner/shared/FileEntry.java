package com.sodol.japp.versioner.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Represents a file entry (version) in the Versioner system.
 * Each upload creates a new entry - versions are never overwritten.
 */
public class FileEntry implements DS_Cfg {

    @DS_ORM
    protected long id;

    @DS_ORM
    protected int fileRootId;

    @DS_ORM
    protected String relativePath;

    @DS_ORM
    protected String content;  // Base64-encoded for JSON transport

    @DS_ORM
    protected String contentHash;  // SHA-256 hex string

    @DS_ORM
    protected long sizeBytes;

    @DS_ORM
    protected String fileCreatedAt;

    @DS_ORM
    protected String fileModifiedAt;

    @DS_ORM
    protected String clientIp;

    @DS_ORM
    protected String machineName;

    @DS_ORM
    protected String clientReadAt;

    @DS_ORM
    protected String serverReceivedAt;

    public FileEntry() {
    }

    // Getters and setters

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public int getFileRootId() {
        return fileRootId;
    }

    public void setFileRootId(int fileRootId) {
        this.fileRootId = fileRootId;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String contentHash) {
        this.contentHash = contentHash;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public String getFileCreatedAt() {
        return fileCreatedAt;
    }

    public void setFileCreatedAt(String fileCreatedAt) {
        this.fileCreatedAt = fileCreatedAt;
    }

    public String getFileModifiedAt() {
        return fileModifiedAt;
    }

    public void setFileModifiedAt(String fileModifiedAt) {
        this.fileModifiedAt = fileModifiedAt;
    }

    public String getClientIp() {
        return clientIp;
    }

    public void setClientIp(String clientIp) {
        this.clientIp = clientIp;
    }

    public String getMachineName() {
        return machineName;
    }

    public void setMachineName(String machineName) {
        this.machineName = machineName;
    }

    public String getClientReadAt() {
        return clientReadAt;
    }

    public void setClientReadAt(String clientReadAt) {
        this.clientReadAt = clientReadAt;
    }

    public String getServerReceivedAt() {
        return serverReceivedAt;
    }

    public void setServerReceivedAt(String serverReceivedAt) {
        this.serverReceivedAt = serverReceivedAt;
    }

    @Override
    public String toString() {
        return "FileEntry{id=" + id + ", rootId=" + fileRootId + ", path='" + relativePath + "', size=" + sizeBytes + "}";
    }
}
