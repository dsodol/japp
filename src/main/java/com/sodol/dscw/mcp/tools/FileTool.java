package com.sodol.dscw.mcp.tools;

import java.util.List;

/**
 * Interface for MCP tools that operate on filesystem paths.
 * Provides access to the paths affected by the tool's execution.
 */
public interface FileTool {

    /**
     * Returns the paths affected by this tool's execution.
     * For operations with source and destination, destination is typically last.
     *
     * @return list of affected paths, or empty list if none
     */
    List<String> getAffectedPaths();
}
