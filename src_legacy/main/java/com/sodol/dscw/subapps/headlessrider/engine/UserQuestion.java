package com.sodol.dscw.subapps.headlessrider.engine;

import java.util.List;

/**
 * Represents a question from Claude Code's AskUserQuestion tool.
 * Contains the question text, options, and tool_use_id needed for response.
 */
public record UserQuestion(
    String toolUseId,      // Required to send tool_result response
    String question,       // The question text
    String header,         // Short header/label
    List<Option> options,  // Available choices
    boolean multiSelect    // Whether multiple selections allowed
) {
    /**
     * A single option in the question.
     */
    public record Option(String label, String description) {}
}
