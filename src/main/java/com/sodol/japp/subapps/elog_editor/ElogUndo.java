package com.sodol.japp.subapps.elog_editor;

import org.eclipse.swt.custom.ExtendedModifyEvent;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.VerifyEvent;
import org.eclipse.swt.graphics.Point;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Records text replacements, including the selection before and after a command. */
final class ElogUndo {
    record Selection(int start, int length, int caret) {
        static Selection capture(StyledText text) {
            Point range = text.getSelectionRange();
            return new Selection(range.x, range.y, text.getCaretOffset());
        }

        void restore(StyledText text) {
            if (caret == start) text.setSelection(start + length, start);
            else text.setSelection(start, start + length);
            text.showSelection();
        }
    }

    private record Edit(int start, String removed, String inserted) {
        int weight() { return removed.length() + inserted.length(); }
    }

    private static final class Change {
        final Selection before;
        Selection after;
        final List<Edit> edits = new ArrayList<>();
        long time;
        boolean typing;

        Change(Selection before) {
            this.before = before;
        }

        int weight() {
            int result = 0;
            for (Edit edit : edits) result += edit.weight();
            return result;
        }
    }

    private final ElogEditorFrame frame;
    private final StyledText text;
    private final Deque<Change> undo = new ArrayDeque<>();
    private final Deque<Change> redo = new ArrayDeque<>();
    private Selection before;
    private Change compound;
    private int compoundDepth;
    private int undoCharacters;
    private boolean replaying;

    ElogUndo(ElogEditorFrame frame) {
        this.frame = frame;
        text = frame.text;
        before = Selection.capture(text);
        text.addVerifyListener(this::beforeChange);
        text.addExtendedModifyListener(this::afterChange);
    }

    private void beforeChange(VerifyEvent event) {
        if (!replaying && !frame.isUserEditable()) {
            event.doit = false;
            return;
        }
        before = Selection.capture(text);
    }

    private void afterChange(ExtendedModifyEvent event) {
        if (replaying) return;
        Edit edit = new Edit(event.start, event.replacedText, text.getTextRange(event.start, event.length));
        if (edit.removed().equals(edit.inserted())) return;
        if (compound != null) {
            compound.edits.add(edit);
        } else {
            Change change = new Change(before);
            change.edits.add(edit);
            change.after = Selection.capture(text);
            change.typing = edit.removed().isEmpty() && !edit.inserted().isBlank()
                    && edit.inserted().codePointCount(0, edit.inserted().length()) == 1;
            push(change);
        }
        frame.documentChanged();
    }

    void begin() {
        if (compoundDepth++ == 0) compound = new Change(Selection.capture(text));
    }

    void end() {
        if (--compoundDepth != 0) return;
        Change change = compound;
        compound = null;
        if (!change.edits.isEmpty()) {
            change.after = Selection.capture(text);
            push(change);
            frame.updateMenus();
        }
    }

    private void push(Change change) {
        long now = System.nanoTime();
        Change previous = undo.peek();
        if (change.typing && previous != null && previous.typing
                && now - previous.time < 750_000_000L && previous.after.equals(change.before)) {
            Edit last = previous.edits.get(previous.edits.size() - 1);
            Edit next = change.edits.get(0);
            if (last.start() + last.inserted().length() == next.start()) {
                previous.edits.add(next);
                previous.after = change.after;
                previous.time = now;
                undoCharacters += next.weight();
                redo.clear();
                trim();
                return;
            }
        }
        change.time = now;
        undo.push(change);
        undoCharacters += change.weight();
        redo.clear();
        trim();
    }

    private void trim() {
        while (undo.size() > 1 && (undo.size() > 1000 || undoCharacters > 8 * 1024 * 1024)) {
            undoCharacters -= undo.removeLast().weight();
        }
    }

    void undo() {
        if (!canUndo()) return;
        Change change = undo.pop();
        undoCharacters -= change.weight();
        replaying = true;
        try {
            for (int i = change.edits.size() - 1; i >= 0; i--) {
                Edit edit = change.edits.get(i);
                text.replaceTextRange(edit.start(), edit.inserted().length(), edit.removed());
            }
            change.before.restore(text);
        } finally {
            replaying = false;
        }
        redo.push(change);
        frame.documentChanged();
    }

    void redo() {
        if (!canRedo()) return;
        Change change = redo.pop();
        replaying = true;
        try {
            for (Edit edit : change.edits) {
                text.replaceTextRange(edit.start(), edit.removed().length(), edit.inserted());
            }
            change.after.restore(text);
        } finally {
            replaying = false;
        }
        undo.push(change);
        undoCharacters += change.weight();
        frame.documentChanged();
    }

    void reset(String content) {
        replaying = true;
        try {
            text.setText(content);
        } finally {
            replaying = false;
        }
        undo.clear();
        redo.clear();
        undoCharacters = 0;
        frame.documentChanged();
    }

    boolean canUndo() { return frame.isUserEditable() && !undo.isEmpty(); }
    boolean canRedo() { return frame.isUserEditable() && !redo.isEmpty(); }
}
