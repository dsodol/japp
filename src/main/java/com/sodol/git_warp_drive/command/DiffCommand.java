package com.sodol.git_warp_drive.command;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Git diff command.
 */
public final class DiffCommand extends GitCommand {
    
    private String commitA;
    private String commitB;
    private boolean staged;  // --staged / --cached
    private boolean stat;
    private boolean shortStat;
    private boolean numstat;
    private boolean nameOnly;
    private boolean nameStatus;
    private boolean patch;
    private boolean noPatch;
    private boolean check;
    private Integer unified;  // context lines
    private final List<Path> paths = new ArrayList<>();
    
    @Override
    public String subcommand() {
        return "diff";
    }

    @Override
    public boolean isReadOnly() {
        return true;
    }
    
    /**
     * Diff between working tree and HEAD (or specified commit).
     */
    public DiffCommand commit(String commit) {
        this.commitA = commit;
        return this;
    }
    
    /**
     * Diff between two commits.
     */
    public DiffCommand between(String a, String b) {
        this.commitA = a;
        this.commitB = b;
        return this;
    }
    
    /**
     * Diff staged changes against HEAD.
     */
    public DiffCommand staged() {
        this.staged = true;
        return this;
    }
    
    public DiffCommand stat() {
        this.stat = true;
        return this;
    }
    
    public DiffCommand shortStat() {
        this.shortStat = true;
        return this;
    }
    
    public DiffCommand numstat() {
        this.numstat = true;
        return this;
    }
    
    public DiffCommand nameOnly() {
        this.nameOnly = true;
        return this;
    }
    
    public DiffCommand nameStatus() {
        this.nameStatus = true;
        return this;
    }
    
    public DiffCommand patch() {
        this.patch = true;
        return this;
    }
    
    public DiffCommand noPatch() {
        this.noPatch = true;
        return this;
    }
    
    public DiffCommand check() {
        this.check = true;
        return this;
    }
    
    public DiffCommand unified(int lines) {
        this.unified = lines;
        return this;
    }
    
    public DiffCommand path(Path path) {
        this.paths.add(path);
        return this;
    }
    
    public String commitA() { return commitA; }
    public String commitB() { return commitB; }
    public boolean isStaged() { return staged; }
    public boolean isStat() { return stat; }
    public boolean isShortStat() { return shortStat; }
    public boolean isNumstat() { return numstat; }
    public boolean isNameOnly() { return nameOnly; }
    public boolean isNameStatus() { return nameStatus; }
    public boolean isPatch() { return patch; }
    public boolean isNoPatch() { return noPatch; }
    public boolean isCheck() { return check; }
    public Integer unified() { return unified; }
    public List<Path> paths() { return paths; }
}
