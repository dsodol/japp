package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.Document;
import com.sodol.japp.dsml.ParsingContext;
import com.sodol.japp.dsml.flexmark.HighlightExtension;
import com.vladsch.flexmark.ext.autolink.AutolinkExtension;
import com.vladsch.flexmark.ext.attributes.AttributesExtension;
import com.vladsch.flexmark.ext.definition.DefinitionExtension;
import com.vladsch.flexmark.ext.footnotes.FootnoteExtension;
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughSubscriptExtension;
import com.vladsch.flexmark.ext.superscript.SuperscriptExtension;
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.parser.Parser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone entry point for parsing Markdown into a DSML Document.
 *
 * <p>Creates the Flexmark parser with all required extensions, parses the markdown
 * text into a Flexmark AST, then delegates to {@link MD_DocumentParser} to
 * populate the DSML Document tree.</p>
 */
public class MD_Parser {

    public static void parse(String markdown, Document document) {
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

        ParsingContext ctx = new ParsingContext();
        // ParsingContext ctx = new ParsingContext(document.getLogicalFontData());
        MD_DocumentParser.parse(document, doc, ctx);
    }

    public static void parseFile(Path path, Document document) throws IOException {
        String markdown = Files.readString(path);
        parse(markdown, document);
    }
}
