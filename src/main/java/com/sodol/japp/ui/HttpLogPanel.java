package com.sodol.japp.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reusable HTTP log panel component.
 *
 * Displays HTTP exchanges in a chat-style browser view with:
 * - Request bubbles (blue, left-aligned)
 * - Response bubbles (green, right-aligned)
 * - Info messages (orange, centered)
 * - Error messages (red, centered)
 * - Configurable detail levels (Compact/Medium/Full)
 * - JSON syntax highlighting
 *
 * Thread-safe: all methods can be called from any thread.
 */
public class HttpLogPanel extends Composite {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());

    /**
     * Detail level for rendering exchanges.
     */
    public enum DetailLevel {
        COMPACT,  // Method, URL, status only
        MEDIUM,   // Adds headers (collapsed)
        FULL      // Headers and bodies (expanded)
    }

    // UI components
    private Combo detailCombo;
    private Composite browserPlaceholder;
    private Browser browser;

    // State
    private final List<HttpLogPanel_HttpExchange> exchanges = new ArrayList<>();
    private DetailLevel detailLevel = DetailLevel.MEDIUM;

    // Listeners
    private Runnable onDetailLevelChanged;

    /**
     * Create an HTTP log panel.
     *
     * @param parent Parent composite
     * @param style SWT style (typically SWT.NONE)
     */
    public HttpLogPanel(Composite parent, int style) {
        super(parent, style);
        createContent();
    }

    protected void createContent() {
        setLayout(new GridLayout(1, false));

        // Detail level row
        Composite row = new Composite(this, SWT.NONE);
        row.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        row.setLayout(new GridLayout(2, false));

        Label detailLabel = new Label(row, SWT.NONE);
        detailLabel.setText("Detail:");

        detailCombo = new Combo(row, SWT.DROP_DOWN | SWT.READ_ONLY);
        detailCombo.setItems("Compact", "Medium", "Full");
        detailCombo.select(1);  // Default: Medium
        detailCombo.addListener(SWT.Selection, e -> {
            detailLevel = switch (detailCombo.getSelectionIndex()) {
                case 0 -> DetailLevel.COMPACT;
                case 2 -> DetailLevel.FULL;
                default -> DetailLevel.MEDIUM;
            };
            renderHtml();
            if (onDetailLevelChanged != null) {
                onDetailLevelChanged.run();
            }
        });

        // Placeholder for Browser - lazy-init on first render to defer WebView2 startup cost
        browserPlaceholder = new Composite(this, SWT.NONE);
        browserPlaceholder.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        browserPlaceholder.setLayout(new org.eclipse.swt.layout.FillLayout());
        // Browser created lazily in ensureBrowser()
    }

    // ========================================================================
    // Public API
    // ========================================================================

    /**
     * Replace all exchanges with the given list.
     * Re-renders and scrolls to end.
     * Thread-safe.
     */
    public void setExchanges(List<HttpLogPanel_HttpExchange> newExchanges) {
        Display display = getDisplay();
        if (display == null || display.isDisposed()) return;

        display.asyncExec(() -> {
            if (isDisposed()) return;
            exchanges.clear();
            exchanges.addAll(newExchanges);
            renderHtml();
        });
    }

    /**
     * Add a single exchange to the log.
     * Re-renders and scrolls to end.
     * Thread-safe.
     */
    public void addExchange(HttpLogPanel_HttpExchange exchange) {
        Display display = getDisplay();
        if (display == null || display.isDisposed()) return;

        display.asyncExec(() -> {
            if (isDisposed()) return;
            exchanges.add(exchange);
            renderHtml();
        });
    }

    /**
     * Add an info message to the log.
     * Thread-safe.
     */
    public void addInfoMessage(String message) {
        addExchange(HttpLogPanel_HttpExchange.info(message));
    }

    /**
     * Add an error message to the log.
     * Thread-safe.
     */
    public void addErrorMessage(String message) {
        addExchange(HttpLogPanel_HttpExchange.error(message));
    }

    /**
     * Set the detail level.
     */
    public void setDetailLevel(DetailLevel level) {
        Display display = getDisplay();
        if (display == null || display.isDisposed()) return;

        display.asyncExec(() -> {
            if (isDisposed()) return;
            this.detailLevel = level;
            int idx = switch (level) {
                case COMPACT -> 0;
                case FULL -> 2;
                default -> 1;
            };
            detailCombo.select(idx);
            renderHtml();
        });
    }

    /**
     * Get the current detail level.
     */
    public DetailLevel getDetailLevel() {
        return detailLevel;
    }

    /**
     * Set callback for when detail level changes.
     */
    public void setOnDetailLevelChanged(Runnable callback) {
        this.onDetailLevelChanged = callback;
    }

    /**
     * Get the number of exchanges in the log.
     */
    public int getExchangeCount() {
        return exchanges.size();
    }

    // ========================================================================
    // Lazy Browser Initialization
    // ========================================================================

    /**
     * Lazily create the Browser control on first use.
     * Defers WebView2 initialization (~100ms) until actually needed.
     */
    private void ensureBrowser() {
        if (browser != null) return;
        browser = new Browser(browserPlaceholder, SWT.EDGE);
        browserPlaceholder.layout();
    }

    // ========================================================================
    // HTML Rendering
    // ========================================================================

    protected void renderHtml() {
        if (browserPlaceholder == null || browserPlaceholder.isDisposed()) return;
        ensureBrowser();
        if (browser.isDisposed()) return;

        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><style>\n");
        html.append(getCSS());
        html.append("</style></head><body>\n");

        if (exchanges.isEmpty()) {
            html.append("<div class='info'>No HTTP exchanges recorded.</div>\n");
        } else {
            for (HttpLogPanel_HttpExchange ex : exchanges) {
                html.append(renderExchange(ex));
            }
        }

        html.append("<script>window.scrollTo(0, document.body.scrollHeight);</script>\n");
        html.append("</body></html>");

        browser.setText(html.toString());
    }

    protected String getCSS() {
        return """
            body {
                font-family: 'Segoe UI', Tahoma, sans-serif;
                font-size: 13px;
                margin: 10px;
                background: #f5f5f5;
            }
            .exchange {
                margin-bottom: 15px;
                clear: both;
            }
            .request {
                background: #e3f2fd;
                border: 1px solid #90caf9;
                border-radius: 8px;
                padding: 10px;
                max-width: 80%;
                float: left;
                clear: both;
            }
            .response {
                background: #e8f5e9;
                border: 1px solid #a5d6a7;
                border-radius: 8px;
                padding: 10px;
                max-width: 80%;
                float: right;
                clear: both;
                margin-top: 5px;
            }
            .info {
                background: #fff3e0;
                border: 1px solid #ffcc80;
                border-radius: 8px;
                padding: 10px;
                text-align: center;
                clear: both;
                margin-bottom: 10px;
            }
            .error {
                background: #ffebee;
                border: 1px solid #ef9a9a;
                border-radius: 8px;
                padding: 10px;
                text-align: center;
                clear: both;
                margin-bottom: 10px;
            }
            .method {
                font-weight: bold;
                color: #1565c0;
            }
            .status {
                font-weight: bold;
            }
            .status-ok { color: #2e7d32; }
            .status-redirect { color: #f57c00; }
            .status-error { color: #c62828; }
            .url {
                color: #666;
                word-break: break-all;
            }
            .duration {
                color: #888;
                font-size: 11px;
            }
            .timestamp {
                color: #999;
                font-size: 11px;
                float: right;
            }
            details {
                margin-top: 8px;
            }
            summary {
                cursor: pointer;
                color: #666;
                font-size: 12px;
            }
            pre {
                background: #fafafa;
                border: 1px solid #ddd;
                border-radius: 4px;
                padding: 8px;
                overflow-x: auto;
                font-family: 'Consolas', 'Monaco', monospace;
                font-size: 12px;
                margin: 5px 0;
                white-space: pre-wrap;
                word-wrap: break-word;
            }
            .json-key { color: #881391; }
            .json-string { color: #1a1aa6; }
            .json-number { color: #1c00cf; }
            .json-boolean { color: #0d22aa; }
            .json-null { color: #808080; }
            .header-name { color: #666; font-weight: bold; }
            .header-value { color: #333; }
            """;
    }

    protected String renderExchange(HttpLogPanel_HttpExchange ex) {
        // Info/error messages
        if (ex.isInfo()) {
            return "<div class='info'>" + escapeHtml(ex.url()) + "</div>\n";
        }
        if (ex.isError()) {
            return "<div class='error'>" + escapeHtml(ex.url()) + "</div>\n";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("<div class='exchange'>\n");

        // Request bubble
        sb.append("<div class='request'>\n");
        sb.append("<span class='timestamp'>").append(TIME_FMT.format(Instant.ofEpochMilli(ex.timestamp()))).append("</span>\n");
        sb.append("<span class='method'>").append(ex.method()).append("</span> ");
        sb.append("<span class='url'>").append(escapeHtml(shortenUrl(ex.url()))).append("</span>\n");

        if (detailLevel != DetailLevel.COMPACT) {
            // Show headers in medium/full
            if (ex.requestHeaders() != null && !ex.requestHeaders().isEmpty()) {
                sb.append(renderHeaders(ex.requestHeaders(), detailLevel == DetailLevel.FULL));
            }
        }

        if (detailLevel == DetailLevel.FULL && ex.requestBody() != null && !ex.requestBody().isEmpty()) {
            sb.append("<details open><summary>Body</summary>\n");
            sb.append("<pre>").append(highlightJson(ex.requestBody())).append("</pre>\n");
            sb.append("</details>\n");
        } else if (detailLevel == DetailLevel.MEDIUM && ex.requestBody() != null && !ex.requestBody().isEmpty()) {
            sb.append("<details><summary>Body</summary>\n");
            sb.append("<pre>").append(highlightJson(ex.requestBody())).append("</pre>\n");
            sb.append("</details>\n");
        }

        sb.append("</div>\n");

        // Response bubble
        sb.append("<div class='response'>\n");
        String statusClass = ex.statusCode() < 300 ? "status-ok" :
                            ex.statusCode() < 400 ? "status-redirect" : "status-error";
        sb.append("<span class='status ").append(statusClass).append("'>")
          .append(ex.statusCode()).append(" ").append(escapeHtml(ex.statusText() != null ? ex.statusText() : ""))
          .append("</span> ");
        sb.append("<span class='duration'>").append(ex.durationMs()).append("ms</span>\n");

        if (detailLevel != DetailLevel.COMPACT) {
            if (ex.responseHeaders() != null && !ex.responseHeaders().isEmpty()) {
                sb.append(renderHeaders(ex.responseHeaders(), detailLevel == DetailLevel.FULL));
            }
        }

        if (detailLevel == DetailLevel.FULL && ex.responseBody() != null && !ex.responseBody().isEmpty()) {
            sb.append("<details open><summary>Body</summary>\n");
            sb.append("<pre>").append(highlightJson(ex.responseBody())).append("</pre>\n");
            sb.append("</details>\n");
        } else if (detailLevel == DetailLevel.MEDIUM && ex.responseBody() != null && !ex.responseBody().isEmpty()) {
            sb.append("<details><summary>Body</summary>\n");
            sb.append("<pre>").append(highlightJson(ex.responseBody())).append("</pre>\n");
            sb.append("</details>\n");
        }

        sb.append("</div>\n");
        sb.append("</div>\n");

        return sb.toString();
    }

    protected String renderHeaders(Map<String, String> headers, boolean expanded) {
        StringBuilder sb = new StringBuilder();
        sb.append(expanded ? "<details open>" : "<details>");
        sb.append("<summary>Headers</summary>\n<pre>");
        for (Map.Entry<String, String> e : headers.entrySet()) {
            sb.append("<span class='header-name'>").append(escapeHtml(e.getKey())).append(":</span> ");
            sb.append("<span class='header-value'>").append(escapeHtml(e.getValue())).append("</span>\n");
        }
        sb.append("</pre></details>\n");
        return sb.toString();
    }

    protected String shortenUrl(String url) {
        // Full level: show complete URL
        if (detailLevel == DetailLevel.FULL) {
            return url;
        }
        // Medium/Compact: show host:port + path, truncate long query strings
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            int port = uri.getPort();
            String path = uri.getPath();
            String query = uri.getQuery();

            StringBuilder sb = new StringBuilder();
            if (host != null) {
                sb.append(host);
                if (port > 0) {
                    sb.append(":").append(port);
                }
            }
            sb.append(path);
            if (query != null) {
                if (query.length() > 60) {
                    sb.append("?").append(query.substring(0, 60)).append("...");
                } else {
                    sb.append("?").append(query);
                }
            }
            return sb.toString();
        } catch (Exception e) {
            return url.length() > 80 ? url.substring(0, 80) + "..." : url;
        }
    }

    // ========================================================================
    // JSON Highlighting
    // ========================================================================

    private static final Pattern JSON_STRING = Pattern.compile("\"([^\"\\\\]|\\\\.)*\"");
    private static final Pattern JSON_NUMBER = Pattern.compile("(?<=[:\\s,\\[])(-?\\d+\\.?\\d*(?:[eE][+-]?\\d+)?)(?=[,\\s\\]\\}])");
    private static final Pattern JSON_BOOLEAN = Pattern.compile("\\b(true|false)\\b");
    private static final Pattern JSON_NULL = Pattern.compile("\\bnull\\b");
    private static final Pattern JSON_KEY = Pattern.compile("\"([^\"\\\\]|\\\\.)*\"\\s*:");

    protected String highlightJson(String text) {
        if (text == null) return "";

        // First escape HTML
        String escaped = escapeHtml(text);

        // Try to pretty-print if it's JSON
        try {
            JsonNode node = JSON.readTree(text);
            escaped = escapeHtml(JSON.writeValueAsString(node));
        } catch (Exception ignored) {
            // Not valid JSON, use as-is
        }

        // Apply highlighting
        // Order matters: keys first (they contain strings), then strings, then others
        escaped = highlightPattern(escaped, JSON_KEY, "json-key");
        escaped = highlightPattern(escaped, JSON_STRING, "json-string");
        escaped = highlightPattern(escaped, JSON_NUMBER, "json-number");
        escaped = highlightPattern(escaped, JSON_BOOLEAN, "json-boolean");
        escaped = highlightPattern(escaped, JSON_NULL, "json-null");

        return escaped;
    }

    protected String highlightPattern(String text, Pattern pattern, String cssClass) {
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

    protected String escapeHtml(String text) {
        if (text == null) return "";
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }

    // ========================================================================
    // Overrides
    // ========================================================================

    @Override
    protected void checkSubclass() {
        // Allow subclassing
    }
}
