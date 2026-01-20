/**
 * editor_events.js - Editor-specific event handling
 * 
 * This script handles:
 * - Toolbar button clicks → notify Java
 * - Keyboard shortcuts → notify Java
 * - Selection changes → update toolbar state + notify Java
 * - Content changes → notify Java
 */
(function() {
    'use strict';

    const editor = document.getElementById('editor');
    if (!editor) {
        console.error('editor_events.js: #editor not found');
        return;
    }

    // ══════════════════════════════════════════════════════════════
    // TOOLBAR STATE MANAGEMENT
    // ══════════════════════════════════════════════════════════════

    const formatButtons = {
        'btn-bold': 'bold',
        'btn-italic': 'italic',
        'btn-underline': 'underline',
        'btn-strikethrough': 'strikeThrough'
    };

    function updateToolbarState() {
        // Update format buttons based on current selection
        Object.entries(formatButtons).forEach(([btnId, command]) => {
            const btn = document.getElementById(btnId);
            if (btn) {
                const isActive = document.queryCommandState(command);
                btn.classList.toggle('active', isActive);
            }
        });

        // Notify Java of format state
        domEvents.send('formatState', {
            bold: document.queryCommandState('bold'),
            italic: document.queryCommandState('italic'),
            underline: document.queryCommandState('underline'),
            strikeThrough: document.queryCommandState('strikeThrough')
        });
    }

    // Update toolbar on selection change
    document.addEventListener('selectionchange', () => {
        // Only update if selection is within editor
        const sel = window.getSelection();
        if (sel.rangeCount > 0) {
            const range = sel.getRangeAt(0);
            if (editor.contains(range.commonAncestorContainer)) {
                updateToolbarState();
            }
        }
    });

    // ══════════════════════════════════════════════════════════════
    // TOOLBAR BUTTON CLICKS
    // ══════════════════════════════════════════════════════════════

    document.querySelectorAll('.toolbar button').forEach(btn => {
        btn.addEventListener('click', e => {
            e.preventDefault();
            const buttonId = btn.id.replace('btn-', '');
            
            // Notify Java about the click - Java will decide what to do
            domEvents.send('toolbarClick', {
                button: buttonId
            });

            // Return focus to editor
            editor.focus();
        });
    });

    // ══════════════════════════════════════════════════════════════
    // KEYBOARD SHORTCUTS
    // ══════════════════════════════════════════════════════════════

    const shortcuts = {
        'b': 'bold',
        'i': 'italic',
        'u': 'underline',
        'z': 'undo',
        'y': 'redo'
    };

    editor.addEventListener('keydown', e => {
        // Handle Ctrl+key shortcuts
        if (e.ctrlKey && !e.altKey && !e.metaKey) {
            const action = shortcuts[e.key.toLowerCase()];
            if (action) {
                e.preventDefault();
                domEvents.send('shortcut', {
                    action: action
                });
                return;
            }

            // Ctrl+Shift+Z for redo (alternative)
            if (e.shiftKey && e.key.toLowerCase() === 'z') {
                e.preventDefault();
                domEvents.send('shortcut', {
                    action: 'redo'
                });
                return;
            }
        }
    });

    // ══════════════════════════════════════════════════════════════
    // CONTENT CHANGE TRACKING
    // ══════════════════════════════════════════════════════════════

    let contentChangeTimeout;
    let lastHtml = editor.innerHTML;

    function notifyContentChange() {
        const html = editor.innerHTML;
        if (html !== lastHtml) {
            lastHtml = html;

            // Calculate stats
            const text = editor.textContent || '';
            const chars = text.length;
            const words = text.trim() ? text.trim().split(/\s+/).length : 0;

            // Update status bar locally for responsiveness
            const charsEl = document.getElementById('status-chars');
            const wordsEl = document.getElementById('status-words');
            if (charsEl) charsEl.textContent = 'Characters: ' + chars;
            if (wordsEl) wordsEl.textContent = 'Words: ' + words;

            // Notify Java
            domEvents.send('contentChanged', {
                html: html,
                chars: chars,
                words: words
            });
        }
    }

    editor.addEventListener('input', () => {
        // Debounce content change notifications
        clearTimeout(contentChangeTimeout);
        contentChangeTimeout = setTimeout(notifyContentChange, 100);
    });

    // Also track paste events
    editor.addEventListener('paste', () => {
        setTimeout(notifyContentChange, 0);
    });

    // ══════════════════════════════════════════════════════════════
    // FOCUS TRACKING
    // ══════════════════════════════════════════════════════════════

    editor.addEventListener('focus', () => {
        domEvents.send('editorFocus', {});
    });

    editor.addEventListener('blur', () => {
        domEvents.send('editorBlur', {});
    });

    // ══════════════════════════════════════════════════════════════
    // INITIALIZATION
    // ══════════════════════════════════════════════════════════════

    // Initial content stats
    notifyContentChange();

    // Notify Java that editor is ready
    domEvents.send('editorReady', {});

    console.log('editor_events.js loaded');
})();
