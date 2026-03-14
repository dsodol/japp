package com.sodol.japp.renderers;

import com.sodol.japp.webview2.DS_WebView2;
import com.vladsch.flexmark.ast.Heading;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Node;
import com.vladsch.flexmark.util.ast.NodeVisitor;
import com.vladsch.flexmark.util.ast.VisitHandler;
import com.vladsch.flexmark.util.data.MutableDataSet;
import com.vladsch.flexmark.html.renderer.HeaderIdGenerator;
import com.vladsch.flexmark.html.AttributeProvider;
import com.vladsch.flexmark.html.AttributeProviderFactory;
import com.vladsch.flexmark.html.renderer.AttributablePart;
import com.vladsch.flexmark.html.renderer.LinkResolverContext;
import com.vladsch.flexmark.util.html.MutableAttributes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Set;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Markdown renderer using Flexmark parser and DS_WebView2.
 *
 * Converts markdown to HTML and displays using WebView2.
 * Supports GFM tables via TablesExtension.
 * Reusable in any context - knows nothing about FileViewer.
 */
public class MarkdownRenderer extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final DS_WebView2 webView;
    private final List<HeadingInfo> headings = new ArrayList<>();
    private HeadingSyncListener headingSyncListener;
    private Runnable onCtrlF;
    private int pendingScrollY = -1;
    private String currentHtml;  // Store for refresh

    private static final String HTML_TEMPLATE = """
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="UTF-8">
          <style>
            body {
              font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Helvetica, Arial, sans-serif;
              padding: 16px;
              line-height: 1.6;
              color: #24292e;
              max-width: 900px;
            }
            code {
              background: #f6f8fa;
              padding: 2px 6px;
              border-radius: 3px;
              font-family: "Consolas", "Monaco", monospace;
              font-size: 85%%;
            }
            pre {
              background: #f6f8fa;
              padding: 16px;
              overflow-x: auto;
              border-radius: 6px;
              line-height: 1.45;
            }
            pre code {
              background: none;
              padding: 0;
            }
            blockquote {
              border-left: 4px solid #dfe2e5;
              margin: 0;
              padding: 0 16px;
              color: #6a737d;
            }
            h1, h2 {
              border-bottom: 1px solid #eaecef;
              padding-bottom: 0.3em;
            }
            h1 { font-size: 2em; }
            h2 { font-size: 1.5em; }
            h3 { font-size: 1.25em; }
            a { color: #0366d6; text-decoration: none; }
            a:hover { text-decoration: underline; }
            table {
              border-collapse: collapse;
              margin: 16px 0;
            }
            th, td {
              border: 1px solid #dfe2e5;
              padding: 6px 13px;
            }
            tr:nth-child(2n) {
              background: #f6f8fa;
            }
            img {
              max-width: 100%%;
            }
          </style>
        </head>
        <body>
        %s
        </body>
        </html>
        """;

    /**
     * Create a Markdown renderer displaying the given file.
     *
     * @param parent Parent composite
     * @param file   Markdown file to display
     * @param webView2DataPath absolute path for WebView2 user data directory
     */
    public MarkdownRenderer(Composite parent, Path file, Path webView2DataPath) {
        super(parent, SWT.NONE);
        setLayout(new FillLayout());

        webView = new DS_WebView2(this, SWT.NONE, null, webView2DataPath);

        // Intercept Ctrl+F — run our find instead of browser's
        webView.setAcceleratorKeyFilter((vk, ctrl, shift, alt) -> {
            if (ctrl && !alt && vk == 'F' && onCtrlF != null) {
                getDisplay().asyncExec(onCtrlF);
                return false;
            }
            return true;
        });

        // Register message listener for Ctrl+Click heading sync
        webView.addMessageListener(this::onWebMessage);

        // Parse markdown synchronously - headings available immediately
        try {
            String markdown = Files.readString(file, StandardCharsets.UTF_8);
            currentHtml = convertToHtml(markdown);
        } catch (IOException e) {
            currentHtml = "<html><body><p>Error reading file: " + e.getMessage() + "</p></body></html>";
            log.error("Failed to read markdown file: {}", file, e);
        } catch (Exception e) {
            currentHtml = "<html><body><p>Error rendering markdown: " + e.getMessage() + "</p></body></html>";
            log.error("Failed to render markdown: {}", file, e);
        }

        // Display when WebView2 is ready
        webView.onReady(() -> {
            if (isDisposed() || webView.isDisposed()) return;
            webView.navigateToString(currentHtml, this::onNavigationComplete);
            log.trace("MarkdownRenderer displayed: {}", file.getFileName());
        });
    }

    /**
     * Called when navigation completes - inject the Ctrl+Click handler.
     */
    private void onNavigationComplete() {
        injectCtrlClickHandler();
        if (pendingScrollY > 0) {
            setScrollPosition(pendingScrollY);
            pendingScrollY = -1;
        }
    }

    /**
     * Handle messages from JavaScript (postMessage).
     */
    private void onWebMessage(String message) {
        // Message format: {"type":"syncHeading","id":"heading-id"}
        if (message == null || isDisposed()) return;

        // Simple JSON parsing - avoid dependency on Jackson here
        if (message.contains("\"type\":\"syncHeading\"")) {
            int idStart = message.indexOf("\"id\":\"");
            if (idStart >= 0) {
                idStart += 6;
                int idEnd = message.indexOf("\"", idStart);
                if (idEnd > idStart) {
                    String headingId = message.substring(idStart, idEnd);
                    log.debug("syncHeading headingId: {}", headingId);
                    if (headingSyncListener != null) {
                        getDisplay().asyncExec(() -> headingSyncListener.onHeadingSync(headingId));
                    }
                }
            }
        }
    }

    /**
     * Inject JavaScript to handle Ctrl+Click for TOC sync.
     * Uses chrome.webview.postMessage for Java callback.
     */
    private void injectCtrlClickHandler() {
        if (webView.isDisposed()) return;
        String js = """
            document.body.onclick = function(e) {
                if (e.ctrlKey) {
                    // Find nearest heading above click position (iterate backwards)
                    var headings = document.querySelectorAll('h1[id], h2[id], h3[id], h4[id], h5[id], h6[id]');
                    var clickY = e.pageY;
                    var nearestHeading = null;
                    for (var i = headings.length - 1; i >= 0; i--) {
                        var h = headings[i];
                        var rect = h.getBoundingClientRect();
                        var headingY = rect.top + window.scrollY;
                        if (headingY <= clickY) {
                            nearestHeading = h;
                            break;
                        }
                    }
                    if (nearestHeading && nearestHeading.id) {
                        chrome.webview.postMessage(JSON.stringify({type:'syncHeading', id:nearestHeading.id}));
                    }
                    e.preventDefault();
                    return false;
                }
            };
            """;
        log.trace("Injecting Ctrl+Click handler");
        webView.executeScript(js, null);
    }

    /**
     * Convert markdown to HTML using Flexmark parser.
     */
    private String convertToHtml(String markdown) {
        MutableDataSet options = new MutableDataSet();
        options.set(Parser.EXTENSIONS, List.of(TablesExtension.create()));

        Parser parser = Parser.builder(options).build();
        Node document = parser.parse(markdown);

        // Extract headings for TOC support
        extractHeadings(document);

        HtmlRenderer renderer = HtmlRenderer.builder(options)
                .attributeProviderFactory(new HeadingIdAttributeProviderFactory())
                .build();
        String body = renderer.render(document);

        return String.format(HTML_TEMPLATE, body);
    }

    private static class HeadingIdAttributeProviderFactory implements AttributeProviderFactory {
        @Override
        public @Nullable Set<Class<?>> getAfterDependents() { return null; }

        @Override
        public @Nullable Set<Class<?>> getBeforeDependents() { return null; }

        @Override
        public boolean affectsGlobalScope() { return false; }

        @Override
        public @NotNull AttributeProvider apply(@NotNull LinkResolverContext context) {
            return new HeadingIdAttributeProvider();
        }
    }

    private static class HeadingIdAttributeProvider implements AttributeProvider {
        @Override
        public void setAttributes(Node node, AttributablePart part, MutableAttributes attributes) {
            if (node instanceof Heading heading) {
                String text = heading.getText().toString();
                String id = HeaderIdGenerator.generateId(text, null, false, true);
                attributes.replaceValue("id", id);
            }
        }
    }

    /**
     * Extract headings from parsed document for TOC support.
     */
    private void extractHeadings(Node document) {
        headings.clear();
        NodeVisitor visitor = new NodeVisitor(
            new VisitHandler<>(Heading.class, this::visitHeading)
        );
        visitor.visit(document);
    }

    private void visitHeading(Heading heading) {
        String text = heading.getText().toString();
        String id = HeaderIdGenerator.generateId(text, null, false, true);
        headings.add(new HeadingInfo(heading.getLevel(), text, id));
    }

    /**
     * Get list of headings for TOC integration.
     */
    public List<HeadingInfo> getHeadings() {
        return new ArrayList<>(headings);
    }

    /**
     * Scroll to a heading by ID.
     */
    public void scrollToHeading(String id) {
        if (webView.isDisposed()) return;
        webView.executeScript("document.getElementById('" + id + "')?.scrollIntoView()", null);
    }

    /**
     * Find and select text in the document (async).
     * Uses window.find() JavaScript API.
     *
     * @param text Text to search for
     * @param caseSensitive Whether search is case-sensitive
     * @param backwards Search backwards from current position
     * @param onResult Callback with true if text was found
     */
    public void find(String text, boolean caseSensitive, boolean backwards, Consumer<Boolean> onResult) {
        if (webView.isDisposed() || text == null || text.isEmpty()) {
            if (onResult != null) onResult.accept(false);
            return;
        }
        String escaped = text.replace("\\", "\\\\").replace("'", "\\'");
        String cs = caseSensitive ? "true" : "false";
        String bw = backwards ? "true" : "false";
        webView.executeScript(
            "window.find('" + escaped + "', " + cs + ", " + bw + ")",
            result -> {
                boolean found = "true".equals(result);
                if (onResult != null) onResult.accept(found);
            }
        );
    }

    /**
     * Clear any text selection in the document.
     */
    public void clearSelection() {
        if (webView.isDisposed()) return;
        webView.executeScript("window.getSelection().removeAllRanges()", null);
    }

    /**
     * Navigate back in browser history.
     */
    public void back() {
        if (webView.isDisposed()) return;
        webView.executeScript("history.back()", null);
    }

    /**
     * Check if back navigation is available (async).
     * @param onResult Callback with true if back is available
     */
    public void canGoBack(Consumer<Boolean> onResult) {
        if (webView.isDisposed()) {
            if (onResult != null) onResult.accept(false);
            return;
        }
        webView.executeScript("history.length > 1", result -> {
            boolean canGo = "true".equals(result);
            if (onResult != null) onResult.accept(canGo);
        });
    }

    /**
     * Refresh the content.
     */
    public void refresh() {
        if (webView.isDisposed() || currentHtml == null) return;
        webView.navigateToString(currentHtml, this::onNavigationComplete);
    }

    /**
     * Get current vertical scroll position (async).
     * @param onResult Callback with scroll position in pixels from top
     */
    public void getScrollPosition(Consumer<Integer> onResult) {
        if (webView.isDisposed()) {
            if (onResult != null) onResult.accept(0);
            return;
        }
        webView.executeScript("window.scrollY", result -> {
            int scrollY = 0;
            if (result != null) {
                try {
                    scrollY = (int) Double.parseDouble(result);
                } catch (NumberFormatException e) {
                    log.trace("Failed to parse scrollY: {}", result);
                }
            }
            if (onResult != null) onResult.accept(scrollY);
        });
    }

    /**
     * Set vertical scroll position (pixels from top).
     */
    public void setScrollPosition(int scrollY) {
        if (webView.isDisposed()) return;
        webView.executeScript("window.scrollTo(0, " + scrollY + ")", null);
    }

    /**
     * Set scroll position to restore after the next navigation completes.
     */
    public void setScrollPositionOnLoad(int scrollY) {
        this.pendingScrollY = scrollY;
    }

    /**
     * Set listener for heading sync events (Ctrl+Click in document).
     */
    public void setHeadingSyncListener(HeadingSyncListener listener) {
        this.headingSyncListener = listener;
    }

    /**
     * Set callback for Ctrl+F keypress (intercepted from WebView2 accelerator keys).
     */
    public void setOnCtrlF(Runnable handler) {
        this.onCtrlF = handler;
    }

    /**
     * Listener interface for TOC sync events.
     */
    public interface HeadingSyncListener {
        void onHeadingSync(String headingId);
    }

    /**
     * Heading information for TOC support.
     */
    public static class HeadingInfo {
        public final int level;
        public final String text;
        public final String id;

        public HeadingInfo(int level, String text, String id) {
            this.level = level;
            this.text = text;
            this.id = id;
        }
    }
}
