package com.sodol.japp.cli_util_apps;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PathValidator - Validates file paths for Claude Code hooks.
 *
 * Validates that all file paths in a tool call are within allowed directory roots.
 * Designed for use with Claude Code PreToolUse hooks to enforce directory sandboxing.
 *
 * Usage:
 *   java PathValidator.java --wd "C:\project" --roots "C:\path1" "C:\path2" < tool_call.json
 *
 * Arguments:
 *   --wd PATH       Working directory for logs (required)
 *   --roots PATH... Allowed directory roots (required, at least one)
 *
 * Input (stdin): JSON with tool name and parameters
 *   {"tool_name": "Read", "tool_input": {"file_path": "C:\\project\\file.txt"}}
 *
 * Output:
 *   Exit 0 = ALLOW (all paths valid)
 *   Exit 1 = DENY (path outside roots or cannot extract)
 *   Denial reason printed to stdout
 *
 * Fail-closed: If path cannot be extracted or validated, DENY.
 *
 * Logs written to: {wd}/logs/PathValidator/PathValidator_running_{PID}.log
 */
public class PathValidator {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Tool name -> parameter key(s) containing file paths
    private static final Map<String, List<String>> TOOL_PATH_PARAMS = Map.of(
        "Read", List.of("file_path"),
        "Edit", List.of("file_path"),
        "Write", List.of("file_path"),
        "Glob", List.of("path"),
        "Grep", List.of("path"),
        "MultiEdit", List.of("file_path")
    );

    public static void main(String[] args) {
        Path workingDir = null;
        List<Path> roots = new ArrayList<>();

        // Parse arguments
        for (int i = 0; i < args.length; i++) {
            if ("--wd".equals(args[i]) && i + 1 < args.length) {
                workingDir = Path.of(args[++i]);
            } else if ("--roots".equals(args[i])) {
                // Collect all following non-flag arguments as roots
                while (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                    i++;
                    Path root = Path.of(args[i]);
                    if (Files.isDirectory(root)) {
                        try {
                            roots.add(toRealPathLenient(root));
                        } catch (IOException e) {
                            System.err.println("Warning: Cannot resolve root: " + args[i]);
                        }
                    } else {
                        System.err.println("Warning: Not a directory: " + args[i]);
                    }
                }
            }
        }

        // Validate arguments
        if (workingDir == null) {
            System.out.println("DENIED: --wd parameter required");
            System.exit(1);
            return;
        }

        if (roots.isEmpty()) {
            System.out.println("DENIED: --roots parameter required with at least one path");
            System.exit(1);
            return;
        }

        // Initialize logging
        AppLogger.initializeWithConsole(workingDir, PathValidator.class, Level.DEBUG);
        log.info("PID: {}", ProcessHandle.current().pid());
        log.info("Working directory: {}", workingDir);
        log.info("Allowed roots: {}", roots);

        try {
            String json = readStdin();
            log.debug("Input JSON: {}", json);

            if (json == null || json.isBlank()) {
                deny("No input received on stdin");
                return;
            }

            String toolName = extractJsonString(json, "tool_name");
            if (toolName == null) {
                toolName = extractJsonString(json, "tool");
            }
            if (toolName == null) {
                deny("Cannot extract tool_name from input");
                return;
            }
            log.debug("Tool name: {}", toolName);

            List<String> pathParams = TOOL_PATH_PARAMS.get(toolName);
            if (pathParams == null) {
                deny("Unknown tool: " + toolName);
                return;
            }

            // Extract tool_input object
            String toolInput = extractJsonObject(json, "tool_input");
            if (toolInput == null) {
                toolInput = extractJsonObject(json, "input");
            }
            if (toolInput == null) {
                toolInput = extractJsonObject(json, "params");
            }
            if (toolInput == null) {
                deny("Cannot extract tool_input/input/params from input");
                return;
            }
            log.debug("Tool input: {}", toolInput);

            // Validate each path parameter
            for (String paramKey : pathParams) {
                String pathStr = extractJsonString(toolInput, paramKey);
                if (pathStr == null) {
                    deny("Cannot extract '" + paramKey + "' from tool input");
                    return;
                }
                log.debug("Validating path '{}' for param '{}'", pathStr, paramKey);

                if (!validatePath(pathStr, roots)) {
                    deny("Path outside allowed roots: " + pathStr);
                    return;
                }
                log.debug("Path validated: {}", pathStr);
            }

            // All paths valid
            allow(toolName);

        } catch (Exception e) {
            log.error("Validation error", e);
            deny("Error: " + e.getMessage());
        }
    }

    private static String readStdin() throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(System.in))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    /**
     * Simple JSON string extraction without external dependencies.
     * Handles escaped quotes within values.
     */
    private static String extractJsonString(String json, String key) {
        // Pattern: "key": "value" or "key":"value"
        // Handle escaped quotes in value
        String pattern = "\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"";
        Matcher m = Pattern.compile(pattern).matcher(json);
        if (m.find()) {
            // Unescape the value
            return m.group(1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\/", "/")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t");
        }
        return null;
    }

    /**
     * Extract a JSON object value (everything between { }).
     * Simple brace counting - works for non-nested string braces.
     */
    private static String extractJsonObject(String json, String key) {
        String searchKey = "\"" + key + "\"";
        int keyIdx = json.indexOf(searchKey);
        if (keyIdx < 0) return null;

        int colonIdx = json.indexOf(':', keyIdx + searchKey.length());
        if (colonIdx < 0) return null;

        int braceStart = json.indexOf('{', colonIdx);
        if (braceStart < 0) return null;

        int depth = 1;
        int i = braceStart + 1;
        boolean inString = false;
        boolean escape = false;

        while (i < json.length() && depth > 0) {
            char c = json.charAt(i);
            if (escape) {
                escape = false;
            } else if (c == '\\') {
                escape = true;
            } else if (c == '"') {
                inString = !inString;
            } else if (!inString) {
                if (c == '{') depth++;
                else if (c == '}') depth--;
            }
            i++;
        }

        if (depth == 0) {
            return json.substring(braceStart, i);
        }
        return null;
    }

    private static boolean validatePath(String pathStr, List<Path> roots) {
        try {
            Path path = Path.of(pathStr);
            Path canonical = toRealPathLenient(path);
            log.trace("Canonical path: {}", canonical);

            for (Path root : roots) {
                if (canonical.startsWith(root)) {
                    log.trace("Path {} is under root {}", canonical, root);
                    return true;
                }
            }
            log.debug("Path {} not under any root", canonical);
            return false;
        } catch (Exception e) {
            log.debug("Path validation failed for '{}': {}", pathStr, e.getMessage());
            return false; // Fail-closed
        }
    }

    /**
     * Resolve to real path without following symlinks.
     * Same logic as SandboxRegistryRealPaths.
     */
    private static Path toRealPathLenient(Path path) throws IOException {
        // Normalize without following links
        Path normalized = path.toAbsolutePath().normalize();

        // If exists, get real path (resolves .. and case on Windows)
        if (Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)) {
            return normalized.toRealPath(LinkOption.NOFOLLOW_LINKS);
        }

        // Path doesn't exist yet - walk up to find existing ancestor
        Path current = normalized;
        List<Path> missing = new ArrayList<>();

        while (current != null && !Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
            missing.add(0, current.getFileName());
            current = current.getParent();
        }

        if (current == null) {
            // Nothing exists - just return normalized
            return normalized;
        }

        // Resolve from existing ancestor
        Path result = current.toRealPath(LinkOption.NOFOLLOW_LINKS);
        for (Path part : missing) {
            result = result.resolve(part);
        }
        return result;
    }

    private static void allow(String toolName) {
        log.info("ALLOW: {} - all paths validated", toolName);
        System.exit(0);
    }

    private static void deny(String reason) {
        log.warn("DENY: {}", reason);
        System.out.println("DENIED: " + reason);
        System.exit(1);
    }
}
