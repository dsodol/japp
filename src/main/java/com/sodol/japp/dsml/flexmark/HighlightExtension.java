package com.sodol.japp.dsml.flexmark;

import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.data.MutableDataHolder;
import com.vladsch.flexmark.util.misc.Extension;
import org.jetbrains.annotations.NotNull;

/**
 * Flexmark extension for ==highlighted text== syntax.
 *
 * <p>Registers a delimiter processor that recognizes == delimiters
 * and produces {@link Highlight} AST nodes.</p>
 */
public class HighlightExtension implements Parser.ParserExtension {

    @Override
    public void parserOptions(MutableDataHolder options) {
    }

    @Override
    public void extend(Parser.Builder parserBuilder) {
        parserBuilder.customDelimiterProcessor(new HighlightDelimiterProcessor());
    }

    public static Extension create() {
        return new HighlightExtension();
    }
}
