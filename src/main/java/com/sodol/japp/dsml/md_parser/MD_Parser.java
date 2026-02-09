package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.TextBlock;
import com.sodol.japp.dsml.flexmark.HighlightExtension;
import com.vladsch.flexmark.ext.attributes.AttributesExtension;
import com.vladsch.flexmark.ext.autolink.AutolinkExtension;
import com.vladsch.flexmark.ext.definition.DefinitionExtension;
import com.vladsch.flexmark.ext.footnotes.FootnoteExtension;
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughSubscriptExtension;
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension;
import com.vladsch.flexmark.ext.superscript.SuperscriptExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;

public class MD_Parser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final MD_Parser parent;
    protected final TextBlock textBlock;
    protected final Node node;

    protected CascadingTextStyle cascadingTextStyle = new CascadingTextStyle();

    public MD_Parser(MD_Parser parent, TextBlock textBlock, Node node) {
        this.parent = parent;
        this.textBlock = textBlock;
        this.node = node;
    }

    public void parse() {
        Iterator<Node> it = node.getChildIterator();
        while (it.hasNext()) {
            Node childNode = it.next();
            parseChild(childNode);
        }
    }

    protected static String extractPlainText(Node node) {
        String s = node.getChars().toString();
        log.info("{} -> {}", node, s);
        return s;
    }

    public TextBlock parseChild(Node childNode) {
        throw new RuntimeException();
    }


    public static void parse(String markdown, DsmlGenericDocument document) {
        Parser parser = Parser.builder()
                .extensions(List.of(
                        FootnoteExtension.create(),
                        TablesExtension.create(),
                        StrikethroughSubscriptExtension.create(),
                        SuperscriptExtension.create(),
                        TaskListExtension.create(),
                        DefinitionExtension.create(),
                        AutolinkExtension.create(),
                        AttributesExtension.create(),
                        HighlightExtension.create()
                ))
                .build();
        com.vladsch.flexmark.util.ast.Document doc = parser.parse(markdown);

        MD_Parser p = new MD_Parser_StructuredSemanticBlock(null, document, doc);

        p.parse();
    }

    public static void parseFile(Path path, DsmlGenericDocument document) throws IOException {
        String markdown = Files.readString(path);
        parse(markdown, document);
    }

    protected void buildTextStyle(CascadingTextStyle newStyle) {
        newStyle.absorb(cascadingTextStyle);
        if (parent != null) {
            parent.buildTextStyle(newStyle);
        }
    }

    protected CascadingTextStyle buildTextStyle() {
        CascadingTextStyle newStyle = new CascadingTextStyle();
        buildTextStyle(newStyle);
        return newStyle;
    }

}
