package com.sodol.japp.subapps.poc.dshtml_editor;

import com.sodol.japp.subapps.poc.dshtml_editor.blocks.*;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.DocumentType;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.List;

/**
 * Formats DOM structures as indented text for display.
 *
 * <p>Produces human-readable representations of:
 * <ul>
 *   <li>Jsoup DOM trees</li>
 *   <li>Block trees (with x, y, w, h positions)</li>
 *   <li>Line structures (with char positions and owners)</li>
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

    // ========== Block Tree Formatting ==========

    /**
     * Format Block tree as indented text with tree connectors.
     */
    public static String format(com.sodol.japp.subapps.poc.dshtml_editor.blocks.Block root) {
        StringBuilder sb = new StringBuilder();
        formatBlockTree(root, sb, "", true);
        return sb.toString();
    }

    private static void formatBlockTree(com.sodol.japp.subapps.poc.dshtml_editor.blocks.Block block,
                                         StringBuilder sb, String prefix, boolean isLast) {
        // Tree connector
        String connector = isLast ? "└── " : "├── ";
        String childPrefix = prefix + (isLast ? "    " : "│   ");

        sb.append(prefix).append(connector);

        // Block name with ID
        sb.append(block.getDisplayName());
        String id = block.getId();
        if (id != null && !id.isEmpty()) {
            sb.append(" #").append(id);
        }

        // Additional info based on block type
        if (block instanceof HeadingBlock hb) {
            sb.append(" (level=").append(hb.getLevel()).append(")");
        }

        if (block instanceof com.sodol.japp.subapps.poc.dshtml_editor.blocks.TextBlock tb) {
            String text = tb.getText();
            if (text != null && !text.isEmpty()) {
                sb.append(" \"").append(escapeText(truncate(text, 30))).append("\"");
            }
            if (tb.getFont() != null) {
                sb.append(" [").append(tb.getFont()).append("]");
            }
        }

        // Position info (if laid out)
        if (block.getWidth() > 0 || block.getHeight() > 0) {
            sb.append(" x=").append(block.getX())
              .append(" y=").append(block.getY())
              .append(" {").append(block.getWidth()).append("x").append(block.getHeight()).append("}");
        }

        sb.append("\n");

        // Children
        List<com.sodol.japp.subapps.poc.dshtml_editor.blocks.Block> children = getBlockChildren(block);
        for (int i = 0; i < children.size(); i++) {
            boolean childIsLast = (i == children.size() - 1);
            formatBlockTree(children.get(i), sb, childPrefix, childIsLast);
        }
    }

    private static List<com.sodol.japp.subapps.poc.dshtml_editor.blocks.Block> getBlockChildren(
            com.sodol.japp.subapps.poc.dshtml_editor.blocks.Block block) {
        if (block instanceof StructuralBlock sb) {
            return sb.getChildren();
        }
        if (block instanceof com.sodol.japp.subapps.poc.dshtml_editor.blocks.TextBlock tb) {
            return tb.getChildren();
        }
        return List.of();
    }

    private static String truncate(String text, int maxLen) {
        if (text.length() <= maxLen) return text;
        return text.substring(0, maxLen - 3) + "...";
    }

    // ========== Line Structure Formatting ==========

    /**
     * Format List<Line> as indented text showing all char positions.
     *
     * <p>For debugging: shows each line with y, height, ascent,
     * and each char with x, baseline, width, ascent, descent, and owner.
     */
    public static String formatLines(List<Line> lines) {
        if (lines == null || lines.isEmpty()) {
            return "(no lines)";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Lines: ").append(lines.size()).append("\n\n");

        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            sb.append("Line[").append(i).append("] ")
              .append("h=").append(line.height)
              .append(" ascent=").append(line.maxAscent)
              .append(" spacing=").append(line.spacingAfter)
              .append(" chars=").append(line.chars.size())
              .append("\n");

            // Show chars (limit to first 50 to avoid huge output)
            int charLimit = Math.min(line.chars.size(), 50);
            for (int j = 0; j < charLimit; j++) {
                Char c = line.chars.get(j);
                sb.append("  [").append(j).append("] '");

                // Show char, escaping special chars
                if (c.codepoint == ' ') {
                    sb.append("␣");
                } else if (c.codepoint == '\n') {
                    sb.append("↵");
                } else if (c.codepoint < 32) {
                    sb.append("·");
                } else {
                    sb.append(c.codepoint);
                }

                sb.append("' x=").append(c.x)
                  .append(" w=").append(c.width)
                  .append(" asc=").append(c.ascent)
                  .append(" desc=").append(c.descent);

                if (c.bold) sb.append(" B");
                if (c.italic) sb.append(" I");

                if (c.owner != null) {
                    sb.append(" ← ").append(c.owner.getDisplayName());
                }
                sb.append("\n");
            }

            if (line.chars.size() > charLimit) {
                sb.append("  ... (").append(line.chars.size() - charLimit).append(" more chars)\n");
            }

            sb.append("\n");
        }

        return sb.toString();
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
