package com.sodol.git_warp_drive.command;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Git commit command.
 */
public final class CommitCommand extends GitCommand {

    private final List<String> messageParagraphs = new ArrayList<>();
    private final List<Path> paths = new ArrayList<>();
    private String messageFile;
    private boolean all;
    private boolean amend;
    private boolean allowEmpty;
    private boolean allowEmptyMessage;
    private boolean noVerify;
    private String author;

    @Override
    public String subcommand() {
        return "commit";
    }

    /**
     * Append a commit message paragraph. Real git's {@code -m} flag is repeatable;
     * each call adds another paragraph separated by a blank line in the final message.
     * Null is ignored.
     */
    public CommitCommand message(String paragraph) {
        if (paragraph != null) {
            this.messageParagraphs.add(paragraph);
        }
        return this;
    }

    /**
     * Read commit message from a file (git's {@code -F} / {@code --file}).
     * The path is sandbox-resolved at execution time.
     */
    public CommitCommand messageFile(String path) {
        this.messageFile = path;
        return this;
    }

    /**
     * Limit the commit to specific paths (git's trailing {@code -- <pathspec>}).
     * Only changes to these paths already staged in the index are committed; other
     * staged changes are left in the index. Confined to the work tree by git.
     */
    public CommitCommand path(Path path) {
        if (path != null) {
            this.paths.add(path);
        }
        return this;
    }

    /**
     * Stage all modified and deleted files before committing.
     */
    public CommitCommand all() {
        this.all = true;
        return this;
    }

    /**
     * Amend the previous commit.
     */
    public CommitCommand amend() {
        this.amend = true;
        return this;
    }

    /**
     * Allow creating a commit with no changes.
     */
    public CommitCommand allowEmpty() {
        this.allowEmpty = true;
        return this;
    }

    /**
     * Allow empty commit message.
     */
    public CommitCommand allowEmptyMessage() {
        this.allowEmptyMessage = true;
        return this;
    }

    /**
     * Bypass pre-commit and commit-msg hooks.
     */
    public CommitCommand noVerify() {
        this.noVerify = true;
        return this;
    }

    /**
     * Override the author.
     */
    public CommitCommand author(String author) {
        this.author = author;
        return this;
    }

    public List<String> messages() { return messageParagraphs; }
    public List<Path> paths() { return paths; }
    public String messageFile() { return messageFile; }
    public boolean isAll() { return all; }
    public boolean isAmend() { return amend; }
    public boolean isAllowEmpty() { return allowEmpty; }
    public boolean isAllowEmptyMessage() { return allowEmptyMessage; }
    public boolean isNoVerify() { return noVerify; }
    public String author() { return author; }
}
