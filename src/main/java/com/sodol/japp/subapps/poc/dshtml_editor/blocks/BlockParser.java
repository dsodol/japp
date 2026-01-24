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
     * @param jsoupDoc normalized Jsoup document
     * @return DocumentBlock as root of the tree
     */
    public DocumentBlock parse(org.jsoup.nodes.Document jsoupDoc) {
        // Parse CSS styles first
        this.styles = parseCssStyles(jsoupDoc);

        DocumentBlock root = new DocumentBlock();
        root.setStyles(styles);

        Element body = jsoupDoc.body();
        if (body != null) {
            FontProps bodyFont = styles.getOrDefault("body", new FontProps(DEFAULT_FONT_FAMILY, DEFAULT_FONT_SIZE));
            parseStructuralChildren(body, root, bodyFont);
        }

        log.debug("Parsed block tree with {} top-level children", root.getChildren().size());
        return root;
    }

    /**
     * Parse structural children (div, p, h1-h6, blockquote).
     */
    private void parseStructuralChildren(Element parent, StructuralBlock target, FontProps inheritedFont) {
        for (Element child : parent.children()) {
            String tag = child.tagName().toLowerCase();

            switch (tag) {
                case "div" -> {
                    DivBlock div = new DivBlock();
                    target.addChild(div);
                    parseStructuralChildren(child, div, inheritedFont);
                }
                case "p" -> {
                    ParagraphBlock para = new ParagraphBlock();
                    target.addChild(para);
                    FontProps paraFont = resolveFont(child, inheritedFont);
                    parseInlineContent(child, para, paraFont);
                }
                case "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    int level = tag.charAt(1) - '0';
                    HeadingBlock heading = new HeadingBlock(level);
                    target.addChild(heading);
                    FontProps headingFont = resolveFont(child, inheritedFont);
                    parseInlineContent(child, heading, headingFont);
                }
                case "blockquote" -> {
                    BlockquoteBlock quote = new BlockquoteBlock();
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
     */
    private void parseInlineContent(Element parent, StructuralBlock target, FontProps inheritedFont) {
        // Start with a pending soft paragraph (not yet added to target)
        SoftParagraphBlock currentSoft = new SoftParagraphBlock();

        for (Node child : parent.childNodes()) {
            if (child instanceof Element el) {
                String tag = el.tagName().toLowerCase();

                if (tag.equals("br")) {
                    // <br> creates new soft paragraph
                    // First, add current soft paragraph if it has content
                    if (!currentSoft.getChildren().isEmpty()) {
                        target.addChild(currentSoft);
                    }
                    // Start new soft paragraph
                    currentSoft = new SoftParagraphBlock();
                } else {
                    // Parse inline element
                    TextBlock textBlock = parseInlineElement(el, inheritedFont);
                    if (textBlock != null) {
                        currentSoft.addChild(textBlock);
                    }
                }
            } else if (child instanceof TextNode textNode) {
                // Naked text - wrap in SpanBlock
                String text = textNode.getWholeText();
                if (!text.isEmpty()) {
                    SpanBlock span = new SpanBlock(text, inheritedFont);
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
     * Parse an inline element (span, b, i, a) into TextBlock.
     */
    private TextBlock parseInlineElement(Element el, FontProps inheritedFont) {
        String tag = el.tagName().toLowerCase();

        return switch (tag) {
            case "span" -> {
                FontProps spanFont = resolveFont(el, inheritedFont);
                SpanBlock span = new SpanBlock();
                span.setFont(spanFont);

                // Parse children (text nodes become child SpanBlocks)
                parseInlineChildren(el, span, spanFont);
                yield span;
            }
            case "b" -> {
                BoldBlock bold = new BoldBlock();
                bold.setFont(inheritedFont);
                parseInlineChildren(el, bold, inheritedFont);
                yield bold;
            }
            case "i" -> {
                ItalicBlock italic = new ItalicBlock();
                italic.setFont(inheritedFont);
                parseInlineChildren(el, italic, inheritedFont);
                yield italic;
            }
            case "a" -> {
                LinkBlock link = new LinkBlock(el.attr("href"));
                link.setFont(inheritedFont);
                parseInlineChildren(el, link, inheritedFont);
                yield link;
            }
            default -> {
                // Unknown inline - wrap as span
                SpanBlock span = new SpanBlock();
                span.setFont(inheritedFont);
                parseInlineChildren(el, span, inheritedFont);
                yield span;
            }
        };
    }

    /**
     * Parse children of an inline element.
     */
    private void parseInlineChildren(Element parent, TextBlock target, FontProps inheritedFont) {
        for (Node child : parent.childNodes()) {
            if (child instanceof Element el) {
                TextBlock textBlock = parseInlineElement(el, inheritedFont);
                if (textBlock != null) {
                    target.addChild(textBlock);
                }
            } else if (child instanceof TextNode textNode) {
                String text = textNode.getWholeText();
                if (!text.isEmpty()) {
                    SpanBlock span = new SpanBlock(text, inheritedFont);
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
