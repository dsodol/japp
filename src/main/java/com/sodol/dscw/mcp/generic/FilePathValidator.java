package com.sodol.dscw.mcp.generic;

import java.nio.file.Path;

/**
 * Validates virtual paths and returns real filesystem paths.
 * Provided by client code when enabling file transfer.
 */
@FunctionalInterface
public interface FilePathValidator {
    /**
     * Validate a virtual path and return the real filesystem path.
     *
     * @param virtualPath Client-provided path (e.g., "/docs/file.txt")
     * @param forUpload true = create/write, false = read
     * @return Real filesystem path
     * @throws Exception with user-friendly message if invalid
     */
    Path validateAndResolve(String virtualPath, boolean forUpload) throws Exception;
}
