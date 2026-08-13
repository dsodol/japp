package com.sodol.dscw.mcp.tools.file_tools;

import java.util.ArrayList;
import java.util.List;

/**
 * Line-based diff with unified-format rendering. Self-contained, no dependencies.
 *
 * The changed middle region between the common prefix and suffix is aligned with an
 * exact LCS table. Regions beyond MAX_LCS_LINES lines per side are rendered as one
 * whole-region replacement hunk - a valid (just non-minimal) unified diff, which keeps
 * memory bounded for pathological inputs.
 *
 * Lines are compared with trailing CR stripped, so a CRLF file diffs cleanly against
 * an LF baseline; content that differs only in line endings reports that explicitly.
 */
public final class UnifiedDiff {

    /** Per-side line cap for exact LCS alignment of the changed middle region. */
    private static final int MAX_LCS_LINES = 2000;

    /** Appended to a final line that has no trailing newline (a split line can never contain LF). */
    private static final String NO_EOL = "\n<no-eol>";

    private UnifiedDiff() {}

    /** True if the first 8 KB contain a zero byte - treat as binary, refuse to diff. */
    public static boolean looksBinary(byte[] bytes) {
        int limit = Math.min(bytes.length, 8192);
        for (int i = 0; i < limit; i++) {
            if (bytes[i] == 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Unified diff of a vs b, or null when identical.
     * context = equal lines shown around each change; changes closer than 2*context merge into one hunk.
     */
    public static String diff(String labelA, String labelB, String a, String b, int context) {
        if (a.equals(b)) {
            return null;
        }

        List<Op> ops = computeOps(splitLines(a), splitLines(b));

        boolean anyChange = false;
        for (Op op : ops) {
            if (op.type() != OpType.EQUAL) {
                anyChange = true;
                break;
            }
        }
        if (!anyChange) {
            return "Content differs only in line endings (CRLF vs LF): " + labelA + " vs " + labelB;
        }

        return render(labelA, labelB, ops, Math.max(context, 0));
    }

    private enum OpType { EQUAL, DELETE, INSERT }

    private record Op(OpType type, String line) {}

    /** Split on LF, stripping a trailing CR per line; mark a missing final newline. */
    private static List<String> splitLines(String content) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        int idx;
        while ((idx = content.indexOf('\n', start)) >= 0) {
            String line = content.substring(start, idx);
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            lines.add(line);
            start = idx + 1;
        }
        if (start < content.length()) {
            lines.add(content.substring(start) + NO_EOL);
        }
        return lines;
    }

    private static List<Op> computeOps(List<String> la, List<String> lb) {
        int n = la.size();
        int m = lb.size();

        int prefix = 0;
        while (prefix < n && prefix < m && la.get(prefix).equals(lb.get(prefix))) {
            prefix++;
        }
        int suffix = 0;
        while (suffix < n - prefix && suffix < m - prefix
                && la.get(n - 1 - suffix).equals(lb.get(m - 1 - suffix))) {
            suffix++;
        }

        List<Op> ops = new ArrayList<>(Math.max(n, m));
        for (int i = 0; i < prefix; i++) {
            ops.add(new Op(OpType.EQUAL, la.get(i)));
        }

        List<String> ma = la.subList(prefix, n - suffix);
        List<String> mb = lb.subList(prefix, m - suffix);
        if (ma.size() > MAX_LCS_LINES || mb.size() > MAX_LCS_LINES) {
            for (String s : ma) {
                ops.add(new Op(OpType.DELETE, s));
            }
            for (String s : mb) {
                ops.add(new Op(OpType.INSERT, s));
            }
        } else {
            appendLcsOps(ma, mb, ops);
        }

        for (int i = n - suffix; i < n; i++) {
            ops.add(new Op(OpType.EQUAL, la.get(i)));
        }
        return ops;
    }

    /** Exact LCS alignment; on ties deletes are emitted before inserts (standard unified order). */
    private static void appendLcsOps(List<String> a, List<String> b, List<Op> ops) {
        int n = a.size();
        int m = b.size();
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                lcs[i][j] = a.get(i).equals(b.get(j))
                    ? lcs[i + 1][j + 1] + 1
                    : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }
        int i = 0;
        int j = 0;
        while (i < n && j < m) {
            if (a.get(i).equals(b.get(j))) {
                ops.add(new Op(OpType.EQUAL, a.get(i)));
                i++;
                j++;
            } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
                ops.add(new Op(OpType.DELETE, a.get(i)));
                i++;
            } else {
                ops.add(new Op(OpType.INSERT, b.get(j)));
                j++;
            }
        }
        while (i < n) {
            ops.add(new Op(OpType.DELETE, a.get(i)));
            i++;
        }
        while (j < m) {
            ops.add(new Op(OpType.INSERT, b.get(j)));
            j++;
        }
    }

    private static String render(String labelA, String labelB, List<Op> ops, int context) {
        int nOps = ops.size();

        // a/b line numbers (0-based) BEFORE each op; index nOps holds the totals.
        int[] aLineAt = new int[nOps + 1];
        int[] bLineAt = new int[nOps + 1];
        int al = 0;
        int bl = 0;
        for (int k = 0; k < nOps; k++) {
            aLineAt[k] = al;
            bLineAt[k] = bl;
            OpType t = ops.get(k).type();
            if (t != OpType.INSERT) {
                al++;
            }
            if (t != OpType.DELETE) {
                bl++;
            }
        }
        aLineAt[nOps] = al;
        bLineAt[nOps] = bl;

        // Hunks as [startOp, endOpExclusive]; changes separated by <= 2*context equals merge.
        List<int[]> hunks = new ArrayList<>();
        int i = 0;
        while (i < nOps) {
            if (ops.get(i).type() == OpType.EQUAL) {
                i++;
                continue;
            }
            int start = Math.max(0, i - context);
            int lastChange = i;
            int j = i + 1;
            while (j < nOps) {
                if (ops.get(j).type() != OpType.EQUAL) {
                    lastChange = j;
                    j++;
                    continue;
                }
                int runStart = j;
                while (j < nOps && ops.get(j).type() == OpType.EQUAL) {
                    j++;
                }
                if (j < nOps && (j - runStart) <= 2 * context) {
                    continue;
                }
                break;
            }
            int end = Math.min(nOps, lastChange + 1 + context);
            hunks.add(new int[]{start, end});
            i = j;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("--- ").append(labelA).append('\n');
        sb.append("+++ ").append(labelB).append('\n');

        int deletes = 0;
        int inserts = 0;
        for (int[] hunk : hunks) {
            int start = hunk[0];
            int end = hunk[1];
            int aLen = aLineAt[end] - aLineAt[start];
            int bLen = bLineAt[end] - bLineAt[start];
            int aStart = aLen > 0 ? aLineAt[start] + 1 : aLineAt[start];
            int bStart = bLen > 0 ? bLineAt[start] + 1 : bLineAt[start];
            sb.append("@@ -").append(aStart).append(',').append(aLen)
                .append(" +").append(bStart).append(',').append(bLen).append(" @@\n");
            for (int k = start; k < end; k++) {
                Op op = ops.get(k);
                switch (op.type()) {
                    case EQUAL -> appendLine(sb, ' ', op.line());
                    case DELETE -> {
                        appendLine(sb, '-', op.line());
                        deletes++;
                    }
                    case INSERT -> {
                        appendLine(sb, '+', op.line());
                        inserts++;
                    }
                }
            }
        }

        sb.append("[diff: ").append(hunks.size()).append(hunks.size() == 1 ? " hunk, -" : " hunks, -")
            .append(deletes).append(" +").append(inserts).append(" lines]");
        return sb.toString();
    }

    private static void appendLine(StringBuilder sb, char prefix, String line) {
        if (line.endsWith(NO_EOL)) {
            sb.append(prefix).append(line, 0, line.length() - NO_EOL.length()).append('\n');
            sb.append("\\ No newline at end of file\n");
        } else {
            sb.append(prefix).append(line).append('\n');
        }
    }
}
