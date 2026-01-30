package com.sodol.japp.subapps.dev_mcp_gui;

/**
 * One row in the MCP monitor table — a single tool invocation.
 */
public class ToolInvocationEntry {

    private final String time;
    private final String toolName;
    private final String duration;
    private final String status;

    public ToolInvocationEntry(String time, String toolName, String duration, String status) {
        this.time = time;
        this.toolName = toolName;
        this.duration = duration;
        this.status = status;
    }

    public String getTime() {
        return time;
    }

    public String getToolName() {
        return toolName;
    }

    public String getDuration() {
        return duration;
    }

    public String getStatus() {
        return status;
    }
}
