/**
 * Bridge between TinyMCE editor and Java (DS_WebView2).
 *
 * JS -> Java: chrome.webview.postMessage(JSON)
 * Java -> JS: executeScript() calling window functions
 */

// True while getContentForSave() is committing the typing burst into the undo
// manager. Suppresses dirty/change relays to Java that fire as a side effect
// of undoManager.add() — otherwise they race against the subsequent
// setDirty(false) from Java and re-dirty the document.
var savingInProgress = false;

// =========================================================================
// Java -> JS functions (called via executeScript)
// =========================================================================

function getContent() {
    var editor = tinymce.activeEditor;
    return editor ? editor.getContent() : '';
}

// Returns {html, caret}: the editor HTML (same as getContent) plus the index
// in that HTML matching the current editor caret. Briefly inserts a plain-text
// marker at the caret, serializes, locates it, then removes the marker and
// restores the caret + dirty state. Non-destructive: the marker is added and
// removed leaving identical content, so html equals a normal getContent() and
// the doc is never left dirty by a refresh.
function getSourceWithCaret() {
    var ed = tinymce.activeEditor;
    if (!ed) return JSON.stringify({ html: '', caret: -1 });

    var MARKER = '@@MCE_CARET_a7f3e9@@';
    var wasDirty = ed.isDirty();
    var bm = ed.selection.getBookmark(2, true);
    var caret = -1;
    var html = '';

    savingInProgress = true;
    try {
        ed.selection.collapse(true);
        var rng = ed.selection.getRng();
        var node = ed.getDoc().createTextNode(MARKER);
        rng.insertNode(node);

        html = ed.getContent();
        caret = html.indexOf(MARKER);
        if (caret >= 0) {
            html = html.slice(0, caret) + html.slice(caret + MARKER.length);
        }

        var parent = node.parentNode;
        if (parent) {
            parent.removeChild(node);
            parent.normalize();
        }
        ed.selection.moveToBookmark(bm);
    } finally {
        ed.setDirty(wasDirty);
        savingInProgress = false;
    }

    return JSON.stringify({ html: html, caret: caret });
}

// Called by Java's save path. Commits any pending typing-burst into a new
// undo level so the undo manager's "last level" matches what we're about to
// persist. Without this, the next non-typing keystroke after save (e.g. an
// arrow key, tinymce.js:26746→22912) would discover content drift from the
// last undo level, push a new level, and re-fire setDirty(true) at
// tinymce.js:22953 — flipping the doc back to dirty. undoManager.add() is
// idempotent (tinymce.js:22923) so it's safe when nothing is pending.
function getContentForSave() {
    var editor = tinymce.activeEditor;
    if (!editor) return '';
    savingInProgress = true;
    try {
        editor.undoManager.add();
    } finally {
        savingInProgress = false;
    }
    return editor.getContent();
}

function setContent(html) {
    var editor = tinymce.activeEditor;
    if (editor) {
        editor.setContent(html);
        editor.undoManager.clear();
        editor.setDirty(false);
    }
}

// Toggle the browser's native spellchecker (red squiggles) for the editor body.
function setSpellcheck(on) {
    var ed = tinymce.activeEditor;
    if (!ed) return;
    var body = ed.getBody();
    if (!body) return;
    body.spellcheck = !!on;
    body.setAttribute('spellcheck', on ? 'true' : 'false');
    // Nudge Chromium to re-evaluate squiggles on existing content, but only
    // re-focus if the editor already had focus (don't steal focus).
    try {
        if (ed.hasFocus && ed.hasFocus()) { body.blur(); ed.focus(); }
    } catch (e) {}
}

// Scroll the editor content window to a vertical offset (after layout settles).
function setScrollTop(y) {
    var editor = tinymce.activeEditor;
    if (!editor) return;
    requestAnimationFrame(function () {
        try { editor.getWin().scrollTo(0, y); } catch (e) {}
    });
}

function isDirty() {
    var editor = tinymce.activeEditor;
    return editor ? editor.isDirty() : false;
}

function setDirty(flag) {
    var editor = tinymce.activeEditor;
    if (editor) {
        editor.setDirty(flag);
    }
}

function insertSnippet(text) {
    var editor = tinymce.activeEditor;
    if (!editor) return;
    var escaped = text
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/\r\n/g, '\n')
        .replace(/\n/g, '<br>');
    editor.execCommand('mceInsertContent', false, escaped);
    editor.setDirty(true);
    postToJava('dirty', true);
    editor.focus();
}

// =========================================================================
// JS -> Java event posting
// =========================================================================

function postToJava(type, data) {
    try {
        var msg = { type: type };
        if (data !== undefined) {
            msg.value = data;
        }
        chrome.webview.postMessage(JSON.stringify(msg));
    } catch (e) {
        console.error('postToJava failed:', e);
    }
}

// =========================================================================
// TinyMCE event wiring (called from editor.html setup callback)
// =========================================================================

function setupEditorBridge(editor) {
    editor.on('dirty', function () {
        if (savingInProgress) return;
        postToJava('dirty', true);
    });

    editor.on('change', function () {
        if (savingInProgress) return;
        if (editor.isDirty()) {
            postToJava('dirty', true);
        }
    });

    // TinyMCE's undo$1 (tinymce.js:23000) unconditionally calls setDirty(true)
    // after rolling back, even when the rollback returns to the original
    // baseline. If after undo there are no more undo levels available, the
    // editor is at its load-time state — clear dirty and tell Java.
    editor.on('Undo', function () {
        if (!editor.undoManager.hasUndo()) {
            editor.setDirty(false);
            postToJava('dirty', false);
        }
    });

    // Ctrl+S save
    editor.addShortcut('ctrl+s', 'Save', function () {
        postToJava('save');
    });

    // Tab: insert 4 spaces in normal text and code blocks.
    // Keep TinyMCE defaults inside lists (indent) and tables (cell navigation).
    // Shift+Tab outside lists/tables removes up to 4 spaces before the cursor.
    editor.on('keydown', function (e) {
        if (e.keyCode !== 9) return;          // 9 = Tab
        if (isInListOrTable(editor)) return;  // let default handle it

        e.preventDefault();

        if (e.shiftKey) {
            outdentSpaces(editor);
        } else {
            indentSpaces(editor);
        }
    });

    // Backspace/Delete in a code block that holds only whitespace/nbsp:
    // remove the whole <pre> element. TinyMCE treats such a pre as non-empty
    // (the nbsp is significant inside a whitespace-preserve element), so its
    // own delete logic never removes the block. Remove it directly.
    editor.on('keydown', function (e) {
        if (e.keyCode !== 8 && e.keyCode !== 46) return;  // 8 Backspace, 46 Delete
        var block = getEmptyCodeBlockAtCaret(editor);
        if (!block) return;
        e.preventDefault();
        removeBlockElement(editor, block);
        editor.setDirty(true);
    });

    // Post ready AFTER editor is fully initialized (not during setup)
    editor.on('init', function () {
        postToJava('ready');
        // Report content scroll position (throttled) so Java can persist it.
        var win = editor.getWin();
        var scrollTimer = null;
        win.addEventListener('scroll', function () {
            if (scrollTimer) return;
            scrollTimer = setTimeout(function () {
                scrollTimer = null;
                postToJava('scroll', win.scrollY);
            }, 200);
        });
    });
}

// Returns the <div class="code-block"> containing the caret if it has no
// content other than whitespace/nbsp/<br>, else null.
function getEmptyCodeBlockAtCaret(editor) {
    var node = editor.selection.getNode();
    var block = editor.dom.getParent(node, 'div.code-block');
    if (!block) return null;
    var text = (block.textContent || '').replace(/[\s ]/g, '');
    return text === '' ? block : null;
}

// Remove a block element and place the caret in the nearest sibling block,
// or a new empty paragraph if there is none.
function removeBlockElement(editor, block) {
    var target = block.previousElementSibling || block.nextElementSibling;
    var placeAtStart = !block.previousElementSibling;
    editor.dom.remove(block);
    if (target) {
        editor.selection.select(target, true);
        editor.selection.collapse(placeAtStart);
    } else {
        var p = editor.dom.create('p', {}, '<br data-mce-bogus="1">');
        editor.getBody().appendChild(p);
        editor.selection.setCursorLocation(p, 0);
    }
}

function isInListOrTable(editor) {
    var node = editor.selection.getNode();
    var ancestors = editor.dom.getParents(node);
    for (var i = 0; i < ancestors.length; i++) {
        var tag = ancestors[i].nodeName;
        if (tag === 'LI' || tag === 'OL' || tag === 'UL'
                || tag === 'TABLE' || tag === 'TD' || tag === 'TH') {
            return true;
        }
    }
    return false;
}

// Insert 4 spaces at the caret via direct range manipulation. Avoids
// execCommand('mceInsertContent') which, on an empty line, reparses the
// block and collapses it. If the caret is in a text node, insert into it;
// otherwise insert a fresh text node at the range and place the caret after.
function indentSpaces(editor) {
    var INDENT = '    ';
    var rng = editor.selection.getRng();
    if (!rng.collapsed) {
        rng.deleteContents();
    }
    var node = rng.startContainer;
    var offset = rng.startOffset;
    var newRng = editor.dom.createRng();
    if (node.nodeType === 3) {
        node.insertData(offset, INDENT);
        newRng.setStart(node, offset + INDENT.length);
    } else {
        var textNode = editor.getDoc().createTextNode(INDENT);
        rng.insertNode(textNode);
        newRng.setStart(textNode, INDENT.length);
    }
    newRng.collapse(true);
    editor.selection.setRng(newRng);
    editor.setDirty(true);
}

function outdentSpaces(editor) {
    var rng = editor.selection.getRng();
    if (!rng.collapsed) return;
    var node = rng.startContainer;
    if (node.nodeType !== 3) return;  // text node only
    var offset = rng.startOffset;
    if (offset === 0) return;
    var text = node.nodeValue;
    var removeCount = 0;
    while (removeCount < 4 && offset - removeCount - 1 >= 0
            && text.charAt(offset - removeCount - 1) === ' ') {
        removeCount++;
    }
    if (removeCount === 0) return;
    node.nodeValue = text.substring(0, offset - removeCount) + text.substring(offset);
    var newRng = editor.dom.createRng();
    newRng.setStart(node, offset - removeCount);
    newRng.setEnd(node, offset - removeCount);
    editor.selection.setRng(newRng);
    editor.setDirty(true);
}
