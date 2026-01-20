# Literator POC 01 - Proof of Concept

**Goal:** Prove that Java-controlled document editing via WebView2 is viable for interactive use.

**Status:** Experimental - testing core architectural hypothesis.

## What This POC Must Prove

The fundamental question: **Can we build a responsive text editor where ALL logic lives in Java and browser is just a rendering layer?**

Specifically:
1. Is round-trip latency acceptable? (user types → Java processes → DOM updates → caret restores)
2. Can Java reliably intercept all input before browser modifies DOM?
3. Does caret positioning work smoothly after programmatic DOM updates?
4. Can we maintain document validity with this architecture?

If this POC succeeds, the full Literator architecture is viable. If it fails (too slow, too complex, caret is unreliable), we need a different approach.

## Scope - Absolutely Minimal

**Document structure:**
```xml
<!DOCTYPE html>
<html>
<head>
  <meta charset="UTF-8">
  <title>POC Editor</title>
</head>
<body contenteditable="true" id="editor">
  <p id="p1">First paragraph with <strong id="s1">bold</strong> text.</p>
  <p id="p2">Second paragraph with <em id="e1">italic</em> text.</p>
</body>
</html>
```

That's it. Just a sequence of paragraphs. No title, no TOC, no chapters, no lists.

**Features to implement:**

1. **Text input** - intercept typing, update paragraph content
2. **Enter key** - create new paragraph below current one
3. **Backspace at paragraph start** - merge with previous paragraph (if exists)
4. **Delete at paragraph end** - merge with next paragraph (if exists)
5. **Ctrl+B** - toggle bold on selection (or at caret position)
6. **Ctrl+I** - toggle italic on selection (or at caret position)
7. **Load file** - read HTML file into editor
8. **Save file** - write current state to HTML file
9. **ID generation** - every element (p, strong, em) gets unique ID

**What to skip (absolutely out of scope):**
- Numbering (no automatic numbering in POC)
- Schema validation beyond "text must be in paragraph"
- Undo/redo
- Lists, tables, images, links
- Copy/paste handling (let browser handle it for now)
- Multiple paragraph styles
- Chapters, sections, any hierarchy
- Table of contents
- Any advanced formatting

## Architecture

### The Critical Split: What Lives Where

**JavaScript Responsibilities (ONLY these):**

1. **Listen to DOM events**
   - `beforeinput` - user typing, Enter, Backspace, etc.
   - `keydown` - Ctrl+B, Ctrl+I, other shortcuts
   - `selectionchange` - track where caret is
   
   *Why JS only:* DOM events fire in browser's JavaScript context. Java is in different process. Only way to get events is JS listeners.

2. **Read browser state**
   - `window.getSelection()` - where is caret/selection?
   - `document.getElementById()` - get element references
   - `element.textContent` - read current text
   - `range.startOffset` - get caret position in text node
   
   *Why JS only:* These are browser APIs. Java can't call them directly.

3. **Execute DOM commands**
   - `document.createElement()` - create elements
   - `element.appendChild()` - add to DOM
   - `element.textContent = text` - set text
   - `element.remove()` - delete elements
   - `range.setStart()`, `selection.addRange()` - position caret
   
   *Why JS only:* These are browser APIs for manipulating DOM.

4. **Package and send data to Java**
   - Extract event data (inputType, data, target element ID, offset)
   - Extract selection data (start/end element IDs, offsets, selected text)
   - Call Java methods or send messages

**JavaScript does NOT:**
- Make any decisions ("should I create paragraph here?")
- Maintain any state (what paragraphs exist, what IDs are used)
- Perform any validation (is this operation allowed?)
- Compute anything (what ID to assign to new element?)
- Choose how to respond to events

**Java Responsibilities (ALL logic):**

1. **Maintain document model**
   - List of paragraphs
   - Each paragraph: ID, text content, inline formatting (bold/italic ranges)
   - Track all IDs in use

2. **Make all decisions**
   - User typed 'a' → where does it go? Update which paragraph?
   - User pressed Enter → create new paragraph where?
   - User pressed Ctrl+B → apply bold to what range? Create new `<strong>` or extend existing?
   - User deleted at paragraph start → merge with previous? Delete empty paragraph?

3. **Validate all operations**
   - Is this operation allowed in current state?
   - Will this keep document valid?

4. **Generate DOM commands**
   - Based on operation, create list of commands for JS to execute
   - Example: "create paragraph" → `[{type: 'createElement', tag: 'p', id: 'p123'}, {type: 'insertAfter', elementId: 'p123', afterId: 'p2'}]`

5. **Generate IDs**
   - When new element is needed, Java generates unique ID
   - 4-character random: a-z, A-Z, 0-9
   - Check against existing IDs to ensure uniqueness

6. **Track caret position**
   - After each operation, Java must tell JS where to put caret
   - Example: after creating new paragraph on Enter, caret goes to start of new paragraph

## Java-JavaScript Interop: Two Approaches to Test

### Primary Approach: AddHostObjectToScript

**Priority:** Test this first - potentially lower latency.

Java exposes an object to JavaScript:

```java
// Java creates object with methods
class EditorHost {
  void handleInput(String inputType, String data, String elementId, int offset);
  void handleKeyDown(String key, boolean ctrl, boolean shift);
  void handleSelectionChange(String startElementId, int startOffset, 
                             String endElementId, int endOffset);
}

// Expose to WebView2
webview.AddHostObjectToScript("editor", editorHost);
```

JavaScript calls methods directly:

```javascript
document.addEventListener('beforeinput', (e) => {
  e.preventDefault();
  
  // Direct call to Java object
  window.chrome.webview.hostObjects.editor.handleInput(
    e.inputType,
    e.data || '',
    getCurrentElementId(),
    getCaretOffset()
  );
});
```

**Advantages:**
- Direct method calls (potentially lower latency)
- Can be synchronous or async
- No JSON serialization overhead

**Risks:**
- FFM (Foreign Function Memory) compatibility with COM objects?
- Complexity of exposing Java object as COM-compatible?
- May have threading issues?

**If this fails for any reason (doesn't work with FFM, too complex, latency is bad), fall back to second approach.**

### Fallback Approach: PostMessage

If AddHostObjectToScript doesn't work or has issues:

Java listens for messages:

```java
webview.addEventListener("WebMessageReceived", (sender, args) -> {
  String json = args.getWebMessageAsJson();
  // Parse JSON, handle event
});
```

JavaScript sends messages:

```javascript
document.addEventListener('beforeinput', (e) => {
  e.preventDefault();
  
  window.chrome.webview.postMessage({
    type: 'input',
    inputType: e.inputType,
    data: e.data || '',
    elementId: getCurrentElementId(),
    offset: getCaretOffset()
  });
});
```

**Advantages:**
- Well-documented, standard WebView2 feature
- Guaranteed to work

**Disadvantages:**
- JSON serialization overhead
- Always asynchronous
- Potentially higher latency

## Implementation Notes

**For Claude Code:**

This is high-level architecture. You need to figure out:

1. **FFM bindings for WebView2 COM interop**
   - How to call AddHostObjectToScript via FFM?
   - How to expose Java object that JavaScript can call?
   - If this is too complex, use PostMessage instead

2. **Document model in Java**
   - Simple classes: Document, Paragraph, InlineFormat
   - How to track formatting ranges within text?
   - How to serialize/deserialize to/from HTML?

3. **DOM command protocol**
   - What commands does Java send to JS?
   - Examples: createElement, setTextContent, removeElement, setCaret
   - Design the command structure

4. **Caret positioning**
   - After DOM update, how to tell JS exactly where caret goes?
   - Need element ID + offset within that element's text

5. **Bold/Italic implementation**
   - When user selects text and hits Ctrl+B, how to wrap in `<strong>`?
   - When bold range already exists, how to extend it?
   - When unbold, how to split or remove `<strong>` tags?

6. **ID generation**
   - Simple random 4-char string
   - Check against set of existing IDs
   - When loading file, collect all existing IDs first

## Success Criteria

**The POC succeeds if:**

1. **Latency is acceptable**
   - User types character → character appears on screen: < 50ms
   - No noticeable lag when typing normally
   - Measure and report actual latency

2. **Caret is reliable**
   - After every operation, caret is in correct position
   - No jumping around
   - No cases where caret disappears

3. **Operations work correctly**
   - Enter creates new paragraph in right place
   - Backspace/Delete merge paragraphs correctly
   - Bold/Italic apply to selection correctly
   - Load/Save preserve document structure and formatting

4. **Document stays valid**
   - Text always inside paragraph
   - No malformed HTML possible
   - Every element has ID

5. **Code is maintainable**
   - Clear separation: JS is thin API layer, Java has all logic
   - Easy to add new operations
   - Java document model is clean

**The POC fails if:**

- Typing feels sluggish (latency > 50ms consistently)
- Caret positioning is unreliable or complex to maintain
- Round-trip architecture is too convoluted
- Bold/Italic operations are too difficult to implement correctly

## Measurement Requirements

**Explicitly measure and report:**

1. **Latency** (in milliseconds):
   - keystroke → character visible on screen
   - Enter → new paragraph visible
   - Ctrl+B → bold applied

2. **Interop method used:**
   - Did AddHostObjectToScript work?
   - Or using PostMessage fallback?
   - Why?

3. **Code size:**
   - Lines of JavaScript (should be ~50-100)
   - Lines of Java

4. **Complexity assessment:**
   - Was caret positioning straightforward or complex?
   - Was bold/italic logic straightforward or complex?
   - Any architectural issues discovered?

## File Structure

```
literator-poc/
├── src/
│   └── com/sodol/literator/poc/
│       ├── Main.java           # WebView2 setup, window
│       ├── Document.java       # Document model
│       ├── Paragraph.java      # Paragraph with formatting
│       ├── EditorHost.java     # Object exposed to JS (if using AddHostObjectToScript)
│       └── MessageHandler.java # Handle events, generate commands (if using PostMessage)
├── resources/
│   ├── editor.html             # Initial HTML template
│   └── editor.js               # JavaScript event handling
└── test-doc.html               # Sample document to load
```

## Testing

**Manual testing scenarios:**

1. Type several paragraphs of text - verify latency is acceptable
2. Press Enter multiple times - verify new paragraphs created correctly
3. Backspace at start of paragraph - verify merge with previous
4. Delete at end of paragraph - verify merge with next
5. Select text, press Ctrl+B - verify bold applied
6. Select bold text, press Ctrl+B - verify bold removed
7. Select text spanning multiple paragraphs - verify (document if works or doesn't)
8. Save file, close, reload - verify content preserved exactly
9. Load existing HTML file with complex formatting - verify IDs generated

**Report findings on edge cases.**

## Expected Timeline

This is a small POC. Estimate: 4-8 hours of focused work.

- 1-2 hours: WebView2 setup, basic window
- 1-2 hours: Interop (AddHostObjectToScript or PostMessage)
- 2-3 hours: Text input, Enter, Backspace/Delete
- 1-2 hours: Bold/Italic
- 1 hour: Load/Save, ID generation, testing

If it takes significantly longer, that's a signal the architecture may be too complex.

## Deliverables

1. **Working POC application**
   - Can edit document
   - Can save/load files

2. **Measurement report**
   - Latency measurements
   - Which interop method worked
   - Any issues encountered

3. **Assessment**
   - Is this architecture viable?
   - What worked well?
   - What was difficult?
   - Recommendation: proceed or pivot?

## Notes on Approach

- Start simple: get one operation working end-to-end first (e.g., typing a character)
- Measure latency early - if it's bad with one character, it won't get better
- Don't over-engineer: this is a POC, not production code
- But keep Java-JS split clean: this is what we're testing

The goal is proof, not polish.
