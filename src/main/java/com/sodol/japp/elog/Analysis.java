// Copy of com.sodol.elog_engine.Analysis from the elog_ide project: what the analyze route returns.
package com.sodol.japp.elog;

import java.util.List;
import java.util.Map;

/**
 * Syntax analysis of one document as the editor page consumes it: coloured spans, ranges for
 * extend-selection, matching bracket offsets, syntax issues and, when asked for, diagnostics.
 * Offsets are UTF-16 indexes into the analyzed text. {@code error} is set when the engine could not
 * analyze at all.
 *
 * @param spans    token spans with an ink name the page maps to a colour: keyword, predicate, comment,
 *                 string, number, operator, bracket, error
 * @param issues   syntax issues of the parser
 * @param findings diagnostics beyond syntax, the check's keyword and name categories with an error or
 *                 warning severity; empty when the caller asked for syntax only
 */
public record Analysis(List<Span> spans, List<Range> ranges, Map<Integer, Integer> pairs, List<Issue> issues,
                       List<Finding> findings, String error) {
    public record Span(int start, int end, String ink) {}

    public record Range(int start, int end) {}

    public record Issue(int start, int end, String message) {}

    /** {@code category} is {@code keyword} or {@code name}; {@code severity} is {@code error} or {@code warning}. */
    public record Finding(int start, int end, String category, String severity, String message) {}

    /** An analysis without diagnostics. */
    public Analysis(List<Span> spans, List<Range> ranges, Map<Integer, Integer> pairs, List<Issue> issues, String error) {
        this(spans, ranges, pairs, issues, List.of(), error);
    }

    public static Analysis failed(String error) {
        return new Analysis(List.of(), List.of(), Map.of(), List.of(), List.of(), error);
    }

    /** One line for the status bar. */
    public String summary() {
        if (error != null) return error;
        String text = issues.size() + " syntax issues";
        if (!findings.isEmpty()) {
            long errors = findings.stream().filter(finding -> finding.severity().equals("error")).count();
            text += ", " + errors + " keyword/name errors, " + (findings.size() - errors) + " warnings";
        }
        return text;
    }
}
