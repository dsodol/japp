package com.sodol.git_warp_drive;

import com.sodol.git_warp_drive.command.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Parses git command strings into typed command objects.
 *
 * <p>Supported commands: status, log, diff, rev-parse, add, commit, push,
 * fetch, branch, checkout, reset, config, remote.
 *
 * <p>Unsupported commands (rejected): pull, merge, clone, init, submodule.
 *
 * <p>Unknown options are rejected — this parser is a whitelist.
 */
public final class GitCommandParser {

    /**
     * Parse a git command string into a typed command object.
     *
     * @param commandLine the command line (e.g., "git status --porcelain")
     * @return the typed command object
     * @throws ParseException if the command cannot be parsed
     */
    public com.sodol.git_warp_drive.command.GitCommand parse(String commandLine) throws ParseException {
        List<String> tokens = tokenize(commandLine);
        if (tokens.isEmpty()) {
            throw new ParseException("Empty command");
        }

        // Remove "git" prefix if present
        if (tokens.get(0).equals("git")) {
            tokens.remove(0);
        }

        if (tokens.isEmpty()) {
            throw new ParseException("No subcommand specified");
        }

        // Parse global options (-C <path>)
        String workingDirStr = null;
        while (!tokens.isEmpty() && tokens.get(0).equals("-C")) {
            tokens.remove(0);
            if (tokens.isEmpty()) {
                throw new ParseException("-C requires a path");
            }
            workingDirStr = tokens.remove(0);
        }

        if (tokens.isEmpty()) {
            throw new ParseException("No subcommand specified");
        }

        String subcmd = tokens.remove(0);

        com.sodol.git_warp_drive.command.GitCommand cmd = switch (subcmd) {
            case "status" -> parseStatus(tokens);
            case "log" -> parseLog(tokens);
            case "diff" -> parseDiff(tokens);
            case "rev-parse" -> parseRevParse(tokens);
            case "add" -> parseAdd(tokens);
            case "commit" -> parseCommit(tokens);
            case "push" -> parsePush(tokens);
            case "fetch" -> parseFetch(tokens);
            case "branch" -> parseBranch(tokens);
            case "checkout" -> parseCheckout(tokens);
            case "reset" -> parseReset(tokens);
            case "config" -> parseConfig(tokens);
            case "remote" -> parseRemote(tokens);
            // Explicitly blocked commands
            case "pull", "merge", "clone", "init", "submodule" ->
                throw new ParseException("Command not supported: " + subcmd);
            default -> throw new ParseException("Unknown command: " + subcmd);
        };

        if (workingDirStr != null) {
            cmd.workingDirectoryRaw(workingDirStr);
        }
        return cmd;
    }

    // ==================== TOKENIZER ====================

    /**
     * Tokenize a command line, respecting quoted strings.
     */
    private List<String> tokenize(String line) throws ParseException {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (inSingleQuote) {
                if (c == '\'') {
                    inSingleQuote = false;
                } else {
                    current.append(c);
                }
            } else if (inDoubleQuote) {
                if (c == '"') {
                    inDoubleQuote = false;
                } else if (c == '\\' && i + 1 < line.length()) {
                    // Handle escape sequences in double quotes
                    char next = line.charAt(i + 1);
                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                    } else {
                        current.append(c);
                    }
                } else {
                    current.append(c);
                }
            } else {
                if (c == '\'') {
                    inSingleQuote = true;
                } else if (c == '"') {
                    inDoubleQuote = true;
                } else if (Character.isWhitespace(c)) {
                    if (current.length() > 0) {
                        tokens.add(current.toString());
                        current.setLength(0);
                    }
                } else {
                    current.append(c);
                }
            }
        }

        if (inSingleQuote || inDoubleQuote) {
            throw new ParseException("Unclosed quote");
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    // ==================== COMMAND PARSERS ====================

    private StatusCommand parseStatus(List<String> tokens) throws ParseException {
        StatusCommand cmd = new StatusCommand();
        for (String token : tokens) {
            switch (token) {
                case "-s", "--short" -> cmd.shortFormat();
                case "-b", "--branch" -> cmd.branch();
                case "--porcelain" -> cmd.porcelain();
                case "--ignored" -> cmd.ignored();
                case "-u", "--untracked-files" -> cmd.untrackedFiles();
                default -> throw new ParseException("Unknown status option: " + token);
            }
        }
        return cmd;
    }

    private LogCommand parseLog(List<String> tokens) throws ParseException {
        LogCommand cmd = new LogCommand();
        Iterator<String> it = tokens.iterator();
        boolean afterDoubleDash = false;

        while (it.hasNext()) {
            String token = it.next();

            if (afterDoubleDash) {
                cmd.path(Path.of(token));
                continue;
            }

            if (token.equals("--")) {
                afterDoubleDash = true;
                continue;
            }

            if (token.startsWith("-n") && token.length() > 2) {
                cmd.maxCount(Integer.parseInt(token.substring(2)));
            } else if (token.equals("-n")) {
                cmd.maxCount(Integer.parseInt(requireNext(it, "-n")));
            } else if (token.startsWith("--max-count=")) {
                cmd.maxCount(Integer.parseInt(token.substring("--max-count=".length())));
            } else if (token.equals("--since")) {
                cmd.since(requireNext(it, "--since"));
            } else if (token.startsWith("--since=")) {
                cmd.since(token.substring("--since=".length()));
            } else if (token.equals("--until")) {
                cmd.until(requireNext(it, "--until"));
            } else if (token.startsWith("--until=")) {
                cmd.until(token.substring("--until=".length()));
            } else if (token.equals("--author")) {
                cmd.author(requireNext(it, "--author"));
            } else if (token.startsWith("--author=")) {
                cmd.author(token.substring("--author=".length()));
            } else if (token.equals("--grep")) {
                cmd.grep(requireNext(it, "--grep"));
            } else if (token.startsWith("--grep=")) {
                cmd.grep(token.substring("--grep=".length()));
            } else if (token.equals("--oneline")) {
                cmd.oneline();
            } else if (token.startsWith("--format=")) {
                cmd.format(token.substring("--format=".length()));
            } else if (token.equals("--graph")) {
                cmd.graph();
            } else if (token.equals("--decorate")) {
                cmd.decorate();
            } else if (token.equals("--all")) {
                cmd.all();
            } else if (token.equals("--stat")) {
                cmd.stat();
            } else if (token.equals("-p") || token.equals("--patch")) {
                cmd.patch();
            } else if (!token.startsWith("-")) {
                // Positional argument: ref
                cmd.ref(token);
            } else if (token.matches("^-\\d+$")) {
                // -<N> shorthand for -n <N> (e.g. -1, -3)
                cmd.maxCount(Integer.parseInt(token.substring(1)));
            } else {
                throw new ParseException("Unknown log option: " + token);
            }
        }
        return cmd;
    }

    private DiffCommand parseDiff(List<String> tokens) throws ParseException {
        DiffCommand cmd = new DiffCommand();
        Iterator<String> it = tokens.iterator();
        boolean afterDoubleDash = false;
        List<String> positionalArgs = new ArrayList<>();

        while (it.hasNext()) {
            String token = it.next();

            if (afterDoubleDash) {
                cmd.path(Path.of(token));
                continue;
            }

            if (token.equals("--")) {
                afterDoubleDash = true;
                continue;
            }

            switch (token) {
                case "--staged", "--cached" -> cmd.staged();
                case "--stat" -> cmd.stat();
                case "--shortstat" -> cmd.shortStat();
                case "--numstat" -> cmd.numstat();
                case "--name-only" -> cmd.nameOnly();
                case "--name-status" -> cmd.nameStatus();
                case "-p", "--patch" -> cmd.patch();
                case "--no-patch" -> cmd.noPatch();
                case "--check" -> cmd.check();
                default -> {
                    if (token.startsWith("-U")) {
                        cmd.unified(Integer.parseInt(token.substring(2)));
                    } else if (token.startsWith("--unified=")) {
                        cmd.unified(Integer.parseInt(token.substring("--unified=".length())));
                    } else if (!token.startsWith("-")) {
                        positionalArgs.add(token);
                    } else {
                        throw new ParseException("Unknown diff option: " + token);
                    }
                }
            }
        }

        // Handle positional args (commits)
        if (positionalArgs.size() == 1) {
            cmd.commit(positionalArgs.get(0));
        } else if (positionalArgs.size() >= 2) {
            cmd.between(positionalArgs.get(0), positionalArgs.get(1));
        }

        return cmd;
    }

    private RevParseCommand parseRevParse(List<String> tokens) throws ParseException {
        RevParseCommand cmd = new RevParseCommand();
        for (String token : tokens) {
            switch (token) {
                case "--show-toplevel" -> cmd.showToplevel();
                case "--git-dir" -> cmd.gitDir();
                case "--is-inside-work-tree" -> cmd.checkInsideWorkTree();
                case "--is-bare-repository" -> cmd.checkBareRepository();
                case "--short" -> cmd.short_();
                case "--verify" -> cmd.verify();
                case "--abbrev-ref" -> cmd.abbrevRef();
                default -> {
                    if (!token.startsWith("-")) {
                        cmd.ref(token);
                    } else {
                        throw new ParseException("Unknown rev-parse option: " + token);
                    }
                }
            }
        }
        return cmd;
    }

    private AddCommand parseAdd(List<String> tokens) throws ParseException {
        AddCommand cmd = new AddCommand();
        for (String token : tokens) {
            switch (token) {
                case "-A", "--all" -> cmd.all();
                case "-u", "--update" -> cmd.update();
                case "-f", "--force" -> cmd.force();
                case "-n", "--dry-run" -> cmd.dryRun();
                case "-v", "--verbose" -> cmd.verbose();
                case "." -> cmd.path(Path.of("."));
                default -> {
                    if (!token.startsWith("-")) {
                        cmd.path(Path.of(token));
                    } else {
                        throw new ParseException("Unknown add option: " + token);
                    }
                }
            }
        }
        return cmd;
    }

    private CommitCommand parseCommit(List<String> tokens) throws ParseException {
        CommitCommand cmd = new CommitCommand();
        Iterator<String> it = tokens.iterator();

        while (it.hasNext()) {
            String token = it.next();
            switch (token) {
                case "-m", "--message" -> cmd.message(requireNext(it, "-m"));
                case "-F", "--file" -> cmd.messageFile(requireNext(it, "-F"));
                case "-a", "--all" -> cmd.all();
                case "--amend" -> cmd.amend();
                case "--allow-empty" -> cmd.allowEmpty();
                case "--allow-empty-message" -> cmd.allowEmptyMessage();
                case "-n", "--no-verify" -> cmd.noVerify();
                case "--author" -> cmd.author(requireNext(it, "--author"));
                default -> {
                    if (token.startsWith("-m") && token.length() > 2) {
                        // -m"message" format
                        cmd.message(token.substring(2));
                    } else if (token.startsWith("--message=")) {
                        cmd.message(token.substring("--message=".length()));
                    } else if (token.startsWith("-F") && token.length() > 2) {
                        // -F<path> format
                        cmd.messageFile(token.substring(2));
                    } else if (token.startsWith("--file=")) {
                        cmd.messageFile(token.substring("--file=".length()));
                    } else if (token.startsWith("--author=")) {
                        cmd.author(token.substring("--author=".length()));
                    } else {
                        throw new ParseException("Unknown commit option: " + token);
                    }
                }
            }
        }
        return cmd;
    }

    private PushCommand parsePush(List<String> tokens) throws ParseException {
        PushCommand cmd = new PushCommand();
        List<String> positionalArgs = new ArrayList<>();

        for (String token : tokens) {
            switch (token) {
                case "--all" -> cmd.all();
                case "--tags" -> cmd.tags();
                case "-f", "--force" -> cmd.force();
                case "--force-with-lease" -> cmd.forceWithLease();
                case "-d", "--delete" -> cmd.delete();
                case "-n", "--dry-run" -> cmd.dryRun();
                case "-u", "--set-upstream" -> cmd.setUpstream();
                case "-q", "--quiet" -> cmd.quiet();
                case "-v", "--verbose" -> cmd.verbose();
                default -> {
                    if (!token.startsWith("-")) {
                        positionalArgs.add(token);
                    } else {
                        throw new ParseException("Unknown push option: " + token);
                    }
                }
            }
        }

        // Positional: [remote [refspec]]
        if (positionalArgs.size() >= 1) {
            cmd.remote(positionalArgs.get(0));
        }
        if (positionalArgs.size() >= 2) {
            cmd.refspec(positionalArgs.get(1));
        }

        return cmd;
    }

    private FetchCommand parseFetch(List<String> tokens) throws ParseException {
        FetchCommand cmd = new FetchCommand();
        Iterator<String> it = tokens.iterator();
        List<String> positionalArgs = new ArrayList<>();

        while (it.hasNext()) {
            String token = it.next();
            switch (token) {
                case "--all" -> cmd.all();
                case "-p", "--prune" -> cmd.prune();
                case "--prune-tags" -> cmd.pruneTags();
                case "-t", "--tags" -> cmd.tags();
                case "--no-tags" -> cmd.noTags();
                case "--unshallow" -> cmd.unshallow();
                case "-n", "--dry-run" -> cmd.dryRun();
                case "-q", "--quiet" -> cmd.quiet();
                case "-v", "--verbose" -> cmd.verbose();
                default -> {
                    if (token.equals("--depth")) {
                        cmd.depth(Integer.parseInt(requireNext(it, "--depth")));
                    } else if (token.startsWith("--depth=")) {
                        cmd.depth(Integer.parseInt(token.substring("--depth=".length())));
                    } else if (!token.startsWith("-")) {
                        positionalArgs.add(token);
                    } else {
                        throw new ParseException("Unknown fetch option: " + token);
                    }
                }
            }
        }

        // Positional: [remote [refspec]]
        if (positionalArgs.size() >= 1) {
            cmd.remote(positionalArgs.get(0));
        }
        if (positionalArgs.size() >= 2) {
            cmd.refspec(positionalArgs.get(1));
        }

        return cmd;
    }

    private BranchCommand parseBranch(List<String> tokens) throws ParseException {
        BranchCommand cmd = new BranchCommand();
        Iterator<String> it = tokens.iterator();
        List<String> positionalArgs = new ArrayList<>();
        boolean deleteFlag = false;
        boolean forceDeleteFlag = false;
        boolean moveFlag = false;

        while (it.hasNext()) {
            String token = it.next();
            switch (token) {
                case "-d", "--delete" -> deleteFlag = true;
                case "-D" -> forceDeleteFlag = true;
                case "-m", "--move" -> moveFlag = true;
                case "-l", "--list" -> cmd.list();
                case "-a", "--all" -> cmd.all();
                case "-r", "--remotes" -> cmd.remotes();
                case "-v", "--verbose" -> cmd.verbose();
                case "--unset-upstream" -> cmd.unsetUpstream();
                default -> {
                    if (token.equals("-u") || token.equals("--set-upstream-to")) {
                        String upstream = requireNext(it, "--set-upstream-to");
                        cmd.setUpstream(upstream);
                    } else if (token.startsWith("--set-upstream-to=")) {
                        cmd.setUpstream(token.substring("--set-upstream-to=".length()));
                    } else if (!token.startsWith("-")) {
                        positionalArgs.add(token);
                    } else {
                        throw new ParseException("Unknown branch option: " + token);
                    }
                }
            }
        }

        // Handle positional args based on flags
        if (deleteFlag && positionalArgs.size() >= 1) {
            cmd.delete(positionalArgs.get(0));
        } else if (forceDeleteFlag && positionalArgs.size() >= 1) {
            cmd.forceDelete(positionalArgs.get(0));
        } else if (moveFlag && positionalArgs.size() >= 2) {
            cmd.move(positionalArgs.get(0), positionalArgs.get(1));
        } else if (positionalArgs.size() >= 1) {
            cmd.create(positionalArgs.get(0));
            if (positionalArgs.size() >= 2) {
                cmd.startPoint(positionalArgs.get(1));
            }
        }

        return cmd;
    }

    private CheckoutCommand parseCheckout(List<String> tokens) throws ParseException {
        CheckoutCommand cmd = new CheckoutCommand();
        Iterator<String> it = tokens.iterator();
        boolean afterDoubleDash = false;

        while (it.hasNext()) {
            String token = it.next();

            if (afterDoubleDash) {
                cmd.path(Path.of(token));
                continue;
            }

            if (token.equals("--")) {
                afterDoubleDash = true;
                continue;
            }

            switch (token) {
                case "-b" -> cmd.create();
                case "-B" -> cmd.force();
                case "--detach" -> cmd.detach();
                case "-t", "--track" -> cmd.track();
                case "--no-track" -> cmd.noTrack();
                case "-m", "--merge" -> cmd.merge();
                case "--ours" -> cmd.ours();
                case "--theirs" -> cmd.theirs();
                case "-q", "--quiet" -> cmd.quiet();
                default -> {
                    if (!token.startsWith("-")) {
                        if (cmd.ref() == null) {
                            cmd.ref(token);
                        } else {
                            cmd.path(Path.of(token));
                        }
                    } else {
                        throw new ParseException("Unknown checkout option: " + token);
                    }
                }
            }
        }

        return cmd;
    }

    private ResetCommand parseReset(List<String> tokens) throws ParseException {
        ResetCommand cmd = new ResetCommand();
        Iterator<String> it = tokens.iterator();
        boolean afterDoubleDash = false;

        while (it.hasNext()) {
            String token = it.next();

            if (afterDoubleDash) {
                cmd.path(Path.of(token));
                continue;
            }

            if (token.equals("--")) {
                afterDoubleDash = true;
                continue;
            }

            switch (token) {
                case "--soft" -> cmd.soft();
                case "--mixed" -> cmd.mixed();
                case "--hard" -> cmd.hard();
                case "--merge" -> cmd.merge();
                case "--keep" -> cmd.keep();
                case "-q", "--quiet" -> cmd.quiet();
                default -> {
                    if (!token.startsWith("-")) {
                        if (cmd.ref() == null) {
                            cmd.ref(token);
                        } else {
                            cmd.path(Path.of(token));
                        }
                    } else {
                        throw new ParseException("Unknown reset option: " + token);
                    }
                }
            }
        }

        return cmd;
    }

    private ConfigCommand parseConfig(List<String> tokens) throws ParseException {
        ConfigCommand cmd = new ConfigCommand();
        Iterator<String> it = tokens.iterator();
        List<String> positionalArgs = new ArrayList<>();

        while (it.hasNext()) {
            String token = it.next();
            switch (token) {
                case "--local" -> cmd.local();
                case "--global" -> cmd.global();
                case "--system" -> cmd.system();
                case "-l", "--list" -> cmd.list();
                case "--get" -> {
                    String key = requireNext(it, "--get");
                    cmd.get(key);
                }
                case "--unset" -> {
                    String key = requireNext(it, "--unset");
                    cmd.unset(key);
                }
                default -> {
                    if (!token.startsWith("-")) {
                        positionalArgs.add(token);
                    } else {
                        throw new ParseException("Unknown config option: " + token);
                    }
                }
            }
        }

        // Handle positional args: key [value]
        if (positionalArgs.size() == 1 && !cmd.isGet() && !cmd.isUnset() && !cmd.isList()) {
            // Just key means get
            cmd.get(positionalArgs.get(0));
        } else if (positionalArgs.size() >= 2) {
            cmd.set(positionalArgs.get(0), positionalArgs.get(1));
        }

        return cmd;
    }

    private RemoteCommand parseRemote(List<String> tokens) throws ParseException {
        RemoteCommand cmd = new RemoteCommand();
        Iterator<String> it = tokens.iterator();

        // Check for -v/--verbose first or subcommand
        String firstToken = null;
        if (it.hasNext()) {
            firstToken = it.next();
            if (firstToken.equals("-v") || firstToken.equals("--verbose")) {
                cmd.verbose();
                if (it.hasNext()) {
                    firstToken = it.next();
                } else {
                    // Just "git remote -v" => list
                    cmd.list();
                    return cmd;
                }
            }
        }

        if (firstToken == null) {
            // Just "git remote" => list
            cmd.list();
            return cmd;
        }

        // Parse subcommand
        switch (firstToken) {
            case "add" -> {
                String name = requireNext(it, "remote add");
                String url = requireNext(it, "remote add");
                cmd.add(name, url);
            }
            case "remove", "rm" -> {
                String name = requireNext(it, "remote remove");
                cmd.remove(name);
            }
            case "rename" -> {
                String oldName = requireNext(it, "remote rename");
                String newName = requireNext(it, "remote rename");
                cmd.rename(oldName, newName);
            }
            case "set-url" -> {
                String name = requireNext(it, "remote set-url");
                String url = requireNext(it, "remote set-url");
                cmd.setUrl(name, url);
            }
            case "get-url" -> {
                String name = requireNext(it, "remote get-url");
                cmd.getUrl(name);
            }
            case "show" -> {
                String name = requireNext(it, "remote show");
                cmd.show(name);
            }
            case "prune" -> {
                String name = requireNext(it, "remote prune");
                cmd.prune(name);
            }
            default -> throw new ParseException("Unknown remote subcommand: " + firstToken);
        }

        return cmd;
    }

    // ==================== HELPERS ====================

    private String requireNext(Iterator<String> it, String option) throws ParseException {
        if (!it.hasNext()) {
            throw new ParseException("Option " + option + " requires a value");
        }
        return it.next();
    }
}
