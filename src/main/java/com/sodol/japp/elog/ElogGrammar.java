package com.sodol.japp.elog;

import org.antlr.v4.Tool;
import org.antlr.v4.parse.ANTLRParser;
import org.antlr.v4.runtime.*;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.tool.ANTLRMessage;
import org.antlr.v4.tool.ANTLRToolListener;
import org.antlr.v4.tool.Grammar;
import org.antlr.v4.tool.LexerGrammar;
import org.antlr.v4.tool.ast.GrammarAST;
import org.antlr.v4.tool.ast.GrammarRootAST;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** An interpreted ANTLR grammar. Source positions exposed here are UTF-16 offsets. */
public final class ElogGrammar {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public record Sources(Path lexerFile, Path parserFile, String lexer, String parser) {
        public static Sources read(Path lexerFile, Path parserFile) throws IOException {
            Path lexerPath = lexerFile.toAbsolutePath().normalize();
            Path parserPath = parserFile.toAbsolutePath().normalize();
            log.trace("Reading Elog lexer {} and parser {}", lexerPath, parserPath);
            return new Sources(lexerPath, parserPath, Files.readString(lexerPath), Files.readString(parserPath));
        }
    }

    public record Span(int start, int end, String name) {
        public int length() { return end - start; }
    }

    public record Range(int start, int end) {}
    public record Issue(int start, int end, String message) {}
    public record Analysis(String source, List<Span> tokens, List<Range> ranges,
                           Map<Integer, Integer> matchingBrackets, List<Issue> issues) {}

    private final LexerGrammar lexerGrammar;
    private final Grammar parserGrammar;
    private final int entryRule;

    private ElogGrammar(LexerGrammar lexerGrammar, Grammar parserGrammar) {
        this.lexerGrammar = lexerGrammar;
        this.parserGrammar = parserGrammar;
        this.entryRule = parserGrammar.getRule("document").index;
    }

    public static ElogGrammar load(Sources sources) throws IOException {
        Tool tool = new Tool();
        ToolMessages messages = new ToolMessages();
        tool.removeListeners();
        tool.addListener(messages);
        GrammarRootAST lexerAst = readGrammar(tool, sources.lexer(),
                sources.lexerFile());
        messages.check();
        if (lexerAst.grammarType != ANTLRParser.LEXER) {
            throw new IOException("ElogLexer.g4 must contain a lexer grammar.");
        }
        LexerGrammar lexer = new LexerGrammar(tool, lexerAst);
        lexer.fileName = lexerAst.fileName;
        tool.process(lexer, false);
        messages.check();

        GrammarRootAST parserAst = readGrammar(tool, sources.parser(),
                sources.parserFile());
        messages.check();
        if (parserAst.grammarType != ANTLRParser.PARSER) {
            throw new IOException("ElogParser.g4 must contain a parser grammar.");
        }
        Grammar parser = new MemoryParserGrammar(tool, parserAst);
        parser.fileName = parserAst.fileName;
        if (!lexer.name.equals(parser.getOptionString("tokenVocab"))) {
            throw new IOException("The parser's tokenVocab must be " + lexer.name + ".");
        }
        parser.importVocab(lexer);
        tool.process(parser, false);
        messages.check();
        if (parser.getRule("document") == null) {
            throw new IOException("The parser grammar needs a document entry rule.");
        }
        log.debug("Loaded interpreted Elog grammar: {} lexer rules, {} parser rules",
                lexer.rules.size(), parser.rules.size());
        return new ElogGrammar(lexer, parser);
    }

    private static GrammarRootAST readGrammar(Tool tool, String text, Path path) throws IOException {
        GrammarRootAST ast = tool.parseGrammarFromString(text);
        if (ast == null || ast.hasErrors) {
            throw new IOException("Cannot read grammar syntax in " + path.getFileName());
        }
        ast.fileName = path.toString();
        checkDeclarative(ast);
        return ast;
    }

    private static void checkDeclarative(GrammarAST node) throws IOException {
        int type = node.getType();
        if (type == ANTLRParser.ACTION || type == ANTLRParser.SEMPRED) {
            throw new IOException("Reloadable grammars cannot contain embedded actions or semantic predicates"
                    + " (grammar line " + node.getLine() + ").");
        }
        if (type == ANTLRParser.IMPORT) {
            throw new IOException("Keep the reloadable grammar in the configured lexer and parser files;"
                    + " additional grammar imports are not loaded.");
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            checkDeclarative((GrammarAST) node.getChild(i));
        }
    }

    /** The vocabulary has already been supplied from the in-memory lexer. */
    private static final class MemoryParserGrammar extends Grammar {
        MemoryParserGrammar(Tool tool, GrammarRootAST ast) {
            super(tool, ast);
        }

        @Override
        public void importTokensFromTokensFile() {
            // There is deliberately no generated .tokens file.
        }
    }

    public Analysis analyze(String source) {
        int[] offsets = utf16Offsets(source);
        List<Issue> issues = new ArrayList<>();
        SourceErrors errors = new SourceErrors(offsets, issues);
        LexerInterpreter lexer = lexerGrammar.createLexerInterpreter(CharStreams.fromString(source));
        lexer.removeErrorListeners();
        lexer.addErrorListener(errors);
        CommonTokenStream stream = new CommonTokenStream(lexer);
        stream.fill();

        List<Span> spans = new ArrayList<>();
        List<Range> ranges = new ArrayList<>();
        Map<Integer, Integer> pairs = new HashMap<>();
        Deque<Span> brackets = new ArrayDeque<>();
        Vocabulary vocabulary = lexer.getVocabulary();
        for (Token token : stream.getTokens()) {
            if (token.getType() == Token.EOF) continue;
            String name = vocabulary.getSymbolicName(token.getType());
            if (name == null) name = vocabulary.getDisplayName(token.getType());
            Span span = new Span(offset(offsets, token.getStartIndex()),
                    offset(offsets, token.getStopIndex() + 1), name);
            spans.add(span);
            if (!name.startsWith("WHITESPACE")) ranges.add(new Range(span.start(), span.end()));
            if (name.startsWith("BRACKET_")) {
                if (name.endsWith("_OPEN")) {
                    brackets.push(span);
                } else if (name.endsWith("_CLOSE") && !brackets.isEmpty()) {
                    Span opening = brackets.pop();
                    String expected = opening.name().substring(0, opening.name().length() - 5) + "_CLOSE";
                    if (expected.equals(name)) {
                        pairs.put(opening.start(), span.start());
                        pairs.put(span.start(), opening.start());
                        ranges.add(new Range(opening.start(), span.end()));
                    } else {
                        brackets.clear();
                    }
                }
            }
            if (name.startsWith("ERROR_")) {
                issues.add(new Issue(span.start(), span.end(), "Unrecognized character"));
            }
            if (name.equals("COMMENT_BLOCK") && !token.getText().endsWith("*/")) {
                issues.add(new Issue(span.start(), span.end(), "Unclosed block comment"));
            }
            if (name.startsWith("STRING_") && !hasClosingQuote(token.getText())) {
                issues.add(new Issue(span.start(), span.end(), "Unclosed quoted literal"));
            }
        }

        stream.seek(0);
        ParserInterpreter parser = parserGrammar.createParserInterpreter(stream);
        parser.removeErrorListeners();
        parser.addErrorListener(errors);
        ParseTree tree = parser.parse(entryRule);
        collectRanges(tree, offsets, ranges);
        log.trace("Analyzed {} characters: {} tokens, {} syntax issues",
                source.length(), spans.size(), issues.size());
        return new Analysis(source, List.copyOf(spans), List.copyOf(ranges),
                Map.copyOf(pairs), List.copyOf(issues));
    }

    private static boolean hasClosingQuote(String text) {
        if (text.length() < 2 || text.charAt(0) != text.charAt(text.length() - 1)) return false;
        int slashes = 0;
        for (int i = text.length() - 2; i >= 0 && text.charAt(i) == '\\'; i--) slashes++;
        return slashes % 2 == 0;
    }

    private static void collectRanges(ParseTree tree, int[] offsets, List<Range> ranges) {
        Deque<ParseTree> pending = new ArrayDeque<>();
        pending.push(tree);
        while (!pending.isEmpty()) {
            ParseTree current = pending.pop();
            if (current instanceof ParserRuleContext context
                    && context.getStart() != null && context.getStop() != null) {
                int start = offset(offsets, context.getStart().getStartIndex());
                int end = offset(offsets, context.getStop().getStopIndex() + 1);
                if (end > start) ranges.add(new Range(start, end));
            }
            for (int i = 0; i < current.getChildCount(); i++) pending.push(current.getChild(i));
        }
    }

    private static int[] utf16Offsets(String text) {
        int[] offsets = new int[text.codePointCount(0, text.length()) + 1];
        int index = 0;
        for (int pos = 0; pos < text.length();) {
            offsets[index++] = pos;
            pos += Character.charCount(text.codePointAt(pos));
        }
        offsets[index] = text.length();
        return offsets;
    }

    private static int offset(int[] offsets, int codePointOffset) {
        return offsets[Math.max(0, Math.min(codePointOffset, offsets.length - 1))];
    }

    private static final class SourceErrors extends BaseErrorListener {
        private final int[] offsets;
        private final List<Issue> issues;

        SourceErrors(int[] offsets, List<Issue> issues) {
            this.offsets = offsets;
            this.issues = issues;
        }

        @Override
        public void syntaxError(Recognizer<?, ?> recognizer, Object offendingSymbol,
                                int line, int column, String message, RecognitionException error) {
            if (issues.size() >= 100) return;
            int start = offendingSymbol instanceof Token token ? token.getStartIndex()
                    : recognizer.getInputStream().index();
            int stop = offendingSymbol instanceof Token token ? token.getStopIndex() + 1 : start + 1;
            issues.add(new Issue(offset(offsets, start), offset(offsets, stop),
                    "Line " + line + ", column " + (column + 1) + ": " + message));
        }
    }

    private static final class ToolMessages implements ANTLRToolListener {
        private final List<String> errors = new ArrayList<>();

        @Override
        public void info(String message) {
            log.debug("ANTLR: {}", message);
        }

        @Override
        public void warning(ANTLRMessage message) {
            log.warn("ANTLR grammar: {}", message);
        }

        @Override
        public void error(ANTLRMessage message) {
            errors.add(message.fileName + ":" + message.line + ":" + (message.charPosition + 1)
                    + " " + message.getMessageTemplate(false).render());
        }

        void check() throws IOException {
            if (!errors.isEmpty()) throw new IOException(String.join("\n", errors));
        }
    }
}
