package com.sodol.japp.shared;

import java.nio.file.Path;

/**
 * Ordering for file paths shown in list widgets.
 */
public final class PathOrder {

    private PathOrder() {
    }

    /**
     * Order two paths segment by segment rather than as flat strings. Comparing whole strings lets
     * the separator compete with ordinary characters — 0x5C sits above '-' (0x2D), so "proj-old"
     * would sort ahead of "proj". Comparing segments also keeps a directory's own files together,
     * ahead of anything in its subdirectories. Case-insensitive, these being Windows paths.
     */
    public static int comparePaths(String a, String b) {
        Path pa;
        Path pb;
        try {
            pa = Path.of(a);
            pb = Path.of(b);
        } catch (Exception e) {
            return a.compareToIgnoreCase(b);  // unparseable entry from a hand-edited header
        }

        String rootA = pa.getRoot() == null ? "" : pa.getRoot().toString();
        String rootB = pb.getRoot() == null ? "" : pb.getRoot().toString();
        int c = rootA.compareToIgnoreCase(rootB);
        if (c != 0) return c;

        int countA = pa.getNameCount();
        int countB = pb.getNameCount();
        for (int i = 0; i < Math.min(countA, countB); i++) {
            boolean fileA = i == countA - 1;
            boolean fileB = i == countB - 1;
            if (fileA != fileB) return fileA ? -1 : 1;  // this directory's files before its subdirs
            c = pa.getName(i).toString().compareToIgnoreCase(pb.getName(i).toString());
            if (c != 0) return c;
        }
        return Integer.compare(countA, countB);
    }
}
