package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.subapps.poc.dshtml_editor.FontProps;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses normalized Jsoup DOM into Block tree.
 *
 * <p>Key behaviors:
 * <ul>
 *   <li>{@code <br>} creates a new SoftParagraphBlock (consumed, not a block itself)</li>
 *   <li>Font resolution happens during parsing</li>
 *   <li>Text is always wrapped in SpanBlock</li>
 * </ul>
 */
public class BlockParser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // CSS patterns
    private static final Pattern FONT_FAMILY_PATTERN = Pattern.compile("font-family:\\s*([^;]+)");
    private static final Pattern FONT_SIZE_PATTERN = Pattern.compile("font-size:\\s*(\\d+)px");

    // Defaults
    private static final String DEFAULT_FONT_FAMILY = "Segoe UI";
    private static final int DEFAULT_FONT_SIZE = 14;

    private Map<String, FontProps> styles;

    /**
     * Parse normalized Jsoup document into Block tree.
     *
     * <p>ID assignment:
     * <ol>
     *   <li>Scan all elements for existing numeric IDs, find max</li>
     *   <li>Assign IDs to elements without them (auto-increment from max+1)</li>
     *   <li>Blocks inherit IDs from their source elements</li>
     *   <li>Synthesized blocks (SoftParagraph) get IDs from DocumentBlock counter</li>
     * </ol>
     *
     * @param jsoupDoc normalized Jsoup document
     * @return DocumentBlock as root of the tree
     */
    public DocumentBlock parse(org.jsoup.nodes.Document jsoupDoc) {
        // Parse CSS styles first
        this.styles = parseCssStyles(jsoupDoc);

        DocumentBlock root = new DocumentBlock();
        root.setStyles(styles);

        // Step 1: Scan DOM for max numeric ID
        int maxId = findMaxNumericId(jsoupDoc);
        root.setNextIdStart(maxId + 1);

        // DocumentBlock gets first ID
        root.setId(root.getNextId());

        // Step 2: Assign IDs to DOM elements without them
        assignIdsToElements(jsoupDoc, root);

        Element body = jsoupDoc.body();
        if (body != null) {
            FontProps bodyFont = styles.getOrDefault("body", new FontProps(DEFAULT_FONT_FAMILY, DEFAULT_FONT_SIZE));
            parseStructuralChildren(body, root, bodyFont);
        }

        log.debug("Parsed block tree with {} top-level children, next ID: {}",
                root.getChildren().size(), root.getNextId());
        return root;
    }

    /**
     * Find the maximum numeric ID in the document.
     *
     * @return max numeric ID found, or 0 if none
     */
    private int findMaxNumericId(org.jsoup.nodes.Document doc) {
        int maxId = 0;
        for (Element el : doc.getAllElements()) {
            String id = el.attr("id");
            if (!id.isEmpty()) {
                try {
                    int num = Integer.parseInt(id);
                    if (num > maxId) {
                        maxId = num;
                    }
                } catch (NumberFormatException ignored) {
                    // Non-numeric ID, skip
                }
            }
        }
        return maxId;
    }

    /**
     * Assign IDs to all elements that don't have one.
     * Uses DocumentBlock's counter for auto-generation.
     */
    private void assignIdsToElements(org.jsoup.nodes.Document doc, DocumentBlock root) {
        for (Element el : doc.getAllElements()) {
            if (el.attr("id").isEmpty()) {
                el.attr("id", root.getNextId());
            }
        }
    }

    /**
     * Parse structural children (div, p, h1-h6, blockquote).
     * Each block gets its ID from the source element.
     * Parent is passed to constructor so getNextId() works immediately.
     */
    private void parseStructuralChildren(Element parent, StructuralBlock target, FontProps inheritedFont) {
        for (Element child : parent.children()) {
            String tag = child.tagName().toLowerCase();
            String id = child.attr("id");

            // Cast target to Block (all StructuralBlocks extend Block)
            Block parentBlock = (Block) target;

            switch (tag) {
                case "div" -> {
                    DivBlock div = new DivBlock(parentBlock);
                    div.setId(id);
                    target.addChild(div);
                    parseStructuralChildren(child, div, inheritedFont);
                }
                case "p" -> {
                    ParagraphBlock para = new ParagraphBlock(parentBlock);
                    para.setId(id);
                    target.addChild(para);
                    FontProps paraFont = resolveFont(child, inheritedFont);
                    parseInlineContent(child, para, paraFont);
                }
                case "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    int level = tag.charAt(1) - '0';
                    HeadingBlock heading = new HeadingBlock(parentBlock, level);
                    heading.setId(id);
                    target.addChild(heading);
                    FontProps headingFont = resolveFont(child, inheritedFont);
                    parseInlineContent(child, heading, headingFont);
                }
                case "blockquote" -> {
                    BlockquoteBlock quote = new BlockquoteBlock(parentBlock);
                    quote.setId(id);
                    target.addChild(quote);
                    parseStructuralChildren(child, quote, inheritedFont);
                }
                default -> {
                    // Unknown structural element - recurse
                    parseStructuralChildren(child, target, inheritedFont);
                }
            }
        }
    }

    /**
     * Parse inline content into SoftParagraphBlocks.
     * {@code <br>} creates new SoftParagraphBlock boundaries.
     *
     * <p>SoftParagraphBlocks are synthesized (not from DOM elements).
     * They get IDs via getNextId() which works because parent is set in constructor.
     */
    private void parseInlineContent(Element parent, StructuralBlock target, FontProps inheritedFont) {
        // Cast target to Block (all StructuralBlocks extend Block)
        Block parentBlock = (Block) target;

        // Start with a pending soft paragraph (parent set in constructor)
        SoftParagraphBlock currentSoft = new SoftParagraphBlock(parentBlock);
        currentSoft.setId(currentSoft.getNextId());

        for (Node child : parent.childNodes()) {
            if (child instanceof Element el) {
                String tag = el.tagName().toLowerCase();

                if (tag.equals("br")) {
                    // <br> creates new soft paragraph
                    // First, add current soft paragraph if it has content
                    if (!currentSoft.getChildren().isEmpty()) {
                        target.addChild(currentSoft);
                    }
                    // Start new soft paragraph (parent set in constructor)
                    currentSoft = new SoftParagraphBlock(parentBlock);
                    currentSoft.setId(currentSoft.getNextId());
                } else {
                    // Parse inline element (pass currentSoft as parent)
                    parseInlineElement(el, currentSoft, inheritedFont);
                }
            } else if (child instanceof TextNode textNode) {
                // Naked text - wrap in SpanBlock (parent set in constructor)
                String text = textNode.getWholeText();
                if (!text.isEmpty()) {
                    SpanBlock span = new SpanBlock(currentSoft, text, inheritedFont);
                    span.setId(span.getNextId());
                    currentSoft.addChild(span);
                }
            }
        }

        // Add final soft paragraph if it has content
        if (!currentSoft.getChildren().isEmpty()) {
            target.addChild(currentSoft);
        }
    }

    /**
     * Parse an inline element (span, b, i, a) and add to parent.
     * Each block gets its ID from the source element.
     * Parent is passed to constructor so getNextId() works immediately.
     */
    private void parseInlineElement(Element el, TextBlock parent, FontProps inheritedFont) {
        String tag = el.tagName().toLowerCase();
        String id = el.attr("id");

        switch (tag) {
            case "span" -> {
                FontProps spanFont = resolveFont(el, inheritedFont);
                SpanBlock span = new SpanBlock(parent, spanFont);
                span.setId(id);
                parent.addChild(span);

                // Parse children (text nodes become child SpanBlocks)
                parseInlineChildren(el, span, spanFont);
            }
            case "b" -> {
                BoldBlock bold = new BoldBlock(parent);
                bold.setId(id);
                bold.setFont(inheritedFont);
                parent.addChild(bold);
                parseInlineChildren(el, bold, inheritedFont);
            }
            case "i" -> {
                ItalicBlock italic = new ItalicBlock(parent);
                italic.setId(id);
                italic.setFont(inheritedFont);
                parent.addChild(italic);
                parseInlineChildren(el, italic, inheritedFont);
            }
            case "a" -> {
                LinkBlock link = new LinkBlock(parent, el.attr("href"));
                link.setId(id);
                link.setFont(inheritedFont);
                parent.addChild(link);
                parseInlineChildren(el, link, inheritedFont);
            }
            default -> {
                // Unknown inline - wrap as span
                SpanBlock span = new SpanBlock(parent, inheritedFont);
                span.setId(id);
                parent.addChild(span);
                parseInlineChildren(el, span, inheritedFont);
            }
        }
    }

    /**
     * Parse children of an inline element.
     * Text nodes become synthesized SpanBlocks with IDs from getNextId().
     */
    private void parseInlineChildren(Element parent, TextBlock target, FontProps inheritedFont) {
        for (Node child : parent.childNodes()) {
            if (child instanceof Element el) {
                // Parse inline element and add to target
                parseInlineElement(el, target, inheritedFont);
            } else if (child instanceof TextNode textNode) {
                String text = textNode.getWholeText();
                if (!text.isEmpty()) {
                    SpanBlock span = new SpanBlock(target, text, inheritedFont);
                    span.setId(span.getNextId());
                    target.addChild(span);
                }
            }
        }
    }

    /**
     * Get direct text content of an element (excluding child elements).
     */
    private String getDirectText(Element el) {
        StringBuilder sb = new StringBuilder();
        for (Node child : el.childNodes()) {
            if (child instanceof TextNode textNode) {
                sb.append(textNode.getWholeText());
            }
        }
        return sb.toString();
    }

    /**
     * Resolve font for an element.
     */
    private FontProps resolveFont(Element el, FontProps inherited) {
        String tag = el.tagName().toLowerCase();

        // Check tag-based styles (h1, h2, p, etc.)
        FontProps tagStyle = styles.get(tag);
        if (tagStyle != null) {
            return tagStyle;
        }

        // Check class-based styles
        String cssClass = el.attr("class");
        if (!cssClass.isEmpty()) {
            FontProps classStyle = styles.get("." + cssClass);
            if (classStyle != null) {
                return classStyle;
            }
        }

        return inherited;
    }

    /**
     * Parse CSS styles from document.
     */
    private Map<String, FontProps> parseCssStyles(org.jsoup.nodes.Document jsoupDoc) {
        Map<String, FontProps> result = new HashMap<>();

        // Defaults
        result.put("body", new FontProps(DEFAULT_FONT_FAMILY, DEFAULT_FONT_SIZE));
        result.put("h1", new FontProps(DEFAULT_FONT_FAMILY, 24));
        result.put("h2", new FontProps(DEFAULT_FONT_FAMILY, 20));
        result.put("h3", new FontProps(DEFAULT_FONT_FAMILY, 18));
        result.put("h4", new FontProps(DEFAULT_FONT_FAMILY, 16));
        result.put("h5", new FontProps(DEFAULT_FONT_FAMILY, 14));
        result.put("h6", new FontProps(DEFAULT_FONT_FAMILY, 12));

        Elements styleElements = jsoupDoc.select("style");
        if (styleElements.isEmpty()) {
            return result;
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
            FontProps bodyFont = result.get("body");
            if (family == null && bodyFont != null) {
                family = bodyFont.family;
            }
            if (size == -1 && bodyFont != null) {
                size = bodyFont.size;
            }

            if (family == null) family = DEFAULT_FONT_FAMILY;
            if (size == -1) size = DEFAULT_FONT_SIZE;

            result.put(selector, new FontProps(family, size));
        }

        return result;
    }

    private String extractFontFamily(String css) {
        Matcher m = FONT_FAMILY_PATTERN.matcher(css);
        if (m.find()) {
            String family = m.group(1).trim();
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
}
