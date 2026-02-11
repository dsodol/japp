package com.sodol.japp.dsml.dsml_parser;

import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextBlock;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class DSML_Parser_StructuralBlock extends DSML_Parser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public DSML_Parser_StructuralBlock(DSML_Parser parent, TextBlock textBlock, Element element, DsmlParsingContext ctx) {
        super(parent, textBlock, element, ctx);
        if (!(textBlock instanceof StructuralBlock)) {
            throw new IllegalArgumentException("Expected StructuralBlock, got " + textBlock.getClass().getSimpleName());
        }
    }

    @Override
    public TextBlock parseChild(Element child) {
        String dataClass = child.attr("data-class");
        String id = child.attr("id");

        if (dataClass.isEmpty()) {
            log.trace("Skipping element without data-class: {}", child.tagName());
            return null;
        }

        // Resolve ID: validate format, check duplicates, update generator
        id = resolveId(id);

        log.trace("Parsing: data-class={} id={}", dataClass, id);

        TextBlock childBlock = createBlock(dataClass, id, textBlock);
        if (childBlock == null) {
            return null;
        }

        for (Attribute attr : child.attributes()) {
            String key = attr.getKey();
            if (key.startsWith("data-") && !key.equals("data-class")) {
                childBlock.setDataAttribute(key, attr.getValue());
            }
        }

        // Parse style attributes
        parseStyles(child, childBlock);

        // Determine which parser to use for children
        DSML_Parser childParser;
        if (childBlock instanceof SoftPar) {
            childParser = new DSML_Parser_SoftPar(this, childBlock, child, ctx);
        } else if (childBlock instanceof StructuralBlock) {
            childParser = new DSML_Parser_StructuralBlock(this, childBlock, child, ctx);
        } else {
            log.warn("Unknown block type: {}", childBlock.getClass().getSimpleName());
            return childBlock;
        }

        childParser.parse();
        return childBlock;
    }
}
