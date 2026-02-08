package com.sodol.japp.subapps.default_subapp.token_counter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Data model for a node in the token count tree.
 * Represents either a file or directory with token count information.
 */
public class TokenCountNode {

    public static final int COUNT_PENDING = -1;
    public static final int COUNT_ERROR = -2;
    public static final int COUNT_BINARY = -3;

    protected final Path path;
    protected final boolean isDirectory;
    protected final List<TokenCountNode> children = new ArrayList<>();
    protected TokenCountNode parent;

    protected int tokenCount = COUNT_PENDING;
    protected String errorMessage;

    public TokenCountNode(Path path) {
        this.path = path;
        this.isDirectory = Files.isDirectory(path);
    }

    public Path getPath() {
        return path;
    }

    public String getName() {
        Path fileName = path.getFileName();
        return fileName != null ? fileName.toString() : path.toString();
    }

    public boolean isDirectory() {
        return isDirectory;
    }

    public List<TokenCountNode> getChildren() {
        return children;
    }

    public void addChild(TokenCountNode child) {
        child.parent = this;
        children.add(child);
    }

    public TokenCountNode getParent() {
        return parent;
    }

    public int getTokenCount() {
        return tokenCount;
    }

    public void setTokenCount(int tokenCount) {
        this.tokenCount = tokenCount;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    /**
     * Get aggregated token count for directories (sum of children).
     * For files, returns the file's token count.
     */
    public int getAggregatedCount() {
        if (!isDirectory) {
            return tokenCount;
        }
        int sum = 0;
        for (TokenCountNode child : children) {
            int childCount = child.getAggregatedCount();
            if (childCount >= 0) {
                sum += childCount;
            }
        }
        return sum;
    }

    /**
     * Check if all descendants have been counted.
     */
    public boolean isCountComplete() {
        if (!isDirectory) {
            return tokenCount != COUNT_PENDING;
        }
        for (TokenCountNode child : children) {
            if (!child.isCountComplete()) {
                return false;
            }
        }
        return true;
    }
}
