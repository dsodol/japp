package com.sodol.japp.renderers;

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
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.browser.ProgressAdapter;
import org.eclipse.swt.browser.ProgressEvent;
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
 * Markdown renderer using Flexmark parser and embedded Browser widget.
 *
 * Converts markdown to HTML and displays in a browser.
 * Supports GFM tables via TablesExtension.
 * Reusable in any context - knows nothing about QuickView.
 */
public class MarkdownRenderer extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Browser browser;
    private final List<HeadingInfo> headings = new ArrayList<>();
    private HeadingSyncListener headingSyncListener;
    private BrowserFunction syncHeadingFunction;  // Keep reference to prevent GC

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
     */
    public MarkdownRenderer(Composite parent, Path file) {
        super(parent, SWT.NONE);
        setLayout(new FillLayout());

        browser = new Browser(this, SWT.NONE);

        // Register BrowserFunction for Ctrl+Click heading sync
        syncHeadingFunction = new BrowserFunction(browser, "syncHeading") {
            @Override
            public Object function(Object[] arguments) {
                log.debug("syncHeading called with {} args", arguments.length);
                if (arguments.length > 0 && arguments[0] instanceof String headingId) {
                    log.debug("syncHeading headingId: {}", headingId);
                    if (headingSyncListener != null) {
                        getDisplay().asyncExec(() -> headingSyncListener.onHeadingSync(headingId));
                    }
                }
                return null;
            }
        };

        // Inject click handler after page loads
        browser.addProgressListener(new ProgressAdapter() {
            @Override
            public void completed(ProgressEvent event) {
                injectCtrlClickHandler();
            }
        });

        try {
            String markdown = Files.readString(file, StandardCharsets.UTF_8);
            String html = convertToHtml(markdown);
            browser.setText(html);
            log.trace("MarkdownRenderer created for: {}", file.getFileName());
        } catch (IOException e) {
            browser.setText("<html><body><p>Error reading file: " + e.getMessage() + "</p></body></html>");
            log.error("Failed to read markdown file: {}", file, e);
        }
    }

    /**
     * Inject JavaScript to handle Ctrl+Click for TOC sync.
     * Based on legacy ds_md_viewer implementation.
     */
    private void injectCtrlClickHandler() {
        if (browser.isDisposed()) return;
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
                        syncHeading(nearestHeading.id);
                    }
                    e.preventDefault();
                    return false;
                }
            };
            """;
        log.trace("Injected Ctrl+Click handler");
        browser.execute(js);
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
        if (browser.isDisposed()) return;
        browser.execute("document.getElementById('" + id + "')?.scrollIntoView()");
    }

    /**
     * Find and select text in the document.
     * Uses window.find() JavaScript API.
     *
     * @param text Text to search for
     * @param caseSensitive Whether search is case-sensitive
     * @param backwards Search backwards from current position
     * @return true if text was found
     */
    public boolean find(String text, boolean caseSensitive, boolean backwards) {
        if (browser.isDisposed() || text == null || text.isEmpty()) return false;
        String escaped = text.replace("\\", "\\\\").replace("'", "\\'");
        String cs = caseSensitive ? "true" : "false";
        String bw = backwards ? "true" : "false";
        Object result = browser.evaluate(
            "return window.find('" + escaped + "', " + cs + ", " + bw + ");"
        );
        return Boolean.TRUE.equals(result);
    }

    /**
     * Clear any text selection in the document.
     */
    public void clearSelection() {
        if (browser.isDisposed()) return;
        browser.execute("window.getSelection().removeAllRanges();");
    }

    /**
     * Navigate back in browser history.
     */
    public void back() {
        if (browser.isDisposed()) return;
        browser.back();
    }

    /**
     * Check if back navigation is available.
     */
    public boolean canGoBack() {
        return !browser.isDisposed() && browser.isBackEnabled();
    }

    /**
     * Refresh the content.
     */
    public void refresh() {
        if (browser.isDisposed()) return;
        browser.refresh();
    }

    /**
     * Get current vertical scroll position (pixels from top).
     */
    public int getScrollPosition() {
        if (browser.isDisposed()) return 0;
        Object result = browser.evaluate("return window.scrollY;");
        return result instanceof Number ? ((Number) result).intValue() : 0;
    }

    /**
     * Set vertical scroll position (pixels from top).
     * Waits for page to finish loading before scrolling.
     */
    public void setScrollPosition(int scrollY) {
        if (browser.isDisposed()) return;
        browser.addProgressListener(new ProgressAdapter() {
            @Override
            public void completed(ProgressEvent event) {
                browser.removeProgressListener(this);
                if (!browser.isDisposed()) {
                    browser.execute("window.scrollTo(0, " + scrollY + ");");
                }
            }
        });
    }

    /**
     * Set listener for heading sync events (Ctrl+Click in document).
     */
    public void setHeadingSyncListener(HeadingSyncListener listener) {
        this.headingSyncListener = listener;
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
