# DOMBatchTree Specification

## Table of Contents

1. [Overview](#1-overview)
2. [Core Concept](#2-core-concept)
3. [Document Structure](#3-document-structure)
4. [IElement Interface](#4-ielement-interface)
5. [BaseElement Class](#5-baseelement-class)
   - 5.1 [Attachment Mechanism](#51-attachment-mechanism)
   - 5.2 [Subclassing](#52-subclassing)
6. [DOMBatchTree Class](#6-dombatchtree-class)
   - 6.1 [Constructor](#61-constructor)
   - 6.2 [State](#62-state)
   - 6.3 [Core Methods](#63-core-methods)
   - 6.4 [Change Recording Methods](#64-change-recording-methods)
   - 6.5 [Convenience Methods](#65-convenience-methods)
7. [ID Generation](#7-id-generation)
   - 7.1 [Algorithm](#71-algorithm)
   - 7.2 [On Load](#72-on-load)
   - 7.3 [Rationale](#73-rationale)
8. [JavaScript Generation](#8-javascript-generation)
   - 8.1 [generateUpdateJS()](#81-generateupdatejs)
   - 8.2 [flushUpdates()](#82-flushupdates)
   - 8.3 [getSnapshot()](#83-getsnapshot)
9. [Usage Example](#9-usage-example)
10. [Implementation Notes](#10-implementation-notes)

---

## 1. Overview

A Java DOM management system that keeps an authoritative representation of a browser DOM tree. The Java layer owns the state and generates JavaScript to synchronize changes to a WebView2 browser.

## 2. Core Concept

The `DOMBatchTree` class holds a tree of elements representing the complete HTML document. Users mutate elements directly through normal method calls. The tree automatically tracks all changes. When ready, the user calls `flushUpdates()` which generates JavaScript for all pending changes, clears the log, and passes the JS to a callback.

No batches. No diffing. No separate "desired state" object. Just mutate and flush.

## 3. Document Structure

The tree represents the full HTML document:

```
html
├── head
│   ├── style
│   ├── script
│   └── meta, title, etc.
└── body
    ├── toolbar (optional)
    └── editor (contenteditable)
```

## 4. IElement Interface

A simple interface representing a DOM element:

- `getId()` - unique identifier, always present
- `getTagName()` - tag name (div, textRun, h1, etc.)
- `getAttributes()` - map of attribute name to value
- `getTextContent()` - text content
- `getChildren()` - list of child elements
- `getParent()` - parent element reference

## 5. BaseElement Class

Concrete implementation of `IElement`. Holds all data plus a reference to the owning tree (null when not attached).

Every mutation method does two things:
1. Updates the local state
2. If attached to a tree, notifies the tree to record the change

Tracked mutations:
- `setAttribute(name, value)`
- `removeAttribute(name)`
- `setTextContent(text)`
- `addChild(element)`
- `removeChild(element)`

### 5.1 Attachment Mechanism

When an element is added as a child to an element that is already in the tree, the child (and its entire subtree) becomes attached to that tree. The parent's `addChild` method handles this - it sets the tree reference recursively on the new child and its descendants.

When an element is removed from its parent, it becomes detached (tree reference set to null recursively).

Elements can be built freely before attaching to tree (for constructing subtrees). Once attached, all mutations are tracked.

### 5.2 Subclassing

Users extend `BaseElement` to create custom element types:

```java
public class Chapter extends BaseElement {
    
    private Title title;
    
    public Chapter() {
        super("div");
        setAttribute("class", "chapter");
    }
    
    public void setTitle(String text) {
        if (title == null) {
            title = new Title();
            addChild(title);
        }
        title.setTextContent(text);
    }
    
    public void setNumber(int n) {
        setAttribute("data-chapter", String.valueOf(n));
    }
}

public class Title extends BaseElement {
    
    public Title() {
        super("h1");
        setAttribute("class", "title");
    }
}
```

The subclass calls inherited methods. If attached to a tree, those calls get tracked automatically. The subclass doesn't need to know anything about tracking.

## 6. DOMBatchTree Class

### 6.1 Constructor

Takes a callback that receives generated JavaScript:

```java
public DOMBatchTree(Consumer<String> jsCallback)
```

The tree doesn't know about webview. It just produces JS and hands it to the callback.

### 6.2 State

- Root element (html)
- Head element
- Body element
- Index of all elements by id (for fast lookup)
- Change log (list of recorded changes)
- JS callback

### 6.3 Core Methods

- `getRoot()` - returns html element
- `getHead()` - returns head element
- `getBody()` - returns body element
- `getElementById(id)` - lookup element by id
- `generateUpdateJS()` - produces JS for pending changes, clears log, returns string (may be empty)
- `flushUpdates()` - calls generateUpdateJS(), if non-empty calls callback
- `getSnapshot()` - produces complete HTML string for initial load

### 6.4 Change Recording Methods

Called by elements when mutated:

- `recordCreate(element)` - element and its subtree added to tree
- `recordRemove(element)` - element removed from tree
- `recordSetAttribute(element, name, value)`
- `recordRemoveAttribute(element, name)`
- `recordSetText(element, text)`

### 6.5 Convenience Methods

```java
public IElement createEditor() {
    BaseElement editor = new BaseElement("div");
    editor.setAttribute("id", "editor");
    editor.setAttribute("contenteditable", "true");
    getBody().addChild(editor);
    return editor;
}

public IElement getEditor() {
    return getElementById("editor");
}
```

## 7. ID Generation

Compact 4-character IDs using multiplicative permutation for scrambled appearance.

### 7.1 Algorithm

```
ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
SPACE = 62^4 = 14,776,336
MULTIPLIER = 5654321 (coprime to 62)
OFFSET = 8372819

scrambled = (counter * MULTIPLIER + OFFSET) % SPACE
encode scrambled to base62, 4 characters
```

Output looks random but is deterministic: `4oAV`, `Vksq`, `wgsL`, `Ndsg`...

### 7.2 On Load

1. Read all IDs from document
2. Decode each ID back to its counter value (reverse the permutation)
3. Find max
4. Set counter = max + 1

No need to store counter separately. It's encoded in the IDs themselves.

### 7.3 Rationale

IDs should not reveal creation order. Elements can change order in the document, but their ID is permanent for lifetime of the document.

## 8. JavaScript Generation

### 8.1 generateUpdateJS()

Walks the change log and produces minimal JavaScript. Always clears the log after generating, even if result is empty.

Output types:
- Creates: `document.createElement()`, set id, set attributes, set text, `appendChild()`
- Removes: `element.remove()`
- Attribute changes: `setAttribute()` or `removeAttribute()`
- Text changes: `textContent = ...`

Wrapped in IIFE to avoid polluting global scope.

**Example: Creating a chapter with title**

```javascript
(function(){
var e1=document.createElement('div');
e1.id='4oAV';
e1.setAttribute('class','chapter');
e1.setAttribute('data-chapter','1');
var e2=document.createElement('h1');
e2.id='Vksq';
e2.setAttribute('class','title');
e2.textContent='Introduction';
e1.appendChild(e2);
document.getElementById('editor').appendChild(e1);
})();
```

**Example: Attribute and text changes**

```javascript
(function(){
document.getElementById('Vksq').textContent='Introduction to the Problem';
document.getElementById('4oAV').setAttribute('data-page','5');
})();
```

### 8.2 flushUpdates()

Convenience method that generates JS and sends it to the callback:

```java
public void flushUpdates() {
    String js = generateUpdateJS();
    if (!js.isEmpty()) {
        jsCallback.accept(js);
    }
}
```

If no changes pending, callback is not called.

### 8.3 getSnapshot()

Produces complete HTML document for initial WebView load:

```html
<!DOCTYPE html>
<html>
<head>
  <style>...</style>
</head>
<body>
  <div id="editor" contenteditable="true">
    ...
  </div>
</body>
</html>
```

## 9. Usage Example

```java
// Create tree with callback
DOMBatchTree tree = new DOMBatchTree(js -> webview.executeScript(js));
tree.createEditor();

// Build elements (not yet attached, no tracking)
Chapter chapter = new Chapter();
chapter.setNumber(1);
chapter.setTitle("Introduction");

// Attach to tree (now tracking begins)
tree.getEditor().addChild(chapter);

// Flush changes to webview
tree.flushUpdates();

// Later modifications (tracked)
chapter.setTitle("Introduction to the Problem");
chapter.setAttribute("data-page", "5");

// Flush changes
tree.flushUpdates();
```

## 10. Implementation Notes

- Java language level 11
- No sealed interfaces or records
- Properly escape strings in generated JS (quotes, newlines, backslashes)
- Root element corresponds to html, body corresponds to existing browser body
- `generateUpdateJS()` always clears the change log
- `flushUpdates()` skips callback if no changes
