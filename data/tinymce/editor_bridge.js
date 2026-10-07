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
    return editor ? getContentShielded(editor) : '';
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

        html = getContentShielded(ed);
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
        // Removing the marker and normalize() merged text nodes: rebuild the Elog ranges once more.
        elogRebuildRanges(ed);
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
        return getContentShielded(editor);
    } finally {
        savingInProgress = false;
    }
}

// getContent() re-parses the body innerHTML through the whitespace-collapsing
// DomParser (tinymce.js getHtmlFromNode -> htmlParser.parse), which destroys
// code-block indentation BEFORE it ever reaches the file — the save-side twin
// of the load-side collapse. Shield: live spaces -> nbsp through the
// serializer's parse, restore the live DOM, then turn the nbsp back into
// plain spaces in the output string so the file contains real spaces.
function getContentShielded(editor) {
    // The shield rewrites text-node values (' ' <-> nbsp); rewriting the node
    // that holds the caret collapses the selection to the node start (caret
    // jumps to line begin on Ctrl+S). The swap is 1:1 per character and
    // changes no structure, so the original containers/offsets stay valid —
    // capture them and re-apply after the round trip.
    var sel = null;
    if (editor.getBody() && editor.getBody().querySelector('div.code-block')) {
        try {
            var r = editor.selection.getRng();
            sel = { sc: r.startContainer, so: r.startOffset, ec: r.endContainer, eo: r.endOffset };
        } catch (e) {}
    }
    shieldCodeBlockSpaces(editor);
    var html;
    try {
        html = editor.getContent();
    } finally {
        unprotectCodeBlockWhitespace(editor);
        if (sel) {
            try {
                var rng = editor.getDoc().createRange();
                rng.setStart(sel.sc, sel.so);
                rng.setEnd(sel.ec, sel.eo);
                editor.selection.setRng(rng);
            } catch (e) {}
        }
    }
    // The shield's nodeValue rewrites collapse every live Range inside the
    // rewritten nodes (DOM "replace data"), which empties the Elog highlights.
    elogRebuildRanges(editor);
    return restoreCodeBlockSpacesInHtml(html);
}

// Code blocks hold code, not prose: Chromium's spellchecker would squiggle every
// identifier in them, which looks exactly like the Elog error underline. They are
// exempted in the live DOM (spellcheck is inherited, so the body's setting stops
// at the block); the attribute is stripped from the saved HTML by
// restoreCodeBlockSpacesInHtml, so the file stays as it was.
function exemptCodeBlocksFromSpellcheck(editor) {
    var doc = editor.getDoc();
    if (!doc) return;
    var blocks = doc.querySelectorAll('div.code-block');
    for (var i = 0; i < blocks.length; i++) {
        if (blocks[i].getAttribute('spellcheck') !== 'false') blocks[i].setAttribute('spellcheck', 'false');
    }
}

function shieldCodeBlockSpaces(editor) {
    var doc = editor.getDoc();
    if (!doc) return;
    var blocks = doc.querySelectorAll('div.code-block');
    for (var i = 0; i < blocks.length; i++) {
        shieldSpacesIn(blocks[i]);
    }
}

function shieldSpacesIn(node) {
    if (node.nodeType === 3) {
        if (node.nodeValue.indexOf(' ') >= 0) {
            node.nodeValue = node.nodeValue.split(' ').join(NBSP);
        }
        return;
    }
    if (node.nodeType !== 1 || isBogusAll(node)) return;
    for (var c = node.firstChild; c; c = c.nextSibling) shieldSpacesIn(c);
}

// Turn the shield's &nbsp; back into plain spaces inside code blocks of a
// serialized HTML string (the live DOM is restored separately).
function restoreCodeBlockSpacesInHtml(html) {
    try {
        if (html.indexOf('code-block') < 0) return html;
        var doc = new DOMParser().parseFromString(html, 'text/html');
        var blocks = doc.querySelectorAll('div.code-block');
        if (blocks.length === 0) return html;
        for (var i = 0; i < blocks.length; i++) {
            restoreSpacesIn(blocks[i]);
            blocks[i].removeAttribute('spellcheck');  // the live-DOM exemption, not part of the document
        }
        return doc.body.innerHTML;
    } catch (e) {
        return html;
    }
}

function setContent(html) {
    var editor = tinymce.activeEditor;
    if (editor) {
        editor.setContent(preprocessLoadedHtml(html));
        unprotectCodeBlockWhitespace(editor);
        editor.undoManager.clear();
        editor.setDirty(false);
    }
}

// One DOMParser pass over the loaded file: scrub Word-paste artifacts that
// older pastes left on disk, then shield code-block whitespace for the parse.
function preprocessLoadedHtml(html) {
    try {
        var doc = new DOMParser().parseFromString(html, 'text/html');
        scrubWordJunkIn(doc.body);
        var blocks = doc.querySelectorAll('div.code-block');
        for (var i = 0; i < blocks.length; i++) {
            protectWhitespaceIn(blocks[i], doc);
        }
        return doc.body.innerHTML;
    } catch (e) {
        return html;
    }
}

// =========================================================================
// Word-paste artifact scrubbing
//
// Word's HTML clipboard carries <span lang="EN-US">, class="MsoNormal",
// mso-* style properties and <o:p>-style namespace elements. The open-source
// TinyMCE pastes them through (Word laundering is in the paid PowerPaste).
// Used on paste (PastePreProcess), on load (preprocessLoadedHtml) and on
// demand (TMC Tools > Clean Word artifacts).
// =========================================================================

// Scrub root's subtree in place; returns the number of removals.
function scrubWordJunkIn(root) {
    var removed = 0;
    var els = [];
    (function collect(n) {
        for (var c = n.firstChild; c; c = c.nextSibling) {
            if (c.nodeType !== 1 || isBogusAll(c)) continue;
            els.push(c);
            collect(c);
        }
    })(root);

    for (var i = 0; i < els.length; i++) {
        var el = els[i];
        // Word namespace elements (<o:p> etc.): unwrap entirely.
        if (el.tagName.indexOf(':') >= 0) {
            unwrapElement(el);
            removed++;
            continue;
        }
        if (el.hasAttribute('lang')) { el.removeAttribute('lang'); removed++; }
        if (el.hasAttribute('xml:lang')) { el.removeAttribute('xml:lang'); removed++; }
        removed += stripMsoStyleProps(el, 'style');
        // TinyMCE treats data-mce-style as canonical on serialize — clean it
        // too or the junk reappears in the output.
        removed += stripMsoStyleProps(el, 'data-mce-style');
        removed += stripMsoClasses(el);
        // A span left with no attributes wraps nothing useful: unwrap.
        if (el.tagName === 'SPAN' && el.attributes.length === 0) {
            unwrapElement(el);
            removed++;
        }
    }
    return removed;
}

function stripMsoStyleProps(el, attr) {
    var style = el.getAttribute(attr);
    if (!style || style.toLowerCase().indexOf('mso-') < 0) return 0;
    var kept = [];
    var dropped = 0;
    var parts = style.split(';');
    for (var i = 0; i < parts.length; i++) {
        var p = parts[i].trim();
        if (!p) continue;
        if (/^mso-/i.test(p)) { dropped++; continue; }
        kept.push(p);
    }
    if (dropped === 0) return 0;
    if (kept.length > 0) el.setAttribute(attr, kept.join('; '));
    else el.removeAttribute(attr);
    return dropped;
}

function stripMsoClasses(el) {
    var cls = el.getAttribute('class');
    if (!cls || cls.indexOf('Mso') < 0) return 0;
    var kept = [];
    var dropped = 0;
    var parts = cls.split(/\s+/);
    for (var i = 0; i < parts.length; i++) {
        if (!parts[i]) continue;
        if (parts[i].indexOf('Mso') === 0) { dropped++; continue; }
        kept.push(parts[i]);
    }
    if (dropped === 0) return 0;
    if (kept.length > 0) el.setAttribute('class', kept.join(' '));
    else el.removeAttribute('class');
    return dropped;
}

function unwrapElement(el) {
    var parent = el.parentNode;
    if (!parent) return;
    while (el.firstChild) parent.insertBefore(el.firstChild, el);
    parent.removeChild(el);
}

// On-demand scrub of the live document (app menu: TMC Tools > Clean Word
// Artifacts). Returns the removal count; also reports via a notification.
function cleanWordJunk() {
    var editor = tinymce.activeEditor;
    if (!editor) return 0;
    var count = 0;
    editor.undoManager.transact(function () {
        count = scrubWordJunkIn(editor.getBody());
    });
    if (count > 0) editor.setDirty(true);
    editor.notificationManager.open({
        text: count > 0
                ? 'Removed ' + count + ' Word artifact' + (count === 1 ? '' : 's')
                : 'No Word artifacts found',
        type: 'info',
        timeout: 2500
    });
    return count;
}

// ---- Code-block whitespace protection across the TinyMCE parser ----------
// The parser collapses whitespace in every element outside a fixed name-based
// preserve set (pre, code, ...); the whitespace_elements option to extend it
// was removed. Our code blocks are divs styled white-space:pre, so loading a
// file destroyed their indentation and raw newlines. Before handing HTML to
// editor.setContent, spaces in code blocks become nbsp and newlines become
// <br> (both parse-proof); after the parse the nbsp are turned back into real
// spaces in the live DOM, so editing and saving see ordinary spaces.

var NBSP = String.fromCharCode(160);

function protectCodeBlockWhitespace(html) {
    try {
        var doc = new DOMParser().parseFromString(html, 'text/html');
        var blocks = doc.querySelectorAll('div.code-block');
        if (blocks.length === 0) return html;
        for (var i = 0; i < blocks.length; i++) {
            protectWhitespaceIn(blocks[i], doc);
        }
        return doc.body.innerHTML;
    } catch (e) {
        return html;
    }
}

// True for a whitespace-only text node sitting next to a block element —
// that's the serializer's pretty-printing (TinyMCE writes '\n' before every
// p/div start tag; the Writer's indent option defaults to true), NOT content.
// It must stay untouched so the parser collapses it away, as it always did;
// converting it to <br> would inject a phantom blank line per paragraph on
// every save/load cycle.
function isFormattingWhitespace(node) {
    if (!/^[\s]*$/.test(node.nodeValue)) return false;
    var prev = node.previousSibling;
    var next = node.nextSibling;
    var prevBlock = prev && prev.nodeType === 1 && isLineBlock(prev);
    var nextBlock = next && next.nodeType === 1 && isLineBlock(next);
    return !!(prevBlock || nextBlock);
}

function protectWhitespaceIn(el, doc) {
    for (var c = el.firstChild; c; ) {
        var next = c.nextSibling;
        if (c.nodeType === 3) {
            if (isFormattingWhitespace(c)) { c = next; continue; }
            var t = c.nodeValue;
            if (t.indexOf('\n') >= 0) {
                var parts = t.split('\n');
                var frag = doc.createDocumentFragment();
                for (var p = 0; p < parts.length; p++) {
                    if (p > 0) frag.appendChild(doc.createElement('br'));
                    if (parts[p]) {
                        frag.appendChild(doc.createTextNode(parts[p].split(' ').join(NBSP)));
                    }
                }
                el.replaceChild(frag, c);
            } else if (t.indexOf(' ') >= 0) {
                c.nodeValue = t.split(' ').join(NBSP);
            }
        } else if (c.nodeType === 1) {
            protectWhitespaceIn(c, doc);
        }
        c = next;
    }
}

function unprotectCodeBlockWhitespace(editor) {
    var doc = editor.getDoc();
    if (!doc) return;
    var blocks = doc.querySelectorAll('div.code-block');
    for (var i = 0; i < blocks.length; i++) {
        restoreSpacesIn(blocks[i]);
    }
}

function restoreSpacesIn(node) {
    if (node.nodeType === 3) {
        if (node.nodeValue.indexOf(NBSP) >= 0) {
            node.nodeValue = node.nodeValue.split(NBSP).join(' ');
        }
        return;
    }
    if (node.nodeType !== 1 || isBogusAll(node)) return;
    for (var c = node.firstChild; c; c = c.nextSibling) restoreSpacesIn(c);
}

// Toggle the browser's native spellchecker (red squiggles) for the editor body.
function setSpellcheck(on) {
    var ed = tinymce.activeEditor;
    if (!ed) return;
    var body = ed.getBody();
    if (!body) return;
    body.spellcheck = !!on;
    body.setAttribute('spellcheck', on ? 'true' : 'false');
    exemptCodeBlocksFromSpellcheck(ed);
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

// =========================================================================
// Find/Replace — drives the searchreplace plugin's public API. The plugin's
// own dialog is disabled (editor.html removed_menuitems + the meta+f rebind
// in setupEditorBridge) because closing it scrolls the document: its onClose
// calls editor.focus(), which snaps the view to the stale pre-dialog
// selection. The Java find bar calls these functions instead; no editor
// focus is ever forced, so the scroll position stays put.
// =========================================================================

// Start a search session. Returns the match count (0 = not found).
function editorFind(term, matchCase) {
    var ed = tinymce.activeEditor;
    if (!ed) return 0;
    try { return ed.plugins.searchreplace.find(term, matchCase, false); }
    catch (e) { return 0; }
}

function editorFindNext() {
    var ed = tinymce.activeEditor;
    if (!ed) return;
    try { ed.plugins.searchreplace.next(); } catch (e) {}
}

function editorFindPrev() {
    var ed = tinymce.activeEditor;
    if (!ed) return;
    try { ed.plugins.searchreplace.prev(); } catch (e) {}
}

// Replace the current match (all=false) or every match (all=true).
// Returns true while more matches remain.
function editorReplace(text, all) {
    var ed = tinymce.activeEditor;
    if (!ed) return false;
    try { return ed.plugins.searchreplace.replace(text, true, all); }
    catch (e) { return false; }
}

// End the search session: unwraps the match markers, keeps the selection.
function editorFindDone() {
    var ed = tinymce.activeEditor;
    if (!ed) return;
    try { ed.plugins.searchreplace.done(); } catch (e) {}
}

// Single-line editor selection used to seed the find field ('' otherwise).
function getFindSeed() {
    var ed = tinymce.activeEditor;
    if (!ed) return '';
    var sel = '';
    try { sel = ed.selection.getContent({ format: 'text' }) || ''; } catch (e) {}
    if (sel.indexOf('\n') >= 0 || sel.length > 200) sel = '';
    return sel;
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
// Read-only edit hint
// =========================================================================

var readOnlyHintTimer = null;

// Caret position in viewport coordinates; falls back to the selection node,
// then to a fixed top-left spot. Works in readonly mode because TinyMCE 8
// keeps the body contenteditable and blocks edits at beforeinput instead.
function caretViewportPos(editor) {
    try {
        var rng = editor.selection.getRng();
        var rects = rng.getClientRects();
        if (rects && rects.length > 0) {
            return { x: rects[0].left, y: rects[0].bottom };
        }
        var r = rng.getBoundingClientRect();
        if (r && (r.left || r.top)) {
            return { x: r.left, y: r.bottom };
        }
        var node = editor.selection.getNode();
        if (node && node.getBoundingClientRect) {
            var nr = node.getBoundingClientRect();
            return { x: nr.left, y: nr.bottom };
        }
    } catch (e) {}
    return { x: 20, y: 20 };
}

// Brief "Read-only mode" popup near the caret. The div lives inside the
// editor body; data-mce-bogus="all" keeps it out of serialized content
// (getContent/save) like TinyMCE's own caret containers.
function showReadOnlyHint(editor) {
    var doc = editor.getDoc();
    var hint = doc.getElementById('ds-readonly-hint');
    if (!hint) {
        hint = doc.createElement('div');
        hint.id = 'ds-readonly-hint';
        hint.setAttribute('data-mce-bogus', 'all');
        hint.textContent = 'Read-only mode';
        var s = hint.style;
        s.position = 'absolute';
        s.zIndex = '10000';
        s.background = '#333';
        s.color = '#fff';
        s.padding = '3px 10px';
        s.borderRadius = '4px';
        s.font = '12px sans-serif';
        s.pointerEvents = 'none';
        s.whiteSpace = 'nowrap';
        s.boxShadow = '0 2px 6px rgba(0,0,0,0.3)';
        editor.getBody().appendChild(hint);
    }
    var pos = caretViewportPos(editor);
    var win = editor.getWin();
    hint.style.left = (pos.x + win.scrollX) + 'px';
    hint.style.top = (pos.y + win.scrollY + 6) + 'px';
    hint.style.display = 'block';
    if (readOnlyHintTimer) {
        clearTimeout(readOnlyHintTimer);
    }
    readOnlyHintTimer = setTimeout(function () {
        readOnlyHintTimer = null;
        if (hint.parentNode) {
            hint.style.display = 'none';
        }
    }, 2000);
}

// =========================================================================
// Spelling suggestions (context menu section, see setupEditorBridge)
// =========================================================================

// Context menu items for the word at `point` (iframe viewport coords of the
// right-click, or null for keyboard-triggered menus -> caret word). Empty
// array when there is nothing to offer, so the section stays hidden.
function spellingMenuItems(editor, point) {
    if (editor.mode.isReadOnly()) return [];
    var word = wordAtPoint(editor, point);
    if (!word) return [];
    var result = lookupSpelling(word.text);
    if (!result || !result.misspelled) return [];
    var items = result.suggestions.slice(0, 8).map(function (s) {
        return {
            type: 'item',
            text: s,
            onAction: function () { replaceWord(editor, word, s); }
        };
    });
    if (items.length === 0) {
        items.push({ type: 'item', text: 'No spelling suggestions', enabled: false, onAction: function () {} });
    }
    return items;
}

// Synchronous Java call; returns {misspelled, suggestions} or null when the
// host object is missing or the Windows spell checker is unavailable.
function lookupSpelling(word) {
    try {
        var host = chrome.webview.hostObjects.sync.tmcSpell;
        var json = host.suggest(word);
        return json ? JSON.parse(json) : null;
    } catch (e) {
        console.error('spelling lookup failed:', e);
        return null;
    }
}

// The word in the text node under `point` (falls back to the caret):
// {node, start, end, text} or null when the position is not inside a word.
// Word characters: letters, marks, digits, apostrophes (straight and curly).
function wordAtPoint(editor, point) {
    var doc = editor.getDoc();
    var node = null, offset = 0;
    if (point && doc.caretRangeFromPoint) {
        var hit = doc.caretRangeFromPoint(point.x, point.y);
        if (hit) { node = hit.startContainer; offset = hit.startOffset; }
    }
    if (!node || node.nodeType !== 3) {
        var rng = editor.selection.getRng();
        node = rng.startContainer;
        offset = rng.startOffset;
    }
    if (!node || node.nodeType !== 3) return null;

    var text = node.nodeValue;
    var curlyApos = String.fromCharCode(8217);
    var isWordChar = function (ch) {
        return ch === "'" || ch === curlyApos || /[\p{L}\p{M}\p{N}]/u.test(ch);
    };
    var isApos = function (ch) { return ch === "'" || ch === curlyApos; };

    var start = offset, end = offset;
    while (start > 0 && isWordChar(text.charAt(start - 1))) start--;
    while (end < text.length && isWordChar(text.charAt(end))) end++;
    // Apostrophes are word-internal only (don't), never leading/trailing quotes.
    while (start < end && isApos(text.charAt(start))) start++;
    while (end > start && isApos(text.charAt(end - 1))) end--;
    if (start === end) return null;
    return { node: node, start: start, end: end, text: text.substring(start, end) };
}

// Replace the word (captured when the menu opened) with `replacement` as one
// undo step. No-op if the text node has since left the document.
function replaceWord(editor, word, replacement) {
    if (!word.node.parentNode || word.end > word.node.nodeValue.length) return;
    var rng = editor.getDoc().createRange();
    rng.setStart(word.node, word.start);
    rng.setEnd(word.node, word.end);
    editor.undoManager.transact(function () {
        editor.selection.setRng(rng);
        editor.insertContent(editor.dom.encode(replacement));
    });
    editor.focus();
}

// =========================================================================
// Elog code blocks: div.code-block[data-lang="elog"]
// =========================================================================
// Java (TinyMceEditorFrame) asks ElogEditor's language client for the spans of
// each Elog block's text and answers through elogBlockAnalyzed(); the spans are
// painted with the CSS Custom Highlight API, so the DOM and the saved file stay
// as they are. "Edit in ElogEditor" posts a block's text to Java, which opens it
// in an ElogEditor tab; that tab's Save comes back through elogSetBlockText().
// Blocks are addressed by their index among the Elog blocks; a write-back also
// checks the text the tab was opened with, so a block moved or edited meanwhile
// is found again or refused rather than overwritten blindly.

var elogBlockTexts = [];    // text sent for analysis per Elog block index
var elogBlockSeqs = [];     // sequence number of the last request per block index
var elogBlockSpans = [];    // per block index: [[start, end, ink], ...] of the last answer, for rebuilding ranges
var elogBlockRanges = [];   // per block index: { ink: [Range, ...] } built from the spans
var elogAnalyzeTimer = null;
var elogAnalyzeSeq = 0;
var ELOG_INKS = ['keyword', 'predicate', 'comment', 'string', 'number', 'operator', 'bracket', 'error', 'warning'];

function elogBlocks(editor) {
    var doc = editor.getDoc();
    return doc ? Array.prototype.slice.call(doc.querySelectorAll('div.code-block[data-lang="elog"]')) : [];
}

// The block's text as ElogEditor sees it (one line per <p>, LF, nbsp as space)
// with its text nodes and their start offsets, for mapping spans back to ranges.
// Mirrors countCodeBlockLines: block children and non-bogus <br> are the line breaks.
function elogBlockText(block) {
    var text = '';
    var nodes = [];
    var prevType = null;
    function walk(node) {
        if (node.nodeType === 3) {
            nodes.push({ node: node, start: text.length });
            text += node.nodeValue.replace(/ /g, ' ');
            return;
        }
        if (node.nodeType !== 1 || isBogusAll(node)) return;
        if (node.nodeName === 'BR') {
            if (node.getAttribute('data-mce-bogus') === null) text += '\n';
            return;
        }
        for (var c = node.firstChild; c; c = c.nextSibling) walk(c);
    }
    for (var c = block.firstChild; c; c = c.nextSibling) {
        if (isBogusAll(c)) continue;
        if (c.nodeType === 3 && isFormattingWhitespace(c)) continue;
        var isBlk = c.nodeType === 1 && isLineBlock(c);
        if (prevType !== null && (isBlk || prevType === 'block')) text += '\n';
        walk(c);
        prevType = isBlk ? 'block' : 'inline';
    }
    return { text: text, nodes: nodes };
}

// Text node and offset for a text offset; a span end prefers the node ending there.
function elogPosition(info, offset, end) {
    var i, n, len;
    for (i = info.nodes.length - 1; i >= 0; i--) {
        n = info.nodes[i];
        len = n.node.nodeValue.length;
        if (end ? (n.start < offset && offset <= n.start + len) : (n.start <= offset && offset < n.start + len)) {
            return { node: n.node, offset: offset - n.start };
        }
    }
    for (i = 0; i < info.nodes.length; i++) {
        n = info.nodes[i];
        if (n.start <= offset && offset <= n.start + n.node.nodeValue.length) return { node: n.node, offset: offset - n.start };
    }
    return null;
}

function elogScheduleAnalysis(editor) {
    if (elogAnalyzeTimer) clearTimeout(elogAnalyzeTimer);
    elogAnalyzeTimer = setTimeout(function () {
        elogAnalyzeTimer = null;
        elogRequestAnalysis(editor);
    }, 400);
}

// Ask Java for every Elog block whose text changed since its last request.
function elogRequestAnalysis(editor) {
    var blocks = elogBlocks(editor);
    elogBlockTexts.length = blocks.length;
    elogBlockSeqs.length = blocks.length;
    elogBlockSpans.length = blocks.length;
    elogBlockRanges.length = blocks.length;
    for (var i = 0; i < blocks.length; i++) {
        var text = elogBlockText(blocks[i]).text;
        if (elogBlockTexts[i] === text) continue;
        elogBlockTexts[i] = text;
        elogBlockSeqs[i] = ++elogAnalyzeSeq;
        postToJava('elogAnalyze', { index: i, seq: elogBlockSeqs[i], text: text });
    }
    elogPaintHighlights(editor);
}

// Java: the language service came up or changed its grammar; every block is sent again.
function elogReanalyzeAll() {
    var editor = tinymce.activeEditor;
    if (!editor) return;
    elogBlockTexts = [];
    elogRequestAnalysis(editor);
}

// Java's answer: spans [[start, end, ink], ...] for the request seq of block index.
function elogBlockAnalyzed(index, seq, spans) {
    var editor = tinymce.activeEditor;
    if (!editor || elogBlockSeqs[index] !== seq) return;
    var block = elogBlocks(editor)[index];
    if (!block) return;
    var info = elogBlockText(block);
    if (info.text !== elogBlockTexts[index]) return;  // typed since; a new request follows
    elogBlockSpans[index] = spans;
    elogBlockRanges[index] = elogRangesFor(editor, info, spans);
    elogPaintHighlights(editor);
}

function elogRangesFor(editor, info, spans) {
    var doc = editor.getDoc();
    var ranges = {};
    for (var i = 0; i < spans.length; i++) {
        var from = elogPosition(info, spans[i][0], false);
        var to = elogPosition(info, spans[i][1], true);
        if (!from || !to) continue;
        var range = doc.createRange();
        try {
            range.setStart(from.node, from.offset);
            range.setEnd(to.node, to.offset);
        } catch (e) {
            continue;
        }
        (ranges[spans[i][2]] = ranges[spans[i][2]] || []).push(range);
    }
    return ranges;
}

// Rebuild every block's ranges from its last spans, for DOM rewrites that keep
// the text but invalidate live ranges (the whitespace shield on save and on the
// source view). A block whose text changed is left to the next analysis.
function elogRebuildRanges(editor) {
    var blocks = elogBlocks(editor);
    for (var i = 0; i < blocks.length; i++) {
        if (!elogBlockSpans[i]) continue;
        var info = elogBlockText(blocks[i]);
        if (info.text !== elogBlockTexts[i]) continue;
        elogBlockRanges[i] = elogRangesFor(editor, info, elogBlockSpans[i]);
    }
    elogPaintHighlights(editor);
}

// One Highlight per ink over the ranges of every block; styled by ::highlight() in editor.html.
function elogPaintHighlights(editor) {
    var win = editor.getWin();
    if (!win || !win.CSS || !win.CSS.highlights || typeof win.Highlight !== 'function') return;
    for (var k = 0; k < ELOG_INKS.length; k++) {
        var highlight = new win.Highlight();
        var count = 0;
        for (var b = 0; b < elogBlockRanges.length; b++) {
            var list = elogBlockRanges[b] && elogBlockRanges[b][ELOG_INKS[k]];
            if (!list) continue;
            for (var r = 0; r < list.length; r++) {
                highlight.add(list[r]);
                count++;
            }
        }
        if (count) win.CSS.highlights.set('elog-' + ELOG_INKS[k], highlight);
        else win.CSS.highlights.delete('elog-' + ELOG_INKS[k]);
    }
}

function elogMarkBlockAtCaret(editor, on) {
    var block = editor.dom.getParent(editor.selection.getNode(), 'div.code-block');
    if (!block) return;
    editor.undoManager.transact(function () {
        editor.dom.setAttrib(block, 'data-lang', on ? 'elog' : null);
    });
    editor.setDirty(true);
    elogBlockTexts = [];
    elogBlockSpans = [];
    elogBlockRanges = [];
    elogScheduleAnalysis(editor);
}

function elogEditBlockAtCaret(editor) {
    var block = editor.dom.getParent(editor.selection.getNode(), 'div.code-block');
    var index = elogBlocks(editor).indexOf(block);
    if (index < 0) return;
    postToJava('elogEdit', { index: index, text: elogBlockText(block).text });
}

// Save from the linked ElogEditor tab. The block is the one at index when it
// still holds the text the tab was opened with, else the first block holding
// that text; false when none does. One <p> per line, an empty line as TinyMCE
// writes it itself; one undo level.
function elogSetBlockText(index, original, text) {
    var editor = tinymce.activeEditor;
    if (!editor) return false;
    var blocks = elogBlocks(editor);
    var block = blocks[index];
    if (!block || elogBlockText(block).text !== original) {
        block = null;
        for (var i = 0; i < blocks.length; i++) {
            if (elogBlockText(blocks[i]).text === original) { block = blocks[i]; break; }
        }
    }
    if (!block) return false;
    var lines = text.replace(/\r\n?/g, '\n').split('\n');
    var html = '';
    for (var l = 0; l < lines.length; l++) {
        html += lines[l] === '' ? '<p><br data-mce-bogus="1"></p>' : '<p>' + editor.dom.encode(lines[l]) + '</p>';
    }
    editor.undoManager.transact(function () {
        editor.dom.setHTML(block, html);
    });
    editor.setDirty(true);
    editor.nodeChanged();
    elogBlockTexts = [];
    elogBlockSpans = [];
    elogBlockRanges = [];
    paintCodeBlockGutters(editor);
    elogScheduleAnalysis(editor);
    return true;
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
    // Context menu: spelling suggestions for the word under the pointer.
    // Chromium squiggles misspelled words but never exposes its suggestions to
    // the page (nor to the WebView2 host), so the word is looked up in the
    // Windows spell checker through the tmcSpell host object. The call is
    // synchronous because TinyMCE builds the context menu synchronously.
    // This listener runs before the theme's own contextmenu handler (the
    // theme registers on init, after setup), so the point is ready in time.
    var lastContextPoint = null;
    editor.on('contextmenu', function (e) {
        lastContextPoint = (e.button === 2) ? { x: e.clientX, y: e.clientY } : null;
    });
    editor.ui.registry.addContextMenu('spelling', {
        update: function () { return spellingMenuItems(editor, lastContextPoint); }
    });

    // Context menu: "Sync TOC" everywhere in the editor body. The TinyMCE menu
    // already shows on every editable right-click (the link plugin's section
    // returns 'link' for any editable element), so this adds an item rather
    // than changing native-menu behavior. Section order: editor.html contextmenu.
    editor.ui.registry.addMenuItem('synctoc', {
        text: 'Sync TOC',
        icon: 'toc',
        onAction: function () {
            postToJava('synctoc');
        }
    });
    editor.ui.registry.addContextMenu('synctoc', {
        update: function () { return 'synctoc'; }
    });

    // Context menu on a code block: mark it as Elog code, or open an Elog block
    // in ElogEditor / unmark it. Section order: editor.html contextmenu.
    editor.ui.registry.addMenuItem('elogedit', {
        text: 'Edit in ElogEditor',
        icon: 'sourcecode',
        onAction: function () { elogEditBlockAtCaret(editor); }
    });
    editor.ui.registry.addMenuItem('elogmark', {
        text: 'Mark as Elog code',
        onAction: function () { elogMarkBlockAtCaret(editor, true); }
    });
    editor.ui.registry.addMenuItem('elogunmark', {
        text: 'Unmark Elog code',
        onAction: function () { elogMarkBlockAtCaret(editor, false); }
    });
    editor.ui.registry.addContextMenu('elog', {
        update: function (element) {
            var block = editor.dom.getParent(element, 'div.code-block');
            if (!block) return '';
            return block.getAttribute('data-lang') === 'elog' ? 'elogedit elogunmark' : 'elogmark';
        }
    });

    // Elog colouring follows the content; replaced DOM (load, undo, redo) drops
    // the cached texts so every block is analyzed again and dead ranges go away.
    editor.on('SetContent Undo Redo', function () {
        elogBlockTexts = [];
        elogBlockSpans = [];
        elogBlockRanges = [];
    });
    editor.on('input SetContent change Undo Redo', function () {
        elogScheduleAnalysis(editor);
    });

    // Attempted edit in readonly mode -> brief hint near the caret. TinyMCE 8
    // readonly blocks edits by preventDefault on beforeinput (its body stays
    // contenteditable), so beforeinput while readonly is exactly "the user
    // tried to type/paste/delete" — navigation and copy keys never fire it.
    editor.on('beforeinput', function () {
        if (editor.mode.isReadOnly()) {
            showReadOnlyHint(editor);
        }
    });

    // Enter/Backspace/Delete never reach beforeinput: TinyMCE intercepts them
    // at keydown and preventDefaults unconditionally (handleEnterKeyEvent and
    // the delete overrides), which suppresses the native beforeinput. Catch
    // those edit attempts at keydown instead. Double-firing with the
    // beforeinput path is harmless — showReadOnlyHint just restarts its timer.
    editor.on('keydown', function (e) {
        if (!editor.mode.isReadOnly()) return;
        if (e.keyCode === 13 || e.keyCode === 8 || e.keyCode === 46) {
            showReadOnlyHint(editor);
        }
    });

    // Scrub Word clipboard artifacts on external paste; editor-internal
    // copies (e.internal) keep their markup untouched.
    editor.on('PastePreProcess', function (e) {
        if (e.internal) return;
        try {
            var doc = new DOMParser().parseFromString(e.content, 'text/html');
            if (scrubWordJunkIn(doc.body) > 0) {
                e.content = doc.body.innerHTML;
            }
        } catch (err) {}
    });

    // Paste into a code block: the clipboard's plain text, verbatim. This
    // listener runs before TinyMCE's own paste handler (core registers it at
    // PreInit, after setup, precisely so a listener here can preventDefault
    // and take the event over). Left to core, a paste into div.code-block
    // loses its indentation three ways: a text/html clipboard goes through
    // the DomParser, which collapses every run of spaces/tabs because the div
    // is not in its whitespace-preserving element set; a text/plain clipboard
    // has its tabs and spaces rewritten to alternating space/nbsp, which
    // shiftCodeBlockLines does not recognise as indentation until the next
    // save turns them back into spaces; and a fragment holding several
    // paragraphs makes insertHtmlAtCaret re-parse the whole enclosing block,
    // wiping the indentation of every line that was already in it. See
    // pasteTextIntoCodeBlock for what happens instead.
    editor.on('paste', function (e) {
        if (editor.mode.isReadOnly()) return;   // core's path shows the read-only hint
        var cd = e.clipboardData;
        if (!cd) return;
        var rng = editor.selection.getRng();
        var startBlock = editor.dom.getParent(rng.startContainer, 'div.code-block');
        var endBlock = editor.dom.getParent(rng.endContainer, 'div.code-block');
        if (!startBlock || startBlock !== endBlock) return;  // not confined to one block: default
        var text = '';
        try { text = cd.getData('text/plain'); } catch (err) {}
        if (!text) return;                       // images, files: let core handle them
        e.preventDefault();
        pasteTextIntoCodeBlock(editor, startBlock, text);
    });

    // Copy / Cut inside a code block: text/plain with the block's real
    // whitespace, so what leaves a code block can come back into one intact.
    // Core's copy (tinymce.js getData) builds its text through
    // selection.getContent({format: 'text'}), which clones the selection into
    // a bin under the body, outside the block's white-space: pre, and reads
    // innerText there: runs of spaces collapse and leading indentation is
    // dropped. Its text/html flavour goes through the serializer's parser
    // with the same result, so nothing on the clipboard kept the indentation.
    // Same pre-emption as the paste listener: core registers at PreInit and
    // skips a default-prevented event. Only text/plain is written; every
    // consumer, this editor included, then takes the plain-text route.
    function copyCodeBlockSelection(e, isCut) {
        if (!e.clipboardData) return;
        var rng = editor.selection.getRng();
        if (rng.collapsed) return;
        var startBlock = editor.dom.getParent(rng.startContainer, 'div.code-block');
        var endBlock = editor.dom.getParent(rng.endContainer, 'div.code-block');
        if (!startBlock || startBlock !== endBlock) return;
        if (isCut && editor.mode.isReadOnly()) return;
        // elogBlockText walks childNodes with the block's line model (line
        // blocks and non-filler <br> are the breaks, text verbatim, nbsp as
        // space); a cloned range is a fragment with the same shape.
        var text = elogBlockText(rng.cloneContents()).text;
        e.preventDefault();
        e.clipboardData.setData('text/plain', text);
        if (isCut) {
            // Deferred like core's own cut: a cut started from the Edit menu
            // runs inside document.execCommand('cut'), and Chromium refuses a
            // nested execCommand.
            setTimeout(function () {
                editor.selection.setRng(rng);
                editor.undoManager.transact(function () {
                    editor.execCommand('Delete');
                });
                editor.setDirty(true);
                editor.nodeChanged();
                paintCodeBlockGutters(editor);
                elogScheduleAnalysis(editor);
            }, 0);
        }
    }
    editor.on('copy', function (e) { copyCodeBlockSelection(e, false); });
    editor.on('cut', function (e) { copyCodeBlockSelection(e, true); });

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

    // Tab / Shift+Tab. Indentation is always 4 spaces; no tab character is
    // ever inserted. Lists (indent) and tables (cell navigation) keep the
    // TinyMCE defaults and are handled before anything here.
    //
    // Inside a single code block the unit is the LINE, as in a code editor:
    //   - a selection shifts every line it touches, in both directions;
    //   - Shift+Tab with a plain caret outdents that caret's line from its
    //     start, wherever on the line the caret happens to sit;
    //   - Tab with a plain caret still inserts at the caret, so spaces can be
    //     placed mid-line for alignment.
    // Outside a code block Tab inserts 4 spaces at a caret and Shift+Tab
    // removes up to 4 spaces before it; there are no lines to shift there.
    //
    // A selection that is not confined to one code block is left untouched in
    // both directions. Replacing it with 4 spaces silently destroyed content.
    editor.on('keydown', function (e) {
        if (e.keyCode !== 9) return;          // 9 = Tab
        if (isInListOrTable(editor)) return;  // let default handle it
        if (editor.mode.isReadOnly()) return; // don't mutate read-only content

        e.preventDefault();

        var rng = editor.selection.getRng();
        var startBlock = editor.dom.getParent(rng.startContainer, 'div.code-block');
        var endBlock = editor.dom.getParent(rng.endContainer, 'div.code-block');
        var oneBlock = !!startBlock && startBlock === endBlock;

        // Whole-line shift. A collapsed caret qualifies for outdent only:
        // Tab keeps inserting at the caret (see above).
        if (oneBlock && (!rng.collapsed || e.shiftKey)) {
            shiftCodeBlockLines(editor, startBlock, !e.shiftKey);
            return;
        }

        // Selection outside a code block, or spanning a block boundary.
        if (!rng.collapsed) return;

        if (e.shiftKey) {
            outdentSpaces(editor);
        } else {
            indentSpaces(editor);
        }
    });

    // Backspace/Delete in a code block that holds only whitespace/nbsp:
    // remove the whole div.code-block. TinyMCE treats such a block as
    // non-empty (the nbsp is significant under white-space: pre), so its own
    // delete logic never removes it. Remove it directly.
    editor.on('keydown', function (e) {
        if (e.keyCode !== 8 && e.keyCode !== 46) return;  // 8 Backspace, 46 Delete
        var block = getEmptyCodeBlockAtCaret(editor);
        if (!block) return;
        e.preventDefault();
        removeBlockElement(editor, block);
        editor.setDirty(true);
    });

    // Line-number gutters: repaint whenever content or layout can have
    // changed. 'input' covers typing, 'SetContent' load/replace, 'change'
    // undo-level adds (format apply, transactions), Undo/Redo restores,
    // ResizeEditor/ResizeWindow keep the overlay positions in sync.
    editor.on('input SetContent change Undo Redo ResizeEditor ResizeWindow', function () {
        paintCodeBlockGutters(editor);
        exemptCodeBlocksFromSpellcheck(editor);
    });

    // Post ready AFTER editor is fully initialized (not during setup)
    editor.on('init', function () {
        postToJava('ready');
        paintCodeBlockGutters(editor);
        exemptCodeBlocksFromSpellcheck(editor);
        elogScheduleAnalysis(editor);
        // Async layout shifts (e.g. images above a code block finishing to
        // load) move blocks without firing any editor event; body height
        // changes with them, so a ResizeObserver keeps the overlays aligned.
        try {
            new ResizeObserver(function () {
                paintCodeBlockGutters(editor);
            }).observe(editor.getBody());
        } catch (e) {}
        // Rebind Ctrl+F to the Java find bar. Registered on init — after the
        // searchreplace plugin added its dialog shortcut — so this one wins.
        editor.shortcuts.add('meta+f', 'Find', function () {
            postToJava('find');
        });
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
        setupHorizontalCaretKeeping(editor, win);
    });
}

// =========================================================================
// Keyboard navigation: keep the caret horizontally in view
// =========================================================================

// Only matters when the document is wider than the viewport: code blocks are
// white-space: pre, so one long line makes the whole document scrollable
// sideways. Two browser-side defects then show up on keyboard navigation:
//
// 1. PageUp/PageDown. Chromium moves the caret a page and reveals it with an
//    "always align" policy applied to BOTH axes: the caret lands at the top
//    edge (intended) AND at the left edge, i.e. scrollX becomes the caret's
//    document x (measured: native scrollX 0 -> 185.6, caret viewport x
//    186 -> 1, no JS scroll call involved). The view jumps right and the
//    caret is clipped at viewport x=0.
// 2. Home/End (and the other caret keys). Once the view is scrolled right,
//    moving the caret to a column that is off-screen is not revealed at all:
//    the caret leaves the viewport and the view stays where it is.
//
// (1) is corrected inside the content window's scroll event, which the
// browser dispatches in the rendering steps BEFORE the frame is painted, so
// the jump is undone without ever becoming visible (undoing it at keyup was
// a frame or two later and flickered). The undo only runs while a page key
// is in flight and only when the caret still lies inside the previous
// horizontal window; otherwise the caret is revealed with a margin. (2) is
// handled at keyup of the caret keys by revealing the caret horizontally if
// it is outside the viewport, i.e. the "if needed" reveal the browser skips.
function setupHorizontalCaretKeeping(editor, win) {
    var MARGIN = 24;          // px kept between caret and viewport edge on reveal
    var ARM_MS = 150;         // how long a page key counts as in flight

    // Viewport rect of the caret, or null when there is no geometry (the
    // range then sits at an element position, e.g. an empty paragraph; the
    // selection node's rect is used as the line's rect in that case).
    function caretRect() {
        try {
            var rng = editor.selection.getRng();
            var rects = rng.getClientRects();
            if (rects.length > 0) return rects[0];
            var r = rng.getBoundingClientRect();
            if (r && (r.width > 0 || r.height > 0)) return r;
            var node = editor.selection.getNode();
            if (node && node.getBoundingClientRect) {
                var nr = node.getBoundingClientRect();
                if (nr.width > 0 || nr.height > 0) return nr;
            }
        } catch (e) {}
        return null;
    }

    // Scroll horizontally, the minimal amount, when the caret is outside the
    // viewport. Vertical position is left alone.
    function revealCaretX() {
        var r = caretRect();
        if (!r) return;
        var width = win.innerWidth;
        if (r.left < MARGIN) {
            win.scrollTo(Math.max(0, win.scrollX + r.left - MARGIN), win.scrollY);
        } else if (r.left > width - MARGIN) {
            win.scrollTo(win.scrollX + r.left - width + MARGIN, win.scrollY);
        }
    }

    // --- (1) PageUp/PageDown: undo the horizontal half of the reveal -------
    var preX = 0;
    var armedUntil = 0;
    function isPageKey(e) { return e.keyCode === 33 || e.keyCode === 34; }
    editor.on('keydown', function (e) {
        if (!isPageKey(e)) return;
        preX = win.scrollX;
        armedUntil = Date.now() + ARM_MS;
    });
    win.addEventListener('scroll', function () {
        if (Date.now() > armedUntil) return;
        var x = win.scrollX;
        if (x === preX) return;
        armedUntil = 0;
        var r = caretRect();
        var caretDocX = r ? r.left + x : preX + MARGIN;
        if (caretDocX >= preX + MARGIN && caretDocX <= preX + win.innerWidth - MARGIN) {
            win.scrollTo(preX, win.scrollY);      // caret fits in the old window: keep it
        } else {
            revealCaretX();                       // it does not: show it with a margin
        }
    });

    // --- (2) Home/End/arrows/page keys: reveal if the caret left the view --
    editor.on('keyup', function (e) {
        var k = e.keyCode;
        if (k === 33 || k === 34 || k === 35 || k === 36 || (k >= 37 && k <= 40)) {
            revealCaretX();
        }
    });
}

// Returns the <div class="code-block"> containing the caret if it has no
// content other than whitespace/nbsp/<br>, else null.
// Text content of a node excluding presentation-only (bogus) elements —
// block.textContent would include the line-number gutter's digits.
function visibleTextContent(node) {
    if (node.nodeType === 3) return node.nodeValue;
    if (node.nodeType !== 1 || isBogusAll(node)) return '';
    var out = '';
    for (var c = node.firstChild; c; c = c.nextSibling) out += visibleTextContent(c);
    return out;
}

function getEmptyCodeBlockAtCaret(editor) {
    var node = editor.selection.getNode();
    var block = editor.dom.getParent(node, 'div.code-block');
    if (!block) return null;
    var text = visibleTextContent(block).replace(/[\s ]/g, '');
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

// =========================================================================
// Code block: paste
// =========================================================================

// Expand tabs to 4-column tab stops: a tab at column c becomes 4 - c % 4
// spaces, so leading indentation and mid-line alignment both come out as the
// source editor showed them. Same policy as the Tab key handler: no tab
// character is ever inserted into a code block.
function expandTabs(line) {
    if (line.indexOf('\t') < 0) return line;
    var out = '';
    for (var i = 0; i < line.length; i++) {
        var ch = line.charAt(i);
        if (ch === '\t') {
            var n = 4 - (out.length % 4);
            while (n-- > 0) out += ' ';
        } else {
            out += ch;
        }
    }
    return out;
}

// TinyMCE's filler for an empty block, as elogSetBlockText writes it.
function createFillerBr(doc) {
    var br = doc.createElement('br');
    br.setAttribute('data-mce-bogus', '1');
    return br;
}

// Insert plain text at the selection inside a code block. Direct DOM edits
// only: nothing here goes through the TinyMCE parser, so spaces survive
// exactly as pasted and the block's other lines are never touched.
//
// Two shapes, following the block's own:
//   - caret inside a line block (<p> per line, the shape typed with Enter and
//     written by elogSetBlockText): the first line joins the caret's line, the
//     following ones become new <p>s after it, and whatever stood after the
//     caret moves to the end of the last pasted line;
//   - caret directly in the block, or a single line: inline text at the
//     caret, lines separated by <br> (the shape of a block holding bare text).
// A selection is removed first by TinyMCE's Delete command, which merges
// partially selected lines the way Backspace would, at DOM level.
// One undo level; the caret ends after the pasted text.
function pasteTextIntoCodeBlock(editor, block, text) {
    var lines = text.replace(/\r\n?/g, '\n').split('\n');
    for (var i = 0; i < lines.length; i++) lines[i] = expandTabs(lines[i]);
    var doc = block.ownerDocument;

    editor.undoManager.transact(function () {
        if (!editor.selection.isCollapsed()) {
            editor.execCommand('Delete');
        }
        var rng = editor.selection.getRng();
        var node = rng.startContainer;
        var offset = rng.startOffset;
        // Delete may have re-homed the caret; the block is wherever it is now.
        var cur = editor.dom.getParent(node, 'div.code-block');
        if (cur) block = cur;

        // Nearest line block above the caret, stopping at the code block.
        var lineBlock = null;
        for (var n = node; n && n !== block; n = n.parentNode) {
            if (n.nodeType === 1 && isLineBlock(n)) { lineBlock = n; break; }
        }

        // TinyMCE's filler <br> in an empty line would ride along as a real
        // line break once the line holds text: drop it. The caret position
        // is re-clamped in case it pointed past the removed node.
        if (lineBlock) {
            var fillers = lineBlock.querySelectorAll('br[data-mce-bogus]');
            for (var f = 0; f < fillers.length; f++) {
                fillers[f].parentNode.removeChild(fillers[f]);
            }
            if (!block.contains(node)) {
                node = lineBlock;
                offset = lineBlock.childNodes.length;
            } else if (node.nodeType === 1) {
                offset = Math.min(offset, node.childNodes.length);
            }
        }

        var caretNode, caretOffset;

        if (lineBlock && lines.length > 1) {
            // First line joins the caret's line, at the caret.
            var splitNode, splitOffset;
            if (node.nodeType === 3) {
                node.insertData(offset, lines[0]);
                splitNode = node;
                splitOffset = offset + lines[0].length;
            } else {
                var at = doc.createRange();
                at.setStart(node, offset);
                at.collapse(true);
                if (lines[0]) {
                    var t0 = doc.createTextNode(lines[0]);
                    at.insertNode(t0);
                    splitNode = t0;
                    splitOffset = t0.length;
                } else {
                    splitNode = node;
                    splitOffset = offset;
                }
            }
            // The rest of the caret's line moves to the end of the last
            // pasted line.
            var tailRng = doc.createRange();
            tailRng.setStart(splitNode, splitOffset);
            tailRng.setEnd(lineBlock, lineBlock.childNodes.length);
            var tail = tailRng.extractContents();

            var prev = lineBlock;
            var last = null;
            var lastText = null;
            for (var l = 1; l < lines.length; l++) {
                var p = doc.createElement(lineBlock.nodeName);
                lastText = null;
                if (lines[l]) {
                    lastText = doc.createTextNode(lines[l]);
                    p.appendChild(lastText);
                }
                prev.parentNode.insertBefore(p, prev.nextSibling);
                prev = p;
                last = p;
            }
            var caretChars = lastText ? lastText.length : 0;
            last.appendChild(tail);

            // Merge the text nodes each edit left side by side (the line-start
            // and blank-line code read one text node per line), then pad the
            // lines that ended up empty. The caret is the pasted character
            // count into the last line's first text node, which normalize()
            // keeps as the merged node.
            lineBlock.normalize();
            if (!lineBlock.firstChild) lineBlock.appendChild(createFillerBr(doc));
            for (var q = lineBlock.nextSibling; q; q = q.nextSibling) {
                q.normalize();
                if (!q.firstChild) q.appendChild(createFillerBr(doc));
                if (q === last) break;
            }
            if (last.firstChild && last.firstChild.nodeType === 3) {
                caretNode = last.firstChild;
                caretOffset = Math.min(caretChars, caretNode.length);
            } else {
                caretNode = last;
                caretOffset = 0;
            }
        } else {
            // Inline: text at the caret, <br> between lines.
            if (lines.length === 1 && node.nodeType === 3) {
                node.insertData(offset, lines[0]);
                caretNode = node;
                caretOffset = offset + lines[0].length;
            } else {
                var frag = doc.createDocumentFragment();
                var lastNode = null;
                for (var k = 0; k < lines.length; k++) {
                    if (k > 0) {
                        lastNode = doc.createElement('br');
                        frag.appendChild(lastNode);
                    }
                    if (lines[k]) {
                        lastNode = doc.createTextNode(lines[k]);
                        frag.appendChild(lastNode);
                    }
                }
                var ins = doc.createRange();
                ins.setStart(node, offset);
                ins.collapse(true);
                ins.insertNode(frag);
                // Multi-line only: every pasted text node after the first
                // follows a <br>, so it is the first of its run and
                // normalize() merges following text into it and keeps the
                // node; the caret offset inside it stays valid. A single
                // text node has no such anchor and is left unmerged, as
                // indentSpaces leaves its own.
                var host = lineBlock || block;
                if (lines.length > 1) host.normalize();
                if (lastNode.nodeType === 3 && lastNode.parentNode) {
                    caretNode = lastNode;
                    caretOffset = lines[lines.length - 1].length;
                } else if (lastNode.parentNode) {
                    caretNode = lastNode.parentNode;
                    caretOffset = Array.prototype.indexOf.call(caretNode.childNodes, lastNode) + 1;
                } else {
                    caretNode = host;
                    caretOffset = host.childNodes.length;
                }
            }
        }

        var caretRng = doc.createRange();
        caretRng.setStart(caretNode, caretOffset);
        caretRng.collapse(true);
        editor.selection.setRng(caretRng);
    });
    editor.setDirty(true);
    editor.nodeChanged();
    paintCodeBlockGutters(editor);
    elogScheduleAnalysis(editor);
    try { editor.selection.scrollIntoView(); } catch (e) {}
}

// =========================================================================
// Code block: multi-line Tab / Shift+Tab
// =========================================================================

function isLineBlock(node) {
    return /^(P|DIV|PRE|LI|H[1-6])$/.test(node.nodeName);
}

// Presentation-only elements (line-number gutter, caret containers): part of
// the live DOM but never part of the document content.
function isBogusAll(node) {
    return node.nodeType === 1 && node.getAttribute('data-mce-bogus') === 'all';
}

// Document-order positions {node, offset} of the first character of every
// line in the block. Covers both DOM shapes a code block can have: one block
// element per line (typed with Enter) and newline characters inside text
// nodes (pasted content under white-space: pre), plus <br> breaks. Lines with
// no characters at all (e.g. an empty <p>) are not represented — there is
// nothing in them to indent or outdent.
function collectLineStarts(block) {
    var starts = [];
    var atLineStart = true;
    function visit(node) {
        if (node.nodeType === 3) {
            var text = node.nodeValue;
            var i = 0;
            while (i < text.length) {
                if (atLineStart) {
                    starts.push({ node: node, offset: i });
                    atLineStart = false;
                }
                var nl = text.indexOf('\n', i);
                if (nl < 0) break;
                atLineStart = true;
                i = nl + 1;
            }
            return;
        }
        if (node.nodeType !== 1 || isBogusAll(node)) return;
        if (node.nodeName === 'BR') { atLineStart = true; return; }
        var lineBlock = isLineBlock(node);
        if (lineBlock) atLineStart = true;
        for (var c = node.firstChild; c; c = c.nextSibling) visit(c);
        if (lineBlock) atLineStart = true;
    }
    for (var c = block.firstChild; c; c = c.nextSibling) visit(c);
    return starts;
}

function collapsedRangeAt(doc, node, offset) {
    var r = doc.createRange();
    r.setStart(node, offset);
    r.collapse(true);
    return r;
}

// Indent (4 spaces) or outdent (up to 4 leading spaces) every line the
// selection touches, then reselect those lines whole. A selection ending at
// column 0 leaves that last line untouched (code-editor convention); indent
// skips blank lines so they don't gain trailing whitespace.
//
// A collapsed caret counts as touching its own line, which is how Shift+Tab
// outdents from the line start with no selection. The caret is then restored,
// shifted by whatever was inserted or removed ahead of it, rather than the
// line being selected behind the user's back.
function shiftCodeBlockLines(editor, block, indent) {
    var INDENT = '    ';
    var doc = block.ownerDocument;
    var sel = editor.selection.getRng();
    var collapsed = sel.collapsed;
    var starts = collectLineStarts(block);
    if (starts.length === 0) return;

    var selStart = collapsedRangeAt(doc, sel.startContainer, sel.startOffset);
    var selEnd = collapsedRangeAt(doc, sel.endContainer, sel.endOffset);

    // A line spans [its start, next line's start); it is affected when that
    // span overlaps the selection. All comparison ranges are collapsed, so
    // START_TO_START is an unambiguous point ordering. A collapsed caret sits
    // ON a point rather than spanning one, so its own line only qualifies
    // under the inclusive comparison (a caret at column 0 otherwise matched
    // no line at all).
    var firstIdx = -1, lastIdx = -1;
    for (var i = 0; i < starts.length; i++) {
        var ls = collapsedRangeAt(doc, starts[i].node, starts[i].offset);
        var le = (i + 1 < starts.length)
                ? collapsedRangeAt(doc, starts[i + 1].node, starts[i + 1].offset)
                : collapsedRangeAt(doc, block, block.childNodes.length);
        var cmpEnd = ls.compareBoundaryPoints(Range.START_TO_START, selEnd);
        var beforeSelEnd = collapsed ? cmpEnd <= 0 : cmpEnd < 0;
        var afterSelStart = le.compareBoundaryPoints(Range.START_TO_START, selStart) > 0;
        if (beforeSelEnd && afterSelStart) {
            if (firstIdx < 0) firstIdx = i;
            lastIdx = i;
        }
    }
    if (firstIdx < 0) return;

    // Carried through the edits so a caret can be put back where it belongs.
    var caretNode = sel.startContainer;
    var caretOffset = sel.startOffset;
    var changed = false;

    editor.undoManager.transact(function () {
        // Reverse order: an edit at a line start shifts the offsets of any
        // later line start living in the same text node.
        for (var i = lastIdx; i >= firstIdx; i--) {
            var s = starts[i];
            if (indent) {
                if (isBlankLineAt(s)) continue;
                s.node.insertData(s.offset, INDENT);
                changed = true;
                if (caretNode === s.node && caretOffset >= s.offset) {
                    caretOffset += INDENT.length;
                }
            } else {
                var run = 0;
                while (run < INDENT.length && s.node.nodeValue.charAt(s.offset + run) === ' ') run++;
                if (run === 0) continue;
                s.node.deleteData(s.offset, run);
                changed = true;
                if (caretNode === s.node && caretOffset > s.offset) {
                    caretOffset = Math.max(s.offset, caretOffset - run);
                }
            }
        }
        // Nothing moved (e.g. Shift+Tab on a line with no leading spaces):
        // leave the selection and the dirty flag alone.
        if (!changed) return;

        if (collapsed) {
            var limit = caretNode.nodeType === 3
                    ? caretNode.nodeValue.length
                    : caretNode.childNodes.length;
            var caretRng = doc.createRange();
            caretRng.setStart(caretNode, Math.min(caretOffset, limit));
            caretRng.collapse(true);
            editor.selection.setRng(caretRng);
            return;
        }

        // Reselect the affected lines whole. Recompute starts: the edits
        // changed offsets. Outdent can drop a whitespace-only line from the
        // list entirely, hence the clamps.
        var after = collectLineStarts(block);
        if (after.length === 0) return;
        var f = Math.min(firstIdx, after.length - 1);
        var l = Math.min(lastIdx, after.length - 1);
        var rng = doc.createRange();
        rng.setStart(after[f].node, after[f].offset);
        if (l + 1 < after.length) {
            rng.setEnd(after[l + 1].node, after[l + 1].offset);
        } else {
            rng.setEnd(block, block.childNodes.length);
        }
        editor.selection.setRng(rng);
    });
    if (changed) editor.setDirty(true);
}

// Whether a recorded line start begins a line with no non-whitespace
// character. The previous test read one character (charAt(offset) === '\n'),
// which only recognised a blank line represented as two consecutive newlines
// in one text node; a blank line ending at the end of its text node fell
// through and gained 4 spaces of trailing whitespace on indent.
//
// Reads the first text node of the line only, which is what collectLineStarts
// records. Code blocks hold plain text (Elog colouring is painted with the CSS
// Custom Highlight API and adds no elements), so a line split across several
// text nodes does not arise in practice.
function isBlankLineAt(start) {
    var rest = start.node.nodeValue.substring(start.offset);
    var nl = rest.indexOf('\n');
    var line = nl < 0 ? rest : rest.substring(0, nl);
    return line.trim() === '';
}

// =========================================================================
// Code block: line-number gutter
// =========================================================================

// Visual line count of a code block: line breaks + 1. Breaks are newline
// characters in text, real <br>s (TinyMCE's bogus filler <br> in empty
// paragraphs is not a break), and boundaries involving block-level children.
function countCodeBlockLines(block) {
    var breaks = 0;
    var prevType = null; // 'block' | 'inline'

    function countBreaksInside(node) {
        if (node.nodeType === 3) {
            var t = node.nodeValue;
            var idx = -1;
            while ((idx = t.indexOf('\n', idx + 1)) >= 0) breaks++;
            return;
        }
        if (node.nodeType !== 1 || isBogusAll(node)) return;
        if (node.nodeName === 'BR') {
            if (node.getAttribute('data-mce-bogus') === null) breaks++;
            return;
        }
        for (var c = node.firstChild; c; c = c.nextSibling) countBreaksInside(c);
    }

    for (var c = block.firstChild; c; c = c.nextSibling) {
        if (isBogusAll(c)) continue;
        // Serializer pretty-printing newlines between block children are not
        // content (parser collapse normally removes them; defensive here).
        if (c.nodeType === 3 && isFormattingWhitespace(c)) continue;
        var isBlk = c.nodeType === 1 && isLineBlock(c);
        if (prevType !== null && (isBlk || prevType === 'block')) breaks++;
        countBreaksInside(c);
        prevType = isBlk ? 'block' : 'inline';
    }
    // CSS white-space:pre does not render a line box for a final newline:
    // "a\n" is one visual line. A trailing <br> in contenteditable DOES
    // render an editable empty line, so only a trailing text '\n' rolls back.
    var last = lastContentNode(block);
    if (last && last.nodeType === 3 && /\n$/.test(last.nodeValue)) breaks--;
    return breaks + 1;
}

// Deepest last node of the block that is real content (skips bogus elements
// and formatting whitespace).
function lastContentNode(el) {
    for (var c = el.lastChild; c; c = c.previousSibling) {
        if (c.nodeType === 3) {
            if (isFormattingWhitespace(c)) continue;
            return c;
        }
        if (c.nodeType !== 1 || isBogusAll(c)) continue;
        var inner = lastContentNode(c);
        return inner !== null ? inner : c;
    }
    return null;
}

// (Re)paint the line-number gutters. Gutters are BODY-level overlay divs
// positioned over each block's left padding band — NOT children of the
// blocks: a contenteditable=false child inside the editable block makes
// TinyMCE produce fake element-level selections around it, which broke Tab
// (and caret placement) on code-block lines. Body-level bogus elements stay
// out of selections, out of the serializer, and out of every content walk.
function paintCodeBlockGutters(editor) {
    var doc = editor.getDoc();
    var body = editor.getBody();
    if (!doc || !body) return;
    var win = editor.getWin();
    var blocks = doc.querySelectorAll('div.code-block');

    // Collect body-level gutters; remove any legacy in-block ones.
    var gutters = [];
    var existing = doc.querySelectorAll('.ds-cb-gutter');
    for (var g = 0; g < existing.length; g++) {
        if (existing[g].parentNode === body) {
            gutters.push(existing[g]);
        } else if (existing[g].parentNode) {
            existing[g].parentNode.removeChild(existing[g]);
        }
    }
    while (gutters.length < blocks.length) {
        var gut = doc.createElement('div');
        gut.className = 'ds-cb-gutter';
        gut.setAttribute('data-mce-bogus', 'all');
        gut.setAttribute('contenteditable', 'false');
        body.appendChild(gut);
        gutters.push(gut);
    }
    while (gutters.length > blocks.length) {
        var last = gutters.pop();
        last.parentNode.removeChild(last);
    }

    for (var i = 0; i < blocks.length; i++) {
        var n = countCodeBlockLines(blocks[i]);
        var text = '';
        for (var ln = 1; ln <= n; ln++) text += ln + '\n';
        var gutter = gutters[i];
        if (gutter.textContent !== text) gutter.textContent = text;
        // Document coordinates: 1px border + 6px padding down to the text.
        var rect = blocks[i].getBoundingClientRect();
        gutter.style.left = (rect.left + win.scrollX) + 'px';
        gutter.style.top = (rect.top + win.scrollY + 7) + 'px';
    }
}

// Insert 4 spaces at the caret via direct range manipulation. Avoids
// execCommand('mceInsertContent') which, on an empty line, reparses the
// block and collapses it. If the caret is in a text node, insert into it;
// otherwise insert a fresh text node at the range and place the caret after.
//
// Caret only. This used to deleteContents() first, so Tab with anything
// selected replaced the selection with 4 spaces. The caller now keeps
// selections away from here; the guard stops that returning by another route.
function indentSpaces(editor) {
    var INDENT = '    ';
    var rng = editor.selection.getRng();
    if (!rng.collapsed) return;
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

// Remove up to 4 spaces immediately before the caret. This is the path
// outside code blocks, where there is no line structure to outdent from, so
// it is deliberately caret-relative and does nothing unless the caret sits
// directly after spaces. Inside a code block Shift+Tab goes through
// shiftCodeBlockLines instead, which works from the line start.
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
