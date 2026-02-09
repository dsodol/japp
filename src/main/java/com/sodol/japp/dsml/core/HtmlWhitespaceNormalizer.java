package com.sodol.japp.dsml.core;

import org.jsoup.internal.StringUtil;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Normalizes whitespace in HTML block elements according to browser rules:
 * 1. Collapse internal whitespace (tabs, newlines, multiple spaces) to single space
 * 2. Collapse spaces at text node boundaries
 * 3. Trim leading space from first text node
 * 4. Trim trailing space from last text node
 */
public class HtmlWhitespaceNormalizer {

    private static final Set<String> INLINE_TAGS = Set.of(
            "em", "i", "strong", "b", "code", "span", "a", "tt", "sub", "sup"
    );

    /**
     * Normalizes whitespace in a block element (p, h1-h6, li, etc.).
     * Handles br elements as line separators - text before and after br
     * are normalized as separate sequences.
     */
    public static void normalizeBlock(Element block) {
        List<List<TextNode>> segments = collectTextNodeSegments(block);

        for (List<TextNode> segment : segments) {
            normalizeSegment(segment);
        }
    }

    /**
     * Collects text nodes into segments separated by br elements.
     */
    private static List<List<TextNode>> collectTextNodeSegments(Element block) {
        List<List<TextNode>> segments = new ArrayList<>();
        segments.add(new ArrayList<>());  // Start with first segment

        collectTextNodesRecursive(block, segments);

        // Remove empty trailing segment if any
        if (!segments.isEmpty() && segments.get(segments.size() - 1).isEmpty()) {
            segments.remove(segments.size() - 1);
        }

        return segments;
    }

    private static void collectTextNodesRecursive(Node node, List<List<TextNode>> segments) {
        for (Node child : node.childNodes()) {
            if (child instanceof TextNode tn) {
                // Add to current (last) segment
                segments.get(segments.size() - 1).add(tn);
            } else if (child instanceof Element el) {
                if (el.tagName().equals("br")) {
                    // br starts a new segment
                    segments.add(new ArrayList<>());
                } else if (INLINE_TAGS.contains(el.tagName())) {
                    // Recurse into inline elements
                    collectTextNodesRecursive(el, segments);
                }
                // Skip nested block elements - they normalize separately
            }
        }
    }

    /**
     * Normalizes a segment of text nodes (between br elements or block boundaries).
     */
    private static void normalizeSegment(List<TextNode> textNodes) {
        if (textNodes.isEmpty()) return;

        for (int i = 0; i < textNodes.size(); i++) {
            TextNode tn = textNodes.get(i);
            String text = StringUtil.normaliseWhitespace(tn.getWholeText());

            // Peek at previous neighbor - strip leading if at start or previous ends with space
            if (i == 0) {
                text = text.stripLeading();
            } else {
                String prevText = textNodes.get(i - 1).text();
                if (prevText.endsWith(" ") && text.startsWith(" ")) {
                    text = text.substring(1);
                }
            }

            // Peek at next neighbor - strip trailing if at end or next starts with space
            if (i == textNodes.size() - 1) {
                text = text.stripTrailing();
            } else {
                String nextText = StringUtil.normaliseWhitespace(textNodes.get(i + 1).getWholeText());
                if (text.endsWith(" ") && nextText.startsWith(" ")) {
                    text = text.stripTrailing();
                }
            }

            tn.text(text);
        }

        // Remove empty text nodes
        for (TextNode tn : textNodes) {
            if (tn.text().isEmpty()) {
                tn.remove();
            }
        }
    }
}
