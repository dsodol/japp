package com.sodol.dscw.cli_util_apps;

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
import com.sodol.infra.SandboxRegistryAllAllowed;

import java.nio.file.Path;
import java.time.Duration;

/**
 * CLI entry point for MCP git tool.
 *
 * <p>Usage: java ExecGitCommand.java "<command>" "<workingDir>"
 *
 * <p>Output format:
 * <ul>
 *   <li>Success: {"ok":true,"out":"..."}</li>
 *   <li>Failure: {"ok":false,"err":"..."}</li>
 * </ul>
 *
 * <p>Example:
 * <pre>
 *   java ExecGitCommand.java "git status --porcelain" "/path/to/repo"
 * </pre>
 */
public class ExecGitCommand {

    private static final CommandPolicy POLICY = CommandPolicy.builder()
        .denyByDefault()

        // Pure reads — always allowed
        .allow(StatusCommand.class)
        .allow(LogCommand.class)
        .allow(DiffCommand.class)
        .allow(RevParseCommand.class)

        // Export flow — allowed (changes go OUT)
        .allow(AddCommand.class)
        .allow(CommitCommand.class)
        .allow(PushCommand.class)

        // Fetch — allowed (updates refs only, doesn't modify working tree)
        .allow(FetchCommand.class)

        // Branch — create/list OK, delete NOT OK
        .allow(BranchCommand.class, cmd -> !cmd.isDelete() && !cmd.isForceDelete())

        // Checkout — switching OK, force NOT OK
        .allow(CheckoutCommand.class, cmd -> !cmd.isForce())

        // Reset — soft/mixed OK, hard NOT OK
        .allow(ResetCommand.class, cmd -> cmd.mode() != ResetCommand.Mode.HARD)

        // Config — read only
        .allow(ConfigCommand.class, cmd -> cmd.isGet() || cmd.isList())

        // Remote — list/show/get-url OK, add/remove/rename/set-url NOT OK
        .allow(RemoteCommand.class, cmd ->
            cmd.action() == null ||
            cmd.action() == RemoteCommand.Action.LIST ||
            cmd.action() == RemoteCommand.Action.SHOW ||
            cmd.action() == RemoteCommand.Action.GET_URL)

        .build();

    private static final GitCommandParser PARSER = new GitCommandParser();

    public static void main(String[] args) {
        if (args.length < 2) {
            printError("Usage: ExecGitCommand <command> <workingDir>");
            return;
        }

        String commandLine = args[0];
        Path workingDir = Path.of(args[1]);

        try {
            // Parse command string to typed object
            GitCommand cmd = PARSER.parse(commandLine);
            cmd.workingDirectory(workingDir);

            // Policy check
            if (!POLICY.isAllowed(cmd)) {
                printError("Policy denied: " + commandLine);
                return;
            }

            // Execute
            GitExecutorConfig config = GitExecutorConfig.builder()
                .pathSandbox(new SandboxRegistryAllAllowed())
                .defaultTimeout(Duration.ofMinutes(2))
                .build();

            Warp warp = new Warp(config);
            GitResult result = warp.execute(cmd);

            if (result.isSuccess()) {
                printSuccess(result.stdout());
            } else {
                printError("Git error (" + result.exitCode() + "): " +
                    (result.stderr().isBlank() ? result.stdout() : result.stderr()));
            }

        } catch (ParseException e) {
            printError("Parse error: " + e.getMessage());
        } catch (GitException e) {
            printError("Execution error: " + e.getMessage());
        } catch (Exception e) {
            printError("Unexpected error: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private static void printSuccess(String output) {
        System.out.println("{\"ok\":true,\"out\":" + jsonEscape(output) + "}");
    }

    private static void printError(String message) {
        System.out.println("{\"ok\":false,\"err\":" + jsonEscape(message) + "}");
    }

    /**
     * Escape a string for JSON output.
     */
    private static String jsonEscape(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder();
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }
}
