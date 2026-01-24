package com.sodol.japp.subapps.poc.dshtml_editor;

import com.sodol.japp.subapps.poc.dshtml_editor.blocks.DocumentBlock;

import java.util.List;

/**
 * Holds all intermediate results from the DSHTML rendering pipeline.
 *
 * <p>Each field represents the output of a pipeline stage:
 * <ol>
 *   <li>{@link #inputString} — raw input (Markdown or HTML)</li>
 *   <li>{@link #htmlString} — after Markdown conversion (null if input was HTML)</li>
 *   <li>{@link #rawDom} — Jsoup parsed DOM</li>
 *   <li>{@link #normalizedDom} — after DshtmlNormalizer transformations</li>
 *   <li>{@link #blockRoot} — Block tree root</li>
 * </ol>
 */
public class PipelineResult {

    /** Raw input string (Markdown or HTML as loaded) */
    public final String inputString;

    /** True if input was Markdown (affects which tabs to show) */
    public final boolean isMarkdown;

    /** HTML string after Markdown conversion. Null if input was already HTML. */
    public final String htmlString;

    /** Jsoup Document as parsed (before normalization) */
    public final org.jsoup.nodes.Document rawDom;

    /** Jsoup Document after normalization (strong→b, em→i, wrapped text, merged spans) */
    public final org.jsoup.nodes.Document normalizedDom;

    /** Block tree root */
    public final DocumentBlock blockRoot;

    /** Final rendered lines (explicit data structure per pipeline spec) */
    public final List<Line> lines;

    /** Source name for display (filename or "sample") */
    public final String sourceName;

    private PipelineResult(Builder builder) {
        this.inputString = builder.inputString;
        this.isMarkdown = builder.isMarkdown;
        this.htmlString = builder.htmlString;
        this.rawDom = builder.rawDom;
        this.normalizedDom = builder.normalizedDom;
        this.blockRoot = builder.blockRoot;
        this.lines = builder.lines;
        this.sourceName = builder.sourceName;
    }

    /**
     * Builder for PipelineResult.
     * Allows incremental construction as pipeline stages complete.
     */
    public static class Builder {
        private String inputString;
        private boolean isMarkdown;
        private String htmlString;
        private org.jsoup.nodes.Document rawDom;
        private org.jsoup.nodes.Document normalizedDom;
        private DocumentBlock blockRoot;
        private List<Line> lines;
        private String sourceName;

        public Builder inputString(String inputString) {
            this.inputString = inputString;
            return this;
        }

        public Builder isMarkdown(boolean isMarkdown) {
            this.isMarkdown = isMarkdown;
            return this;
        }

        public Builder htmlString(String htmlString) {
            this.htmlString = htmlString;
            return this;
        }

        public Builder rawDom(org.jsoup.nodes.Document rawDom) {
            this.rawDom = rawDom;
            return this;
        }

        public Builder normalizedDom(org.jsoup.nodes.Document normalizedDom) {
            this.normalizedDom = normalizedDom;
            return this;
        }

        public Builder blockRoot(DocumentBlock blockRoot) {
            this.blockRoot = blockRoot;
            return this;
        }

        public Builder lines(List<Line> lines) {
            this.lines = lines;
            return this;
        }

        public Builder sourceName(String sourceName) {
            this.sourceName = sourceName;
            return this;
        }

        public PipelineResult build() {
            return new PipelineResult(this);
        }
    }

    public static Builder builder() {
        return new Builder();
    }
}
