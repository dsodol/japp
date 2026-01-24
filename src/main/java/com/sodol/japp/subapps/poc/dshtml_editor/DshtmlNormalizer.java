package com.sodol.japp.subapps.poc.dshtml_editor;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Normalizes a Jsoup DOM for DSHTML processing.
 *
 * <p>Performs explicit transformations on the DOM tree:
 * <ul>
 *   <li>{@code <strong>} → {@code <b>}</li>
 *   <li>{@code <em>} → {@code <i>}</li>
 *   <li>Wraps naked text nodes in {@code <span>}</li>
 *   <li>Merges adjacent spans with identical styling</li>
 * </ul>
 *
 * <p>Each transformation modifies the DOM in-place. The result is a normalized
 * DOM that the parser can walk without implicit handling.
 */
public class DshtmlNormalizer {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Normalize a Jsoup Document for DSHTML processing.
     * Transforms the DOM in-place and returns it.
     *
     * @param doc the Jsoup Document to normalize
     * @return the same Document instance, modified
     */
    public Document normalize(Document doc) {
        log.debug("Starting DOM normalization");

        Element body = doc.body();
        if (body == null) {
            log.warn("No body element found");
            return doc;
        }

        // Pass 1: Replace strong/em with b/i
        replaceSemanticTags(body);

        // Pass 2: Wrap naked text in block elements with spans
        wrapNakedText(body);

        // Pass 3: Merge adjacent spans with same styling
        mergeAdjacentSpans(body);

        log.debug("DOM normalization complete");
        return doc;
    }

    /**
     * Replace semantic tags with presentational equivalents.
     * {@code <strong>} → {@code <b>}, {@code <em>} → {@code <i>}
     */
    private void replaceSemanticTags(Element root) {
        // Process strong → b
        for (Element strong : root.select("strong")) {
            replaceTag(strong, "b");
        }

        // Process em → i
        for (Element em : root.select("em")) {
            replaceTag(em, "i");
        }
    }

    /**
     * Replace an element's tag name, preserving attributes and children.
     */
    private void replaceTag(Element element, String newTagName) {
        Element replacement = new Element(newTagName);

        // Copy attributes
        replacement.attributes().addAll(element.attributes());

        // Move children
        while (element.childNodeSize() > 0) {
            replacement.appendChild(element.childNode(0));
        }

        // Replace in parent
        element.replaceWith(replacement);
    }

    /**
     * Wrap naked text nodes inside block elements (p, h1-h3) with spans.
     */
    private void wrapNakedText(Element root) {
        // Process block elements
        for (Element block : root.select("p, h1, h2, h3")) {
            wrapNakedTextInBlock(block);
        }
    }

    /**
     * Wrap naked text nodes directly inside a block element with spans.
     * Does not touch text inside existing spans or other inline elements.
     */
    private void wrapNakedTextInBlock(Element block) {
        List<Node> children = new ArrayList<>(block.childNodes());

        for (Node child : children) {
            if (child instanceof TextNode textNode) {
                String text = textNode.getWholeText();
                if (!text.isEmpty()) {
                    // Create span wrapper
                    Element span = new Element("span");
                    span.appendText(text);
                    textNode.replaceWith(span);
                }
            } else if (child instanceof Element element) {
                String tag = element.tagName().toLowerCase();
                // Recurse into b/i but not into span (span already wraps text)
                if (tag.equals("b") || tag.equals("i")) {
                    wrapNakedTextInElement(element);
                }
            }
        }
    }

    /**
     * Wrap naked text inside an inline element (b, i).
     */
    private void wrapNakedTextInElement(Element element) {
        List<Node> children = new ArrayList<>(element.childNodes());

        for (Node child : children) {
            if (child instanceof TextNode textNode) {
                String text = textNode.getWholeText();
                if (!text.isEmpty()) {
                    Element span = new Element("span");
                    span.appendText(text);
                    textNode.replaceWith(span);
                }
            } else if (child instanceof Element childElement) {
                String tag = childElement.tagName().toLowerCase();
                if (tag.equals("b") || tag.equals("i")) {
                    wrapNakedTextInElement(childElement);
                }
            }
        }
    }

    /**
     * Merge adjacent span elements that have identical styling (same class attribute).
     */
    private void mergeAdjacentSpans(Element root) {
        // Process block elements
        for (Element block : root.select("p, h1, h2, h3")) {
            mergeSpansInBlock(block);
        }
    }

    /**
     * Merge adjacent spans within a block element.
     * Only merges spans that are direct siblings with identical class attributes.
     */
    private void mergeSpansInBlock(Element block) {
        List<Node> children = new ArrayList<>(block.childNodes());

        for (int i = 0; i < children.size() - 1; i++) {
            Node current = children.get(i);
            Node next = children.get(i + 1);

            if (current instanceof Element currEl && next instanceof Element nextEl) {
                if (currEl.tagName().equals("span") && nextEl.tagName().equals("span")) {
                    String currClass = currEl.attr("class");
                    String nextClass = nextEl.attr("class");

                    if (currClass.equals(nextClass)) {
                        // Merge: append next's content to current, remove next
                        while (nextEl.childNodeSize() > 0) {
                            currEl.appendChild(nextEl.childNode(0));
                        }
                        nextEl.remove();

                        // Re-process from same index since we removed an element
                        children = new ArrayList<>(block.childNodes());
                        i--;
                    }
                }
            }
        }

        // Recurse into b/i elements
        for (Element child : block.children()) {
            String tag = child.tagName().toLowerCase();
            if (tag.equals("b") || tag.equals("i")) {
                mergeSpansInElement(child);
            }
        }
    }

    /**
     * Merge adjacent spans within an inline element (b, i).
     */
    private void mergeSpansInElement(Element element) {
        List<Node> children = new ArrayList<>(element.childNodes());

        for (int i = 0; i < children.size() - 1; i++) {
            Node current = children.get(i);
            Node next = children.get(i + 1);

            if (current instanceof Element currEl && next instanceof Element nextEl) {
                if (currEl.tagName().equals("span") && nextEl.tagName().equals("span")) {
                    String currClass = currEl.attr("class");
                    String nextClass = nextEl.attr("class");

                    if (currClass.equals(nextClass)) {
                        while (nextEl.childNodeSize() > 0) {
                            currEl.appendChild(nextEl.childNode(0));
                        }
                        nextEl.remove();

                        children = new ArrayList<>(element.childNodes());
                        i--;
                    }
                }
            }
        }

        // Recurse into nested b/i
        for (Element child : element.children()) {
            String tag = child.tagName().toLowerCase();
            if (tag.equals("b") || tag.equals("i")) {
                mergeSpansInElement(child);
            }
        }
    }
}
