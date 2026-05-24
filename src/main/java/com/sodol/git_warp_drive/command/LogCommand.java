package com.sodol.git_warp_drive.command;

import java.nio.file.Path;

/**
 * Git log command.
 */
public final class LogCommand extends GitCommand {
    
    private Integer maxCount;
    private String since;
    private String until;
    private String author;
    private String grep;
    private boolean oneline;
    private String format;
    private boolean graph;
    private boolean decorate;
    private boolean all;
    private boolean stat;
    private boolean patch;
    private boolean follow;
    private String dateFormat;
    private String ref;
    private Path path;
    
    @Override
    public String subcommand() {
        return "log";
    }

    @Override
    public boolean isReadOnly() {
        return true;
    }
    
    public LogCommand maxCount(int n) {
        this.maxCount = n;
        return this;
    }
    
    public LogCommand since(String date) {
        this.since = date;
        return this;
    }
    
    public LogCommand until(String date) {
        this.until = date;
        return this;
    }
    
    public LogCommand author(String pattern) {
        this.author = pattern;
        return this;
    }
    
    public LogCommand grep(String pattern) {
        this.grep = pattern;
        return this;
    }
    
    public LogCommand oneline() {
        this.oneline = true;
        return this;
    }
    
    public LogCommand format(String format) {
        this.format = format;
        return this;
    }
    
    public LogCommand graph() {
        this.graph = true;
        return this;
    }
    
    public LogCommand decorate() {
        this.decorate = true;
        return this;
    }
    
    public LogCommand all() {
        this.all = true;
        return this;
    }
    
    public LogCommand stat() {
        this.stat = true;
        return this;
    }
    
    public LogCommand patch() {
        this.patch = true;
        return this;
    }

    public LogCommand follow() {
        this.follow = true;
        return this;
    }

    public LogCommand dateFormat(String format) {
        this.dateFormat = format;
        return this;
    }

    public LogCommand ref(String ref) {
        this.ref = ref;
        return this;
    }
    
    public LogCommand path(Path path) {
        this.path = path;
        return this;
    }
    
    public Integer maxCount() { return maxCount; }
    public String since() { return since; }
    public String until() { return until; }
    public String author() { return author; }
    public String grep() { return grep; }
    public boolean isOneline() { return oneline; }
    public String format() { return format; }
    public boolean isGraph() { return graph; }
    public boolean isDecorate() { return decorate; }
    public boolean isAll() { return all; }
    public boolean isStat() { return stat; }
    public boolean isPatch() { return patch; }
    public boolean isFollow() { return follow; }
    public String dateFormat() { return dateFormat; }
    public String ref() { return ref; }
    public Path path() { return path; }
}
