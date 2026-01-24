package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import java.util.List;

/**
 * Result of input handling. Returned synchronously to JS.
 *
 * @param allowBrowser true if browser should handle the input (old mode)
 * @param ops list of operations to execute (empty if allowBrowser or just blocking)
 */
public record InputResult(boolean allowBrowser, List<DOMOp> ops) {

    /**
     * Allow browser to handle the input (old mode).
     */
    public static InputResult allow() {
        return new InputResult(true, List.of());
    }

    /**
     * Block browser, execute these operations.
     */
    public static InputResult handled(DOMOp... ops) {
        return new InputResult(false, List.of(ops));
    }

    /**
     * Block browser, no operations (just prevent default).
     */
    public static InputResult block() {
        return new InputResult(false, List.of());
    }
}
