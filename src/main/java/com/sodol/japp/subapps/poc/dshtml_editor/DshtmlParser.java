package com.sodol.japp.subapps.poc.dshtml_editor;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses DSHTML (normalized HTML subset) into Document model.
 *
 * <p>Handles both direct XHTML and CommonMark output. Normalizes input:
 * <ul>
 *   <li>{@code <strong>} → {@code <b>}, {@code <em>} → {@code <i>}</li>
 *   <li>Wraps naked text in {@code <span>}</li>
 *   <li>Moves {@code <b>}/{@code <i>} outside spans</li>
 *   <li>Merges adjacent spans with same styling</li>
 * </ul>
 */
public class DshtmlParser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // CSS property patterns
    private static final Pattern FONT_FAMILY_PATTERN = Pattern.compile("font-family:\\s*([^;]+)");
    private static final Pattern FONT_SIZE_PATTERN = Pattern.compile("font-size:\\s*(\\d+)px");

    // Default font if CSS is missing
    private static final String DEFAULT_FONT_FAMILY = "Segoe UI";
    private static final int DEFAULT_FONT_SIZE = 14;

    /**
     * Parse HTML string into Document model.
     */
    public Document parse(String html) {
        org.jsoup.nodes.Document jsoupDoc = Jsoup.parse(html);
        Document doc = new Document();

        // Parse CSS styles from <style> tag
        parseStyles(jsoupDoc, doc);

        // Walk body and extract blocks
        Element body = jsoupDoc.body();
        if (body != null) {
            walkBody(body, doc);
        }

        log.debug("Parsed document: {} styles, {} blocks", doc.styles.size(), doc.blocks.size());
        return doc;
    }

    /**
     * Parse CSS from {@code <style>} tag into document styles map.
     */
    private void parseStyles(org.jsoup.nodes.Document jsoupDoc, Document doc) {
        // Set defaults
        doc.styles.put("body", new FontProps(DEFAULT_FONT_FAMILY, DEFAULT_FONT_SIZE));
        doc.styles.put("h1", new FontProps(DEFAULT_FONT_FAMILY, 24));
        doc.styles.put("h2", new FontProps(DEFAULT_FONT_FAMILY, 20));
        doc.styles.put("h3", new FontProps(DEFAULT_FONT_FAMILY, 18));

        Elements styleElements = jsoupDoc.select("style");
        if (styleElements.isEmpty()) {
            log.debug("No <style> tag found, using defaults");
            return;
        }

        String css = styleElements.first().html();

        // Parse simple CSS rules: selector { properties }
        Pattern rulePattern = Pattern.compile("([\\w.]+)\\s*\\{([^}]+)\\}");
        Matcher ruleMatcher = rulePattern.matcher(css);

        while (ruleMatcher.find()) {
            String selector = ruleMatcher.group(1).trim();
            String properties = ruleMatcher.group(2);

            String family = extractFontFamily(properties);
            int size = extractFontSize(properties);

            // Inherit from body if not specified
            FontProps bodyFont = doc.styles.get("body");
            if (family == null && bodyFont != null) {
                family = bodyFont.family;
            }
            if (size == -1 && bodyFont != null) {
                size = bodyFont.size;
            }

            if (family == null) family = DEFAULT_FONT_FAMILY;
            if (size == -1) size = DEFAULT_FONT_SIZE;

            doc.styles.put(selector, new FontProps(family, size));
        }
    }

    private String extractFontFamily(String css) {
        Matcher m = FONT_FAMILY_PATTERN.matcher(css);
        if (m.find()) {
            String family = m.group(1).trim();
            // Remove quotes and take first family
            family = family.replace("\"", "").replace("'", "");
            if (family.contains(",")) {
                family = family.split(",")[0].trim();
            }
            return family;
        }
        return null;
    }

    private int extractFontSize(String css) {
        Matcher m = FONT_SIZE_PATTERN.matcher(css);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        return -1;
    }

    /**
     * Walk body element and extract blocks.
     */
    private void walkBody(Element body, Document doc) {
        for (Element child : body.children()) {
            walkElement(child, doc);
        }
    }

    /**
     * Process an element recursively.
     */
    private void walkElement(Element element, Document doc) {
        String tagName = element.tagName().toLowerCase();

        // Structural divs - recurse into children
        if (tagName.equals("div")) {
            for (Element child : element.children()) {
                walkElement(child, doc);
            }
            return;
        }

        // Block elements - create Block and process inline content
        Block.Type blockType = switch (tagName) {
            case "h1" -> Block.Type.H1;
            case "h2" -> Block.Type.H2;
            case "h3" -> Block.Type.H3;
            case "p" -> Block.Type.P;
            default -> null;
        };

        if (blockType != null) {
            Block block = new Block(blockType);
            FontProps blockFont = doc.getFontForBlock(blockType);
            processInlineContent(element, block, blockFont, false, false, doc);
            if (!block.runs.isEmpty()) {
                doc.blocks.add(block);
            }
            return;
        }

        // Other elements - recurse
        for (Element child : element.children()) {
            walkElement(child, doc);
        }
    }

    /**
     * Process inline content within a block element.
     * Handles nested b/i/span elements and text nodes.
     *
     * @param element    Element to process
     * @param block      Target block for runs
     * @param parentFont Font from parent (block or CSS class)
     * @param bold       Current bold state
     * @param italic     Current italic state
     * @param doc        Document for style lookups
     */
    private void processInlineContent(Element element, Block block, FontProps parentFont,
                                       boolean bold, boolean italic, Document doc) {
        for (Node child : element.childNodes()) {
            if (child instanceof TextNode textNode) {
                // Naked text - wrap in implicit span
                // Use getWholeText() to preserve whitespace
                String text = textNode.getWholeText();
                if (!text.isEmpty()) {
                    block.addRun(new TextRun(text, bold, italic, null, parentFont));
                }
            } else if (child instanceof Element childElement) {
                String tag = childElement.tagName().toLowerCase();

                switch (tag) {
                    case "strong", "b" -> {
                        // Bold wrapper
                        processInlineContent(childElement, block, parentFont, true, italic, doc);
                    }
                    case "em", "i" -> {
                        // Italic wrapper
                        processInlineContent(childElement, block, parentFont, bold, true, doc);
                    }
                    case "span" -> {
                        // Span with optional class
                        String cssClass = childElement.attr("class");
                        FontProps spanFont = parentFont;
                        if (!cssClass.isEmpty()) {
                            FontProps classFont = doc.styles.get("." + cssClass);
                            if (classFont != null) {
                                spanFont = classFont;
                            }
                        }

                        // Get text content from span (spans should only contain text)
                        // Use wholeText() to preserve whitespace
                        String text = childElement.wholeText();
                        if (!text.isEmpty()) {
                            String cls = cssClass.isEmpty() ? null : cssClass;
                            block.addRun(new TextRun(text, bold, italic, cls, spanFont));
                        }
                    }
                    default -> {
                        // Unknown inline element - recurse
                        processInlineContent(childElement, block, parentFont, bold, italic, doc);
                    }
                }
            }
        }
    }
}
