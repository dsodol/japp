package com.sodol.dscw.subapps.headlessrider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Browser-based raw log panel for HeadlessRider.
 * Displays JSON messages with syntax highlighting and collapsible content.
 */
public class HeadlessRiderRawLogPanel extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());

    // JSON highlighting patterns
    private static final Pattern JSON_STRING = Pattern.compile("\"([^\"\\\\]|\\\\.)*\"");
    private static final Pattern JSON_NUMBER = Pattern.compile("(?<=[:\\s,\\[])(-?\\d+\\.?\\d*(?:[eE][+-]?\\d+)?)(?=[,\\s\\]\\}])");
    private static final Pattern JSON_BOOLEAN = Pattern.compile("\\b(true|false)\\b");
    private static final Pattern JSON_NULL = Pattern.compile("\\bnull\\b");
    private static final Pattern JSON_KEY = Pattern.compile("\"([^\"\\\\]|\\\\.)*\"\\s*:");

    /** Log entry types. */
    public enum LogType { COMMAND, INFO, JSON_IN, JSON_OUT, ERROR }

    /** A single log entry with timestamp, type, and content. */
    public record LogEntry(long timestamp, LogType type, String content) {
        public static LogEntry command(String cmd) {
            return new LogEntry(System.currentTimeMillis(), LogType.COMMAND, cmd);
        }
        public static LogEntry info(String msg) {
            return new LogEntry(System.currentTimeMillis(), LogType.INFO, msg);
        }
        public static LogEntry jsonIn(String json) {
            return new LogEntry(System.currentTimeMillis(), LogType.JSON_IN, json);
        }
        public static LogEntry jsonOut(String json) {
            return new LogEntry(System.currentTimeMillis(), LogType.JSON_OUT, json);
        }
        public static LogEntry error(String msg) {
            return new LogEntry(System.currentTimeMillis(), LogType.ERROR, msg);
        }
    }

    private final ObjectMapper prettyMapper;
    private Browser browser;
    private final List<LogEntry> entries = new ArrayList<>();

    public HeadlessRiderRawLogPanel(Composite parent) {
        super(parent, SWT.NONE);
        setLayout(new FillLayout());
        browser = new Browser(this, SWT.EDGE);
        prettyMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        render();
    }

    /**
     * Add a log entry and re-render.
     */
    public void addEntry(LogEntry entry) {
        entries.add(entry);
        render();
    }

    /**
     * Clear all log entries.
     */
    public void clear() {
        entries.clear();
        render();
    }

    /**
     * Get all log entries.
     */
    public List<LogEntry> getEntries() {
        return new ArrayList<>(entries);
    }

    /**
     * Render the full log HTML.
     */
    private void render() {
        if (browser == null || browser.isDisposed()) return;

        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><style>\n");
        html.append(getCSS());
        html.append("</style></head><body>\n");

        if (entries.isEmpty()) {
            html.append("<div class='info'>Raw log ready. Start Claude Code to see messages.</div>\n");
        } else {
            for (LogEntry entry : entries) {
                html.append(renderEntry(entry));
            }
        }

        html.append("<script>window.scrollTo(0, document.body.scrollHeight);</script>\n");
        html.append("</body></html>");

        browser.setText(html.toString());
    }

    /**
     * Get CSS for raw log styling.
     */
    private String getCSS() {
        return """
            body {
                font-family: 'Consolas', 'Monaco', monospace;
                font-size: 12px;
                margin: 8px;
                background: #f8f8f8;
            }
            .entry {
                margin-bottom: 10px;
                padding: 8px;
                border-radius: 6px;
                border: 1px solid #ddd;
            }
            .command {
                background: #e8f5e9;
                border-color: #a5d6a7;
            }
            .info {
                background: #fff3e0;
                border-color: #ffcc80;
            }
            .json-in {
                background: #e3f2fd;
                border-color: #90caf9;
            }
            .json-out {
                background: #f3e5f5;
                border-color: #ce93d8;
            }
            .error {
                background: #ffebee;
                border-color: #ef9a9a;
            }
            .timestamp {
                color: #888;
                font-size: 10px;
                float: right;
            }
            .type-label {
                font-weight: bold;
                margin-bottom: 4px;
            }
            details {
                margin-top: 4px;
            }
            summary {
                cursor: pointer;
                color: #666;
                font-size: 11px;
            }
            pre {
                background: #fafafa;
                border: 1px solid #e0e0e0;
                border-radius: 4px;
                padding: 8px;
                overflow-x: auto;
                white-space: pre-wrap;
                word-wrap: break-word;
                margin: 4px 0;
                font-size: 11px;
            }
            .json-key { color: #881391; }
            .json-string { color: #1a1aa6; }
            .json-number { color: #1c00cf; }
            .json-boolean { color: #0d22aa; }
            .json-null { color: #808080; }
            """;
    }

    /**
     * Render a single log entry to HTML.
     */
    private String renderEntry(LogEntry entry) {
        StringBuilder sb = new StringBuilder();

        String cssClass = switch (entry.type()) {
            case COMMAND -> "command";
            case INFO -> "info";
            case JSON_IN -> "json-in";
            case JSON_OUT -> "json-out";
            case ERROR -> "error";
        };

        String typeLabel = switch (entry.type()) {
            case COMMAND -> "COMMAND";
            case INFO -> "INFO";
            case JSON_IN -> "← IN";
            case JSON_OUT -> "→ OUT";
            case ERROR -> "ERROR";
        };

        sb.append("<div class='entry ").append(cssClass).append("'>\n");
        sb.append("<span class='timestamp'>").append(TIME_FMT.format(Instant.ofEpochMilli(entry.timestamp()))).append("</span>\n");
        sb.append("<div class='type-label'>").append(typeLabel).append("</div>\n");

        String content = entry.content();
        if (entry.type() == LogType.JSON_IN || entry.type() == LogType.JSON_OUT) {
            // Pretty-print and highlight JSON
            String prettyJson = content;
            try {
                JsonNode node = prettyMapper.readTree(content);
                prettyJson = prettyMapper.writeValueAsString(node);
            } catch (Exception ignored) {
                // Use original if not valid JSON
            }
            sb.append("<details><summary>JSON</summary>\n");
            sb.append("<pre>").append(highlightJson(prettyJson)).append("</pre>\n");
            sb.append("</details>\n");
        } else {
            sb.append("<pre>").append(escapeHtml(content)).append("</pre>\n");
        }

        sb.append("</div>\n");
        return sb.toString();
    }

    /**
     * Apply syntax highlighting to JSON text.
     */
    private String highlightJson(String text) {
        if (text == null) return "";

        // First escape HTML
        String escaped = escapeHtml(text);

        // Apply highlighting (order matters: keys first since they contain strings)
        escaped = highlightPattern(escaped, JSON_KEY, "json-key");
        escaped = highlightPattern(escaped, JSON_STRING, "json-string");
        escaped = highlightPattern(escaped, JSON_NUMBER, "json-number");
        escaped = highlightPattern(escaped, JSON_BOOLEAN, "json-boolean");
        escaped = highlightPattern(escaped, JSON_NULL, "json-null");

        return escaped;
    }

    /**
     * Apply CSS class to pattern matches.
     */
    private String highlightPattern(String text, Pattern pattern, String cssClass) {
        Matcher m = pattern.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String match = m.group();
            // Don't re-wrap if already wrapped
            if (!match.contains("<span")) {
                m.appendReplacement(sb, "<span class='" + cssClass + "'>" + Matcher.quoteReplacement(match) + "</span>");
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * Escape HTML special characters.
     */
    private String escapeHtml(String text) {
        if (text == null) return "";
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }
}
