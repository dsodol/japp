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
 * Kill a process by PID using forcible termination.
 */
public class KillProcessTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "kill_process"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pidProp = props.putObject("pid");
        pidProp.put("type", "integer");
        pidProp.put("description", "Process ID to kill");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("pid");

        return new ToolSchema("kill_process",
            "Kills a process by PID using forcible termination. Only for CLI utilities started by runJavaUtilityClassWithoutCompilation.",
            inputSchema, new ToolSchema.Hints(false, true, false, false));
    }

    public KillProcessTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Process ID to kill")
    private Integer pid;

    @Override
    public ToolResult run() {
        log.trace("kill_process: pid={}", pid);

        try {
            var handle = ProcessHandle.of(pid);
            if (handle.isEmpty()) {
                ObjectNode result = JSON.createObjectNode();
                result.put("pid", pid);
                result.put("killed", false);
                result.put("reason", "process not found");
                return ToolResult.success(JSON.writeValueAsString(result));
            }

            boolean killed = handle.get().destroyForcibly();

            ObjectNode result = JSON.createObjectNode();
            result.put("pid", pid);
            result.put("killed", killed);

            log.info("kill_process: pid={}, killed={}", pid, killed);
            notifyExecuted();
            return ToolResult.success(JSON.writeValueAsString(result));

        } catch (Exception e) {
            log.error("kill_process error: {}", e.getMessage(), e);
            return ToolResult.error("kill_process error: " + e.getMessage());
        }
    }
}
