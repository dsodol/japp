package com.sodol.dscw.shared;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.UUID;

/**
 * Data class representing a text blurb for quick insertion.
 * Used by ClaudeFrame and HeadlessRiderFrame for saved text snippets.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class Blurb {

    private String id;
    private String content;
    private Instant createdAt;
    private Instant modifiedAt;

    /**
     * Default constructor for Jackson.
     */
    public Blurb() {
    }

    /**
     * Create a new blurb with generated id and timestamps.
     */
    public Blurb(String content) {
        this.id = UUID.randomUUID().toString();
        this.content = content;
        this.createdAt = Instant.now();
        this.modifiedAt = Instant.now();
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getModifiedAt() {
        return modifiedAt;
    }

    public void setModifiedAt(Instant modifiedAt) {
        this.modifiedAt = modifiedAt;
    }

    /**
     * Get a preview of the content (first line, truncated to 50 chars).
     */
    @JsonIgnore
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
        this.modifiedAt = Instant.now();
    }
}
