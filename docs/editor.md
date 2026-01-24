# Rich Text Editor Spec

## Source Format

Valid XHTML. Renders correctly in any browser.

### Document Structure

```
html
  head
    style                     CSS for fonts
  body
    div[data-class]           structural (recursive)
      h1 | h2 | p             block
        (b | i | b>i | i>b)?  style wrapper (optional)
          span[class?]        inline (class optional)
            text              leaf only
```

### Rules

1. Text is always inside `<span>`
2. `<span>` contains only text, no child elements
3. `<b>` and `<i>` wrap spans, not the other way around
4. `class` on span is optional — only for overrides
5. `data-class` on div specifies semantic structure (not rendering)

### CSS Inheritance

Font properties cascade:

```
body          base font (family, size)
  h1, h2...   override size
    span      inherits from parent block (unless class specified)
```

No default style on span. It inherits from parent.

### Minimal CSS

```css
body { font-family: Arial; font-size: 14px; }
h1 { font-size: 24px; }
h2 { font-size: 20px; }
.footnote { font-size: 10px; }
```

### Example Document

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
    .footnote { font-size: 10px; }
  </style>
</head>
<body>
  <div data-class="chapter">
    <div data-class="title">
      <h1><span>Chapter One</span></h1>
    </div>
    <div data-class="contents">
      <p><span>Normal body text.</span></p>
      <p><b><span>Bold text.</span></b></p>
      <p><i><span>Italic text.</span></i></p>
      <p><b><i><span>Bold italic text.</span></i></b></p>
      <h2><span>Section 1.1</span></h2>
      <p><span class="footnote">Footnote with smaller text.</span></p>
    </div>
  </div>
</body>
</html>
```

See `editor-sample.html` for full example.
