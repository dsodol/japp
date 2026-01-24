package com.sodol.japp.subapps.poc.dshtml_editor;

import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.DocumentType;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.List;

/**
 * Formats DOM structures and data models as indented text for display.
 *
 * <p>Produces human-readable representations of:
 * <ul>
 *   <li>Jsoup DOM trees</li>
 *   <li>DSHTML Document model (blocks, text runs)</li>
 *   <li>Layout result (lines, characters)</li>
 * </ul>
 */
public class DomFormatter {

    private static final String INDENT = "  ";

    // ========== Jsoup DOM Formatting ==========

    /**
     * Format a Jsoup Document as indented text.
     */
    public static String format(org.jsoup.nodes.Document doc) {
        StringBuilder sb = new StringBuilder();
        formatNode(doc, sb, 0);
        return sb.toString();
    }

    private static void formatNode(Node node, StringBuilder sb, int depth) {
        String indent = INDENT.repeat(depth);

        if (node instanceof TextNode textNode) {
            String text = textNode.getWholeText();
            if (!text.isBlank()) {
                // Show text content with quotes, escape newlines
                String escaped = escapeText(text);
                sb.append(indent).append("\"").append(escaped).append("\"\n");
            }
        } else if (node instanceof DataNode dataNode) {
            // DataNode is used for <style> and <script> content
            String data = dataNode.getWholeData();
            if (!data.isBlank()) {
                // Show each line of data indented
                String[] lines = data.split("\n");
                for (String line : lines) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty()) {
                        sb.append(indent).append(trimmed).append("\n");
                    }
                }
            }
        } else if (node instanceof Comment comment) {
            sb.append(indent).append("<!-- ").append(escapeText(comment.getData())).append(" -->\n");
        } else if (node instanceof DocumentType docType) {
            sb.append(indent).append("<!DOCTYPE ").append(docType.name()).append(">\n");
        } else if (node instanceof Element element) {
            String tagName = element.tagName();

            // Opening tag with attributes
            sb.append(indent).append("<").append(tagName);
            for (Attribute attr : element.attributes()) {
                sb.append(" ").append(attr.getKey()).append("=\"").append(attr.getValue()).append("\"");
            }
            sb.append(">\n");

            // Children
            for (Node child : element.childNodes()) {
                formatNode(child, sb, depth + 1);
            }

            // Closing tag (only if has children or is not self-closing)
            if (element.childNodeSize() > 0) {
                sb.append(indent).append("</").append(tagName).append(">\n");
            }
        } else if (node instanceof org.jsoup.nodes.Document doc) {
            // Document node - just format children
            for (Node child : doc.childNodes()) {
                formatNode(child, sb, depth);
            }
        }
    }

    // ========== Document Model Formatting ==========

    /**
     * Format our Document model as indented text.
     */
    public static String format(Document doc) {
        StringBuilder sb = new StringBuilder();

        sb.append("Document\n");

        // Styles
        if (!doc.styles.isEmpty()) {
            sb.append(INDENT).append("styles:\n");
            for (var entry : doc.styles.entrySet()) {
                sb.append(INDENT).append(INDENT)
                  .append(entry.getKey()).append(" → ")
                  .append(entry.getValue())
                  .append("\n");
            }
        }

        // Blocks
        sb.append(INDENT).append("blocks: [").append(doc.blocks.size()).append("]\n");
        for (int i = 0; i < doc.blocks.size(); i++) {
            Block block = doc.blocks.get(i);
            formatBlock(block, sb, i);
        }

        return sb.toString();
    }

    private static void formatBlock(Block block, StringBuilder sb, int index) {
        String indent2 = INDENT.repeat(2);
        String indent3 = INDENT.repeat(3);

        sb.append(indent2).append("[").append(index).append("] ")
          .append(block.type).append("\n");

        for (int i = 0; i < block.runs.size(); i++) {
            TextRun run = block.runs.get(i);
            sb.append(indent3).append("run[").append(i).append("]: ");

            // Text (escaped)
            sb.append("\"").append(escapeText(run.text)).append("\"");

            // Flags
            if (run.bold) sb.append(" bold");
            if (run.italic) sb.append(" italic");
            if (run.cssClass != null) sb.append(" class=").append(run.cssClass);

            // Font
            if (run.resolvedFont != null) {
                sb.append(" font=").append(run.resolvedFont);
            }

            sb.append("\n");
        }
    }

    // ========== Lines Formatting ==========

    /**
     * Format layout Lines as indented text.
     */
    public static String format(List<Line> lines) {
        StringBuilder sb = new StringBuilder();

        sb.append("Lines: [").append(lines.size()).append("]\n");

        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            formatLine(line, sb, i);
        }

        return sb.toString();
    }

    private static void formatLine(Line line, StringBuilder sb, int index) {
        String indent1 = INDENT;
        String indent2 = INDENT.repeat(2);

        sb.append(indent1).append("[").append(index).append("] ")
          .append("y=").append(line.y)
          .append(" h=").append(line.height)
          .append(" baseline=").append(line.getBaseline())
          .append(" spacing=").append(line.spacingAfter)
          .append("\n");

        // Text content
        sb.append(indent2).append("text: \"").append(escapeText(line.getText())).append("\"\n");

        // Character details (summarized to avoid huge output)
        sb.append(indent2).append("chars: [").append(line.chars.size()).append("] ");
        if (!line.chars.isEmpty()) {
            Char first = line.chars.get(0);
            Char last = line.chars.get(line.chars.size() - 1);
            sb.append("x: ").append(first.x).append("..").append(last.x + last.width);
        }
        sb.append("\n");
    }

    // ========== Utilities ==========

    /**
     * Escape text for display: replace newlines, tabs, etc.
     */
    private static String escapeText(String text) {
        if (text == null) return "";
        return text
            .replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t");
    }
}
