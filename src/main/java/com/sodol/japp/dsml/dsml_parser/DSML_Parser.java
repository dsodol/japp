package com.sodol.japp.dsml.dsml_parser;

import com.sodol.japp.dsml.*;
import com.sodol.japp.dsml.struct.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public class DSML_Parser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Map<String, Class<? extends TextBlock>> CLASS_MAP = new HashMap<>();

    static {
        // struct classes
        CLASS_MAP.put("Chapter", Chapter.class);
        CLASS_MAP.put("Chapters", Chapters.class);
        CLASS_MAP.put("ChapterTitle", ChapterTitle.class);
        CLASS_MAP.put("ChapterOwnContent", ChapterOwnContent.class);
        CLASS_MAP.put("DocumentTitle", DocumentTitle.class);
        CLASS_MAP.put("DsmlHardPar", DsmlHardPar.class);

        // base classes
        CLASS_MAP.put("HardPar", HardPar.class);
        CLASS_MAP.put("SoftPar", SoftPar.class);
        CLASS_MAP.put("TextRun", TextRun.class);
        CLASS_MAP.put("Heading", Heading.class);
        CLASS_MAP.put("Blockquote", Blockquote.class);
        CLASS_MAP.put("BulletedList", BulletedList.class);
        CLASS_MAP.put("NumberedList", NumberedList.class);
        CLASS_MAP.put("ListItem", ListItem.class);
        CLASS_MAP.put("Table", Table.class);
        CLASS_MAP.put("TableRow", TableRow.class);
        CLASS_MAP.put("TableCell", TableCell.class);
        CLASS_MAP.put("CodeBlock", CodeBlock.class);
        CLASS_MAP.put("HorizontalRule", HorizontalRule.class);
    }

    protected final DSML_Parser parent;
    protected final TextBlock textBlock;
    protected final Element element;

    public DSML_Parser(DSML_Parser parent, TextBlock textBlock, Element element) {
        this.parent = parent;
        this.textBlock = textBlock;
        this.element = element;
    }

    public void parse() {
        for (Element child : element.children()) {
            parseChild(child);
        }
    }

    public TextBlock parseChild(Element child) {
        return null;
    }

    public static void parse(String html, Document document) {
        org.jsoup.nodes.Document jsoupDoc = Jsoup.parse(html);
        Element body = jsoupDoc.body();

        DSML_Parser_StructuralBlock parser = new DSML_Parser_StructuralBlock(null, document, body);
        parser.parse();
    }

    public static void parseFile(Path path, Document document) throws IOException {
        String html = Files.readString(path);
        parse(html, document);
    }

    protected TextBlock createBlock(String dataClass, String id, TextBlock parent) {
        Class<? extends TextBlock> clazz = CLASS_MAP.get(dataClass);
        if (clazz == null) {
            log.warn("Unknown data-class: {}", dataClass);
            return null;
        }

        try {
            // Find constructor that takes (parent type, String id)
            for (Constructor<?> ctor : clazz.getConstructors()) {
                Class<?>[] params = ctor.getParameterTypes();
                if (params.length == 2
                        && params[0].isAssignableFrom(parent.getClass())
                        && params[1] == String.class) {
                    return (TextBlock) ctor.newInstance(parent, id);
                }
            }

            log.warn("No suitable constructor found for {} with parent type {}", dataClass, parent.getClass().getSimpleName());
            return null;

        } catch (Exception e) {
            log.error("Failed to create block: {} id={}", dataClass, id, e);
            return null;
        }
    }

    public static Class<? extends TextBlock> getClassForDataClass(String dataClass) {
        return CLASS_MAP.get(dataClass);
    }
}
