package com.sodol.japp.subapps.default_subapp.snippets;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;

import java.util.UUID;

/**
 * Data class representing a snippet.
 * Uses ORM annotations for persistence.
 */
public class Snippet implements DS_Cfg {

    @DS_ORM @DS_Key protected String id;
    @DS_ORM protected String title;
    @DS_ORM protected String content;
    @DS_ORM protected int order;
    // Keyboard shortcut as formatted by SnippetsFrame.formatShortcut, e.g. "Alt+D"; null if none
    @DS_ORM protected String shortcut;

    /**
     * Default constructor for ORM.
     */
    public Snippet() {
    }

    /**
     * Create a new snippet with generated id.
     */
    public Snippet(String title, String content) {
        this.id = UUID.randomUUID().toString();
        this.title = title;
        this.content = content;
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

    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    public String getShortcut() {
        return shortcut;
    }

    public void setShortcut(String shortcut) {
        this.shortcut = shortcut;
    }

    /**
     * Get a preview of the content (first line, truncated).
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
     * Get display text for list (preview with title if present).
     */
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
        if (shortcut != null && shortcut.toLowerCase().contains(lowerSearch)) {
            return true;
        }
        return false;
    }
}
