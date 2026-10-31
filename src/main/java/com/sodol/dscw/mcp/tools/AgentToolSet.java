package com.sodol.dscw.mcp.tools;

import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.dscw.mcp.tools.debug_tools.*;
import com.sodol.dscw.mcp.tools.env_tools.*;
import com.sodol.dscw.mcp.tools.file_tools.*;
import com.sodol.dscw.mcp.tools.git_tools.GitTool;
import com.sodol.infra.SandboxRegistry;

import java.util.function.Consumer;

/**
 * The tool set HeadlessRider gives its agents, in one place so every server that offers
 * "the HR tools" (HR sessions, Codex UI, Redaktor) registers exactly the same list.
 * Hosts add their own extras on top (e.g. HR's permission_prompt).
 */
public final class AgentToolSet {

    private AgentToolSet() {}

    /**
     * Register only READ tools: nothing that writes, deletes or runs anything.
     * Safety comes from the mutating tools not being registered at all.
     *
     * @param onExecuted called after a tool runs; null for none
     */
    public static void registerReadOnlyTools(McpContext ctx, SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        FileSnapshotStore snapshots = new FileSnapshotStore();
        ctx.addTool(() -> new EchoTool(), EchoTool.schema());
        ctx.addTool(() -> new ListDirTool(registry, false, onExecuted), ListDirTool.schema(registry));
        ctx.addTool(() -> new ReadFileTool(registry, onExecuted), ReadFileTool.schema());
        ctx.addTool(() -> new GlobTool(registry, onExecuted), GlobTool.schema());
        ctx.addTool(() -> new GrepTool(registry, onExecuted), GrepTool.schema());
        ctx.addTool(() -> new FileExistsTool(registry, onExecuted), FileExistsTool.schema());
        ctx.addTool(() -> new FileInfoTool(registry, onExecuted), FileInfoTool.schema());
        ctx.addTool(() -> new TailFileTool(registry, onExecuted), TailFileTool.schema());
        ctx.addTool(() -> new DiffTool(registry, onExecuted), DiffTool.schema());
        ctx.addTool(() -> new DeltaTool(registry, snapshots, onExecuted), DeltaTool.schema());
    }

    /**
     * Register the full tool set: file, git, build/run, process, HTTP and debugger tools.
     *
     * @param onExecuted called after a tool runs; null for none
     */
    public static void registerTools(McpContext ctx, SandboxRegistry registry, Consumer<McpTool> onExecuted) {

        ctx.addTool(() -> new EchoTool(), EchoTool.schema());

        // File tools
        // One delta baseline ledger per context, since roots differ per context
        FileSnapshotStore snapshots = new FileSnapshotStore();
        ctx.addTool(() -> new ListDirTool(registry, false, onExecuted), ListDirTool.schema(registry));
        ctx.addTool(() -> new ReadFileTool(registry, onExecuted), ReadFileTool.schema());
        ctx.addTool(() -> new WriteFileTool(registry, onExecuted), WriteFileTool.schema());
        ctx.addTool(() -> new EditFileTool(registry, onExecuted), EditFileTool.schema());
        ctx.addTool(() -> new CopyFileTool(registry, onExecuted), CopyFileTool.schema());
        ctx.addTool(() -> new MoveFileTool(registry, onExecuted), MoveFileTool.schema());
        ctx.addTool(() -> new RenameFileTool(registry, onExecuted), RenameFileTool.schema());
        ctx.addTool(() -> new DeleteFileTool(registry, onExecuted), DeleteFileTool.schema());
        ctx.addTool(() -> new CreateDirTool(registry, onExecuted), CreateDirTool.schema());
        ctx.addTool(() -> new GlobTool(registry, onExecuted), GlobTool.schema());
        ctx.addTool(() -> new GrepTool(registry, onExecuted), GrepTool.schema());
        ctx.addTool(() -> new FileExistsTool(registry, onExecuted), FileExistsTool.schema());
        ctx.addTool(() -> new FileInfoTool(registry, onExecuted), FileInfoTool.schema());
        ctx.addTool(() -> new TailFileTool(registry, onExecuted), TailFileTool.schema());
        ctx.addTool(() -> new DiffTool(registry, onExecuted), DiffTool.schema());
        ctx.addTool(() -> new DeltaTool(registry, snapshots, onExecuted), DeltaTool.schema());
        ctx.addTool(() -> new WebgetTool(registry, onExecuted), WebgetTool.schema());

        // Git tools
        ctx.addTool(() -> new GitTool(registry, onExecuted), GitTool.schema());

        // Env tools
        ctx.addTool(() -> new CompileTool(registry, onExecuted), CompileTool.schema());
        ctx.addTool(() -> new CleanTool(registry, onExecuted), CleanTool.schema());
        ctx.addTool(() -> new RunTool(registry, onExecuted), RunTool.schema());
        ctx.addTool(() -> new ListAppsTool(registry, onExecuted), ListAppsTool.schema());
        ctx.addTool(() -> new GenerateIconTool(registry, onExecuted), GenerateIconTool.schema());
        ctx.addTool(() -> new PngToIcoTool(registry, onExecuted), PngToIcoTool.schema());
        ctx.addTool(() -> new RunJavaSourceTool(registry, onExecuted), RunJavaSourceTool.schema());
        ctx.addTool(() -> new IsProcessRunningTool(onExecuted), IsProcessRunningTool.schema());
        ctx.addTool(() -> new KillProcessTool(onExecuted), KillProcessTool.schema());
        ctx.addTool(() -> new HttpRequestTool(onExecuted), HttpRequestTool.schema());

        // Debug tools
        ctx.addTool(() -> new DebugConnectTool(onExecuted), DebugConnectTool.schema());
        ctx.addTool(() -> new DebugDisconnectTool(onExecuted), DebugDisconnectTool.schema());
        ctx.addTool(() -> new DebugStatusTool(onExecuted), DebugStatusTool.schema());
        ctx.addTool(() -> new DebugThreadsTool(onExecuted), DebugThreadsTool.schema());
        ctx.addTool(() -> new DebugSuspendTool(onExecuted), DebugSuspendTool.schema());
        ctx.addTool(() -> new DebugResumeTool(onExecuted), DebugResumeTool.schema());
        ctx.addTool(() -> new DebugContinueTool(onExecuted), DebugContinueTool.schema());
        ctx.addTool(() -> new DebugStepOverTool(onExecuted), DebugStepOverTool.schema());
        ctx.addTool(() -> new DebugStepIntoTool(onExecuted), DebugStepIntoTool.schema());
        ctx.addTool(() -> new DebugStepOutTool(onExecuted), DebugStepOutTool.schema());
        ctx.addTool(() -> new DebugBreakTool(onExecuted), DebugBreakTool.schema());
        ctx.addTool(() -> new DebugBreaksTool(onExecuted), DebugBreaksTool.schema());
        ctx.addTool(() -> new DebugDeleteTool(onExecuted), DebugDeleteTool.schema());
        ctx.addTool(() -> new DebugStackTool(onExecuted), DebugStackTool.schema());
        ctx.addTool(() -> new DebugFrameTool(onExecuted), DebugFrameTool.schema());
        ctx.addTool(() -> new DebugLocalsTool(onExecuted), DebugLocalsTool.schema());
        ctx.addTool(() -> new DebugEvalTool(onExecuted), DebugEvalTool.schema());
    }
}
