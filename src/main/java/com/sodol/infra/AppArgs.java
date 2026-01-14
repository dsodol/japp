package com.sodol.infra;


import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Command-line argument parser that tracks consumed arguments.
 *
 * <p>Each layer in the initialization chain consumes the flags it understands,
 * leaving the rest for app-specific handling via {@link #getRemaining()}.
 *
 * <h2>Usage</h2>
 * <pre>{@code
 * AppArgs args = new AppArgs(rawArgs);
 *
 * // Infrastructure layer consumes known flags
 * String wdPath = args.consumeOption("--wd");
 * boolean noDebug = args.consumeSwitch("--no-debug-api");
 *
 * // App layer gets what's left
 * List<String> remaining = args.getRemaining();
 * if (!remaining.isEmpty()) {
 *     Path filePath = Path.of(remaining.get(0));
 * }
 * }</pre>
 */
public class AppArgs {
    private final List<String> args;
    private final Set<Integer> consumed = new HashSet<>();

    public AppArgs(String[] args) {
        this.args = new ArrayList<>(Arrays.asList(args));
    }

    /**
     * Consume a flag that takes a value (e.g., --wd /path).
     *
     * @param flag the flag name including dashes (e.g., "--wd")
     * @return the value following the flag, or null if flag not present
     */
    public String consumeOption(String flag) {
        for (int i = 0; i < args.size() - 1; i++) {
            if (flag.equals(args.get(i)) && !consumed.contains(i)) {
                consumed.add(i);
                consumed.add(i + 1);
                return args.get(i + 1);
            }
        }
        return null;
    }

    /**
     * Consume a boolean switch (e.g., --no-debug-api).
     *
     * @param flag the flag name including dashes
     * @return true if the flag was present (and is now consumed)
     */
    public boolean consumeSwitch(String flag) {
        for (int i = 0; i < args.size(); i++) {
            if (flag.equals(args.get(i)) && !consumed.contains(i)) {
                consumed.add(i);
                return true;
            }
        }
        return false;
    }

    /**
     * Get all unconsumed arguments.
     *
     * <p>Call this after all known flags have been consumed to get
     * app-specific positional arguments.
     *
     * @return list of unconsumed arguments (may be empty)
     */
    public List<String> getRemaining() {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            if (!consumed.contains(i)) {
                result.add(args.get(i));
            }
        }
        return result;
    }
}
