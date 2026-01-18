package com.sodol.japp.renderers;

import com.github.javaparser.JavaToken;
import com.github.javaparser.ParseResult;
import com.github.javaparser.Range;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.JavaParser;
import com.sodol.japp.core.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Java source code renderer with syntax highlighting.
 *
 * Uses JavaParser's lexer to tokenize and apply IntelliJ-style colors:
 * - Keywords: dark blue
 * - String/char literals: green
 * - Number literals: blue
 * - Comments: gray
 * - Annotations: olive
 * - Identifiers: black (default)
 */
public class JavaRenderer extends TextRenderer {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // IntelliJ Light theme colors
    private Color keywordColor;      // dark blue
    private Color stringColor;       // green
    private Color numberColor;       // blue
    private Color commentColor;      // gray
    private Color annotationColor;   // olive/yellow

    private final StyledText contentWidget;

    public JavaRenderer(Composite parent, App app) {
        super(parent, app);

        // Get access to the content StyledText from parent
        // TextRenderer creates: gutter (index 0) and content (index 1)
        contentWidget = (StyledText) getChildren()[1];

        // Initialize colors
        keywordColor = new Color(getDisplay(), 0, 0, 128);       // dark blue
        stringColor = new Color(getDisplay(), 0, 128, 0);        // green
        numberColor = new Color(getDisplay(), 0, 0, 255);        // blue
        commentColor = new Color(getDisplay(), 128, 128, 128);   // gray
        annotationColor = new Color(getDisplay(), 128, 128, 0);  // olive

        // Dispose colors when widget is disposed
        addDisposeListener(e -> {
            disposeColor(keywordColor);
            disposeColor(stringColor);
            disposeColor(numberColor);
            disposeColor(commentColor);
            disposeColor(annotationColor);
        });

        log.trace("JavaRenderer created");
    }

    private void disposeColor(Color color) {
        if (color != null && !color.isDisposed()) {
            color.dispose();
        }
    }

    @Override
    public void setText(String text) {
        super.setText(text);
        applyJavaSyntaxHighlighting(text);
    }

    private void applyJavaSyntaxHighlighting(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }

        try {
            List<StyleRange> styles = tokenizeAndStyle(text);
            if (!styles.isEmpty()) {
                contentWidget.setStyleRanges(styles.toArray(new StyleRange[0]));
            }
            log.trace("Applied {} style ranges", styles.size());
        } catch (Exception e) {
            log.warn("Failed to apply Java syntax highlighting: {}", e.getMessage());
            // Fallback: display without highlighting (already done by super.setText)
        }
    }

    private List<StyleRange> tokenizeAndStyle(String text) {
        List<StyleRange> styles = new ArrayList<>();

        // Use JavaParser to tokenize
        JavaParser parser = new JavaParser();
        ParseResult<CompilationUnit> result = parser.parse(text);

        // Get tokens even if parsing failed (lexer still works)
        Optional<JavaToken> firstToken = result.getResult()
            .flatMap(cu -> cu.getTokenRange())
            .map(range -> range.getBegin());

        if (firstToken.isEmpty()) {
            // Try to get tokens from failed parse
            if (result.getProblems().isEmpty()) {
                log.trace("No tokens found in parsed result");
                return styles;
            }
            // If we have problems but no tokens, fall back to no highlighting
            log.trace("Parse had problems, no token range available");
            return styles;
        }

        // Walk through all tokens
        JavaToken token = firstToken.get();
        while (token != null) {
            StyleRange range = createStyleForToken(token);
            if (range != null) {
                styles.add(range);
            }

            Optional<JavaToken> next = token.getNextToken();
            token = next.orElse(null);
        }

        return styles;
    }

    private StyleRange createStyleForToken(JavaToken token) {
        Color color = getColorForToken(token);
        if (color == null) {
            return null; // Use default color (black)
        }

        // Get token position
        Optional<Range> rangeOpt = token.getRange();
        if (rangeOpt.isEmpty()) {
            return null;
        }

        Range range = rangeOpt.get();

        // JavaParser uses 1-based line/column, we need 0-based offset
        // We need to calculate the absolute offset in the text
        int start = calculateOffset(range.begin.line, range.begin.column);
        int length = token.getText().length();

        if (start < 0) {
            return null;
        }

        StyleRange style = new StyleRange();
        style.start = start;
        style.length = length;
        style.foreground = color;

        // Make keywords bold
        if (color == keywordColor) {
            style.fontStyle = SWT.BOLD;
        }

        return style;
    }

    // Cache for line start offsets (rebuilt on setText)
    private int[] lineStartOffsets;
    private String currentText;

    private int calculateOffset(int line, int column) {
        // Build line offset cache if needed
        if (lineStartOffsets == null || !contentWidget.getText().equals(currentText)) {
            buildLineOffsetCache();
        }

        // line is 1-based, column is 1-based
        int lineIndex = line - 1;
        if (lineIndex < 0 || lineIndex >= lineStartOffsets.length) {
            return -1;
        }

        return lineStartOffsets[lineIndex] + (column - 1);
    }

    private void buildLineOffsetCache() {
        currentText = contentWidget.getText();
        List<Integer> offsets = new ArrayList<>();
        offsets.add(0); // First line starts at 0

        for (int i = 0; i < currentText.length(); i++) {
            if (currentText.charAt(i) == '\n') {
                offsets.add(i + 1);
            }
        }

        lineStartOffsets = offsets.stream().mapToInt(Integer::intValue).toArray();
    }

    private Color getColorForToken(JavaToken token) {
        JavaToken.Kind kind = JavaToken.Kind.valueOf(token.getKind());

        // Check for keywords
        if (isKeyword(kind)) {
            return keywordColor;
        }

        // Check for string/char literals
        if (isStringLiteral(kind)) {
            return stringColor;
        }

        // Check for number literals
        if (isNumberLiteral(kind)) {
            return numberColor;
        }

        // Check for comments
        if (isComment(kind)) {
            return commentColor;
        }

        // Check for annotations (@ symbol)
        if (kind == JavaToken.Kind.AT) {
            return annotationColor;
        }

        // Check if this is an identifier right after @
        if (kind == JavaToken.Kind.IDENTIFIER) {
            Optional<JavaToken> prev = token.getPreviousToken();
            if (prev.isPresent()) {
                JavaToken.Kind prevKind = JavaToken.Kind.valueOf(prev.get().getKind());
                if (prevKind == JavaToken.Kind.AT) {
                    return annotationColor;
                }
            }
        }

        return null; // Default color
    }

    private boolean isKeyword(JavaToken.Kind kind) {
        return switch (kind) {
            case ABSTRACT, ASSERT, BOOLEAN, BREAK, BYTE, CASE, CATCH, CHAR,
                 CLASS, CONST, CONTINUE, _DEFAULT, DO, DOUBLE, ELSE, ENUM,
                 EXTENDS, FINAL, FINALLY, FLOAT, FOR, GOTO, IF, IMPLEMENTS,
                 IMPORT, INSTANCEOF, INT, INTERFACE, LONG, NATIVE, NEW,
                 PACKAGE, PRIVATE, PROTECTED, PUBLIC, RETURN, SHORT, STATIC,
                 STRICTFP, SUPER, SWITCH, SYNCHRONIZED, THIS, THROW, THROWS,
                 TRANSIENT, TRY, VOID, VOLATILE, WHILE,
                 // Java 9+ module keywords
                 REQUIRES, TO, WITH, OPEN, OPENS, USES, MODULE, EXPORTS, PROVIDES,
                 TRANSITIVE,
                 // Java 14+
                 YIELD, RECORD,
                 // Java 15+
                 SEALED, NON_SEALED, PERMITS,
                 // Literals that look like keywords
                 TRUE, FALSE, NULL -> true;
            default -> false;
        };
    }

    private boolean isStringLiteral(JavaToken.Kind kind) {
        return switch (kind) {
            case STRING_LITERAL, CHARACTER_LITERAL, TEXT_BLOCK_LITERAL -> true;
            default -> false;
        };
    }

    private boolean isNumberLiteral(JavaToken.Kind kind) {
        return switch (kind) {
            case INTEGER_LITERAL, LONG_LITERAL, FLOATING_POINT_LITERAL -> true;
            default -> false;
        };
    }

    private boolean isComment(JavaToken.Kind kind) {
        return switch (kind) {
            case SINGLE_LINE_COMMENT, MULTI_LINE_COMMENT, JAVADOC_COMMENT -> true;
            default -> false;
        };
    }
}
