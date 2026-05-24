package com.sodol.japp.subapps.git_ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Parsed result of {@code git status --porcelain --branch --untracked-files=all}.
 *
 * <p>Porcelain v1 format:
 * <ul>
 *   <li>Branch header line: {@code ## main...origin/main [ahead 2, behind 1]}</li>
 *   <li>File line: {@code XY <path>} where X = index (staged) status,
 *       Y = work-tree status. Renames are {@code R  old -> new}.</li>
 *   <li>Untracked: {@code ?? <path>}</li>
 * </ul>
 *
 * <p>A single file can be both staged and changed (e.g. {@code MM}); such a file
 * appears in both the staged and changed lists — git tracks the index and the
 * work tree as separate states.
 */
final class GitStatus {

    /** Status of one path. The code is the two-letter porcelain XY (or "??"). */
    record Entry(String code, String path) {
    }

    private String branch;          // e.g. "main"; null if unknown / detached
    private String upstream;        // e.g. "origin/main"; null if none
    private int ahead;
    private int behind;
    private boolean detached;
    private boolean noCommitsYet;

    private final List<Entry> staged = new ArrayList<>();
    private final List<Entry> changed = new ArrayList<>();   // unstaged work-tree changes
    private final List<Entry> untracked = new ArrayList<>();

    String branch() { return branch; }
    String upstream() { return upstream; }
    int ahead() { return ahead; }
    int behind() { return behind; }
    boolean isDetached() { return detached; }
    boolean isNoCommitsYet() { return noCommitsYet; }

    List<Entry> staged() { return staged; }
    List<Entry> changed() { return changed; }
    List<Entry> untracked() { return untracked; }

    boolean isClean() {
        return staged.isEmpty() && changed.isEmpty() && untracked.isEmpty();
    }

    /**
     * Parse porcelain v1 lines into a status model.
     *
     * @param lines the lines of {@code git status} stdout (already split)
     */
    static GitStatus parse(List<String> lines) {
        GitStatus s = new GitStatus();
        for (String line : lines) {
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("##")) {
                s.parseBranchLine(line.substring(2).trim());
                continue;
            }
            s.parseFileLine(line);
        }
        return s;
    }

    private void parseBranchLine(String info) {
        // Forms:
        //   "main...origin/main [ahead 2, behind 1]"
        //   "main...origin/main"
        //   "main"
        //   "No commits yet on main"
        //   "HEAD (no branch)"
        if (info.startsWith("No commits yet on ")) {
            noCommitsYet = true;
            branch = info.substring("No commits yet on ".length()).trim();
            return;
        }
        if (info.contains("(no branch)") || info.startsWith("HEAD")) {
            detached = true;
            return;
        }

        // Split off the optional "[ahead N, behind M]" suffix.
        String head = info;
        int bracket = info.indexOf('[');
        if (bracket >= 0) {
            String tracking = info.substring(bracket + 1, info.indexOf(']', bracket)).trim();
            head = info.substring(0, bracket).trim();
            parseTracking(tracking);
        }

        int sep = head.indexOf("...");
        if (sep >= 0) {
            branch = head.substring(0, sep).trim();
            upstream = head.substring(sep + 3).trim();
        } else {
            branch = head.trim();
        }
    }

    private void parseTracking(String tracking) {
        // "ahead 2, behind 1" | "ahead 2" | "behind 1"
        for (String part : tracking.split(",")) {
            String p = part.trim();
            if (p.startsWith("ahead ")) {
                ahead = parseIntSafe(p.substring("ahead ".length()).trim());
            } else if (p.startsWith("behind ")) {
                behind = parseIntSafe(p.substring("behind ".length()).trim());
            }
        }
    }

    private void parseFileLine(String line) {
        // "XY <path>" — first two chars are the status code, then a space, then path.
        if (line.length() < 3) {
            return;
        }
        String code = line.substring(0, 2);
        String path = line.substring(3);

        // Rename: "R  old -> new" — show the new path.
        int arrow = path.indexOf(" -> ");
        if (arrow >= 0) {
            path = path.substring(arrow + 4);
        }

        char x = code.charAt(0);   // index / staged
        char y = code.charAt(1);   // work tree

        if (code.equals("??")) {
            untracked.add(new Entry(code, path));
            return;
        }

        if (x != ' ' && x != '?') {
            staged.add(new Entry(code, path));
        }
        if (y != ' ' && y != '?') {
            changed.add(new Entry(code, path));
        }
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
