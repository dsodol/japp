package com.sodol.dscw.mcp.tools.file_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.FileReadTool;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Incremental diff against the last version the assistant saw.
 *
 * First call on a path returns the whole file (like read_file) and establishes a
 * baseline in the FileSnapshotStore. Later calls return a unified diff of
 * on-disk changes since the previous call, then advance the baseline. Only delta
 * moves the baseline: changes made through write_file/edit are reported like any
 * other, and read_file does not consume a pending delta.
 *
 * Called without a path, sweeps all tracked files and lists which changed on disk.
 */
public class DeltaTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int DEFAULT_CONTEXT = 3;

    @Override
    public String getToolName() { return "delta"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "File to track/diff. Omit to sweep all tracked files "
            + "and list which changed on disk.");

        ObjectNode ctxProp = props.putObject("context");
        ctxProp.put("type", "integer");
        ctxProp.put("description", "Equal lines shown around each change (default 3)");

        ObjectNode keepProp = props.putObject("keep_baseline");
        keepProp.put("type", "boolean");
        keepProp.put("description", "Peek without consuming: report the diff but leave "
            + "the baseline where it was (default false).");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        return new ToolSchema("delta",
            "Incremental diff against the last version you saw. FIRST call on a path "
                + "returns the WHOLE file and starts tracking - use it instead of "
                + "read_file for files you will revisit. LATER calls return a unified "
                + "diff of every on-disk change since the previous call, your own "
                + "write_file/edit changes included, then advance the baseline (NOT "
                + "idempotent: each call consumes the pending delta; pass "
                + "keep_baseline=true to peek). Only delta moves the baseline; "
                + "read_file, write_file and edit do not. Call WITHOUT "
                + "a path to sweep all tracked files and list which changed.",
            inputSchema, 500_000, new ToolSchema.Hints(true, false, false, false));
    }

    private final SandboxRegistry registry;
    private final FileSnapshotStore snapshots;

    public DeltaTool(SandboxRegistry registry, FileSnapshotStore snapshots, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
        this.snapshots = snapshots;
    }

    @JsonProperty("path")
    @JsonPropertyDescription("File to track/diff; omit to sweep all tracked files")
    private String path;

    @JsonProperty("context")
    @JsonPropertyDescription("Equal lines shown around each change (default 3)")
    private Integer context;

    @JsonProperty("keep_baseline")
    @JsonPropertyDescription("Report the diff but leave the baseline unchanged")
    private Boolean keep_baseline;

    @Override
    public ToolResult run() {
        log.trace("delta: path={}, context={}, keep_baseline={}", path, context, keep_baseline);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }
        if (snapshots == null) {
            return ToolResult.error("No snapshot store configured.");
        }

        try {
            if (path == null || path.isEmpty()) {
                return sweep();
            }
            return deltaForPath();
        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("delta error: {}", e.getMessage(), e);
            return ToolResult.error("Delta error: " + e.getMessage());
        }
    }

    private ToolResult deltaForPath() throws Exception {
        Path real = registry.resolve(path);
        String key = real.toString();

        if (!Files.exists(real)) {
            if (snapshots.isTracked(key)) {
                snapshots.drop(key);
                notifyExecuted();
                return ToolResult.success("File deleted since last delta (tracking dropped): " + path);
            }
            return ToolResult.error("File not found: " + path);
        }
        if (Files.isDirectory(real)) {
            return ToolResult.error("Path is a directory: " + path);
        }
        if (Files.size(real) > FileSnapshotStore.MAX_TRACKED_FILE_BYTES) {
            return ToolResult.error("File too large to track (over "
                + FileSnapshotStore.MAX_TRACKED_FILE_BYTES + " bytes): " + path);
        }

        byte[] current = Files.readAllBytes(real);
        if (UnifiedDiff.looksBinary(current)) {
            return ToolResult.error("Binary file, delta not supported: " + path);
        }

        byte[] baseline = snapshots.getBaseline(key);
        if (baseline == null) {
            snapshots.track(key, current);
            notifyExecuted();
            return ToolResult.success("[delta: baseline established for " + path
                + " - full content follows]\n\n" + new String(current, StandardCharsets.UTF_8));
        }

        String diff = UnifiedDiff.diff(path + " (baseline)", path + " (current)",
            new String(baseline, StandardCharsets.UTF_8),
            new String(current, StandardCharsets.UTF_8),
            context != null ? context : DEFAULT_CONTEXT);

        notifyExecuted();
        if (diff == null) {
            return ToolResult.success("No changes since last delta: " + path);
        }
        boolean keep = keep_baseline != null && keep_baseline;
        if (!keep) {
            snapshots.track(key, current);
        }
        return ToolResult.success(diff + (keep ? "\n[delta: baseline kept - the same diff will be reported again]" : ""));
    }

    private ToolResult sweep() throws Exception {
        List<String> tracked = snapshots.trackedPaths();
        if (tracked.isEmpty()) {
            return ToolResult.success("No files tracked yet - call delta with a path to start tracking.");
        }

        List<String> changed = new ArrayList<>();
        List<String> deleted = new ArrayList<>();
        int unchanged = 0;
        for (String key : tracked) {
            Path real = Path.of(key);
            if (!Files.exists(real)) {
                deleted.add(key);
                snapshots.drop(key);
                continue;
            }
            byte[] current = Files.readAllBytes(real);
            if (Arrays.equals(current, snapshots.getBaseline(key))) {
                unchanged++;
            } else {
                changed.add(key);
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Delta sweep: ").append(tracked.size()).append(" tracked, ")
            .append(changed.size()).append(" changed, ")
            .append(unchanged).append(" unchanged, ")
            .append(deleted.size()).append(" deleted.");
        for (String key : changed) {
            sb.append("\nchanged: ").append(key);
        }
        for (String key : deleted) {
            sb.append("\ndeleted (tracking dropped): ").append(key);
        }
        if (!changed.isEmpty()) {
            sb.append("\n\nCall delta with a path to see its diff.");
        }

        notifyExecuted();
        return ToolResult.success(sb.toString());
    }
}
