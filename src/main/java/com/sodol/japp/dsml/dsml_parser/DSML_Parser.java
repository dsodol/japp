package com.sodol.japp.dsml.dsml_parser;

import com.sodol.japp.dsml.core.*;
import com.sodol.japp.dsml.dsml_md.*;
import com.sodol.japp.dsml.struct.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.japp.dsml.core.cascading_text_style.CTS_BgStyleEnum;
import com.sodol.japp.dsml.core.cascading_text_style.CTS_SubSuperScriptEnum;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;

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
        CLASS_MAP.put("Heading", MdHeading.class);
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
    protected final DsmlParsingContext ctx;

    public DSML_Parser(DSML_Parser parent, TextBlock textBlock, Element element, DsmlParsingContext ctx) {
        this.parent = parent;
        this.textBlock = textBlock;
        this.element = element;
        this.ctx = ctx;
    }

    public void parse() {
        parseOwnAttributes();
        for (Element child : element.children()) {
            parseChild(child);
        }
    }

    /**
     * Parses this element's data-* attributes and styles onto textBlock.
     * Called at the start of parse() before iterating children.
     */
    protected void parseOwnAttributes() {
        for (org.jsoup.nodes.Attribute attr : element.attributes()) {
            String key = attr.getKey();
            if (key.startsWith("data-") && !key.equals("data-class")) {
                textBlock.setDataAttribute(key, attr.getValue());
            }
        }
        parseStyles(element, textBlock);
    }

    public TextBlock parseChild(Element child) {
        return null;
    }

    public static void parse(String html, DsmlGenericDocument document) {
        org.jsoup.nodes.Document jsoupDoc = Jsoup.parse(html);
        Element body = jsoupDoc.body();

        DsmlParsingContext ctx = new DsmlParsingContext(document);
        DSML_Parser_StructuralBlock parser = new DSML_Parser_StructuralBlock(null, document, body, ctx);
        parser.parse();

        if (ctx.getInvalidIdCount() > 0) {
            log.warn("Replaced {} invalid/duplicate IDs during parsing", ctx.getInvalidIdCount());
        }
    }

    public static void parseFile(Path path, DsmlGenericDocument document) throws IOException {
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

    /**
     * Resolves an ID from parsed HTML: validates format, checks duplicates, updates generator.
     */
    protected String resolveId(String id) {
        DsmlIdGenerator gen = ctx.getIdGenerator();

        if (id == null || id.isEmpty()) {
            id = gen.generate();
            ctx.markIdSeen(id);
            return id;
        }

        if (ctx.hasSeenId(id) || !gen.isValidFormat(id)) {
            ctx.incrementInvalidIdCount();
            id = gen.generate();
            ctx.markIdSeen(id);
            return id;
        }

        gen.updateMaxIfNeeded(id);
        ctx.markIdSeen(id);
        return id;
    }

    /**
     * Parses style attributes from element and applies to block's cascading text style.
     */
    protected void parseStyles(Element element, TextBlock block) {
        String style = element.attr("style");
        if (!style.isEmpty()) {
            CascadingTextStyle cts = ensureCascadingTextStyle(block);
            parseInlineStyle(style, cts, block);
        }

        String bgStyle = element.attr("data-bg-style");
        if (!bgStyle.isEmpty()) {
            CascadingTextStyle cts = ensureCascadingTextStyle(block);
            CTS_BgStyleEnum value = parseBgStyle(bgStyle);
            if (value != null) {
                cts.setBgStyle(value);
            }
        }

        String script = element.attr("data-script");
        if (!script.isEmpty()) {
            CascadingTextStyle cts = ensureCascadingTextStyle(block);
            CTS_SubSuperScriptEnum value = parseScript(script);
            if (value != null) {
                cts.setSubSuperScript(value);
            }
        }

        String showBorder = element.attr("data-show-border");
        if ("false".equals(showBorder)) {
            block.setShowBorder(false);
        }
    }

    private CascadingTextStyle ensureCascadingTextStyle(TextBlock block) {
        if (block.getCascadingTextStyle() == CascadingTextStyle.EMPTY) {
            CascadingTextStyle cts = new CascadingTextStyle();
            block.setCascadingTextStyle(cts);
            return cts;
        }
        return block.getCascadingTextStyle();
    }

    private void parseInlineStyle(String style, CascadingTextStyle cts, TextBlock block) {
        for (String part : style.split(";")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;

            int colon = trimmed.indexOf(':');
            if (colon < 0) continue;

            String prop = trimmed.substring(0, colon).trim().toLowerCase();
            String value = trimmed.substring(colon + 1).trim();

            switch (prop) {
                case "font-weight" -> {
                    if ("bold".equalsIgnoreCase(value)) {
                        cts.getFontStyle().setBold(true);
                    }
                }
                case "font-style" -> {
                    if ("italic".equalsIgnoreCase(value)) {
                        cts.getFontStyle().setItalic(true);
                    }
                }
                case "text-decoration" -> {
                    if ("underline".equalsIgnoreCase(value)) {
                        cts.getFontStyle().setUnderline(true);
                    } else if ("line-through".equalsIgnoreCase(value)) {
                        cts.getFontStyle().setStrike(true);
                    }
                }
                case "color" -> {
                    Integer color = parseCssColor(value);
                    if (color != null) {
                        cts.setColor(color);
                    }
                }
                case "font-size" -> {
                    Integer size = parseFontSize(value);
                    if (size != null) {
                        cts.getFontStyle().setSize(size);
                    }
                }
                case "font-family" -> {
                    String fontName = parseFontFamily(value);
                    if (fontName != null) {
                        cts.getFontStyle().setFontName(fontName);
                    }
                }
                case "text-align" -> {
                    HorizontalAlignment align = switch (value.toLowerCase()) {
                        case "center" -> HorizontalAlignment.CENTER;
                        case "right" -> HorizontalAlignment.RIGHT;
                        default -> HorizontalAlignment.LEFT;
                    };
                    if (block instanceof SoftPar softPar) {
                        softPar.setHorizontalAlignment(align);
                    } else if (block instanceof HardPar hardPar) {
                        hardPar.setHorizontalAlignment(align);
                    }
                }
            }
        }
    }

    private Integer parseCssColor(String value) {
        if (value.startsWith("#") && value.length() == 7) {
            try {
                int r = Integer.parseInt(value.substring(1, 3), 16);
                int g = Integer.parseInt(value.substring(3, 5), 16);
                int b = Integer.parseInt(value.substring(5, 7), 16);
                return (r & 0xFF) | ((g & 0xFF) << 8) | ((b & 0xFF) << 16);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private Integer parseFontSize(String value) {
        if (value.endsWith("pt")) {
            try {
                return Integer.parseInt(value.substring(0, value.length() - 2).trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private String parseFontFamily(String value) {
        String trimmed = value.trim();
        if (trimmed.startsWith("'") && trimmed.endsWith("'")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    private CTS_BgStyleEnum parseBgStyle(String value) {
        return switch (value.toLowerCase()) {
            case "code_bg" -> CTS_BgStyleEnum.CODE_BG;
            case "highlight" -> CTS_BgStyleEnum.HIGHLIGHT;
            case "none" -> CTS_BgStyleEnum.NONE;
            default -> null;
        };
    }

    private CTS_SubSuperScriptEnum parseScript(String value) {
        return switch (value.toLowerCase()) {
            case "sub" -> CTS_SubSuperScriptEnum.SUBSCRIPT;
            case "super" -> CTS_SubSuperScriptEnum.SUPERSCRIPT;
            default -> null;
        };
    }
}
