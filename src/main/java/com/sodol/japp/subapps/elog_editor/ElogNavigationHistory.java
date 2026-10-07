package com.sodol.japp.subapps.elog_editor;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Back and Forward as in IntelliJ IDEA: the places the caret has been, across files. A place is a file, a caret
 * offset and its line. A caret report within {@link #NEAR_LINES} of the current place in the same file moves that
 * place; a farther one, or one in another file, is a new place after the current one, dropping any forward tail.
 * Back and Forward walk the places. While a navigation is under way the caret reports it causes (the target
 * frame's old caret, a reopened file's first caret) are not places; the one that lands near the target ends it.
 */
final class ElogNavigationHistory {
    record Place(Path file, int offset, int line) {}

    static final int LIMIT = 100;
    static final int NEAR_LINES = 10;
    private static final long NAVIGATION_WINDOW_NANOS = 1_500_000_000L;

    private final List<Place> places = new ArrayList<>();
    private int current = -1;
    private Place pending;
    private long pendingUntil;

    boolean canBack() { return current > 0; }

    boolean canForward() { return current >= 0 && current < places.size() - 1; }

    /** The caret is at a place; true when what Back and Forward can do changed. */
    boolean note(Path file, int offset, int line) {
        boolean back = canBack();
        boolean forward = canForward();
        if (pending != null) {
            if (System.nanoTime() < pendingUntil) {
                if (!near(pending, file, line)) return false;
                places.set(current, new Place(file, offset, line));
                pending = null;
                return false;
            }
            pending = null;
        }
        if (current >= 0 && near(places.get(current), file, line)) {
            places.set(current, new Place(file, offset, line));
            return false;
        }
        while (places.size() > current + 1) places.remove(places.size() - 1);
        places.add(new Place(file, offset, line));
        current = places.size() - 1;
        if (places.size() > LIMIT) {
            places.remove(0);
            current--;
        }
        return back != canBack() || forward != canForward();
    }

    /** The place before the current one, now current; null when there is none. */
    Place back() {
        if (!canBack()) return null;
        return target(places.get(--current));
    }

    Place forward() {
        if (!canForward()) return null;
        return target(places.get(++current));
    }

    private Place target(Place place) {
        pending = place;
        pendingUntil = System.nanoTime() + NAVIGATION_WINDOW_NANOS;
        return place;
    }

    private static boolean near(Place place, Path file, int line) {
        return place.file().equals(file) && Math.abs(place.line() - line) <= NEAR_LINES;
    }
}
