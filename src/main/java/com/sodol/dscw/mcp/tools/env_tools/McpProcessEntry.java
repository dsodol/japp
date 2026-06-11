package com.sodol.dscw.mcp.tools.env_tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.LocalDateTime;

/**
 * One process launched by an MCP tool, tracked in {@link McpProcessRegistry}.
 * Holds the live Process handle (exact exit codes, tree kill) and a bounded
 * tail buffer of captured output (background launches only).
 */
public class McpProcessEntry {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Output buffer cap in chars; older output is dropped, tail kept. */
    private static final int OUTPUT_CAP = 512 * 1024;

    private final Process process;
    private final String tool;
    private final String name;
    private final String sourceFile;
    private final String args;
    private final boolean console;
    private final LocalDateTime startTime = LocalDateTime.now();

    private volatile LocalDateTime endTime;
    private volatile Integer exitCode;

    private final StringBuilder output = new StringBuilder();

    public McpProcessEntry(Process process, String tool, String name, String sourceFile, String args, boolean console) {
        this.process = process;
        this.tool = tool;
        this.name = name;
        this.sourceFile = sourceFile;
        this.args = args;
        this.console = console;
    }

    public Process getProcess() { return process; }
    public long getPid() { return process.pid(); }
    public String getTool() { return tool; }
    public String getName() { return name; }
    public String getSourceFile() { return sourceFile; }
    public String getArgs() { return args; }
    public boolean isConsole() { return console; }
    public LocalDateTime getStartTime() { return startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public Integer getExitCode() { return exitCode; }

    public boolean isRunning() { return process.isAlive(); }

    /** Called from the process onExit callback. */
    public void markExited(int code) {
        this.exitCode = code;
        this.endTime = LocalDateTime.now();
        log.debug("Process exited: pid={}, name={}, exitCode={}", getPid(), name, code);
    }

    public synchronized void appendOutput(char[] buf, int len) {
        output.append(buf, 0, len);
        int over = output.length() - OUTPUT_CAP;
        if (over > 0) {
            output.delete(0, over);
        }
    }

    /** Full buffered tail (up to OUTPUT_CAP chars). */
    public synchronized String getOutputTail() {
        return output.toString();
    }

    /** Last maxChars of the buffered output. */
    public synchronized String getOutputTail(int maxChars) {
        int from = Math.max(0, output.length() - maxChars);
        return output.substring(from);
    }

    /** Current buffered length — cheap change indicator for UI refresh. */
    public synchronized int getOutputLength() {
        return output.length();
    }

    /**
     * Forcibly kill the process and all its descendants.
     * Console mode: java runs as a child of the tracked cmd, so descendants must go first.
     */
    public void killTree() {
        log.info("Killing process tree: pid={}, name={}", getPid(), name);
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }
}
