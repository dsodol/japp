package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Converts Jsoup DOM to DOMBatchTree.
 *
 * Used for:
 * - Debug view: parse browser's outerHTML to visualize actual DOM
 * - Future: load HTML files into the editor
 *
 * Text nodes are converted to TextNode instances, preserving
 * the actual DOM structure including mixed content.
 */
public class JsoupConverter {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Parse HTML string and convert to DOMBatchTree.
     * All elements come from the source — tree starts empty.
     */
    public static DOMBatchTree convert(String html) {
        Document doc = Jsoup.parse(html);

        // false = no auto-ID generation (debug view preserves original IDs only)
        DOMBatchTree tree = new DOMBatchTree(null, false);

        // Convert entire document from source
        Element jsoupHtml = doc.selectFirst("html");
        if (jsoupHtml != null) {
            BaseElement root = convertElement(jsoupHtml, tree);
            convertChildren(jsoupHtml, root, tree);
            tree.setRoot(root);
        }

        if (log.isTraceEnabled()) {
            log.trace("""


                     ================ Html dump 1: original from browser =====================
                     {}


                     ================ Html dump 2: Jsoup parsed =====================
                     {}


                     ================ Html dump 3: Result tree ({} elements) =====================
                     {}

                     """,
                    html, doc.outerHtml(), tree.getAllElements().size(), tree.toHtml(true));
        }

        return tree;
    }

    private static void convertChildren(Element jsoupParent, BaseElement parent, DOMBatchTree tree) {
        log.debug("convertChildren: <{}> has {} child nodes", jsoupParent.tagName(), jsoupParent.childNodeSize());
        for (Node child : jsoupParent.childNodes()) {
            if (child instanceof org.jsoup.nodes.TextNode) {
                // Regular text content
                String text = ((org.jsoup.nodes.TextNode) child).getWholeText();
                if (!text.trim().isEmpty()) {
                    TextNode textNode = new TextNode(text);
                    parent.addChild(textNode);
                }
            } else if (child instanceof org.jsoup.nodes.DataNode) {
                // Script/style content — set as parent's text content
                String data = ((org.jsoup.nodes.DataNode) child).getWholeData();
                if (!data.isEmpty()) {
                    parent.setTextContent(data);
                }
            } else if (child instanceof Element) {
                // Child element — recurse
                Element jsoupElement = (Element) child;
                BaseElement elem = convertElement(jsoupElement, tree);
                parent.addChild(elem);
                convertChildren(jsoupElement, elem, tree);
            } else {
                log.debug("  Skipping node type: {}", child.getClass().getSimpleName());
            }
        }
    }

    private static BaseElement convertElement(Element jsoup, DOMBatchTree tree) {
        String tagName = jsoup.tagName();
        log.debug("convertElement: <{}> id={}", tagName, jsoup.id());
        BaseElement elem = new BaseElement(tagName);

        // Copy attributes
        for (Attribute attr : jsoup.attributes()) {
            String key = attr.getKey();
            String value = attr.getValue();

            if ("id".equals(key)) {
                elem.setId(value);
            } else {
                elem.setAttribute(key, value);
            }
        }

        return elem;
    }
}
