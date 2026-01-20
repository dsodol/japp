package com.sodol.infra;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;

/**
 * Pass-through SandboxRegistry implementation that allows all paths.
 *
 * Used for git_warp_drive operations where the GUI controls which
 * directories are accessible (via project configuration) rather than
 * enforcing sandbox restrictions at the path resolution level.
 */
public class SandboxRegistryAllAllowed implements SandboxRegistry {

    @Override
    public Path resolve(String requestedPath) throws SandboxViolationException {
        return Path.of(requestedPath);
    }

    @Override
    public Map<String, Path> getRoots() {
        return Collections.emptyMap();
    }

    @Override
    public String getPathHelp() {
        return "Any filesystem path";
    }
}
