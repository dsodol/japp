package com.sodol.japp.subapps.elog_editor;

import com.sodol.japp.elog.ElogGrammar;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.VerifyEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

final class ElogEditing {
    enum Action {
        UNDO("Undo\tCtrl+Z"), REDO("Redo\tCtrl+Shift+Z"),
        CUT("Cut\tCtrl+X"), COPY("Copy\tCtrl+C"), PASTE("Paste\tCtrl+V"), SELECT_ALL("Select all\tCtrl+A"),
        DUPLICATE("Duplicate line or selection\tCtrl+D"), DELETE_LINE("Delete line\tCtrl+Y"),
        MOVE_UP("Move line up\tAlt+Shift+Up"), MOVE_DOWN("Move line down\tAlt+Shift+Down"),
        INDENT("Indent\tTab"), UNINDENT("Unindent\tShift+Tab"),
        LINE_COMMENT("Toggle line comment\tCtrl+/"), BLOCK_COMMENT("Toggle block comment\tCtrl+Shift+/"),
        JOIN_LINES("Join lines\tCtrl+Shift+J"),
        NEW_LINE("New line below\tShift+Enter"), NEW_LINE_BEFORE("New line above\tCtrl+Alt+Enter"),
        ENTER("New line\tEnter"),
        EXTEND("Extend selection\tCtrl+W"), SHRINK("Shrink selection\tCtrl+Shift+W"),
        FIND("Find\tCtrl+F"), REPLACE("Replace\tCtrl+R"),
        FIND_NEXT("Find next\tF3"), FIND_PREVIOUS("Find previous\tShift+F3"),
        GO_LINE("Go to line\tCtrl+G"), MATCH_BRACKET("Matching bracket\tCtrl+Shift+M"),
        PREVIOUS_TAB("Previous editor tab\tAlt+Left"), NEXT_TAB("Next editor tab\tAlt+Right"),
        SAVE("Save all Elog documents\tCtrl+S"), RELOAD("Reload file"), CLOSE("Close tab\tCtrl+F4");

        final String label;
        Action(String label) { this.label = label; }

        boolean requiresEditing() {
            return switch (this) {
                case UNDO, REDO, CUT, PASTE, DUPLICATE, DELETE_LINE, MOVE_UP, MOVE_DOWN,
                        INDENT, UNINDENT, LINE_COMMENT, BLOCK_COMMENT, JOIN_LINES,
                        NEW_LINE, NEW_LINE_BEFORE, ENTER, REPLACE -> true;
                default -> false;
            };
        }
    }

    private record Lines(int first, int last, int start, int end) {}

    private final ElogEditorFrame frame;
    private final StyledText text;
    private final Deque<ElogUndo.Selection> selectionHistory = new ArrayDeque<>();
    private ElogUndo.Selection extendedSelection;

    ElogEditing(ElogEditorFrame frame) {
        this.frame = frame;
        text = frame.text;
    }

    void keyPressed(VerifyEvent event) {
        if (!event.doit) return;
        Action action = actionFor(event);
        if (action == null) return;
        event.doit = false;
        perform(action);
    }

    private Action actionFor(VerifyEvent event) {
        int key = event.keyCode;
        if (key >= 'A' && key <= 'Z') key += 'a' - 'A';
        int mask = event.stateMask & (SWT.CTRL | SWT.ALT | SWT.SHIFT | SWT.COMMAND);
        if (mask == SWT.CTRL) {
            return switch (key) {
                case 'z' -> Action.UNDO;
                case 'x' -> Action.CUT;
                case 'c' -> Action.COPY;
                case 'v' -> Action.PASTE;
                case 'a' -> Action.SELECT_ALL;
                case 'd' -> Action.DUPLICATE;
                case 'y' -> Action.DELETE_LINE;
                case 'f' -> Action.FIND;
                case 'r' -> Action.REPLACE;
                case 'g' -> Action.GO_LINE;
                case 'w' -> Action.EXTEND;
                case 's' -> Action.SAVE;
                case '/' -> Action.LINE_COMMENT;
                case SWT.F4 -> Action.CLOSE;
                default -> null;
            };
        }
        if (mask == (SWT.CTRL | SWT.SHIFT)) {
            return switch (key) {
                case 'z' -> Action.REDO;
                case 'w' -> Action.SHRINK;
                case 'j' -> Action.JOIN_LINES;
                case 'm' -> Action.MATCH_BRACKET;
                case '/' -> Action.BLOCK_COMMENT;
                default -> null;
            };
        }
        if (mask == (SWT.ALT | SWT.SHIFT)) {
            return key == SWT.ARROW_UP ? Action.MOVE_UP : key == SWT.ARROW_DOWN ? Action.MOVE_DOWN : null;
        }
        if (mask == SWT.ALT) {
            return key == SWT.ARROW_LEFT ? Action.PREVIOUS_TAB : key == SWT.ARROW_RIGHT ? Action.NEXT_TAB : null;
        }
        if (mask == (SWT.CTRL | SWT.ALT) && (key == SWT.CR || key == SWT.KEYPAD_CR)) return Action.NEW_LINE_BEFORE;
        if (mask == SWT.SHIFT) {
            if (key == SWT.CR || key == SWT.KEYPAD_CR) return Action.NEW_LINE;
            if (key == SWT.TAB) return Action.UNINDENT;
            if (key == SWT.F3) return Action.FIND_PREVIOUS;
        }
        if (mask == 0) {
            if (key == SWT.CR || key == SWT.KEYPAD_CR) return Action.ENTER;
            if (key == SWT.TAB) return Action.INDENT;
            if (key == SWT.F3) return Action.FIND_NEXT;
        }
        return null;
    }

    void perform(Action action) {
        if (action.requiresEditing() && !frame.isUserEditable()) return;
        switch (action) {
            case UNDO -> { frame.undo.undo(); return; }
            case REDO -> { frame.undo.redo(); return; }
            case FIND -> { frame.findBar.show(false); return; }
            case REPLACE -> { frame.findBar.show(true); return; }
            case FIND_NEXT -> { frame.findBar.find(false); return; }
            case FIND_PREVIOUS -> { frame.findBar.find(true); return; }
            case GO_LINE -> { new GoToLine().open(); return; }
            case PREVIOUS_TAB -> { switchTab(-1); return; }
            case NEXT_TAB -> { switchTab(1); return; }
            case SAVE -> { frame.getOwnerSubapp().saveAll(); return; }
            case RELOAD -> { frame.reloadFromDisk(); return; }
            case CLOSE -> {
                if (frame.canClose()) frame.handleCloseRequest();
                return;
            }
        }
        frame.undo.begin();
        try {
            switch (action) {
                case CUT -> copyOrCut(true);
                case COPY -> copyOrCut(false);
                case PASTE -> text.paste();
                case SELECT_ALL -> text.selectAll();
                case DUPLICATE -> duplicate();
                case DELETE_LINE -> deleteLines();
                case MOVE_UP -> moveLines(-1);
                case MOVE_DOWN -> moveLines(1);
                case INDENT -> indent(false);
                case UNINDENT -> indent(true);
                case LINE_COMMENT -> lineComment();
                case BLOCK_COMMENT -> blockComment();
                case JOIN_LINES -> joinLines();
                case NEW_LINE -> newLine(false, true);
                case NEW_LINE_BEFORE -> newLine(true, false);
                case ENTER -> newLine(false, false);
                case EXTEND -> extendSelection();
                case SHRINK -> shrinkSelection();
                case MATCH_BRACKET -> matchingBracket();
                default -> throw new IllegalArgumentException("Unhandled editor action: " + action);
            }
        } finally {
            frame.undo.end();
        }
        text.showSelection();
    }

    private Lines selectedLines() {
        Point range = text.getSelectionRange();
        int first = text.getLineAtOffset(range.x);
        int last = text.getLineAtOffset(range.y == 0 ? range.x : range.x + range.y - 1);
        return new Lines(first, last, text.getOffsetAtLine(first), afterLine(last));
    }

    private int afterLine(int line) {
        return line + 1 < text.getLineCount() ? text.getOffsetAtLine(line + 1) : text.getCharCount();
    }

    private void copyOrCut(boolean cut) {
        ElogUndo.Selection selection = ElogUndo.Selection.capture(text);
        if (selection.length() == 0) {
            Lines lines = selectedLines();
            text.setSelection(lines.start(), lines.end());
        }
        if (cut) text.cut();
        else {
            text.copy();
            selection.restore(text);
        }
    }

    private void duplicate() {
        Point selection = text.getSelectionRange();
        if (selection.y > 0) {
            String copy = text.getSelectionText();
            int at = selection.x + selection.y;
            text.replaceTextRange(at, 0, copy);
            text.setSelection(at, at + copy.length());
            return;
        }
        Lines lines = selectedLines();
        int column = text.getCaretOffset() - lines.start();
        String value = text.getTextRange(lines.start(), lines.end() - lines.start());
        if (lines.last() == text.getLineCount() - 1) {
            text.replaceTextRange(lines.end(), 0, frame.delimiter() + value);
            text.setSelection(lines.end() + frame.delimiter().length() + column);
        } else {
            text.replaceTextRange(lines.end(), 0, value);
            text.setSelection(lines.end() + column);
        }
    }

    private void deleteLines() {
        Lines lines = selectedLines();
        int start = lines.start();
        if (lines.last() == text.getLineCount() - 1 && lines.first() > 0) {
            start = text.getOffsetAtLine(lines.first() - 1) + text.getLine(lines.first() - 1).length();
        }
        text.replaceTextRange(start, lines.end() - start, "");
        text.setSelection(Math.min(start, text.getCharCount()));
    }

    private int indentation(String line) {
        int index = 0;
        while (index < line.length() && (line.charAt(index) == ' ' || line.charAt(index) == '\t')) index++;
        return index;
    }

    private int indentWidth() { return Math.max(1, Math.min(frame.getOwnerSubapp().tabWidth, 16)); }

    private void indent(boolean remove) {
        Point selection = text.getSelectionRange();
        Lines lines = selectedLines();
        int caret = text.getCaretOffset();
        if (!remove && selection.y == 0) {
            String prefix = text.getTextRange(lines.start(), caret - lines.start());
            int column = 0;
            for (int i = 0; i < prefix.length(); i++) {
                column += prefix.charAt(i) == '\t' ? indentWidth() - column % indentWidth() : 1;
            }
            String spaces = " ".repeat(indentWidth() - column % indentWidth());
            text.replaceTextRange(caret, 0, spaces);
            text.setSelection(caret + spaces.length());
            return;
        }
        int removedOnCaretLine = 0;
        for (int line = lines.last(); line >= lines.first(); line--) {
            String value = text.getLine(line);
            int at = text.getOffsetAtLine(line);
            if (remove) {
                int count = value.startsWith("\t") ? 1 : Math.min(indentWidth(), indentation(value));
                if (count > 0) text.replaceTextRange(at, count, "");
                if (selection.y == 0) removedOnCaretLine = Math.min(caret - at, count);
            } else text.replaceTextRange(at, 0, " ".repeat(indentWidth()));
        }
        if (selection.y == 0) text.setSelection(caret - removedOnCaretLine);
        else text.setSelection(text.getOffsetAtLine(lines.first()), afterLine(lines.last()));
    }

    private void moveLines(int direction) {
        Lines block = selectedLines();
        int first = direction < 0 ? block.first() - 1 : block.first();
        int last = direction < 0 ? block.last() : block.last() + 1;
        if (first < 0 || last >= text.getLineCount()) return;
        Point selection = text.getSelectionRange();
        int caretLine = text.getLineAtOffset(text.getCaretOffset());
        int caretColumn = text.getCaretOffset() - text.getOffsetAtLine(caretLine);
        List<String> contents = new ArrayList<>();
        List<String> endings = new ArrayList<>();
        for (int line = first; line <= last; line++) {
            String value = text.getLine(line);
            contents.add(value);
            int end = text.getOffsetAtLine(line) + value.length();
            endings.add(text.getTextRange(end, afterLine(line) - end));
        }
        Collections.rotate(contents, direction < 0 ? -1 : 1);
        StringBuilder replacement = new StringBuilder();
        for (int i = 0; i < contents.size(); i++) replacement.append(contents.get(i)).append(endings.get(i));
        int start = text.getOffsetAtLine(first);
        text.replaceTextRange(start, afterLine(last) - start, replacement.toString());
        if (selection.y == 0) text.setSelection(text.getOffsetAtLine(caretLine + direction) + caretColumn);
        else text.setSelection(text.getOffsetAtLine(block.first() + direction), afterLine(block.last() + direction));
    }

    private void lineComment() {
        Lines lines = selectedLines();
        Point selection = text.getSelectionRange();
        int caret = text.getCaretOffset();
        boolean remove = true;
        boolean hasText = false;
        for (int line = lines.first(); line <= lines.last(); line++) {
            String value = text.getLine(line);
            if (!value.isBlank()) {
                hasText = true;
                if (!value.startsWith("//", indentation(value))) remove = false;
            }
        }
        if (!hasText) remove = false;
        for (int line = lines.last(); line >= lines.first(); line--) {
            String value = text.getLine(line);
            if (value.isBlank() && hasText && lines.first() != lines.last()) continue;
            int at = text.getOffsetAtLine(line) + indentation(value);
            int length = remove ? (value.startsWith("// ", indentation(value)) ? 3 : 2) : 0;
            String inserted = remove ? "" : "// ";
            text.replaceTextRange(at, length, inserted);
            if (selection.y == 0 && at <= caret) caret = Math.max(at, caret + inserted.length() - length);
        }
        if (selection.y == 0) text.setSelection(caret);
        else text.setSelection(text.getOffsetAtLine(lines.first()), afterLine(lines.last()));
    }

    private void blockComment() {
        Point selection = text.getSelectionRange();
        int start = selection.x;
        int length = selection.y;
        if (length == 0) {
            int line = text.getLineAtOffset(start);
            start = text.getOffsetAtLine(line);
            length = text.getLine(line).length();
        }
        String value = text.getTextRange(start, length);
        if (value.startsWith("/*") && value.endsWith("*/") && value.length() >= 4) {
            value = value.substring(2, value.length() - 2);
            text.replaceTextRange(start, length, value);
            text.setSelection(start, start + value.length());
        } else if (start >= 2 && start + length + 2 <= text.getCharCount()
                && text.getTextRange(start - 2, 2).equals("/*")
                && text.getTextRange(start + length, 2).equals("*/")) {
            text.replaceTextRange(start - 2, length + 4, value);
            text.setSelection(start - 2, start - 2 + value.length());
        } else {
            if (value.contains("*/")) {
                frame.getOwnerSubapp().showError("Cannot wrap block comment",
                        "The selection contains a block-comment terminator. Use line comments for this selection.");
                return;
            }
            text.replaceTextRange(start, length, "/*" + value + "*/");
            text.setSelection(start + 2, start + 2 + value.length());
        }
    }

    private void joinLines() {
        Lines lines = selectedLines();
        int last = lines.last() == lines.first() ? Math.min(lines.last() + 1, text.getLineCount() - 1) : lines.last();
        if (last == lines.first()) return;
        int caret = text.getOffsetAtLine(lines.first()) + text.getLine(lines.first()).stripTrailing().length();
        StringBuilder value = new StringBuilder(text.getLine(lines.first()).stripTrailing());
        for (int line = lines.first() + 1; line <= last; line++) {
            String part = text.getLine(line).strip();
            if (!value.isEmpty() && !part.isEmpty()) value.append(' ');
            value.append(part);
        }
        int end = text.getOffsetAtLine(last) + text.getLine(last).length();
        text.replaceTextRange(lines.start(), end - lines.start(), value.toString());
        text.setSelection(Math.min(caret, lines.start() + value.length()));
    }

    private void newLine(boolean before, boolean atEnd) {
        Point selection = text.getSelectionRange();
        int line = text.getLineAtOffset(before || atEnd ? text.getCaretOffset() : selection.x);
        String value = text.getLine(line);
        String indent = value.substring(0, indentation(value));
        int at = before ? text.getOffsetAtLine(line)
                : atEnd ? text.getOffsetAtLine(line) + value.length() : selection.x;
        if (before) {
            text.replaceTextRange(at, 0, indent + frame.delimiter());
            text.setSelection(at + indent.length());
            return;
        }
        String left = text.getTextRange(text.getOffsetAtLine(line), at - text.getOffsetAtLine(line)).stripTrailing();
        String extra = endsWithOpeningBracket(left) ? " ".repeat(indentWidth()) : "";
        String inserted = frame.delimiter() + indent + extra;
        int removed = atEnd ? 0 : selection.y;
        int cursor = at + inserted.length();
        if (!atEnd && !extra.isEmpty() && at + removed < text.getCharCount()
                && isClosingBracket(text.getTextRange(at + removed, 1).charAt(0))) {
            inserted += frame.delimiter() + indent;
        }
        text.replaceTextRange(at, removed, inserted);
        text.setSelection(cursor);
    }

    private boolean endsWithOpeningBracket(String value) {
        return !value.isEmpty() && "([{⟪«".indexOf(value.charAt(value.length() - 1)) >= 0;
    }

    private boolean isClosingBracket(char value) { return ")]}⟫»".indexOf(value) >= 0; }

    void clearSelectionHistory() {
        selectionHistory.clear();
        extendedSelection = null;
    }

    private void extendSelection() {
        ElogUndo.Selection selection = ElogUndo.Selection.capture(text);
        if (!selection.equals(extendedSelection)) clearSelectionHistory();
        int start = selection.start();
        int end = start + selection.length();
        ElogGrammar.Range best = new ElogGrammar.Range(0, text.getCharCount());
        if (frame.analysis != null) {
            for (ElogGrammar.Range range : frame.analysis.ranges()) {
                if (range.start() <= start && range.end() >= end && range.end() > range.start()
                        && (range.start() < start || range.end() > end)
                        && range.end() - range.start() < best.end() - best.start()) best = range;
            }
        }
        int line = text.getLineAtOffset(start);
        ElogGrammar.Range lineRange = new ElogGrammar.Range(text.getOffsetAtLine(line),
                text.getOffsetAtLine(line) + text.getLine(line).length());
        if (lineRange.start() <= start && lineRange.end() >= end
                && (lineRange.start() < start || lineRange.end() > end)
                && lineRange.end() - lineRange.start() < best.end() - best.start()) best = lineRange;
        if (selection.length() == 0) {
            String value = text.getText();
            int left = start;
            int right = end;
            while (left > 0 && nameCharacter(value.codePointBefore(left))) left -= Character.charCount(value.codePointBefore(left));
            while (right < value.length() && nameCharacter(value.codePointAt(right))) right += Character.charCount(value.codePointAt(right));
            if (right > left) best = new ElogGrammar.Range(left, right);
        }
        if (best.start() == start && best.end() == end) return;
        selectionHistory.push(selection);
        text.setSelection(best.start(), best.end());
        extendedSelection = ElogUndo.Selection.capture(text);
    }

    private boolean nameCharacter(int codePoint) {
        return Character.isUnicodeIdentifierPart(codePoint) || codePoint == '$';
    }

    private void shrinkSelection() {
        if (!ElogUndo.Selection.capture(text).equals(extendedSelection)) clearSelectionHistory();
        if (selectionHistory.isEmpty()) return;
        selectionHistory.pop().restore(text);
        extendedSelection = ElogUndo.Selection.capture(text);
    }

    private void matchingBracket() {
        if (frame.analysis == null) return;
        int caret = text.getCaretOffset();
        Integer target = frame.analysis.matchingBrackets().get(caret);
        if (target == null && caret > 0) target = frame.analysis.matchingBrackets().get(caret - 1);
        if (target != null) text.setSelection(target);
    }

    private void switchTab(int direction) {
        List<ElogEditorFrame> editors = new ArrayList<>();
        for (CTabItem item : frame.getPanel().getItems()) {
            if (item.getControl() instanceof ElogEditorFrame editor) editors.add(editor);
        }
        if (editors.size() < 2) return;
        int index = editors.indexOf(frame);
        ElogEditorFrame target = editors.get((index + direction + editors.size()) % editors.size());
        frame.getApp().showAndActivateFrame(target);
        target.text.setFocus();
    }

    private final class GoToLine {
        private Shell dialog;
        private Text input;
        private Label error;

        void open() {
            dialog = new Shell(frame.getShell(), SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
            dialog.setText("Go to line");
            dialog.setLayout(new GridLayout(2, false));
            new Label(dialog, SWT.NONE).setText("Line[:column]");
            input = new Text(dialog, SWT.BORDER);
            GridData data = new GridData(SWT.FILL, SWT.CENTER, true, false);
            data.widthHint = 160;
            input.setLayoutData(data);
            input.setText(Integer.toString(text.getLineAtOffset(text.getCaretOffset()) + 1));
            input.selectAll();
            error = new Label(dialog, SWT.NONE);
            error.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
            Button go = new Button(dialog, SWT.PUSH);
            go.setText("Go");
            go.addListener(SWT.Selection, this::apply);
            Button cancel = new Button(dialog, SWT.PUSH);
            cancel.setText("Cancel");
            cancel.addListener(SWT.Selection, this::cancel);
            dialog.setDefaultButton(go);
            dialog.pack();
            Rectangle parent = frame.getShell().getBounds();
            Point size = dialog.getSize();
            dialog.setLocation(parent.x + (parent.width - size.x) / 2, parent.y + (parent.height - size.y) / 2);
            dialog.open();
            input.setFocus();
        }

        private void apply(Event event) {
            try {
                String[] parts = input.getText().trim().split(":", -1);
                if (parts.length > 2) throw new NumberFormatException();
                int line = Integer.parseInt(parts[0]) - 1;
                int column = parts.length == 2 ? Integer.parseInt(parts[1]) - 1 : 0;
                if (line < 0 || line >= text.getLineCount() || column < 0) throw new NumberFormatException();
                text.setSelection(text.getOffsetAtLine(line) + Math.min(column, text.getLine(line).length()));
                text.showSelection();
                dialog.close();
                text.setFocus();
            } catch (NumberFormatException ex) {
                error.setText("Enter a line from 1 to " + text.getLineCount() + ".");
                dialog.pack();
            }
        }

        private void cancel(Event event) { dialog.close(); }
    }
}
