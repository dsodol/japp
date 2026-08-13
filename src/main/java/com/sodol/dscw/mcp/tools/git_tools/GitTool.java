package com.sodol.dscw.mcp.tools.git_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.git_warp_drive.CommandPolicy;
import com.sodol.git_warp_drive.GitCommandParser;
import com.sodol.git_warp_drive.GitResult;
import com.sodol.git_warp_drive.ParseException;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.command.AddCommand;
import com.sodol.git_warp_drive.command.BranchCommand;
import com.sodol.git_warp_drive.command.CheckoutCommand;
import com.sodol.git_warp_drive.command.CommitCommand;
import com.sodol.git_warp_drive.command.ConfigCommand;
import com.sodol.git_warp_drive.command.DiffCommand;
import com.sodol.git_warp_drive.command.FetchCommand;
import com.sodol.git_warp_drive.command.GitCommand;
import com.sodol.git_warp_drive.command.LogCommand;
import com.sodol.git_warp_drive.command.PushCommand;
import com.sodol.git_warp_drive.command.RemoteCommand;
import com.sodol.git_warp_drive.command.ResetCommand;
import com.sodol.git_warp_drive.command.RevParseCommand;
import com.sodol.git_warp_drive.command.StatusCommand;
import com.sodol.git_warp_drive.exception.GitException;
import com.sodol.git_warp_drive.executor.GitExecutorConfig;
import com.sodol.infra.SandboxRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * Execute git commands.
 *
 * <p>Parses git command strings into typed objects, applies a security policy,
 * and executes via the git_warp_drive library.
 *
 * <p>Use -C to specify repository path: git -C /path/to/repo status
 *
 * <p>Policy:
 * <ul>
 *   <li>Allowed: status, log, diff, rev-parse, add, commit, push, fetch</li>
 *   <li>Branch: create/list OK, delete NOT OK</li>
 *   <li>Checkout: switch OK, force NOT OK</li>
 *   <li>Reset: soft/mixed OK, hard NOT OK</li>
 *   <li>Config: read only</li>
 *   <li>Remote: read only</li>
 *   <li>Blocked: pull, merge, clone, init, submodule</li>
 * </ul>
 */
public class GitTool extends McpTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final CommandPolicy POLICY = CommandPolicy.builder()
        .denyByDefault()
        .allow(StatusCommand.class)
        .allow(LogCommand.class)
        .allow(DiffCommand.class)
        .allow(RevParseCommand.class)
        .allow(AddCommand.class)
        .allow(CommitCommand.class)
        .allow(PushCommand.class)
        .allow(FetchCommand.class)
        .allow(BranchCommand.class, cmd -> !cmd.isDelete() && !cmd.isForceDelete())
        .allow(CheckoutCommand.class, cmd -> !cmd.isForce())
        .allow(ResetCommand.class, cmd -> cmd.mode() != ResetCommand.Mode.HARD)
        .allow(ConfigCommand.class, cmd -> cmd.isGet() || cmd.isList())
        .allow(RemoteCommand.class, cmd ->
            cmd.action() == null ||
            cmd.action() == RemoteCommand.Action.LIST ||
            cmd.action() == RemoteCommand.Action.SHOW ||
            cmd.action() == RemoteCommand.Action.GET_URL)
        .build();

    private static final GitCommandParser PARSER = new GitCommandParser();

    private final SandboxRegistry registry;

    public GitTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @Override
    public String getToolName() { return "git"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode commandProp = props.putObject("command");
        commandProp.put("type", "string");
        commandProp.put("description", "Git command (e.g., 'git status', 'git -C /repo log -n 5')");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("command");

        return new ToolSchema("git",
            "Execute git command. Use -C to specify repo path. Allowed: status, log, diff, add, commit, push, fetch, branch (no delete), checkout (no force), reset (no hard), config (read), remote (read). Blocked: pull, merge, clone, init.",
            inputSchema, new ToolSchema.Hints(false, null, false, true));
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Git command (e.g., 'git status', 'git -C /repo log -n 5')")
    private String command;

    @Override
    public ToolResult run() {
        log.trace("git: command={}", command);

        if (command == null || command.isBlank()) {
            return ToolResult.error("Command is required");
        }

        try {
            GitCommand cmd = PARSER.parse(command);

            if (!POLICY.isAllowed(cmd)) {
                return ToolResult.error("Policy denied: " + command);
            }

            GitExecutorConfig config = GitExecutorConfig.builder()
                .pathSandbox(registry)
                .defaultTimeout(Duration.ofMinutes(2))
                .build();

            Warp warp = new Warp(config);
            GitResult result = warp.execute(cmd);

            notifyExecuted();

            if (result.isSuccess()) {
                return ToolResult.success(result.stdout());
            } else {
                String err = result.stderr().isBlank() ? result.stdout() : result.stderr();
                return ToolResult.error("Git error (" + result.exitCode() + "): " + err);
            }

        } catch (ParseException e) {
            return ToolResult.error("Parse error: " + e.getMessage());
        } catch (GitException e) {
            return ToolResult.error("Git error: " + e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error in git tool", e);
            return ToolResult.error("Error: " + e.getMessage());
        }
    }
}
