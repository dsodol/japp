package com.sodol.japp.subapps.poc.dshtml_editor;

import org.jsoup.Jsoup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Parses HTML to Jsoup DOM and normalizes it.
 *
 * <p>The parsing pipeline has two stages:
 * <ol>
 *   <li>{@link #parseToRawDom(String)} — parse HTML to Jsoup DOM</li>
 *   <li>{@link #normalize(org.jsoup.nodes.Document)} — normalize DOM structure</li>
 * </ol>
 *
 * <p>After normalization, use {@link com.sodol.japp.subapps.poc.dshtml_editor.blocks.BlockParser}
 * to create the Block tree.
 */
public class DshtmlParser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final DshtmlNormalizer normalizer = new DshtmlNormalizer();

    /**
     * Parse HTML string to raw Jsoup Document.
     * This is the first pipeline stage - no normalization applied.
     *
     * @param html the HTML string to parse
     * @return parsed Jsoup Document
     */
    public org.jsoup.nodes.Document parseToRawDom(String html) {
        log.debug("Parsing HTML to raw DOM");
        return Jsoup.parse(html);
    }

    /**
     * Normalize a Jsoup Document using DshtmlNormalizer.
     * Creates a clone to preserve the original.
     *
     * @param rawDom the raw Jsoup Document
     * @return normalized Jsoup Document (a clone, original unchanged)
     */
    public org.jsoup.nodes.Document normalize(org.jsoup.nodes.Document rawDom) {
        log.debug("Normalizing DOM");
        org.jsoup.nodes.Document clone = rawDom.clone();
        return normalizer.normalize(clone);
    }
}
