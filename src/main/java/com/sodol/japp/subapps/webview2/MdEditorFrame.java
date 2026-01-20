package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.webview2.DS_WebView2;
import org.commonmark.node.*;
import org.commonmark.parser.Parser;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Multi-instance frame for viewing markdown files.
 * Phase 1: Read-only rendering with unique IDs on every element.
 */
public class MdEditorFrame extends ContentFrame implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String ID_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int ID_LENGTH = 4;
    private static final Random random = new Random();

    @DS_ORM
    private Path filePath;

    private DS_WebView2 webView;
    private final Set<String> usedIds = new HashSet<>();

    public MdEditorFrame(WebView2Subapp owner, Path filePath) {
        super(owner);
        this.filePath = filePath.toAbsolutePath().normalize();
        createContent();
    }

    @Override
    public String getTitle() {
        return filePath != null ? filePath.getFileName().toString() : "MD Editor";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public boolean getDefaultPinned() {
        return true;
    }

    @Override
    public void createContent() {
        setLayout(new FillLayout());
        webView = new DS_WebView2(this, SWT.NONE);
        webView.initialize(this::loadFile);
    }

    public Path getFilePath() {
        return filePath;
    }

    @Override
    public void handleCloseRequest() {
        dispose();
    }

    // ========== Markdown Loading ==========

    private void loadFile() {
        if (filePath == null || !Files.exists(filePath)) {
            webView.navigateToString(errorHtml("File not found: " + filePath));
            return;
        }

        try {
            String markdown = Files.readString(filePath);
            Parser parser = Parser.builder().build();
            Node document = parser.parse(markdown);

            usedIds.clear();
            String html = renderToHtml(document);
            webView.navigateToString(html);

            log.info("Loaded markdown file: {} ({} IDs generated)", filePath, usedIds.size());
        } catch (IOException e) {
            log.error("Failed to load markdown file: {}", filePath, e);
            webView.navigateToString(errorHtml("Error loading file: " + e.getMessage()));
        }
    }

    // ========== HTML Rendering ==========

    private String renderToHtml(Node document) {
        StringBuilder body = new StringBuilder();
        renderChildren(document, body);
        return wrapInHtmlDocument(body.toString());
    }

    private void renderNode(Node node, StringBuilder sb) {
        if (node instanceof Heading h) {
            String id = generateId();
            sb.append("<h").append(h.getLevel()).append(" id=\"").append(id).append("\">");
            renderChildren(node, sb);
            sb.append("</h").append(h.getLevel()).append(">\n");
        } else if (node instanceof Paragraph) {
            String id = generateId();
            sb.append("<p id=\"").append(id).append("\">");
            renderChildren(node, sb);
            sb.append("</p>\n");
        } else if (node instanceof Text t) {
            sb.append(escapeHtml(t.getLiteral()));
        } else if (node instanceof StrongEmphasis) {
            String id = generateId();
            sb.append("<strong id=\"").append(id).append("\">");
            renderChildren(node, sb);
            sb.append("</strong>");
        } else if (node instanceof Emphasis) {
            String id = generateId();
            sb.append("<em id=\"").append(id).append("\">");
            renderChildren(node, sb);
            sb.append("</em>");
        } else if (node instanceof Code c) {
            String id = generateId();
            sb.append("<code id=\"").append(id).append("\">")
              .append(escapeHtml(c.getLiteral()))
              .append("</code>");
        } else if (node instanceof SoftLineBreak) {
            sb.append(" ");
        } else if (node instanceof HardLineBreak) {
            sb.append("<br>\n");
        } else if (node instanceof ThematicBreak) {
            sb.append("<hr>\n");
        } else if (node instanceof Document) {
            renderChildren(node, sb);
        } else {
            // Unsupported node - render placeholder
            String nodeType = node.getClass().getSimpleName();
            sb.append("<div class=\"unsupported\">[").append(nodeType).append("]</div>\n");
            renderChildren(node, sb);
        }
    }

    private void renderChildren(Node parent, StringBuilder sb) {
        Node child = parent.getFirstChild();
        while (child != null) {
            renderNode(child, sb);
            child = child.getNext();
        }
    }

    // ========== ID Generation ==========

    private String generateId() {
        String id;
        int attempts = 0;
        do {
            StringBuilder sb = new StringBuilder(ID_LENGTH);
            for (int i = 0; i < ID_LENGTH; i++) {
                sb.append(ID_CHARS.charAt(random.nextInt(ID_CHARS.length())));
            }
            id = sb.toString();
            attempts++;
            if (attempts > 1000) {
                throw new RuntimeException("Failed to generate unique ID after 1000 attempts");
            }
        } while (usedIds.contains(id));

        usedIds.add(id);
        return id;
    }

    // ========== HTML Helpers ==========

    private String escapeHtml(String text) {
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private String wrapInHtmlDocument(String bodyContent) {
        return """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="UTF-8">
                  <title>%s</title>
                  <style>
                    body {
                      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                      max-width: 800px;
                      margin: 2em auto;
                      padding: 0 1em;
                      line-height: 1.6;
                      color: #333;
                    }
                    h1, h2, h3, h4, h5, h6 {
                      margin-top: 1.5em;
                      margin-bottom: 0.5em;
                      line-height: 1.3;
                    }
                    h1 { font-size: 2em; border-bottom: 1px solid #eee; padding-bottom: 0.3em; }
                    h2 { font-size: 1.5em; border-bottom: 1px solid #eee; padding-bottom: 0.3em; }
                    h3 { font-size: 1.25em; }
                    p { margin: 1em 0; }
                    code {
                      background: #f4f4f4;
                      padding: 2px 6px;
                      border-radius: 3px;
                      font-family: Consolas, "Courier New", monospace;
                      font-size: 0.9em;
                    }
                    strong { font-weight: 600; }
                    em { font-style: italic; }
                    hr { border: none; border-top: 1px solid #ddd; margin: 2em 0; }
                    .unsupported {
                      background: #fff3cd;
                      border: 1px solid #ffc107;
                      color: #856404;
                      padding: 8px 12px;
                      border-radius: 4px;
                      margin: 1em 0;
                      font-family: monospace;
                      font-size: 0.85em;
                    }
                  </style>
                </head>
                <body>
                %s
                </body>
                </html>
                """.formatted(escapeHtml(getTitle()), bodyContent);
    }

    private String errorHtml(String message) {
        return """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="UTF-8">
                  <title>Error</title>
                  <style>
                    body { font-family: sans-serif; padding: 2em; }
                    .error { color: #c00; background: #fee; padding: 1em; border-radius: 4px; }
                  </style>
                </head>
                <body>
                  <div class="error">%s</div>
                </body>
                </html>
                """.formatted(escapeHtml(message));
    }
}
