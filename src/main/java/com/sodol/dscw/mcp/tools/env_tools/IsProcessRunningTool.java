package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

/**
 * Check if a process with the given PID is currently running.
 */
public class IsProcessRunningTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "is_process_running"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pidProp = props.putObject("pid");
        pidProp.put("type", "integer");
        pidProp.put("description", "Process ID to check");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("pid");

        return new ToolSchema("is_process_running",
            "Checks if a process with the given PID is currently running.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    public IsProcessRunningTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Process ID to check")
    private Integer pid;

    @Override
    public ToolResult run() {
        log.trace("is_process_running: pid={}", pid);

        try {
            boolean running = ProcessHandle.of(pid)
                .map(ProcessHandle::isAlive)
                .orElse(false);

            ObjectNode result = JSON.createObjectNode();
            result.put("pid", pid);
            result.put("running", running);

            log.debug("is_process_running: pid={}, running={}", pid, running);
            notifyExecuted();
            return ToolResult.success(JSON.writeValueAsString(result));

        } catch (Exception e) {
            log.error("is_process_running error: {}", e.getMessage(), e);
            return ToolResult.error("is_process_running error: " + e.getMessage());
        }
    }
}
