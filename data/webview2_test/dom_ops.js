/**
 * dom_ops.js - Atomic DOM Operations Library
 * 
 * Provides a thin, well-defined API for Java to manipulate the DOM.
 * All operations are designed to be:
 * - Atomic (one thing per function)
 * - Null-safe (silently fail if element not found)
 * - JSON-serializable (inputs/outputs)
 * - Batchable (multiple ops in one call)
 */
window.domOps = {
    // ══════════════════════════════════════════════════════════════
    // QUERIES (return values)
    // ══════════════════════════════════════════════════════════════

    getText: (sel) => {
        const el = document.querySelector(sel);
        return el ? el.textContent : null;
    },

    getHtml: (sel) => {
        const el = document.querySelector(sel);
        return el ? el.innerHTML : null;
    },

    getAttr: (sel, attr) => {
        const el = document.querySelector(sel);
        return el ? el.getAttribute(attr) : null;
    },

    hasClass: (sel, cls) => {
        const el = document.querySelector(sel);
        return el ? el.classList.contains(cls) : false;
    },

    getSelection: () => {
        const sel = window.getSelection();
        if (!sel.rangeCount) return null;
        const range = sel.getRangeAt(0);
        return {
            collapsed: range.collapsed,
            startOffset: range.startOffset,
            endOffset: range.endOffset,
            text: sel.toString()
        };
    },

    getRect: (sel) => {
        const el = document.querySelector(sel);
        if (!el) return null;
        const r = el.getBoundingClientRect();
        return { x: r.x, y: r.y, width: r.width, height: r.height };
    },

    // ══════════════════════════════════════════════════════════════
    // MUTATIONS (fire-and-forget)
    // ══════════════════════════════════════════════════════════════

    setText: (sel, text) => {
        const el = document.querySelector(sel);
        if (el) el.textContent = text;
    },

    setHtml: (sel, html) => {
        const el = document.querySelector(sel);
        if (el) el.innerHTML = html;
    },

    setAttr: (sel, attr, value) => {
        const el = document.querySelector(sel);
        if (el) el.setAttribute(attr, value);
    },

    removeAttr: (sel, attr) => {
        const el = document.querySelector(sel);
        if (el) el.removeAttribute(attr);
    },

    addClass: (sel, cls) => {
        const el = document.querySelector(sel);
        if (el) el.classList.add(cls);
    },

    removeClass: (sel, cls) => {
        const el = document.querySelector(sel);
        if (el) el.classList.remove(cls);
    },

    toggleClass: (sel, cls) => {
        const el = document.querySelector(sel);
        if (el) el.classList.toggle(cls);
    },

    setStyle: (sel, prop, value) => {
        const el = document.querySelector(sel);
        if (el) el.style[prop] = value;
    },

    setStyles: (sel, styles) => {
        const el = document.querySelector(sel);
        if (el) {
            Object.entries(styles).forEach(([prop, value]) => {
                el.style[prop] = value;
            });
        }
    },

    // ══════════════════════════════════════════════════════════════
    // STRUCTURE (create/move/remove elements)
    // ══════════════════════════════════════════════════════════════

    append: (parentSel, tag, attrs = {}) => {
        const parent = document.querySelector(parentSel);
        if (!parent) return null;
        const el = document.createElement(tag);
        Object.entries(attrs).forEach(([k, v]) => {
            if (k === 'text') {
                el.textContent = v;
            } else if (k === 'html') {
                el.innerHTML = v;
            } else {
                el.setAttribute(k, v);
            }
        });
        parent.appendChild(el);
        return el.id || null;
    },

    prepend: (parentSel, tag, attrs = {}) => {
        const parent = document.querySelector(parentSel);
        if (!parent) return null;
        const el = document.createElement(tag);
        Object.entries(attrs).forEach(([k, v]) => {
            if (k === 'text') {
                el.textContent = v;
            } else if (k === 'html') {
                el.innerHTML = v;
            } else {
                el.setAttribute(k, v);
            }
        });
        parent.prepend(el);
        return el.id || null;
    },

    remove: (sel) => {
        const el = document.querySelector(sel);
        if (el) el.remove();
    },

    clear: (sel) => {
        const el = document.querySelector(sel);
        if (el) el.innerHTML = '';
    },

    // ══════════════════════════════════════════════════════════════
    // RICH TEXT (for editor)
    // ══════════════════════════════════════════════════════════════

    execCommand: (cmd, value = null) => {
        return document.execCommand(cmd, false, value);
    },

    queryCommandState: (cmd) => {
        return document.queryCommandState(cmd);
    },

    wrapSelection: (tag) => {
        const sel = window.getSelection();
        if (!sel.rangeCount || sel.isCollapsed) return false;
        const range = sel.getRangeAt(0);
        const wrapper = document.createElement(tag);
        try {
            range.surroundContents(wrapper);
            return true;
        } catch (e) {
            // Can fail if selection crosses element boundaries
            return false;
        }
    },

    insertAtCursor: (html) => {
        return document.execCommand('insertHTML', false, html);
    },

    insertTextAtCursor: (text) => {
        return document.execCommand('insertText', false, text);
    },

    // ══════════════════════════════════════════════════════════════
    // FOCUS & SCROLL
    // ══════════════════════════════════════════════════════════════

    focus: (sel) => {
        const el = document.querySelector(sel);
        if (el) el.focus();
    },

    blur: (sel) => {
        const el = document.querySelector(sel);
        if (el) el.blur();
    },

    scrollIntoView: (sel, options = {}) => {
        const el = document.querySelector(sel);
        if (el) el.scrollIntoView(options);
    },

    // ══════════════════════════════════════════════════════════════
    // BATCH EXECUTION
    // ══════════════════════════════════════════════════════════════

    batch: (ops) => {
        return ops.map(op => {
            const fn = domOps[op.fn];
            if (!fn) {
                console.warn('domOps.batch: unknown function:', op.fn);
                return null;
            }
            try {
                return fn(...(op.args || []));
            } catch (e) {
                console.error('domOps.batch: error in', op.fn, e);
                return null;
            }
        });
    }
};

// ══════════════════════════════════════════════════════════════════
// EVENT FORWARDING TO JAVA
// ══════════════════════════════════════════════════════════════════

window.domEvents = {
    // Send message to Java
    send: (type, data = {}) => {
        if (window.chrome && window.chrome.webview) {
            window.chrome.webview.postMessage(JSON.stringify({ type, ...data }));
        } else {
            console.log('domEvents.send (no webview):', type, data);
        }
    },

    // Register standard event forwarders
    init: () => {
        // Keyboard events
        document.addEventListener('keydown', e => {
            domEvents.send('keydown', {
                key: e.key,
                code: e.code,
                ctrl: e.ctrlKey,
                shift: e.shiftKey,
                alt: e.altKey,
                meta: e.metaKey,
                target: e.target.id || e.target.tagName.toLowerCase()
            });
        });

        document.addEventListener('keyup', e => {
            domEvents.send('keyup', {
                key: e.key,
                code: e.code
            });
        });

        // Mouse events
        document.addEventListener('click', e => {
            domEvents.send('click', {
                button: e.button,
                x: e.clientX,
                y: e.clientY,
                target: e.target.id || e.target.tagName.toLowerCase()
            });
        });

        document.addEventListener('dblclick', e => {
            domEvents.send('dblclick', {
                x: e.clientX,
                y: e.clientY,
                target: e.target.id || e.target.tagName.toLowerCase()
            });
        });

        // Selection change (debounced)
        let selectionTimeout;
        document.addEventListener('selectionchange', () => {
            clearTimeout(selectionTimeout);
            selectionTimeout = setTimeout(() => {
                domEvents.send('selectionchange', {
                    selection: domOps.getSelection()
                });
            }, 50);
        });

        // Input events for contenteditable
        document.addEventListener('input', e => {
            if (e.target.matches('[contenteditable]')) {
                domEvents.send('input', {
                    inputType: e.inputType,
                    data: e.data,
                    targetId: e.target.id || null
                });
            }
        });

        console.log('domEvents initialized');
    }
};

// Auto-init when DOM ready
if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => domEvents.init());
} else {
    domEvents.init();
}

console.log('dom_ops.js loaded');
