package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.git_warp_drive.GitCommandParser;
import com.sodol.git_warp_drive.ParseException;
import com.sodol.git_warp_drive.command.CommitCommand;
import com.sodol.git_warp_drive.command.GitCommand;
import com.sodol.git_warp_drive.command.LogCommand;
import com.sodol.git_warp_drive.exception.GitExecutionException;
import com.sodol.git_warp_drive.executor.CommandExecutor;
import com.sodol.git_warp_drive.executor.GitExecutorConfig;
import com.sodol.infra.AppLogger;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Verifies the three git MCP parser fixes (P1 multi -m, P2 -N shorthand, P3 -F file).
 * Runs in a fresh JVM via Java source mode so it picks up the newly-compiled classes
 * from out/, bypassing the long-lived MCP server's cached classloader.
 */
public class TestGitParserFix {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, TestGitParserFix.class, Level.INFO);
        log.info("=== Git MCP parser fix verification ===");

        GitCommandParser parser = new GitCommandParser();

        // ------------------------------------------------------------------
        // P2: -N shorthand for git log
        // ------------------------------------------------------------------
        checkLogMaxCount(parser, "git log -1", 1);
        checkLogMaxCount(parser, "git log -3 --oneline", 3);
        checkLogMaxCount(parser, "git log -10", 10);
        // Long form must still work
        checkLogMaxCount(parser, "git log -n 5", 5);
        checkLogMaxCount(parser, "git log --max-count=7", 7);
        // Negative path: bogus option still rejected
        checkParseRejected(parser, "git log --nonsense", "log");

        // ------------------------------------------------------------------
        // P1: multiple -m become separate paragraphs
        // ------------------------------------------------------------------
        checkCommitMessages(parser,
            "git commit -m \"Title\" -m \"Body para one.\" -m \"Body para two.\"",
            List.of("Title", "Body para one.", "Body para two."));
        // Single -m still works
        checkCommitMessages(parser,
            "git commit -m \"Just a title\"",
            List.of("Just a title"));
        // --message long form, repeated
        checkCommitMessages(parser,
            "git commit --message=\"Subject\" --message=\"Body\"",
            List.of("Subject", "Body"));
        // Mixed -m and --message
        checkCommitMessages(parser,
            "git commit -m \"A\" --message=\"B\" -m \"C\"",
            List.of("A", "B", "C"));

        // ------------------------------------------------------------------
        // P3: -F / --file recognized and stored on CommitCommand
        // ------------------------------------------------------------------
        checkCommitMessageFile(parser, "git commit -F msg.txt", "msg.txt");
        checkCommitMessageFile(parser, "git commit --file msg.txt", "msg.txt");
        checkCommitMessageFile(parser, "git commit --file=msg.txt", "msg.txt");
        checkCommitMessageFile(parser, "git commit -Fmsg.txt", "msg.txt");
        // -F alongside flags
        checkCommitMessageFile(parser,
            "git commit --allow-empty -F C:\\Users\\dsodo\\project\\2026\\japp\\test_reports\\m.txt --no-verify",
            "C:\\Users\\dsodo\\project\\2026\\japp\\test_reports\\m.txt");

        // ------------------------------------------------------------------
        // Edit 4: CommandExecutor.buildCommitArgs emits correct args
        // ------------------------------------------------------------------
        runBuildCommitArgsChecks();

        // ------------------------------------------------------------------
        // Summary
        // ------------------------------------------------------------------
        log.info("=== Results: passed={}, failed={} ===", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void runBuildCommitArgsChecks() throws Exception {
        SandboxRegistry sandbox = new ProjectRootSandbox(WORKING_DIR);
        GitExecutorConfig config = GitExecutorConfig.builder()
            .pathSandbox(sandbox)
            .defaultTimeout(Duration.ofMinutes(1))
            .build();
        CommandExecutor executor = new CommandExecutor(config);
        Method m = CommandExecutor.class.getDeclaredMethod("buildCommitArgs", CommitCommand.class, List.class);
        m.setAccessible(true);

        // Multi -m produces multiple -m args
        CommitCommand c1 = new CommitCommand()
            .message("Title")
            .message("Body para 1")
            .message("Body para 2");
        List<String> args1 = new ArrayList<>();
        m.invoke(executor, c1, args1);
        checkArgs("buildCommitArgs multi-m", args1,
            List.of("-m", "Title", "-m", "Body para 1", "-m", "Body para 2"));

        // -F with sandbox-allowed path: emits -F + RESOLVED path
        CommitCommand c2 = new CommitCommand()
            .messageFile("test_reports\\sample.txt")
            .allowEmpty();
        List<String> args2 = new ArrayList<>();
        m.invoke(executor, c2, args2);
        String expectedResolved = WORKING_DIR.resolve("test_reports\\sample.txt").toString();
        checkArgs("buildCommitArgs -F allowed", args2,
            List.of("-F", expectedResolved, "--allow-empty"));

        // -F with sandbox-rejected path: throws GitExecutionException
        CommitCommand c3 = new CommitCommand()
            .messageFile("C:\\Windows\\win.ini");
        List<String> args3 = new ArrayList<>();
        try {
            m.invoke(executor, c3, args3);
            fail("buildCommitArgs -F rejected", "expected GitExecutionException, got success with args=" + args3);
        } catch (java.lang.reflect.InvocationTargetException ite) {
            Throwable cause = ite.getCause();
            if (cause instanceof GitExecutionException ge && ge.getMessage().contains("Path not allowed")) {
                pass("buildCommitArgs -F rejected", "threw: " + ge.getMessage());
            } else {
                fail("buildCommitArgs -F rejected",
                    "expected GitExecutionException containing 'Path not allowed', got " +
                    (cause == null ? "null" : cause.getClass().getSimpleName() + ": " + cause.getMessage()));
            }
        }

        // Combination: multi -m AND -F (real git would error, but parser/executor should still build)
        CommitCommand c4 = new CommitCommand()
            .message("Subject")
            .messageFile("test_reports\\body.txt")
            .amend();
        List<String> args4 = new ArrayList<>();
        m.invoke(executor, c4, args4);
        String expectedBody = WORKING_DIR.resolve("test_reports\\body.txt").toString();
        checkArgs("buildCommitArgs -m + -F + --amend", args4,
            List.of("-m", "Subject", "-F", expectedBody, "--amend"));
    }

    private static void checkArgs(String label, List<String> actual, List<String> expected) {
        log.trace("checkArgs: label={}, expected={}, actual={}", label, expected, actual);
        if (actual.equals(expected)) {
            pass(label, "args=" + actual);
        } else {
            fail(label, "expected " + expected + ", got " + actual);
        }
    }

    /** Minimal sandbox that allows everything under the project working directory. */
    private static final class ProjectRootSandbox implements SandboxRegistry {
        private final Path root;

        ProjectRootSandbox(Path root) {
            this.root = root;
        }

        @Override
        public Path resolve(String requestedPath) throws SandboxViolationException {
            try {
                Path p = Path.of(requestedPath);
                Path resolved = p.isAbsolute() ? p : root.resolve(p);
                Path canonical = toRealPathLenient(resolved.toAbsolutePath().normalize());
                Path canonicalRoot = toRealPathLenient(root.toAbsolutePath().normalize());
                if (!canonical.startsWith(canonicalRoot)) {
                    throw new SandboxViolationException("Path outside sandbox: " + requestedPath);
                }
                return canonical;
            } catch (SandboxViolationException e) {
                throw e;
            } catch (Exception e) {
                throw new SandboxViolationException("Cannot resolve: " + requestedPath + " (" + e.getMessage() + ")");
            }
        }

        @Override
        public Map<String, Path> getRoots() {
            return Map.of("project", root);
        }

        @Override
        public String getPathHelp() {
            return "Paths must be under " + root;
        }
    }

    private static void checkLogMaxCount(GitCommandParser parser, String cmdline, int expected) {
        log.trace("checkLogMaxCount: cmdline={}, expected={}", cmdline, expected);
        try {
            GitCommand cmd = parser.parse(cmdline);
            if (!(cmd instanceof LogCommand log_)) {
                fail(cmdline, "expected LogCommand, got " + cmd.getClass().getSimpleName());
                return;
            }
            Integer actual = log_.maxCount();
            if (actual == null || actual != expected) {
                fail(cmdline, "expected maxCount=" + expected + ", got " + actual);
                return;
            }
            pass(cmdline, "maxCount=" + actual);
        } catch (ParseException e) {
            fail(cmdline, "parse threw: " + e.getMessage());
        }
    }

    private static void checkCommitMessages(GitCommandParser parser, String cmdline, List<String> expected) {
        log.trace("checkCommitMessages: cmdline={}, expected={}", cmdline, expected);
        try {
            GitCommand cmd = parser.parse(cmdline);
            if (!(cmd instanceof CommitCommand commit)) {
                fail(cmdline, "expected CommitCommand, got " + cmd.getClass().getSimpleName());
                return;
            }
            List<String> actual = commit.messages();
            if (!actual.equals(expected)) {
                fail(cmdline, "expected messages=" + expected + ", got " + actual);
                return;
            }
            pass(cmdline, "messages=" + actual);
        } catch (ParseException e) {
            fail(cmdline, "parse threw: " + e.getMessage());
        }
    }

    private static void checkCommitMessageFile(GitCommandParser parser, String cmdline, String expected) {
        log.trace("checkCommitMessageFile: cmdline={}, expected={}", cmdline, expected);
        try {
            GitCommand cmd = parser.parse(cmdline);
            if (!(cmd instanceof CommitCommand commit)) {
                fail(cmdline, "expected CommitCommand, got " + cmd.getClass().getSimpleName());
                return;
            }
            String actual = commit.messageFile();
            if (actual == null || !actual.equals(expected)) {
                fail(cmdline, "expected messageFile=\"" + expected + "\", got \"" + actual + "\"");
                return;
            }
            pass(cmdline, "messageFile=\"" + actual + "\"");
        } catch (ParseException e) {
            fail(cmdline, "parse threw: " + e.getMessage());
        }
    }

    private static void checkParseRejected(GitCommandParser parser, String cmdline, String subcommand) {
        log.trace("checkParseRejected: cmdline={}", cmdline);
        try {
            parser.parse(cmdline);
            fail(cmdline, "expected ParseException, but parse succeeded");
        } catch (ParseException e) {
            pass(cmdline, "rejected: " + e.getMessage());
        }
    }

    private static void pass(String cmdline, String detail) {
        passed++;
        log.info("PASS  {}  ({})", cmdline, detail);
    }

    private static void fail(String cmdline, String detail) {
        failed++;
        log.error("FAIL  {}  ({})", cmdline, detail);
    }
}
