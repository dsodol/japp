package com.sodol.dscw.mcp.tools.file_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.FileReadTool;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistry;
import java.util.ArrayList;
import com.sodol.infra.SandboxViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.FileSystems;
import java.nio.file.attribute.FileTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * List directory contents within a sandboxed file root.
 *
 * This tool allows MCP clients (like Claude) to explore file system structure
 * without exposing real filesystem paths. All paths are virtual, starting with
 * a root alias (e.g., /docs/reports/file.txt).
 *
 * Features:
 * - Virtual paths hide real filesystem structure
 * - Optional recursive listing of subdirectories
 * - Optional glob pattern filtering (e.g., *.java)
 * - Tree output format to minimize token usage
 * - Special "/" path lists available roots
 *
 * Security:
 * - All paths validated through SandboxRegistry
 * - Path traversal attacks blocked
 * - Real paths never exposed in output
 */
public class ListDirTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int DEFAULT_LIMIT = 50;

    private List<String> affectedPaths;

    @Override
    public String getToolName() { return "list_dir"; }

    @Override
    public List<String> getAffectedPaths() { return affectedPaths; }

    public static ToolSchema schema(SandboxRegistry registry) {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Virtual path (e.g., /docs/subdir). Use \"/\" to list available roots.");

        ObjectNode recursiveProp = props.putObject("recursive");
        recursiveProp.put("type", "boolean");
        recursiveProp.put("description", "List subdirectories recursively (default: false)");

        ObjectNode patternProp = props.putObject("pattern");
        patternProp.put("type", "string");
        patternProp.put("description", "Glob pattern to filter results (e.g., *.java, *.txt)");

        ObjectNode limitProp = props.putObject("limit");
        limitProp.put("type", "integer");
        limitProp.put("description", "Maximum entries to return for recursive listing (default: 50)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        List<String> rootKeys = new ArrayList<>(registry.getRoots().keySet());
        String roots = String.join(", ", rootKeys);
        String desc = "List directory contents within a sandboxed file root.\n" +
                      registry.getPathHelp() + "\n" +
                      "Use path \"/\" to list available roots.";
        if (!roots.isEmpty()) {
            desc += "\n\nAvailable roots: " + roots;
        }

        return new ToolSchema("list_dir", desc, inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    private final SandboxRegistry registry;
    private final boolean showHidden;

    public ListDirTool(SandboxRegistry registry, boolean showHidden, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
        this.showHidden = showHidden;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Virtual path (e.g., /docs/subdir). Use \"/\" to list available roots.")
    private String path;

    @JsonProperty(required = false)
    @JsonPropertyDescription("List subdirectories recursively (default: false)")
    private Boolean recursive;

    @JsonProperty(required = false)
    @JsonPropertyDescription("Glob pattern to filter results (e.g., *.java, *.txt)")
    private String pattern;

    @JsonProperty(required = false)
    @JsonPropertyDescription("Maximum entries to return for recursive listing (default: 50)")
    private Integer limit;

    @Override
    public ToolResult run() {
        log.trace("list_dir: path={}, recursive={}, pattern={}", path, recursive, pattern);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        // Special case: "/" lists available roots
        if ("/".equals(path) || path == null || path.isEmpty()) {
            return listRoots(registry);
        }

        // Resolve and validate path
        Path realPath;
        try {
            realPath = registry.resolve(path);
        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        }

        // Verify it's a directory
        if (!Files.isDirectory(realPath)) {
            return ToolResult.error("Not a directory: " + path);
        }

        // Build tree output
        try {
            String tree = buildTree(realPath, registry, path);
            this.affectedPaths = List.of(path);
            notifyExecuted();
            return ToolResult.success(tree);
        } catch (IOException e) {
            log.error("Error listing directory: {}", e.getMessage(), e);
            return ToolResult.error("Error listing directory: " + e.getMessage());
        }
    }

    private ToolResult listRoots(SandboxRegistry registry) {
        List<String> roots = new ArrayList<>(registry.getRoots().keySet());
        if (roots.isEmpty()) {
            return ToolResult.error("No file roots configured.\n\n" +
                "Ask the administrator to configure file roots in Options.");
        }

        try {
            ArrayNode result = JSON.createArrayNode();
            for (String alias : roots) {
                ObjectNode node = JSON.createObjectNode();
                node.put("name", alias);
                node.put("type", "dir");
                result.add(node);
            }
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));
        } catch (Exception e) {
            return ToolResult.error("Error formatting roots: " + e.getMessage());
        }
    }

    private String buildTree(Path rootPath, SandboxRegistry registry, String virtualRoot) throws IOException {
        PathMatcher matcher = null;

        if (pattern != null && !pattern.isEmpty()) {
            matcher = FileSystems.getDefault().getPathMatcher("glob:" + pattern);
        }

        boolean isRecursive = recursive != null && recursive;

        ArrayNode result;
        if (isRecursive) {
            int maxLimit = (limit != null) ? limit : DEFAULT_LIMIT;
            int[] counter = {0};
            result = buildTreeRecursive(rootPath, matcher, counter, maxLimit);

            if (counter[0] >= maxLimit) {
                ObjectNode wrapper = JSON.createObjectNode();
                wrapper.put("warning", "Results truncated at " + maxLimit + " entries. Use pattern filter or specify subdirectory.");
                wrapper.put("limit", maxLimit);
                wrapper.set("entries", result);
                return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(wrapper);
            }
        } else {
            result = buildTreeFlat(rootPath, matcher);
        }

        return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result);
    }

    private ArrayNode buildTreeFlat(Path dir, PathMatcher matcher) throws IOException {
        ArrayNode result = JSON.createArrayNode();

        try (Stream<Path> entries = Files.list(dir)) {
            List<Path> sortedEntries = entries.sorted((a, b) -> {
                // Directories first, then files, both alphabetically
                boolean aDir = Files.isDirectory(a);
                boolean bDir = Files.isDirectory(b);
                if (aDir != bDir) {
                    return aDir ? -1 : 1;
                }
                return a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString());
            }).toList();

            for (Path entry : sortedEntries) {
                String name = entry.getFileName().toString();

                // Skip hidden files/directories if showHidden is false
                if (!showHidden && name.startsWith(".")) {
                    continue;
                }

                boolean isDir = Files.isDirectory(entry);

                // Apply pattern filter (only to files, directories always shown)
                if (matcher != null && !isDir) {
                    if (!matcher.matches(entry.getFileName())) {
                        continue;
                    }
                }

                ObjectNode node = createEntryNode(entry, name, isDir);
                result.add(node);
            }
        }

        return result;
    }

    private ObjectNode createEntryNode(Path entry, String name, boolean isDir) throws IOException {
        ObjectNode node = JSON.createObjectNode();
        node.put("name", name);
        node.put("type", isDir ? "dir" : "file");

        if (!isDir) {
            node.put("size", Files.size(entry));
        }

        FileTime mtime = Files.getLastModifiedTime(entry);
        String modified = mtime.toInstant()
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .format(TIME_FORMAT);
        node.put("modified", modified);

        return node;
    }

    private ArrayNode buildTreeRecursive(Path currentDir, PathMatcher matcher, int[] counter, int maxLimit) throws IOException {
        ArrayNode result = JSON.createArrayNode();

        try (Stream<Path> entries = Files.list(currentDir)) {
            List<Path> sortedEntries = entries.sorted((a, b) -> {
                boolean aDir = Files.isDirectory(a);
                boolean bDir = Files.isDirectory(b);
                if (aDir != bDir) {
                    return aDir ? -1 : 1;
                }
                return a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString());
            }).toList();

            for (Path entry : sortedEntries) {
                if (counter[0] >= maxLimit) {
                    break;
                }

                String name = entry.getFileName().toString();

                // Skip hidden files/directories if showHidden is false
                if (!showHidden && name.startsWith(".")) {
                    continue;
                }

                boolean isDir = Files.isDirectory(entry);

                if (isDir) {
                    // Check if directory contains any matching files (if pattern specified)
                    boolean hasMatches = true;
                    if (matcher != null) {
                        hasMatches = hasMatchingFiles(entry, matcher);
                    }

                    if (hasMatches) {
                        counter[0]++;
                        ObjectNode node = createEntryNode(entry, name, true);
                        ArrayNode children = buildTreeRecursive(entry, matcher, counter, maxLimit);
                        node.set("children", children);
                        result.add(node);
                    }
                } else {
                    // Apply pattern filter to files
                    if (matcher != null) {
                        if (!matcher.matches(entry.getFileName())) {
                            continue;
                        }
                    }
                    counter[0]++;
                    ObjectNode node = createEntryNode(entry, name, false);
                    result.add(node);
                }
            }
        }

        return result;
    }

    private boolean hasMatchingFiles(Path dir, PathMatcher matcher) {
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.anyMatch(p -> {
                if (Files.isDirectory(p)) return false;
                // Also skip hidden files in pattern matching
                if (!showHidden && p.getFileName().toString().startsWith(".")) return false;
                return matcher.matches(p.getFileName());
            });
        } catch (IOException e) {
            return false;
        }
    }
}
