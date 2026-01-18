package com.sodol.japp.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;

import java.util.UUID;

/**
 * Data class representing a text blurb for quick insertion.
 * Used by ClaudeFrame for saved text snippets.
 * Uses ORM annotations for persistence.
 */
public class Blurb implements DS_Cfg {

    @DS_ORM @DS_Key protected String id;
    @DS_ORM protected String content;
    @DS_ORM protected long createdAt;
    @DS_ORM protected long modifiedAt;

    /**
     * Default constructor for ORM.
     */
    public Blurb() {
    }

    /**
     * Create a new blurb with generated id and timestamps.
     */
    public Blurb(String content) {
        this.id = UUID.randomUUID().toString();
        this.content = content;
        this.createdAt = System.currentTimeMillis();
        this.modifiedAt = System.currentTimeMillis();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getModifiedAt() {
        return modifiedAt;
    }

    public void setModifiedAt(long modifiedAt) {
        this.modifiedAt = modifiedAt;
    }

    /**
     * Get a preview of the content (first line, truncated to 50 chars).
     */
    public String getPreview() {
        if (content == null || content.isEmpty()) {
            return "";
        }

        int newlineIndex = content.indexOf('\n');
        String firstLine = (newlineIndex >= 0) ? content.substring(0, newlineIndex) : content;

        if (firstLine.length() > 50) {
            return firstLine.substring(0, 47) + "...";
        }
        return firstLine;
    }

    /**
     * Update modified timestamp.
     */
    public void touch() {
        this.modifiedAt = System.currentTimeMillis();
    }
}
