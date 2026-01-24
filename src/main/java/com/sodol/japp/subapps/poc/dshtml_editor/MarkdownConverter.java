package com.sodol.japp.subapps.poc.dshtml_editor;

import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Converts Markdown to DSHTML using CommonMark.
 *
 * <p>CommonMark produces standard HTML ({@code <strong>}, {@code <em>}, naked text).
 * The DshtmlParser normalizes this to DSHTML format.</p>
 */
public class MarkdownConverter {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Parser parser;
    private final HtmlRenderer renderer;

    // Default CSS for markdown content
    private static final String DEFAULT_CSS = """
            body { font-family: Segoe UI; font-size: 14px; }
            h1 { font-size: 24px; }
            h2 { font-size: 20px; }
            h3 { font-size: 18px; }
            h4 { font-size: 16px; }
            h5 { font-size: 15px; }
            h6 { font-size: 14px; }
            code { font-family: Consolas; font-size: 13px; }
            """;

    public MarkdownConverter() {
        this.parser = Parser.builder().build();
        this.renderer = HtmlRenderer.builder().build();
    }

    /**
     * Convert Markdown to DSHTML.
     *
     * @param markdown Markdown source
     * @return DSHTML string ready for DshtmlParser
     */
    public String convert(String markdown) {
        // Parse markdown to AST
        Node document = parser.parse(markdown);

        // Render to HTML
        String body = renderer.render(document);

        // Wrap in DSHTML structure
        String html = wrapInDshtml(body);

        log.debug("Converted {} chars of markdown to {} chars of DSHTML",
                markdown.length(), html.length());

        return html;
    }

    /**
     * Wrap HTML body content in full DSHTML document structure.
     */
    private String wrapInDshtml(String body) {
        return """
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                  <meta charset="UTF-8"/>
                  <style>
                %s
                  </style>
                </head>
                <body>
                %s
                </body>
                </html>
                """.formatted(DEFAULT_CSS, body);
    }
}
