# Rich Text Editor Spec

## Table of Contents

1. [Overview](#1-overview)
2. [Source Format (DSHTML)](#2-source-format-dshtml)
3. [Input Paths](#3-input-paths)
4. [Normalization](#4-normalization)
5. [Document Model](#5-document-model)
6. [Transformation Pipeline](#6-transformation-pipeline)
7. [Data Structures](#7-data-structures)

---

## 1. Overview

A custom rich text editor built on DS_Canvas (SWT Canvas with direct GDI32 rendering via FFM). The editor uses a structured HTML subset (DSHTML) as its source format, which renders correctly in any browser.

The rendering pipeline transforms DSHTML through a series of explicit data structures, enabling inspection and testing at each step.

---

## 2. Source Format (DSHTML)

Valid XHTML with a strict structure.

### 2.1 Document Structure

```
html
  head
    style                     CSS for fonts
  body
    div[data-class]           structural (recursive)
      h1 | h2 | p             block
        (b | i | b>i | i>b)?  style wrapper (optional)
          textRun[class?]        inline (class optional)
            text              leaf only
```

### 2.2 Rules

1. Text is always inside `<textRun>`
2. `<textRun>` contains only text, no child elements
3. `<b>` and `<i>` wrap spans, not the other way around
4. `class` on textRun is optional — only for style overrides
5. `data-class` on div specifies semantic structure (not rendering)

### 2.3 CSS Inheritance

Font properties cascade:

```
body          base font (family, size)
  h1, h2...   override size
    textRun      inherits from parent block (unless class specified)
```

No default style on textRun. It inherits from parent.

### 2.4 Minimal CSS

```css
body { font-family: Arial; font-size: 14px; }
h1 { font-size: 24px; }
h2 { font-size: 20px; }
.footnote { font-size: 10px; }
```

### 2.5 Example Document

```html
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml">
<head>
  <meta charset="UTF-8"/>
  <title>Sample Document</title>
  <style>
    body { font-family: Arial; font-size: 14px; }
    h1 { font-size: 24px; }
    h2 { font-size: 20px; }
  </style>
</head>
<body>
  <div data-class="chapter">
    <div data-class="title">
      <h1><textRun>Chapter One</textRun></h1>
    </div>
    <div data-class="contents">
      <p><textRun>Normal body text.</textRun></p>
      <p><b><textRun>Bold text.</textRun></b></p>
      <p><i><textRun>Italic text.</textRun></i></p>
      <p><b><i><textRun>Bold italic.</textRun></i></b></p>
      <h2><textRun>Section 1.1</textRun></h2>
    </div>
  </div>
</body>
</html>
```

See `editor-sample.html` for full example.

---

## 3. Input Paths

Two ways to produce DSHTML:

### 3.1 Direct XHTML

```
XHTML → Jsoup → normalize → DSHTML
```

### 3.2 From Markdown

```
Markdown → commonmark → HTML → normalize → DSHTML
```

Commonmark outputs standard HTML:

```markdown
# Heading
Normal text with **bold** and *italic*.
```

Becomes:

```html
<h1>Heading</h1>
<p>Normal text with <strong>bold</strong> and <em>italic</em>.</p>
```

Note: Markdown has no structural divs. Markdown input produces flat documents without `data-class` hierarchy.

---

## 4. Normalization

Accepts any valid XHTML, produces canonical DSHTML.

### 4.1 Rules

Applied in order:

1. **Tag conversion:** `<strong>` → `<b>`, `<em>` → `<i>`
2. **Wrap naked text:** Text not in `<textRun>` gets wrapped in `<textRun>`
3. **Reorder wrappers:** Move `<b>`/`<i>` outside spans (e.g., `<textRun><b>text</b></textRun>` → `<b><textRun>text</textRun></b>`)
4. **Merge spans:** Adjacent spans with same styling (font, bold, italic) merge into one

### 4.2 Example

Input:
```html
<p>naked <strong>important</strong> text</p>
```

After step 1 (tag conversion):
```html
<p>naked <b>important</b> text</p>
```

After step 2 (wrap naked text):
```html
<p><textRun>naked </textRun><b><textRun>important</textRun></b><textRun> text</textRun></p>
```

After step 4 (merge spans) — no merge here, styles differ.

Final DSHTML:
```html
<p><textRun>naked </textRun><b><textRun>important</textRun></b><textRun> text</textRun></p>
```

### 4.3 Merge Example

Input:
```html
<p><textRun>A</textRun><textRun>V</textRun></p>
```

After merge (same styling):
```html
<p><textRun>AV</textRun></p>
```

This ensures kerning works correctly — adjacent same-style text is always in one textRun.

---

## 5. Document Model

Internal representation after parsing.

### 5.1 Structure

```
Document
  styles: Map<selector, FontProps>
  blocks: List<Block>

Block
  type: H1 | H2 | P
  runs: List<TextRun>

TextRun
  text: String
  bold: boolean
  italic: boolean
  cssClass: String (nullable)
  resolvedFont: FontProps
```

### 5.2 FontProps

```
FontProps
  family: String
  size: int
```

Bold and italic come from `<b>`/`<i>` tags, not FontProps.

---

## 6. Transformation Pipeline

```
1. Jsoup DOM (external)
        ↓ parse + normalize
2. Document model
        ↓ measure runs
3. List<MeasuredChar>
        ↓ word wrap
4. List<List<MeasuredChar>>
        ↓ compute positions
5. List<Line>
        ↓ render
6. pixels
```

Each arrow is a function. Each numbered item is an explicit data structure.

### 6.1 Parse + Normalize (1 → 2)

Walk DOM recursively. Track current block and style context.

```
parse <style> tag → styles map

for each element in body:
    if div: recurse (structural, ignore for rendering)
    if h1|h2|p: start new Block, recurse, close Block
    if b: set bold flag, recurse, clear flag
    if i: set italic flag, recurse, clear flag
    if textRun: 
        resolve font from class or parent block
        emit TextRun(text, bold, italic, class, resolvedFont)
```

### 6.2 Measure Runs (2 → 3)

Query GDI for font metrics and character positions. Uses `getCharacterPositions()` which calls `GetCharacterPlacementW` with kerning.

```
for each block:
    for each run:
        positions = getCharacterPositions(run.text, run.font)
        metrics = getFontMetrics(run.font)
        
        for i = 0 to run.text.length - 1:
            if i == 0:
                width = positions[0]
            else:
                width = positions[i] - positions[i-1]
            
            emit MeasuredChar(
                codepoint = run.text.charAt(i),
                width = width,
                ascent = metrics.ascent,
                descent = metrics.descent,
                font = run.font,
                bold = run.bold,
                italic = run.italic
            )
```

### 6.3 Word Wrap (3 → 4)

Break into lines based on viewport width. Break at word boundaries (spaces).

```
currentLine = []
currentWidth = 0
currentWord = []
currentWordWidth = 0

for each MeasuredChar:
    if space:
        if currentWidth + currentWordWidth <= viewportWidth:
            currentLine.addAll(currentWord)
            currentLine.add(char)
            currentWidth += currentWordWidth + char.width
        else:
            emit currentLine
            currentLine = currentWord
            currentLine.add(char)
            currentWidth = currentWordWidth + char.width
        currentWord = []
        currentWordWidth = 0
    else:
        currentWord.add(char)
        currentWordWidth += char.width

flush remaining
```

### 6.4 Compute Positions (4 → 5)

Calculate line metrics and character x-positions.

```
y = 0
for each charList:
    maxAscent = max(char.ascent for char in charList)
    maxDescent = max(char.descent for char in charList)
    height = maxAscent + maxDescent
    
    x = 0
    chars = []
    for each MeasuredChar:
        chars.add(Char(codepoint, x, width, ascent, descent, font, bold, italic))
        x += width
    
    emit Line(y, height, maxAscent, chars)
    y += height
```

### 6.5 Render (5 → 6)

Draw each character. Use `SetTextAlign(TA_BASELINE)` so y means baseline.

```
for each line:
    baseline = line.y + line.maxAscent
    for each char:
        select font (with bold/italic)
        draw at (char.x, baseline)
```

---

## 7. Data Structures

### 7.1 MeasuredChar

Output of measurement, input to word wrap.

```
MeasuredChar
  codepoint: char
  width: int
  ascent: int
  descent: int
  font: FontRef
  bold: boolean
  italic: boolean
```

### 7.2 Line

Output of layout, input to render.

```
Line
  y: int              // top of line box
  height: int         // maxAscent + maxDescent
  maxAscent: int      // for baseline calculation
  chars: List<Char>
```

### 7.3 Char

Positioned character ready for rendering.

```
Char
  codepoint: char
  x: int
  width: int
  ascent: int
  descent: int
  font: FontRef
  bold: boolean
  italic: boolean
```
