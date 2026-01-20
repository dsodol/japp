package com.sodol.japp.debug_api;

/**
 * Interface for frames that support debug API operations.
 * Implemented by frames with embedded browsers or other debuggable content.
 */
public interface DebuggableFrame {

    /**
     * Get a simplified DOM tree as JSON string.
     * @return JSON representation of DOM structure
     */
    String getDomTree();

    /**
     * Highlight elements matching the selector.
     * @param selector CSS selector
     * @return Number of elements highlighted
     */
    int highlightElement(String selector);

    /**
     * Execute JavaScript in the frame's browser.
     * @param script JavaScript code to execute
     * @return Result of script execution
     */
    Object executeScript(String script);

    /**
     * Send a message (for chat-like frames).
     * @param message The message text to send
     * @return true if sent successfully, false otherwise
     */
    default boolean sendMessage(String message) {
        return false; // Default: not supported
    }
}
