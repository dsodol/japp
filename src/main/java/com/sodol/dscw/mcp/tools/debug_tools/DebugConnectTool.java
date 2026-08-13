package com.sodol.dscw.mcp.tools.debug_tools;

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
 * Connect to running app via JDWP.
 */
public class DebugConnectTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_connect"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_connect",
            "Connects to running app via JDWP and starts event listener. Required before other debug operations.",
            inputSchema, new ToolSchema.Hints(false, false, false, false));
    }

    public DebugConnectTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugConnect: starting");

        DebugSession session = DebugSession.getInstance();

        if (session.isConnected()) {
            return ToolResult.error("Already connected to JVM on port " + session.getConnectedPort() + ". Call debug_disconnect first.");
        }

        try {
            int port = session.readDebugPort();
            session.connect(port);

            log.info("Connected to JVM on port {}", port);
            notifyExecuted();
            return ToolResult.success("Connected to JVM on port " + port + ". Event listener started.\n" +
                "Use debug_break to set breakpoints, debug_suspend to pause, debug_status to check state.");

        } catch (Exception e) {
            log.error("debugConnect error: {}", e.getMessage(), e);
            session.cleanup();
            return ToolResult.error("Failed to connect: " + e.getMessage());
        }
    }
}
