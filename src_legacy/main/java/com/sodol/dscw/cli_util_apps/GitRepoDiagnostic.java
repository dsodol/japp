package com.sodol.dscw.cli_util_apps;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Diagnostic utility to check git repository state.
 * READ-ONLY - does not modify anything.
 *
 * Usage: java GitRepoDiagnostic.java <repo-path>
 */
public class GitRepoDiagnostic {

    private final Path repoPath;

    public GitRepoDiagnostic(Path repoPath) {
        this.repoPath = repoPath;
    }

    public static void main(String[] args) {
        if (args.length < 1) {
            System.err.println("Usage: java GitRepoDiagnostic.java <repo-path>");
            System.exit(1);
        }

        Path repoPath = Path.of(args[0]);
        if (!Files.isDirectory(repoPath)) {
            System.err.println("ERROR: Not a directory: " + repoPath);
            System.exit(1);
        }

        if (!Files.isDirectory(repoPath.resolve(".git"))) {
            System.err.println("ERROR: Not a git repository (no .git folder): " + repoPath);
            System.exit(1);
        }

        GitRepoDiagnostic diag = new GitRepoDiagnostic(repoPath);
        diag.run();
    }

    public void run() {
        System.out.println("╔══════════════════════════════════════════════════════════════════╗");
        System.out.println("║                    GIT REPOSITORY DIAGNOSTIC                     ║");
        System.out.println("╚══════════════════════════════════════════════════════════════════╝");
        System.out.println();
        System.out.println("Repository: " + repoPath.toAbsolutePath());
        System.out.println("Timestamp:  " + java.time.LocalDateTime.now());
        System.out.println();

        // 1. Basic info
        section("BRANCH INFO");
        runGit("rev-parse", "--abbrev-ref", "HEAD");

        section("REMOTE INFO");
        runGit("remote", "-v");

        // 2. Current status (porcelain for parsing, then human-readable)
        section("STATUS (porcelain format - what GitWatch sees)");
        String porcelainStatus = runGitCapture("status", "--porcelain", "-uall");
        if (porcelainStatus.isBlank()) {
            System.out.println("  (clean - no changes)");
        } else {
            // Show with line analysis
            String[] lines = porcelainStatus.split("\n");
            System.out.println("  Lines: " + lines.length);
            System.out.println();
            for (String line : lines) {
                analyzePorcelainLine(line);
            }
        }

        section("STATUS (human-readable)");
        runGit("status", "-sb");

        // 3. Recent commits
        section("RECENT COMMITS (last 10)");
        runGit("log", "--oneline", "-10", "--decorate");

        // 4. Check for auto-commits
        section("AUTO-COMMITS (GitWatch pattern: 'Auto [')");
        String autoCommits = runGitCapture("log", "--oneline", "-20", "--grep=Auto \\[");
        if (autoCommits.isBlank()) {
            System.out.println("  (none found in last 20 commits)");
        } else {
            System.out.println(autoCommits);
        }

        // 5. Stash info
        section("STASH");
        String stash = runGitCapture("stash", "list");
        if (stash.isBlank()) {
            System.out.println("  (no stashes)");
        } else {
            System.out.println(stash);
        }

        // 6. Check for untracked files
        section("UNTRACKED FILES");
        String untracked = runGitCapture("ls-files", "--others", "--exclude-standard");
        if (untracked.isBlank()) {
            System.out.println("  (none)");
        } else {
            String[] files = untracked.split("\n");
            System.out.println("  Count: " + files.length);
            for (String f : files) {
                System.out.println("  ?? " + f);
            }
        }

        // 7. Check for deleted files
        section("DELETED FILES (tracked but missing from working tree)");
        String deleted = runGitCapture("ls-files", "--deleted");
        if (deleted.isBlank()) {
            System.out.println("  (none)");
        } else {
            String[] files = deleted.split("\n");
            System.out.println("  Count: " + files.length);
            for (String f : files) {
                System.out.println("   D " + f);
            }
        }

        // 8. Check for modified files
        section("MODIFIED FILES");
        String modified = runGitCapture("ls-files", "--modified");
        if (modified.isBlank()) {
            System.out.println("  (none)");
        } else {
            String[] files = modified.split("\n");
            System.out.println("  Count: " + files.length);
            for (String f : files) {
                System.out.println("   M " + f);
            }
        }

        // 9. Diff stat (if any changes)
        if (!porcelainStatus.isBlank()) {
            section("DIFF SUMMARY (unstaged changes)");
            runGit("diff", "--stat");

            section("DIFF SUMMARY (staged changes)");
            String stagedDiff = runGitCapture("diff", "--cached", "--stat");
            if (stagedDiff.isBlank()) {
                System.out.println("  (nothing staged)");
            } else {
                System.out.println(stagedDiff);
            }
        }

        // 10. Config relevant to commits
        section("GIT CONFIG (commit-related)");
        System.out.print("  user.name:  ");
        runGit("config", "user.name");
        System.out.print("  user.email: ");
        runGit("config", "user.email");

        System.out.println();
        System.out.println("════════════════════════════════════════════════════════════════════");
        System.out.println("                         DIAGNOSTIC COMPLETE                        ");
        System.out.println("════════════════════════════════════════════════════════════════════");
    }

    private void section(String title) {
        System.out.println();
        System.out.println("─── " + title + " " + "─".repeat(Math.max(0, 60 - title.length())));
        System.out.println();
    }

    private void analyzePorcelainLine(String line) {
        if (line.length() < 2) {
            System.out.println("  [MALFORMED] \"" + escape(line) + "\"");
            return;
        }

        char index = line.charAt(0);
        char worktree = line.charAt(1);
        String path = line.length() >= 3 ? line.substring(3) : "";

        String indexDesc = describeStatus(index, "index");
        String worktreeDesc = describeStatus(worktree, "worktree");

        System.out.printf("  [%c%c] %-40s  (index: %s, worktree: %s)%n",
            index, worktree, path, indexDesc, worktreeDesc);

        // Check if GitWatch would parse this correctly
        if (line.length() >= 4) {
            String parsed = line.substring(3).trim();
            System.out.println("       → GitWatch parseFilePaths would extract: \"" + parsed + "\"");
        } else {
            System.out.println("       → WARNING: Line too short for GitWatch to parse (length=" + line.length() + ")");
        }
    }

    private String describeStatus(char c, String context) {
        return switch (c) {
            case ' ' -> "unchanged";
            case 'M' -> "MODIFIED";
            case 'A' -> "ADDED";
            case 'D' -> "DELETED";
            case 'R' -> "RENAMED";
            case 'C' -> "COPIED";
            case 'U' -> "UNMERGED";
            case '?' -> "UNTRACKED";
            case '!' -> "IGNORED";
            default -> "unknown(" + c + ")";
        };
    }

    private String escape(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c < 32) {
                sb.append("\\x").append(String.format("%02x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private void runGit(String... args) {
        String output = runGitCapture(args);
        if (!output.isBlank()) {
            System.out.println(output);
        }
    }

    private String runGitCapture(String... args) {
        try {
            List<String> command = new ArrayList<>();
            command.add("git");
            for (String arg : args) {
                command.add(arg);
            }

            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(repoPath.toFile());
            pb.redirectErrorStream(true);

            Process proc = pb.start();
            StringBuilder output = new StringBuilder();

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(proc.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            proc.waitFor();
            return output.toString().trim();

        } catch (Exception e) {
            return "ERROR: " + e.getMessage();
        }
    }
}
