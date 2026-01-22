package com.sodol.japp.versioner.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Represents a file root in the Versioner system.
 * Used for both JSON serialization (HTTP) and database mapping.
 */
public class FileRoot implements DS_Cfg {

    @DS_ORM
    protected int id;

    @DS_ORM
    protected String name;

    @DS_ORM
    protected String description;

    @DS_ORM
    protected String ignore;

    @DS_ORM
    protected String createdAt;

    public FileRoot() {
    }

    public FileRoot(String name, String description, String ignore) {
        this.name = name;
        this.description = description;
        this.ignore = ignore;
    }

    // Getters and setters

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getIgnore() {
        return ignore;
    }

    public void setIgnore(String ignore) {
        this.ignore = ignore;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public String toString() {
        return "FileRoot{id=" + id + ", name='" + name + "'}";
    }
}
