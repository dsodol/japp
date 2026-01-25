# DSHTML Editor: Block Architecture Design Document

## 1. Introduction

This document describes the evolution of the DSHTML Editor from a proof-of-concept renderer to a structured document editor with a proper block-based architecture.

The DSHTML Editor is part of the japp framework. It renders a subset of HTML/XHTML (called DSHTML) using a custom pipeline that parses HTML, normalizes the DOM, extracts a document model, computes layout, and renders to a canvas.

---

## 2. Current State

### 2.1 What Exists

The POC implements a split-view editor frame (`DshtmlEditorPoc_Frame`) with:

- **Left pane**: `DshtmlCanvas` — renders the document
- **Right pane**: Tabbed view showing pipeline stages (Input, HTML, DOM, Normalized, Document, Lines)

### 2.2 Current Pipeline

```
Input String (MD or HTML)
       ↓
MarkdownConverter.convert() [if MD]
       ↓
HTML String
       ↓
Jsoup.parse()
       ↓
Raw Jsoup DOM
       ↓
DshtmlNormalizer.normalize()
  - strong → b, em → i
  - wrap naked text in textRun
  - merge adjacent spans
       ↓
Normalized Jsoup DOM
       ↓
DshtmlParser.extractDocument()
  - parse CSS from <style>
  - walk DOM, extract blocks
       ↓
Document (our model)
       ↓
LayoutEngine.layoutDocument()
       ↓
List<Line> (positioned characters)
       ↓
DshtmlCanvas renders lines
```

### 2.3 Current Data Model

**Document.java:**
```java
public class Document {
    public final Map<String, FontProps> styles;  // CSS selector → font
    public final List<Block> blocks;             // flat list!
}
```

**Block.java:**
```java
public class Block {
    public enum Type { H1, H2, H3, P }
    public final Type type;
    public final List<TextRun> runs;
}
```

**TextRun.java:**
```java
public class TextRun {
    public final String text;
    public final boolean bold;
    public final boolean italic;
    public final FontProps resolvedFont;
}
```

### 2.4 Problems with Current Model

1. **Flat structure**: `Document` has a flat `List<Block>`. Nesting is lost during parsing. A `<div>` containing `<p>` elements becomes just `[P, P, P]`.

2. **No tree**: HTML is a tree. Our model flattens it. This prevents proper block visualization and future editing.

3. **TextRun is limiting**: Inline elements (textRun, b, i) are collapsed into TextRun with boolean flags. No extensibility, no tree structure for inline content.

4. **Blocks can't render themselves**: Layout and rendering are external. Blocks are passive data. Adding new block types requires modifying LayoutEngine and DshtmlCanvas.

5. **No block visualization**: Cannot draw borders/titles around blocks because we don't track block boundaries after layout.

---

## 3. Goals

### 3.1 Block Tree Architecture

Replace the flat model with a proper tree where:

- Every element is a **Block** (class hierarchy, not enum)
- Blocks form a tree (parent/children relationships)
- Nesting is preserved from the HTML source
- Each Block subclass handles its own layout and rendering

### 3.2 Two Categories of Blocks

**Structural blocks** are block-level containers:
- `DocumentBlock` — root of the tree
- `DivBlock` — generic container
- `ParagraphBlock` — paragraph
- `HeadingBlock` — h1-h6 (with level field)
- `BlockquoteBlock` — quoted content

Structural blocks:
- Contain children (other blocks)
- Stack vertically
- Don't hold text directly

**Text blocks** are inline-level elements:
- `SpanBlock` — basic text container
- `BoldBlock` — bold text (`<b>`)
- `ItalicBlock` — italic text (`<i>`)
- `LinkBlock` — hyperlink (`<a>`)
- `LineBreakBlock` — forced line break (`<br>`)

Text blocks:
- Contain text content, or nested text blocks
- Flow horizontally with word wrap
- `LineBreakBlock` is special: empty, forces line break

### 3.3 Block Visualization

Optional feature (checkbox in toolbar): "Show block borders"

When enabled:
- Structural blocks render with a light border rectangle
- Small label shows block type ("P", "H1", "DIV")
- Nested blocks are visually contained within parent borders

This is not just for debugging — it's a core rendering mode for structured editing.

### 3.4 Self-Rendering Blocks

Each Block subclass is responsible for:
- **layout()**: compute its size and position, layout children
- **render()**: draw itself to the canvas

This makes the system extensible. Adding a new block type = adding a new class. No need to modify central layout/render code.

### 3.5 Future: Editing

The block tree architecture enables future editing capabilities:
- Cursor/selection lives in the block tree
- Typing modifies text in TextBlocks
- Enter key splits blocks or creates new ones
- Undo/redo operates on block tree changes

This document does not design editing, but the architecture should not prevent it.

---

## 4. Block Class Hierarchy

### 4.1 Package Structure

All block classes live in one flat package (for now):

```
com.sodol.japp.subapps.poc.dshtml_editor.blocks
```

### 4.2 Class Hierarchy

```
Block (abstract)
├── StructuralBlock (abstract)
│   ├── DocumentBlock
│   ├── DivBlock
│   ├── ParagraphBlock
│   ├── HeadingBlock
│   └── BlockquoteBlock
└── TextBlock (abstract)
    ├── SpanBlock
    ├── BoldBlock
    ├── ItalicBlock
    ├── LinkBlock
    └── LineBreakBlock
```

### 4.3 Block Base Class

```java
public abstract class Block {
    // === Identity ===
    protected String id;           // unique ID for selection/undo (future)

    // === Tree structure ===
    protected Block parent;
    protected List<Block> children = new ArrayList<>();

    // === Layout data (computed) ===
    protected int x, y;            // position relative to parent
    protected int width, height;   // computed size

    // === Abstract methods ===

    /**
     * Compute layout for this block and its children.
     * Fills in x, y, width, height.
     */
    public abstract void layout(LayoutContext ctx);

    /**
     * Render this block and its children.
     */
    public abstract void render(RenderContext ctx);

    // === Tree navigation ===

    public Block getParent() { return parent; }
    public List<Block> getChildren() { return children; }
    public void addChild(Block child) {
        children.add(child);
        child.parent = this;
    }

    // === Queries ===

    public abstract boolean isStructural();
    public boolean isText() { return !isStructural(); }
}
```

### 4.4 StructuralBlock

```java
public abstract class StructuralBlock extends Block {

    @Override
    public boolean isStructural() { return true; }

    @Override
    public void layout(LayoutContext ctx) {
        int childY = 0;
        for (Block child : children) {
            child.x = 0;
            child.y = childY;
            child.layout(ctx);
            childY += child.height + getSpacingAfter(child);
        }
        this.width = ctx.availableWidth;
        this.height = childY;
    }

    @Override
    public void render(RenderContext ctx) {
        if (ctx.showBlockBorders) {
            ctx.drawBlockBorder(this);
        }
        for (Block child : children) {
            child.render(ctx.translated(child.x, child.y));
        }
    }

    protected int getSpacingAfter(Block child) {
        return 0;  // subclasses override
    }

    public abstract String getLabel();  // "P", "H1", "DIV" for border display
}
```

### 4.5 TextBlock

```java
public abstract class TextBlock extends Block {
    protected String text;           // text content (null for containers like BoldBlock)
    protected FontProps font;        // resolved font
    protected List<Line> lines;      // computed lines after word wrap

    @Override
    public boolean isStructural() { return false; }

    @Override
    public void layout(LayoutContext ctx) {
        if (hasDirectText()) {
            // Measure and wrap text
            lines = ctx.wrapText(text, font, ctx.availableWidth);
            this.width = ctx.availableWidth;
            this.height = computeHeight(lines);
        } else {
            // Container (like BoldBlock): layout children inline
            layoutInlineChildren(ctx);
        }
    }

    @Override
    public void render(RenderContext ctx) {
        if (hasDirectText()) {
            ctx.drawLines(lines, font);
        } else {
            for (Block child : children) {
                child.render(ctx);
            }
        }
    }

    protected boolean hasDirectText() {
        return text != null && !text.isEmpty();
    }
}
```

### 4.6 Specific Block Classes

**HeadingBlock.java:**
```java
public class HeadingBlock extends StructuralBlock {
    private final int level;  // 1-6

    public HeadingBlock(int level) {
        this.level = level;
    }

    @Override
    public String getLabel() {
        return "H" + level;
    }

    @Override
    protected int getSpacingAfter(Block child) {
        return 16;  // larger spacing for headings
    }
}
```

**LineBreakBlock.java:**
```java
public class LineBreakBlock extends TextBlock {
    public LineBreakBlock() {
        this.text = null;  // no text content
    }

    @Override
    public void layout(LayoutContext ctx) {
        this.width = 0;
        this.height = ctx.getLineHeight();  // takes up one line
    }

    @Override
    public void render(RenderContext ctx) {
        // Nothing to render, just takes space
    }
}
```

---

## 5. Pipeline Changes

### 5.1 New Pipeline

```
Normalized Jsoup DOM
       ↓
BlockParser.parse()        ← NEW: creates Block tree
       ↓
Block tree (DocumentBlock as root)
       ↓
root.layout(ctx)           ← each block lays out itself
       ↓
root.render(ctx)           ← each block renders itself
```

### 5.2 BlockParser

Replaces `DshtmlParser.extractDocument()`. Walks the normalized Jsoup DOM and creates the Block tree.

```java
public class BlockParser {
    public DocumentBlock parse(org.jsoup.nodes.Document jsoupDoc) {
        DocumentBlock root = new DocumentBlock();

        Element body = jsoupDoc.body();
        if (body != null) {
            parseChildren(body, root);
        }

        return root;
    }

    private void parseChildren(Element element, Block parent) {
        for (Node child : element.childNodes()) {
            Block block = createBlock(child);
            if (block != null) {
                parent.addChild(block);
                if (child instanceof Element) {
                    parseChildren((Element) child, block);
                }
            }
        }
    }

    private Block createBlock(Node node) {
        if (node instanceof Element el) {
            return switch (el.tagName().toLowerCase()) {
                case "div" -> new DivBlock();
                case "p" -> new ParagraphBlock();
                case "h1" -> new HeadingBlock(1);
                case "h2" -> new HeadingBlock(2);
                // ... etc
                case "textRun" -> new SpanBlock(el.text(), resolveFont(el));
                case "b" -> new BoldBlock();
                case "i" -> new ItalicBlock();
                case "br" -> new LineBreakBlock();
                default -> null;
            };
        }
        return null;
    }
}
```

### 5.3 Context Objects

**LayoutContext:**
```java
public class LayoutContext {
    public int availableWidth;
    public FontProps defaultFont;
    public TextMeasurer measurer;

    public List<Line> wrapText(String text, FontProps font, int width) { ... }
    public int getLineHeight() { ... }
}
```

**RenderContext:**
```java
public class RenderContext {
    public GC gc;                    // SWT graphics context
    public boolean showBlockBorders; // toggle for block visualization
    public int offsetX, offsetY;     // current translation

    public RenderContext translated(int dx, int dy) { ... }
    public void drawBlockBorder(StructuralBlock block) { ... }
    public void drawLines(List<Line> lines, FontProps font) { ... }
}
```

---

## 6. Document Tab Update

The "Document" tab in the pipeline view should show the Block tree structure:

```
DocumentBlock
├── HeadingBlock (level=1)
│   └── SpanBlock "Title" [Segoe UI, 24]
├── ParagraphBlock
│   ├── SpanBlock "Normal " [Segoe UI, 14]
│   ├── BoldBlock
│   │   └── SpanBlock "bold" [Segoe UI, 14, bold]
│   ├── LineBreakBlock
│   └── SpanBlock "more text" [Segoe UI, 14]
└── DivBlock
    └── ParagraphBlock
        └── SpanBlock "Nested" [Segoe UI, 14]
```

`DomFormatter.format(Block root)` will be updated to traverse and format the block tree.

---

## 7. Files to Modify/Create

### New Files

| File | Description |
|------|-------------|
| `blocks/Block.java` | Abstract base class |
| `blocks/StructuralBlock.java` | Abstract structural base |
| `blocks/TextBlock.java` | Abstract text base |
| `blocks/DocumentBlock.java` | Root block |
| `blocks/DivBlock.java` | Generic container |
| `blocks/ParagraphBlock.java` | Paragraph |
| `blocks/HeadingBlock.java` | H1-H6 |
| `blocks/BlockquoteBlock.java` | Blockquote |
| `blocks/SpanBlock.java` | Text textRun |
| `blocks/BoldBlock.java` | Bold |
| `blocks/ItalicBlock.java` | Italic |
| `blocks/LinkBlock.java` | Hyperlink |
| `blocks/LineBreakBlock.java` | Line break |
| `blocks/BlockParser.java` | Creates block tree from DOM |
| `blocks/LayoutContext.java` | Layout pass context |
| `blocks/RenderContext.java` | Render pass context |

### Modified Files

| File | Changes |
|------|---------|
| `DshtmlEditorPoc_Frame.java` | Use BlockParser, add "Show blocks" checkbox |
| `DshtmlCanvas.java` | Call root.render() instead of drawing lines directly |
| `DomFormatter.java` | Format Block tree |
| `PipelineResult.java` | Store Block tree instead of Document |

### Deleted Files

| File | Reason |
|------|--------|
| `Document.java` | Replaced by DocumentBlock |
| `Block.java` (old) | Replaced by new class hierarchy |
| `TextRun.java` | Replaced by TextBlock subclasses |
| `LayoutEngine.java` | Logic moved into Block.layout() |

---

## 8. Implementation Order

1. **Create block class hierarchy** (Block, StructuralBlock, TextBlock, all subclasses)
2. **Create BlockParser** to build tree from normalized DOM
3. **Implement layout()** in each block class
4. **Implement render()** in each block class
5. **Update DshtmlCanvas** to use block rendering
6. **Update DomFormatter** to format block tree
7. **Add "Show blocks" checkbox** to frame
8. **Test with sample documents**

---

## 9. Example: Before and After

### Input HTML
```html
<div>
  <h1><textRun>Title</textRun></h1>
  <p><textRun>Hello </textRun><b><textRun>world</textRun></b></p>
</div>
```

### Current Model (flat)
```
Document
  styles: {body: ..., h1: ...}
  blocks:
    Block[H1, runs: TextRun["Title"]]
    Block[P, runs: TextRun["Hello "], TextRun["world", bold]]
```

### New Model (tree)
```
DocumentBlock
└── DivBlock
    ├── HeadingBlock(1)
    │   └── SpanBlock "Title"
    └── ParagraphBlock
        ├── SpanBlock "Hello "
        └── BoldBlock
            └── SpanBlock "world"
```

The tree preserves the full structure, enabling proper block visualization and future editing.
