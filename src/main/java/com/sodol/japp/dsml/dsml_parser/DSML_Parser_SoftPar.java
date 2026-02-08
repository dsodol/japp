package com.sodol.japp.dsml.dsml_parser;

import com.sodol.japp.dsml.SoftPar;
import com.sodol.japp.dsml.TextBlock;
import com.sodol.japp.dsml.TextRun;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class DSML_Parser_SoftPar extends DSML_Parser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final SoftPar softPar;

    public DSML_Parser_SoftPar(DSML_Parser parent, TextBlock textBlock, Element element) {
        super(parent, textBlock, element);
        if (!(textBlock instanceof SoftPar)) {
            throw new IllegalArgumentException("Expected SoftPar, got " + textBlock.getClass().getSimpleName());
        }
        this.softPar = (SoftPar) textBlock;
    }

    @Override
    public void parse() {
        for (Node node : element.childNodes()) {
            if (node instanceof Element child) {
                parseChild(child);
            } else if (node instanceof TextNode textNode) {
                String text = textNode.getWholeText();
                if (!text.isEmpty()) {
                    log.trace("Text node in SoftPar without TextRun wrapper: '{}'", text);
                }
            }
        }
    }

    @Override
    public TextBlock parseChild(Element child) {
        String dataClass = child.attr("data-class");
        String id = child.attr("id");

        if (dataClass.isEmpty()) {
            // Might be a plain <span> tag - treat as TextRun
            if ("span".equals(child.tagName())) {
                return parseSpanAsTextRun(child, id);
            }
            log.trace("Skipping element without data-class: {}", child.tagName());
            return null;
        }

        if ("TextRun".equals(dataClass)) {
            return parseTextRun(child, id);
        }

        log.warn("Unexpected data-class in SoftPar: {}", dataClass);
        return null;
    }

    private TextRun parseTextRun(Element child, String id) {
        // Resolve ID: validate format, check duplicates, update generator
        id = resolveId(id, textBlock.getDocument());

        TextRun textRun = new TextRun(softPar, id);

        // Parse style attributes
        parseStyles(child, textRun);

        // Get text content
        String text = child.text();
        if (!text.isEmpty()) {
            textRun.append(text);
        }

        log.trace("Parsed TextRun id={} text='{}'", id, text);
        return textRun;
    }

    private TextRun parseSpanAsTextRun(Element child, String id) {
        // Resolve ID: validate format, check duplicates, update generator
        id = resolveId(id, textBlock.getDocument());

        TextRun textRun = new TextRun(softPar, id);

        // Parse style attributes
        parseStyles(child, textRun);

        String text = child.text();
        if (!text.isEmpty()) {
            textRun.append(text);
        }

        log.trace("Parsed span as TextRun id={} text='{}'", id, text);
        return textRun;
    }
}
