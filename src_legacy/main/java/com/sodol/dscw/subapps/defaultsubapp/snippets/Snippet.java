package com.sodol.dscw.subapps.defaultsubapp.snippets;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

/**
 * Data class representing a snippet.
 * Uses Jackson annotations to match external JSON format with capitalized field names.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class Snippet {

    @JsonProperty("Id")
    private String id;

    @JsonProperty("Title")
    private String title;

    @JsonProperty("Content")
    private String content;

    @JsonProperty("CreatedAt")
    private Instant createdAt;

    @JsonProperty("ModifiedAt")
    private Instant modifiedAt;

    @JsonProperty("Order")
    private int order;

    /**
     * Default constructor for Jackson.
     */
    public Snippet() {
    }

    /**
     * Create a new snippet with generated id and timestamps.
     */
    public Snippet(String title, String content) {
        this.id = UUID.randomUUID().toString();
        this.title = title;
        this.content = content;
        this.createdAt = Instant.now();
        this.modifiedAt = Instant.now();
        this.order = 0;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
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

    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    /**
     * Get a preview of the content (first line, truncated).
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
     * Get display text for list (preview with title if present).
     */
    @JsonIgnore
    public String getDisplayText() {
        String preview = getPreview();
        if (title != null && !title.isEmpty()) {
            return preview + " [" + title + "]";
        }
        return preview;
    }

    /**
     * Get the sort key (title if present, otherwise content).
     */
    @JsonIgnore
    public String getSortKey() {
        if (title != null && !title.isEmpty()) {
            return title.toLowerCase();
        }
        return content != null ? content.toLowerCase() : "";
    }

    /**
     * Check if snippet matches search term (case-insensitive).
     */
    public boolean matches(String searchTerm) {
        if (searchTerm == null || searchTerm.isEmpty()) {
            return true;
        }
        String lowerSearch = searchTerm.toLowerCase();
        if (title != null && title.toLowerCase().contains(lowerSearch)) {
            return true;
        }
        if (content != null && content.toLowerCase().contains(lowerSearch)) {
            return true;
        }
        return false;
    }

    /**
     * Update modified timestamp.
     */
    public void touch() {
        this.modifiedAt = Instant.now();
    }
}
