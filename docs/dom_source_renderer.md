# DOM Source Renderer Specification

## Table of Contents

1. [Overview](#1-overview)
2. [Architecture](#2-architecture)
3. [Formatted Document Model](#3-formatted-document-model)
   - 3.1 [Line Structure](#31-line-structure)
   - 3.2 [Styled Run](#32-styled-run)
   - 3.3 [Element Mapping](#33-element-mapping)
4. [Formatting Rules](#4-formatting-rules)
   - 4.1 [General Structure](#41-general-structure)
   - 4.2 [Opening Tag](#42-opening-tag)
   - 4.3 [Text Content](#43-text-content)
   - 4.4 [Closing Tag](#44-closing-tag)
   - 4.5 [Indentation](#45-indentation)
   - 4.6 [Void Elements](#46-void-elements)
5. [Syntax Highlighting](#5-syntax-highlighting)
6. [Change Processing](#6-change-processing)
   - 6.1 [Integration with DOMBatchTree](#61-integration-with-dombatchtree)
   - 6.2 [Create Element](#62-create-element)
   - 6.3 [Remove Element](#63-remove-element)
   - 6.4 [Set Attribute](#64-set-attribute)
   - 6.5 [Remove Attribute](#65-remove-attribute)
   - 6.6 [Set Text Content](#66-set-text-content)
   - 6.7 [Line Shifting](#67-line-shifting)
7. [Rendering](#7-rendering)
   - 7.1 [Paint Loop](#71-paint-loop)
   - 7.2 [Line Numbers](#72-line-numbers)
   - 7.3 [Character Metrics](#73-character-metrics)
8. [Scrolling](#8-scrolling)
   - 8.1 [Vertical Scroll](#81-vertical-scroll)
   - 8.2 [Horizontal Scroll](#82-horizontal-scroll)
   - 8.3 [Scroll State](#83-scroll-state)
9. [Caret Synchronization](#9-caret-synchronization)
   - 9.1 [WebView to Source](#91-webview-to-source)
   - 9.2 [Position Representation](#92-position-representation)
   - 9.3 [Visual Indication](#93-visual-indication)
   - 9.4 [Future: Selection Ranges](#94-future-selection-ranges)
10. [Performance Considerations](#10-performance-considerations)
11. [Public Interface](#11-public-interface)
12. [Implementation Notes](#12-implementation-notes)

---

## 1. Overview

The DOM Source Renderer is a read-only SWT control that displays the HTML source code of a DOMBatchTree. It maintains a formatted representation of the tree that updates incrementally as the tree changes.

Key characteristics:
- Real-time sync with DOMBatchTree
- Syntax highlighting
- Line numbers
- Caret position sync with WebView
- Efficient incremental updates

## 2. Architecture

```
DOMBatchTree ──changes──> DOMSourceRenderer
                              │
                              ├── FormattedDocument (cached representation)
                              │       ├── List<Line>
                              │       └── Map<elementId, LineRange>
                              │
                              └── SWT Canvas (paint from cache)
```

Flow:
1. Tree mutates, records changes
2. Before flush, renderer receives change list
3. Renderer updates FormattedDocument incrementally
4. Paint event reads FormattedDocument, draws to screen

The renderer never regenerates the entire document. It updates only what changed.

## 3. Formatted Document Model

### 3.1 Line Structure

```java
public class Line {
    private List<StyledRun> runs;
    private int indentLevel;
    private String elementId;      // which element owns this line
    private LineType type;         // OPEN_TAG, CONTENT, CLOSE_TAG
}

public enum LineType {
    OPEN_TAG,
    CONTENT,
    CLOSE_TAG
}
```

Each line belongs to exactly one element. This enables precise mapping.

### 3.2 Styled Run

```java
public class StyledRun {
    private String text;
    private Style style;          // color, font style
}
```

A line is composed of multiple runs. Each run has uniform styling.

Example line for `<div id="ch1" class="chapter">`:
```
Run 1: "<div"       style: TAG
Run 2: " id="       style: ATTR_NAME
Run 3: "\"ch1\""    style: ATTR_VALUE
Run 4: " class="    style: ATTR_NAME
Run 5: "\"chapter\"" style: ATTR_VALUE
Run 6: ">"          style: TAG
```

### 3.3 Element Mapping

```java
public class LineRange {
    private int startLine;    // inclusive
    private int endLine;      // inclusive
}

Map<String, LineRange> elementToLines;
```

For any element ID, instantly find which lines represent it.

Nested elements: parent's range includes children's ranges.

```
Element ch1 (div):    lines 0-6
Element t1 (h1):      lines 1-3
Element p1 (p):       lines 4-5
```

## 4. Formatting Rules

### 4.1 General Structure

Strict line-per-element formatting. Every element produces:
- One line for opening tag
- One or more lines for content (text or children)
- One line for closing tag

No exceptions. No inline collapsing. Predictable structure.

### 4.2 Opening Tag

Format:
```
<tagName attr1="value1" attr2="value2">
```

All attributes on same line. No wrapping. Long lines scroll horizontally.

Special case: no attributes:
```
<tagName>
```

### 4.3 Text Content

Text content on own line, indented one level deeper than parent.

```html
<p id="p1">
    Some text here.
</p>
```

Multiple text nodes (if supported): each on own line.

Empty text: no content line generated.

### 4.4 Closing Tag

Format:
```
</tagName>
```

Same indentation as opening tag.

### 4.5 Indentation

Fixed indent unit: 4 spaces (configurable).

Indent level = nesting depth from root.

```html
<html>                          // level 0
    <body>                      // level 1
        <div id="editor">       // level 2
            <h1>                // level 3
                Title           // level 4
            </h1>               // level 3
        </div>                  // level 2
    </body>                     // level 1
</html>                         // level 0
```

### 4.6 Void Elements

Elements like `<br>`, `<hr>`, `<img>` have no closing tag.

Format:
```
<br>
```

Single line, no content, no closing tag.

## 5. Syntax Highlighting

Style definitions:

| Style | Applies To | Example Color |
|-------|-----------|---------------|
| TAG | Tag brackets and name | Blue |
| ATTR_NAME | Attribute name and `=` | Purple |
| ATTR_VALUE | Quoted attribute value | Green |
| TEXT | Text content | Black |
| LINE_NUMBER | Line number gutter | Gray |

Styles are configurable. Light/dark theme support possible.

```java
public class SyntaxStyles {
    private Color tagColor;
    private Color attrNameColor;
    private Color attrValueColor;
    private Color textColor;
    private Color lineNumberColor;
    private Color backgroundColor;
    private Font font;              // monospace
}
```

## 6. Change Processing

### 6.1 Integration with DOMBatchTree

The renderer receives the same change log that the tree uses for JS generation.

```java
public void applyChanges(List<DOMChange> changes) {
    for (DOMChange change : changes) {
        switch (change.getType()) {
            case CREATE: handleCreate(change); break;
            case REMOVE: handleRemove(change); break;
            case SET_ATTRIBUTE: handleSetAttribute(change); break;
            case REMOVE_ATTRIBUTE: handleRemoveAttribute(change); break;
            case SET_TEXT: handleSetText(change); break;
        }
    }
    redraw();
}
```

### 6.2 Create Element

When element is created (added to tree):

1. Determine parent element
2. Find insertion point in line list (after parent's open tag, or after previous sibling's close tag)
3. Generate lines for new element (open, content, close)
4. Insert lines at position
5. Update element mapping for new element
6. Shift line numbers for all subsequent elements

### 6.3 Remove Element

When element is removed:

1. Look up element's line range
2. Delete those lines
3. Remove from element mapping
4. Shift line numbers for all subsequent elements

### 6.4 Set Attribute

When attribute changes:

1. Look up element's line range
2. Find the OPEN_TAG line
3. Regenerate that single line with new attributes
4. Replace in place (no shifting)

### 6.5 Remove Attribute

Same as set attribute - regenerate opening tag line.

### 6.6 Set Text Content

When text changes:

1. Look up element's line range
2. Find the CONTENT line(s) within range
3. Regenerate content line(s)
4. Replace in place if same number of lines
5. Insert/delete and shift if line count changes

### 6.7 Line Shifting

When lines are inserted or deleted, all subsequent line numbers change.

Update process:
```java
void shiftLines(int fromLine, int delta) {
    for (LineRange range : elementToLines.values()) {
        if (range.startLine >= fromLine) {
            range.startLine += delta;
            range.endLine += delta;
        } else if (range.endLine >= fromLine) {
            range.endLine += delta;
        }
    }
}
```

For N elements, this is O(N). Acceptable for typical document sizes.

## 7. Rendering

### 7.1 Paint Loop

```java
void paint(GC gc) {
    int firstVisibleLine = scrollY / lineHeight;
    int lastVisibleLine = (scrollY + viewportHeight) / lineHeight;
    
    for (int i = firstVisibleLine; i <= lastVisibleLine; i++) {
        if (i >= lines.size()) break;
        
        int y = i * lineHeight - scrollY;
        
        drawLineNumber(gc, i, y);
        drawLine(gc, lines.get(i), y);
    }
    
    drawCaret(gc);
}

void drawLine(GC gc, Line line, int y) {
    int x = gutterWidth + (line.indentLevel * indentWidth) - scrollX;
    
    for (StyledRun run : line.runs) {
        gc.setForeground(run.style.color);
        gc.setFont(run.style.font);
        gc.drawText(run.text, x, y, true);
        x += gc.textExtent(run.text).x;
    }
}
```

Only visible lines are drawn. Typically 30-100 lines depending on viewport.

### 7.2 Line Numbers

Fixed-width gutter on left side.

```java
void drawLineNumber(GC gc, int lineIndex, int y) {
    String num = String.valueOf(lineIndex + 1);
    gc.setForeground(lineNumberColor);
    gc.drawText(num, gutterWidth - gc.textExtent(num).x - GUTTER_PADDING, y);
}
```

Gutter width: calculated from max line number digits. Recalculated when document size changes significantly.

### 7.3 Character Metrics

Monospace font required. All characters same width.

```java
int charWidth;    // computed once from font
int lineHeight;   // computed once from font

void computeMetrics(GC gc) {
    gc.setFont(font);
    charWidth = gc.textExtent("M").x;
    lineHeight = gc.textExtent("M").y + LINE_SPACING;
}
```

This enables direct calculation: character N is at x = N * charWidth.

## 8. Scrolling

### 8.1 Vertical Scroll

Total height = lineCount * lineHeight

Viewport height = control height

Scroll range = totalHeight - viewportHeight

```java
void setupVerticalScroll() {
    ScrollBar vbar = getVerticalBar();
    vbar.setMaximum(lines.size() * lineHeight);
    vbar.setThumb(viewportHeight);
    vbar.setIncrement(lineHeight);
    vbar.setPageIncrement(viewportHeight);
}
```

Mouse wheel: scroll by N lines.

### 8.2 Horizontal Scroll

Total width = max line width (in pixels)

Need to track longest line:
```java
int maxLineWidth;

void updateMaxWidth() {
    maxLineWidth = 0;
    for (Line line : lines) {
        int width = calculateLineWidth(line);
        if (width > maxLineWidth) {
            maxLineWidth = width;
        }
    }
}
```

Or: compute lazily, track during line changes only.

### 8.3 Scroll State

```java
int scrollX;    // horizontal offset in pixels
int scrollY;    // vertical offset in pixels
```

Updated by scroll bar events:
```java
vbar.addListener(SWT.Selection, e -> {
    scrollY = vbar.getSelection();
    redraw();
});
```

## 9. Caret Synchronization

The renderer shows where the WebView's caret is positioned in the source.

### 9.1 WebView to Source

WebView reports caret position as:
```java
public class CaretPosition {
    String elementId;     // element containing caret
    int offset;           // character offset within element's text
}
```

Mapping to source position:

1. Look up elementId → LineRange
2. Find CONTENT line within that range
3. Within content line, find text run
4. offset maps directly to character position in that run

```java
SourcePosition mapCaretToSource(CaretPosition caret) {
    LineRange range = elementToLines.get(caret.elementId);
    
    for (int i = range.startLine; i <= range.endLine; i++) {
        Line line = lines.get(i);
        if (line.type == LineType.CONTENT) {
            // caret.offset is position within text
            int column = indentChars + caret.offset;
            return new SourcePosition(i, column);
        }
    }
    
    // fallback: opening tag line, after >
    return new SourcePosition(range.startLine, lines.get(range.startLine).length() - 1);
}
```

### 9.2 Position Representation

```java
public class SourcePosition {
    int line;       // 0-based line index
    int column;     // 0-based character index within line
}
```

### 9.3 Visual Indication

Draw caret as vertical line or highlight the character position.

```java
void drawCaret(GC gc) {
    if (caretPosition == null) return;
    
    int y = caretPosition.line * lineHeight - scrollY;
    int x = gutterWidth + caretPosition.column * charWidth - scrollX;
    
    gc.setForeground(caretColor);
    gc.drawLine(x, y, x, y + lineHeight);
}
```

Auto-scroll to keep caret visible:
```java
void ensureCaretVisible() {
    int caretY = caretPosition.line * lineHeight;
    
    if (caretY < scrollY) {
        scrollY = caretY;
    } else if (caretY + lineHeight > scrollY + viewportHeight) {
        scrollY = caretY + lineHeight - viewportHeight;
    }
    
    // similar for horizontal
}
```

### 9.4 Future: Selection Ranges

When implementing selection sync:

```java
public class SourceRange {
    SourcePosition start;
    SourcePosition end;
}
```

WebView reports:
```java
public class SelectionRange {
    String startElementId;
    int startOffset;
    String endElementId;
    int endOffset;
}
```

Drawing selection: highlight background between start and end positions. Handle multi-line selections.

Data structures already support this - Line and StyledRun don't need changes. Just add selection rendering logic.

## 10. Performance Considerations

**Memory** (10,000 elements, ~40,000 lines):
- ~100 bytes per Line (object overhead, list, refs)
- ~50 bytes per StyledRun
- ~5 runs per line average
- Total: ~20MB

Acceptable for desktop application.

**Update costs**:

| Operation | Cost |
|-----------|------|
| Attribute change | O(1) - regenerate one line |
| Text change | O(1) - regenerate one line |
| Add element | O(N) for line shifting |
| Remove element | O(N) for line shifting |

For typical editing (mostly attribute and text changes): O(1) updates.

For structural changes: O(N) but N is number of elements, and shifting is simple integer arithmetic. 10,000 shifts < 1ms.

**Paint**: Only visible lines (~50-100). < 1ms per frame.

**Scrolling**: Immediate, no computation needed. Just change scrollY and redraw.

## 11. Public Interface

```java
public class DOMSourceRenderer extends Canvas {
    
    /**
     * Constructor. Creates the SWT control.
     */
    public DOMSourceRenderer(Composite parent, int style);
    
    /**
     * Sets the tree and performs initial full formatting.
     */
    public void setTree(DOMBatchTree tree);
    
    /**
     * Apply incremental changes from tree's change log.
     * Call this after tree mutations, before flush.
     */
    public void applyChanges(List<DOMChange> changes);
    
    /**
     * Update caret position to match WebView.
     */
    public void setCaretPosition(String elementId, int offset);
    
    /**
     * Clear caret indication.
     */
    public void clearCaret();
    
    /**
     * Scroll to show specified element.
     */
    public void scrollToElement(String elementId);
    
    /**
     * Set syntax highlighting colors.
     */
    public void setStyles(SyntaxStyles styles);
    
    /**
     * Set indent size (default 4 spaces).
     */
    public void setIndentSize(int spaces);
}
```

## 12. Implementation Notes

- Java language level 11
- SWT Canvas with SWT.V_SCROLL | SWT.H_SCROLL | SWT.DOUBLE_BUFFERED
- Monospace font required (e.g., Consolas, Source Code Pro)
- Use GC.drawText with transparent flag for performance
- Cache Color and Font objects, dispose on control dispose
- Handle resize events: recalculate viewport, update scroll bars
- Consider SWT.NO_BACKGROUND to reduce flicker
