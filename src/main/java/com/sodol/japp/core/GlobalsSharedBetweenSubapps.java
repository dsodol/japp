package com.sodol.japp.core;

import java.io.IOException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * State shared between subapps (and the lower MCP tools layer) that must stay free of any
 * UI or application-graph dependency. Unlike {@link Globals}, this class names no {@code App}
 * or subapp type, so referencing it does not drag the japp application graph into a caller.
 *
 * <p>Editor-protected files: paths a TinyMCE editor has claimed (read-only or user mode).
 * The MCP write_file/edit tools reject writes to these so an MCP client cannot clobber a
 * document the user is editing. Keyed by canonical real path (case-insensitive) so the editor
 * and the tools agree no matter how the path was spelled. Thread-safe: written from the SWT
 * thread, read from MCP threads.
 */
public class GlobalsSharedBetweenSubapps {

    private static final Set<String> PROTECTED_FILES = ConcurrentHashMap.newKeySet();

    public static void protectFile(Path path) {
        if (path != null) PROTECTED_FILES.add(canonicalKey(path));
    }

    public static void unprotectFile(Path path) {
        if (path != null) PROTECTED_FILES.remove(canonicalKey(path));
    }

    public static boolean isFileProtected(Path path) {
        return path != null && PROTECTED_FILES.contains(canonicalKey(path));
    }

    /**
     * Canonical, case-insensitive key. Uses the same {@code toRealPath(NOFOLLOW)} as the
     * sandbox registry; falls back to a normalized absolute path for files that don't exist yet.
     */
    private static String canonicalKey(Path path) {
        try {
            return path.toRealPath(LinkOption.NOFOLLOW_LINKS).toString().toLowerCase();
        } catch (IOException e) {
            return path.toAbsolutePath().normalize().toString().toLowerCase();
        }
    }
}
