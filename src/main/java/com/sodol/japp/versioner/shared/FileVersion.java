package com.sodol.japp.versioner.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Represents a version of a file in the Versioner system.
 * Maps to the 'versions' table.
 * Forms a linked list via prevVersionId for version history.
 */
public class FileVersion implements DS_Cfg {

    @DS_ORM
    protected long versionId;

    @DS_ORM
    protected int fileId;

    @DS_ORM
    protected Long prevVersionId;  // null for first version

    @DS_ORM
    protected String content;  // Base64-encoded, only populated for download

    @DS_ORM
    protected String contentHash;  // SHA-256 hex string

    @DS_ORM
    protected long sizeBytes;

    @DS_ORM
    protected String fileModifiedAt;  // from client filesystem

    @DS_ORM
    protected String clientIp;

    @DS_ORM
    protected String machineName;

    @DS_ORM
    protected String serverReceivedAt;

    public FileVersion() {
    }

    // Getters and setters

    public long getVersionId() {
        return versionId;
    }

    public void setVersionId(long versionId) {
        this.versionId = versionId;
    }

    public int getFileId() {
        return fileId;
    }

    public void setFileId(int fileId) {
        this.fileId = fileId;
    }

    public Long getPrevVersionId() {
        return prevVersionId;
    }

    public void setPrevVersionId(Long prevVersionId) {
        this.prevVersionId = prevVersionId;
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

    public String getServerReceivedAt() {
        return serverReceivedAt;
    }

    public void setServerReceivedAt(String serverReceivedAt) {
        this.serverReceivedAt = serverReceivedAt;
    }

    @Override
    public String toString() {
        return "FileVersion{versionId=" + versionId + ", fileId=" + fileId + ", sizeBytes=" + sizeBytes + "}";
    }
}
