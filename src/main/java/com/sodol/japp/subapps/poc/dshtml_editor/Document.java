package com.sodol.japp.subapps.poc.dshtml_editor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parsed DSHTML document model.
 * Contains CSS styles and a list of blocks (paragraphs and headings).
 */
public class Document {

    /**
     * CSS styles: selector -> FontProps.
     * Selectors: "body", "h1", "h2", "h3", ".classname"
     */
    public final Map<String, FontProps> styles;

    /**
     * Document content as a list of blocks.
     */
    public final List<Block> blocks;

    public Document() {
        this.styles = new LinkedHashMap<>();
        this.blocks = new ArrayList<>();
    }

    /**
     * Get font props for a selector, falling back to body if not found.
     */
    public FontProps getFont(String selector) {
        FontProps props = styles.get(selector);
        if (props != null) {
            return props;
        }
        return styles.get("body");
    }

    /**
     * Get font props for a block type.
     */
    public FontProps getFontForBlock(Block.Type type) {
        return switch (type) {
            case H1 -> getFont("h1");
            case H2 -> getFont("h2");
            case H3 -> getFont("h3");
            case P -> getFont("body");
        };
    }

    @Override
    public String toString() {
        return "Document[styles=" + styles.size() + " blocks=" + blocks.size() + "]";
    }
}
