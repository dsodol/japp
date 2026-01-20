# MD Editor Phase 1 - Rendering with Custom ID Generation

**Goal:** Display markdown files as WYSIWYG with IDs on every element, laying foundation for future editing phases.

**Status:** First phase of multi-phase development. Read-only rendering only.

## What This Phase Delivers

A viewer that:
- Opens .md files
- Parses using commonmark-java (version 0.27.0)
- Renders formatted view with custom HTML
- Every element has unique ID
- Displays in WebView2 window

**No editing** - this phase proves rendering architecture only.

## Architecture

### Parse → AST → Custom Render → HTML → Display

```
Markdown file
    ↓
commonmark Parser.parse()
    ↓
AST (tree of Node objects)
    ↓
Custom HtmlRenderer (adds IDs)
    ↓
HTML with IDs on every element
    ↓
WebView2 displays
```

### Why Custom Renderer?

commonmark-java has built-in HtmlRenderer, but we need:
- ID on every structural element (p, h1-h6, strong, em, code)
- Control over exact HTML structure
- Foundation for future editing (need IDs to address elements)

Custom renderer extends or wraps commonmark's rendering to add IDs.

## Scope - What to Render

### Supported Node Types (Phase 1)

**Block-level:**
- `Heading` → `<h1>` through `<h6>` with IDs
- `Paragraph` → `<p>` with IDs

**Inline:**
- `Text` → raw text (no ID needed - it's just text content)
- `Strong` → `<strong>` with IDs
- `Emphasis` → `<em>` with IDs  
- `Code` → `<code>` with IDs

**Why this subset?**
- Covers majority of Orion Book content
- All straightforward to implement
- Tests ID generation across different element types
- Provides visible results immediately

### Not Supported (Future Phases)

**Block-level:**
- Lists (BulletList, OrderedList, ListItem)
- Code blocks (FencedCodeBlock, IndentedCodeBlock)
- BlockQuote
- ThematicBreak (horizontal rule)

**Inline:**
- Link
- Image
- HardLineBreak, SoftLineBreak (treat as spaces for now)

**When encountering unsupported nodes:**
- Option A: Skip silently
- Option B: Render placeholder like `[TODO: List]`
- **Recommend Option B** for visibility during testing

## Implementation Design

### Component Structure

```
com.sodol.literator.mdeditor/
├── Main.java
│   - Creates window
│   - Sets up WebView2
│   - Loads markdown file
│
├── MarkdownDocument.java
│   - Loads .md file from disk
│   - Parses using commonmark Parser
│   - Holds AST root node
│
├── CustomHtmlRenderer.java
│   - Walks AST
│   - Generates HTML with IDs
│   - Returns complete HTML string
│
└── IdGenerator.java
    - Generates unique 4-character IDs
    - Tracks used IDs to prevent collisions
```

### ID Generation Strategy

**Format:** 4 characters from `[a-zA-Z0-9]`
- Examples: `a1B2`, `xY9z`, `pQ6r`
- 62^4 = ~14.7 million possible IDs

**Algorithm:**
```java
class IdGenerator {
  private Set<String> usedIds = new HashSet<>();
  
  String generate() {
    String id;
    do {
      id = randomId();  // 4 random chars
    } while (usedIds.contains(id));
    usedIds.add(id);
    return id;
  }
}
```

**Why not sequential?** Random IDs don't leak document structure or order. More stable across edits.

### Custom Renderer Implementation

**Two approaches - choose based on commonmark API:**

**Approach A: Extend HtmlRenderer**

If commonmark allows extending HtmlRenderer:
```java
class CustomHtmlRenderer {
  private IdGenerator idGen = new IdGenerator();
  private HtmlRenderer baseRenderer = HtmlRenderer.builder().build();
  
  String render(Node document) {
    // Walk AST, generate HTML with IDs
    return visit(document);
  }
  
  private String visit(Node node) {
    if (node instanceof Heading) {
      Heading h = (Heading) node;
      String id = idGen.generate();
      return "<h" + h.getLevel() + " id=\"" + id + "\">" +
             visitChildren(node) + "</h" + h.getLevel() + ">";
    }
    // ... other node types
  }
}
```

**Approach B: Use HtmlNodeRendererFactory**

commonmark supports custom node renderers via factory:
```java
HtmlRenderer renderer = HtmlRenderer.builder()
  .nodeRendererFactory(new HtmlNodeRendererFactory() {
    public NodeRenderer create(HtmlNodeRendererContext context) {
      return new CustomNodeRenderer(context, idGen);
    }
  })
  .build();

class CustomNodeRenderer implements NodeRenderer {
  private IdGenerator idGen;
  
  public Set<Class<? extends Node>> getNodeTypes() {
    return Set.of(Heading.class, Paragraph.class, Strong.class, ...);
  }
  
  public void render(Node node) {
    if (node instanceof Heading) {
      // render with ID
    }
  }
}
```

**Recommendation:** Start with Approach B (factory) - it's the standard commonmark extension mechanism. Fall back to Approach A if needed.

### HTML Output Structure

**Example rendering:**

**Input markdown:**
```markdown
# Introduction

This is a paragraph with **bold** and *italic* text.

## Background

Another paragraph with `code`.
```

**Output HTML:**
```html
<!DOCTYPE html>
<html>
<head>
  <meta charset="UTF-8">
  <title>Document</title>
  <style>
    body { 
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif;
      max-width: 800px;
      margin: 2em auto;
      line-height: 1.6;
    }
    code { 
      background: #f4f4f4;
      padding: 2px 6px;
      border-radius: 3px;
    }
  </style>
</head>
<body>
  <h1 id="aB1c">Introduction</h1>
  <p id="dE2f">This is a paragraph with <strong id="gH3i">bold</strong> and <em id="jK4l">italic</em> text.</p>
  <h2 id="mN5o">Background</h2>
  <p id="pQ6r">Another paragraph with <code id="sT7u">code</code>.</p>
</body>
</html>
```

**Key points:**
- Every structural element has ID
- Plain text nodes don't need IDs (they're just content)
- Basic CSS for readability
- Valid HTML5

### WebView2 Integration

**Simple display:**
```java
class Main {
  public static void main(String[] args) {
    // Create WebView2 window
    WebView2 webview = new WebView2(...);
    
    // Load and render markdown
    MarkdownDocument doc = new MarkdownDocument("document.md");
    String html = doc.renderToHtml();
    
    // Display in WebView2
    webview.NavigateToString(html);
    
    // Show window
    window.show();
  }
}
```

**No interactivity needed** - just display the HTML.

## File Loading

### Simple File Selection

**For POC simplicity:**
- Pass filename as command-line argument
- Or hardcode path to test file
- No file dialog needed yet

```java
public static void main(String[] args) {
  String mdFile = args.length > 0 ? args[0] : "test.md";
  // ... load and render
}
```

**Future phases** will add file menu, open dialog, etc.

## Testing Strategy

### Test Files

**Create test files for each feature:**

**1. test_headings.md**
```markdown
# Heading 1
## Heading 2
### Heading 3
#### Heading 4
##### Heading 5
###### Heading 6
```

**2. test_paragraphs.md**
```markdown
First paragraph.

Second paragraph with multiple sentences. This tests text wrapping.

Third paragraph.
```

**3. test_inline.md**
```markdown
Paragraph with **bold text** here.

Paragraph with *italic text* here.

Paragraph with `inline code` here.

Paragraph with **bold**, *italic*, and `code` all together.

Paragraph with **bold *and italic* combined**.
```

**4. Orion_Book_I_Draft_v011.md**
- Real-world test
- Should render headings, paragraphs, bold, italic correctly
- Will show placeholders for unsupported features (lists, code blocks, links)

### Success Criteria

**The phase succeeds if:**

1. **All test files render correctly**
   - Headings show with proper hierarchy
   - Paragraphs are separated
   - Bold, italic, code appear formatted
   
2. **Every element has unique ID**
   - Check HTML output
   - No duplicate IDs
   - IDs are 4-character alphanumeric
   
3. **Orion Book displays**
   - Open the real document
   - Headings and structure visible
   - Text is readable
   - Unsupported features show placeholders
   
4. **HTML is valid**
   - Well-formed
   - Proper nesting
   - No unclosed tags

5. **Code is clean**
   - Clear separation: parse → render → display
   - Easy to extend with more node types
   - ID generation is simple and reliable

**The phase fails if:**
- commonmark-java is too difficult to extend
- ID generation is complex or unreliable
- HTML output is malformed
- Can't render Orion Book in recognizable form

## Deliverables

1. **Working viewer application**
   - Takes markdown file path as input
   - Displays formatted view
   - Shows IDs on elements (visible in dev tools)

2. **Test files**
   - Set of .md files testing each feature
   - All render correctly

3. **Documentation**
   - Which commonmark approach was used (factory vs extension)
   - Any issues encountered with commonmark API
   - What works, what doesn't

4. **Assessment**
   - Is commonmark-java suitable for this project?
   - Is custom rendering straightforward?
   - Ready to proceed to Phase 2 (editing)?

## Expected Timeline

This is a straightforward rendering task.

**Estimate: 3-4 hours**
- 1 hour: Project setup, commonmark integration
- 1-2 hours: Custom renderer with ID generation
- 1 hour: WebView2 integration, testing

If it takes significantly longer, that indicates issues with commonmark API or approach.

## Dependencies

**Required:**
- commonmark-0.27.0.jar (core library)
- com.sodol.japp.webview2.DS_WebView2 (WebView2 FFM bindings)

**Optional (for future):**
- commonmark-ext-gfm-tables (if we add table support)
- commonmark-ext-gfm-strikethrough (for ~~text~~)

## Notes for Implementation

**Start simple:**
1. Get basic commonmark parsing working (use default renderer first)
2. Add ID generation
3. Implement custom renderer for one node type (e.g., Heading)
4. Verify it works
5. Add remaining node types incrementally
6. Test with real document

**Don't over-engineer:**
- This is Phase 1 of many
- Goal is proof that rendering with IDs works
- Editing comes in later phases
- Keep code simple and extensible

**Focus on foundation:**
- ID generation must be solid (everything else depends on it)
- HTML structure must be clean (basis for editing)
- commonmark integration must be straightforward (or we need different library)

## Open Questions (To Be Resolved During Implementation)

1. **Text nodes:** Do we need IDs on bare text nodes, or only on containers and inline formatting?
   - **Recommendation:** Only on containers (p, h1-h6) and inline formatting (strong, em, code). Plain text is just content.

2. **Nested formatting:** How to handle `**bold *and italic* together**`?
   - commonmark should handle this in AST
   - Render both tags with IDs

3. **Empty elements:** Can a paragraph be empty? Can strong/em be empty?
   - Follow commonmark AST - if it parses them, render them

4. **Whitespace:** How to handle multiple spaces, newlines?
   - Let commonmark handle during parsing
   - Render what AST says

## Next Phases (Preview)

After Phase 1 succeeds:

**Phase 2:** Edit paragraph text
- Intercept typing (like POC)
- Update paragraph content
- No structure changes yet

**Phase 3:** Add/delete paragraphs
- Enter creates new paragraph
- Backspace merges paragraphs

**Phase 4:** Toggle bold/italic
- Ctrl+B, Ctrl+I
- Wrap/unwrap strong/em tags

**Phase 5:** Lists
- Render lists
- Edit list items
- Add/remove items

Each phase builds on previous. Phase 1 is the foundation.
