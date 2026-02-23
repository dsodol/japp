# DSML Core Class Hierarchy and Relationships

## Overview

The `dsml.core` package implements a rich text document model for the DSML (DS Markup Language) editor. The architecture follows a block-based document structure where content is organized hierarchically, with blocks containing other blocks or text runs.

---

## Class Hierarchy Diagram

```
TextBlock (base)
    │
    └── BlockWithOwnHeight
            │
            ├── StructuralBlock (container with children)
            │       │
            │       └── SemanticBlock (abstract - content containers)
            │               │
            │               ├── ContinuousSemanticBlock
            │               │       └── HardPar (paragraph)
            │               │
            │               └── StructuredSemanticBlock
            │                       └── DsmlGenericDocument
            │                               └── DsmlDocument
            │
            └── SoftPar (text line with word-wrap)

TextRun (inline text span within SoftPar)
    └── EOL (end-of-line marker)

TextRun.CharBox (individual character)
    ├── TextRun.NullCharBox (placeholder)
    └── EOL.EolCharBox (end marker character)
```

---

## Core Classes

### 1. TextBlock (Base Class)
**File:** `TextBlock.java`

The root class for all document elements. Provides:

| Property | Type | Description |
|----------|------|-------------|
| `id` | `String` | Unique identifier for serialization/lookup |
| `parent` | `TextBlock` | Reference to parent block |
| `document` | `DsmlGenericDocument` | Reference to owning document |
| `cascadingTextStyle` | `CascadingTextStyle` | Style overrides that cascade to children |
| `textStyle` | `TextStyle` | Computed style (from parent + overrides) |
| `fontRef` | `IFontRef` | Cached font reference for rendering |
| `showBorder` | `boolean` | Debug border display flag |
| `minWidth` | `int` | Minimum width for layout |

**Key Methods:**
- `pullParentTextStyle()` - Recomputes style from parent cascade
- `buildAncestorChain()` - Creates linked list of ancestors to root
- `toHtml()` / `copyRangeToHtml()` - HTML serialization
- `deepCopy()` - Creates independent copy for clipboard

---

### 2. BlockWithOwnHeight
**File:** `BlockWithOwnHeight.java`

Extends `TextBlock` with dimensional layout capabilities.

| Property | Type | Description |
|----------|------|-------------|
| `outerArea` | `OuterArea` | Full bounding box (left, right, top, height) |
| `clientArea` | `ClientArea` | Content area after borders/indents |
| `indents` | `Indents` | Margin spacing |
| `contentIndents` | `Indents` | Padding within content area |
| `backgroundColor` | `int` | Fill color (GDI32 RGB) |
| `indexInParentsChildren` | `int` | Position in parent's children list |
| `inSelection` | `boolean` | Whether block is part of selection |

**Layout Flow:**
1. `calcMinWidth()` - Determines minimum required width
2. `doCalcDimensions()` - Computes full layout (clientArea from outerArea)
3. `render()` - Draws to surface using computed positions

---

### 3. StructuralBlock
**File:** `StructuralBlock.java`

Container block that manages child blocks.

| Property | Type | Description |
|----------|------|-------------|
| `children` | `List<BlockWithOwnHeight>` | Ordered child blocks |
| `insertionBarHeight` | `int` | Height of insertion indicator (edit mode) |

**Child Management:**
- `add(child)` - Appends child, sets `indexInParentsChildren`
- `insertChildAt(index, child)` - Inserts at position
- `removeChild(child)` - Removes and relocates focus if needed
- `findChildAtY(y)` - Binary search for child at Y coordinate

**Layout:** Iterates children vertically, stacking their `outerArea` values.

---

### 4. SemanticBlock (Abstract)
**File:** `SemanticBlock.java`

Abstract base for content-bearing blocks. Enforces containment rules via:

```java
protected abstract boolean isAllowedChild(TextBlock child);
```

Subclasses define what children they accept.

---

### 5. ContinuousSemanticBlock
**File:** `ContinuousSemanticBlock.java`

For blocks with continuous text flow (no paragraph breaks inside).

**Rule:** Only allows `SoftPar` children by default.

**Example:** `HardPar` (a paragraph containing soft-wrapped lines)

---

### 6. StructuredSemanticBlock
**File:** `StructuredSemanticBlock.java`

For blocks that can contain paragraphs and other structured content.

**Rule:** Allows any child type.

**Example:** `DsmlGenericDocument` (the root document)

---

### 7. HardPar (Paragraph)
**File:** `HardPar.java`

A logical paragraph - the primary content container.

| Property | Type | Description |
|----------|------|-------------|
| `horizontalAlignment` | `HorizontalAlignment` | LEFT, CENTER, RIGHT |

**Contains:** One or more `SoftPar` children (soft line breaks via Shift+Enter create additional SoftPars within same HardPar).

**Factory Methods:**
- `createWithText(parent, text)` - Creates paragraph with initial text

---

### 8. SoftPar (Soft Paragraph / Text Line)
**File:** `SoftPar.java` (~900 lines)

The core text container - a semantic line that word-wraps into physical lines.

| Property | Type | Description |
|----------|------|-------------|
| `textRuns` | `DoubleLinkedList<TextRun>` | Styled text spans |
| `eol` | `EOL` | End-of-line marker (always last run) |
| `lastCharBox` | `TextRun.CharBox` | Points to EOL's CharBox |
| `physicalLines` | `ArrayList<PhysicalLine>` | Word-wrapped line segments |
| `caretBox` | `TextRun.CharBox` | Current caret position |
| `horizontalAlignment` | `HorizontalAlignment` | Text alignment |

**Inner Class: `PhysicalLine`**
- Represents one wrapped line
- Contains `CharBox` references for that line
- Tracks `y`, `height`, `ascent`, `alignmentOffset`

**Inner Class: `UnbreakableSegment`**
- Word-level segment for word-wrap algorithm
- Fields: `length`, `width`, `firstCharBox`, `lastCharBox`

**Layout Algorithm:**
1. `calcCharBoxesWidths()` - Measure each character
2. `buildUnbreakableSegments()` - Group into words
3. `doCalcDimensionsIfNotEmpty()` - Word-wrap into PhysicalLines

**Navigation:**
- `handleArrowRight/Left/Up/Down()` - Caret movement
- `handleCtrlArrowRight/Left()` - Word-by-word movement
- `handleHome/End()` - Line start/end

---

### 9. TextRun (Inline Text Span)
**File:** `TextRun.java`

A contiguous run of text with uniform styling.

| Property | Type | Description |
|----------|------|-------------|
| `charBoxes` | `DoubleLinkedList<CharBox>` | Character chain |
| `next` / `prev` | `TextRun` | Links in SoftPar's run list |

**Inner Class: `CharBox`**
- Single character with position/metrics
- Fields: `ch`, `x`, `width`, `indexInSoftPar`, `physicalLine`
- Methods: `render()`, `getDocX/Y()`, `getDrawX/Y()`

**Inner Class: `NullCharBox`**
- Placeholder in empty runs
- Zero width unless it's the caret position

**Editing:**
- `append(char/String)` - Add characters
- `insertBefore/After(charBox, char)` - Insert at position
- `splitTextRunAt(charBox)` - Split for style changes
- `copyTo(targetSoftPar)` - Clone run to another SoftPar

---

### 10. EOL (End of Line)
**File:** `EOL.java`

Special `TextRun` marking line end. Always last in `SoftPar.textRuns`.

Contains single `EolCharBox` with '¶' character.

---

### 11. DsmlGenericDocument
**File:** `DsmlGenericDocument.java` (~700 lines)

The root document block and editing coordinator.

| Property | Type | Description |
|----------|------|-------------|
| `dsmlIdGenerator` | `DsmlIdGenerator` | Unique ID generator |
| `drawingSurface` | `IDrawingSurface` | Rendering target |
| `focusedSoftPar` | `SoftPar` | Block with caret |
| `selectionAnchor` | `TextRun.CharBox` | Selection start point |
| `selectionRange` | `CharBoxRange` | Current selection |
| `undoStack` | `UndoStack` | Undo history |
| `editActionsQueue` | `ArrayDeque<EditAction>` | Pending edit operations |
| `recalcNeeded` | `boolean` | Layout invalidation flag |
| `contentChanged` | `boolean` | Dirty flag for save detection |

**Selection API:**
- `onClickAt(docX, docY)` - Place caret
- `onDragTo(docX, docY)` - Extend selection
- `onDoubleClickAt()` - Select word
- `clearSelection()` / `updateSelection()`

**Editing:**
- `handleKeyEvent(Event)` - Main keyboard handler
- `edit(EditAction)` - Execute edit with undo support
- `undo()` - Restore previous state
- `deleteSelection()` - Remove selected content

---

### 12. DsmlDocument
**File:** `DsmlDocument.java`

Concrete document implementation.

**Method:** `initNewEmptyDocument()` - Creates initial HardPar→SoftPar structure.

---

### 13. DsmlEditorBase
**File:** `DsmlEditorBase.java` (~800 lines)

SWT widget that hosts and renders the document.

| Property | Type | Description |
|----------|------|-------------|
| `document` | `DsmlGenericDocument` | The document being edited |
| `capsLockHook` | `KeyboardHook` | Low-level keyboard interceptor |
| `genericContextMenu` | `Menu` | Right-click menu |
| `onContentChanged` | `Runnable` | Content change callback |
| `onSelectionChanged` | `Runnable` | Selection change callback |

**Event Handling:**
- Mouse: click, drag, double-click → document selection API
- Keyboard: navigation, typing → document key handling
- Auto-scroll during drag selection
- Caret blink timer
- Periodic backup timer

---

## Supporting Classes

### CharBoxRange
**File:** `CharBoxRange.java`

Represents a selection between two CharBoxes.

| Property | Description |
|----------|-------------|
| `start` | First CharBox in selection |
| `end` | Last CharBox in selection |
| `nextAfterEnd` | CharBox after selection (caret position) |
| `commonAncestor` | Shared parent of start/end |
| `blocksInBetween` | Blocks fully inside selection |

**Operations:**
- `buildTextRuns()` - Split runs at boundaries for styling
- `applyStyle(field, value)` - Apply formatting
- `deleteSelection()` - Remove content and join

---

### AncestorChain / AncestorChainItem
**Files:** `AncestorChain.java`, `AncestorChainItem.java`

Linked list representing path from root to a block.

Used for:
- Finding common ancestors
- Key event delegation up the tree
- Block path serialization

---

### BlockPairChains
**File:** `BlockPairChains.java`

Given two blocks, finds their common ancestor and determines order.

---

### CascadingTextStyle / CascadingFontStyle
**Files:** `cascading_text_style/CascadingTextStyle.java`, `CascadingFontStyle.java`

Style override system. Fields set to `null` inherit from parent.

| CascadingTextStyle Fields | CascadingFontStyle Fields |
|---------------------------|---------------------------|
| color | fontName, size |
| bgStyle | bold, italic |
| subSuperScript | underline, strike |

**Methods:**
- `buildFromParent(parentStyle)` - Merge with parent
- `isEmpty()` - No overrides set
- `absorb(other)` - Merge another style's overrides

---

### Edit Actions & Undo
**Files:** `edit_actions/EditAction.java`, `EditContext.java`, `UndoAction.java`, `UndoEntry.java`

Command pattern for editing operations.

**Flow:**
1. `document.edit(new EA_KeyPress(...))` - Queue action
2. `EditAction.apply(EditContext)` - Execute, create undo
3. `EditContext.addUndoAction(...)` - Record for undo
4. On Ctrl+Z: `undoStack.pop().restore()`

---

### Layout Geometry
**Files:** `OuterArea.java`, `ClientArea.java`, `Indents.java`

| Class | Purpose |
|-------|---------|
| `OuterArea` | Full bounding box (left, right, top, height) |
| `ClientArea` | Content area (available width, actual height) |
| `Indents` | Four-sided spacing (top, right, bottom, left) |

---

### DoubleLinkedList<T>
**File:** `DoubleLinkedList.java`

Generic doubly-linked list used for:
- `SoftPar.textRuns` (TextRun chain)
- `TextRun.charBoxes` (CharBox chain)
- `AncestorChain` (ancestor path)

---

## Key Relationships Diagram

```
DsmlEditorBase (SWT widget)
       │ owns
       ▼
DsmlGenericDocument (root block + edit coordinator)
       │ contains
       ▼
StructuralBlock children (HardPar, Heading, List, etc.)
       │ contains
       ▼
SoftPar (text line)
       │ contains
       ▼
TextRun chain (styled spans)
       │ contains
       ▼
CharBox chain (individual characters)
```

---

## Design Patterns Used

1. **Composite Pattern**: TextBlock hierarchy forms a tree
2. **Command Pattern**: EditAction for undoable operations
3. **Chain of Responsibility**: Key events bubble up via AncestorChain
4. **Cascading Styles**: CSS-like style inheritance via CascadingTextStyle
5. **Double-Linked Lists**: For efficient insertion/removal in runs and charboxes
