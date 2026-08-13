package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.jdi.event.LocatableEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Resume and wait for breakpoint.
 */
public class DebugContinueTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_continue"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_continue",
            "Resumes and blocks until a breakpoint is hit or timeout (30s).",
            inputSchema, new ToolSchema.Hints(false, false, false, false));
    }

    public DebugContinueTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugContinue: starting");
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }

        try {
            if (session.isSuspended()) {
                session.getVm().resume();
                session.setSuspended(false);
                session.getStoppedEvents().clear();
            }

            LocatableEvent event = session.getStoppedEvents().poll(30, TimeUnit.SECONDS);
            if (event == null) {
                notifyExecuted();
                return ToolResult.success("Timeout (30s) - no breakpoint hit. App still running.");
            }

            session.setSuspended(true);
            session.setCurrentThread(event.thread());
            session.setCurrentFrameIndex(0);

            notifyExecuted();
            return ToolResult.success(session.formatStoppedState());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ToolResult.error("Interrupted while waiting for breakpoint.");
        } catch (Exception e) {
            log.error("debugContinue error: {}", e.getMessage(), e);
            return ToolResult.error("Error: " + e.getMessage());
        }
    }
}
