package com.sodol.japp.subapps.elog_editor;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ModifyEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Literal find/replace, with Unicode-aware case-insensitive matching. */
final class ElogFindBar extends Composite {
    private final ElogEditorFrame frame;
    private final Text query;
    private final Text replacement;
    private final Button matchCase;
    private final Composite replaceRow;
    private final Label result;
    private int anchor;

    ElogFindBar(ElogEditorFrame frame) {
        super(frame, SWT.NONE);
        this.frame = frame;
        setLayout(new GridLayout(1, false));
        GridData data = new GridData(SWT.FILL, SWT.CENTER, true, false);
        data.exclude = true;
        setLayoutData(data);
        setVisible(false);

        Composite row = new Composite(this, SWT.NONE);
        row.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        row.setLayout(new GridLayout(6, false));
        new Label(row, SWT.NONE).setText("Find");
        query = new Text(row, SWT.BORDER);
        query.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        matchCase = new Button(row, SWT.CHECK);
        matchCase.setText("Match case");
        matchCase.setSelection(frame.getOwnerSubapp().matchCaseSearch);
        matchCase.addListener(SWT.Selection, this::caseChanged);
        button(row, "Previous", this::previous);
        button(row, "Next", this::next);
        button(row, "Close", this::close);

        replaceRow = new Composite(this, SWT.NONE);
        replaceRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        replaceRow.setLayout(new GridLayout(4, false));
        new Label(replaceRow, SWT.NONE).setText("Replace");
        replacement = new Text(replaceRow, SWT.BORDER);
        replacement.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        button(replaceRow, "Replace", this::replaceOne);
        button(replaceRow, "Replace all", this::replaceAll);
        result = new Label(this, SWT.NONE);
        result.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        query.addModifyListener(this::queryChanged);
        query.addListener(SWT.KeyDown, this::keyPressed);
        replacement.addListener(SWT.KeyDown, this::keyPressed);
        query.addListener(SWT.FocusIn, frame::focusChanged);
        replacement.addListener(SWT.FocusIn, frame::focusChanged);
    }

    private void button(Composite parent, String label, Listener listener) {
        Button button = new Button(parent, SWT.PUSH);
        button.setText(label);
        button.addListener(SWT.Selection, listener);
    }

    void setEditingEnabled(boolean enabled) { replaceRow.setEnabled(enabled); }

    void show(boolean replace) {
        replace = replace && frame.isUserEditable();
        anchor = frame.text.getSelectionRange().x;
        String selection = frame.text.getSelectionText();
        if (!selection.isEmpty() && selection.indexOf('\n') < 0 && selection.indexOf('\r') < 0) query.setText(selection);
        ((GridData) getLayoutData()).exclude = false;
        setVisible(true);
        ((GridData) replaceRow.getLayoutData()).exclude = !replace;
        replaceRow.setVisible(replace);
        frame.layout(true, true);
        query.setFocus();
        query.selectAll();
        search(false, true);
    }

    private void close(Event event) {
        ((GridData) getLayoutData()).exclude = true;
        setVisible(false);
        frame.layout(true, true);
        frame.text.setFocus();
    }

    private void keyPressed(Event event) {
        if (event.keyCode == SWT.ESC) {
            event.doit = false;
            close(event);
        } else if (event.keyCode == SWT.CR || event.keyCode == SWT.KEYPAD_CR) {
            event.doit = false;
            find((event.stateMask & SWT.SHIFT) != 0);
        } else if ((event.stateMask & SWT.CTRL) != 0 && event.keyCode == 'f') {
            event.doit = false;
            query.setFocus();
            query.selectAll();
        } else if ((event.stateMask & SWT.CTRL) != 0 && event.keyCode == 'r') {
            event.doit = false;
            show(true);
        }
    }

    private Pattern searchPattern() {
        int flags = matchCase.getSelection() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        return Pattern.compile(Pattern.quote(query.getText()), flags);
    }

    private void queryChanged(ModifyEvent event) {
        if (frame.text != null) search(false, true);
    }

    private void caseChanged(Event event) {
        frame.getOwnerSubapp().matchCaseSearch = matchCase.getSelection();
        frame.getOwnerSubapp().saveSubapp();
        search(false, true);
    }

    private void previous(Event event) { find(true); }
    private void next(Event event) { find(false); }

    void find(boolean backwards) {
        if (query.getText().isEmpty()) {
            show(false);
            return;
        }
        search(backwards, false);
    }

    private boolean search(boolean backwards, boolean fromAnchor) {
        if (query.getText().isEmpty()) {
            result.setText("");
            return false;
        }
        Point selection = frame.text.getSelectionRange();
        int from = fromAnchor ? anchor : backwards ? selection.x : selection.x + selection.y;
        String source = frame.text.getText();
        from = Math.max(0, Math.min(from, source.length()));
        Matcher matcher = searchPattern().matcher(source);
        int start = -1;
        int end = -1;
        boolean wrapped = false;
        if (backwards) {
            int lastStart = -1;
            int lastEnd = -1;
            while (matcher.find()) {
                lastStart = matcher.start();
                lastEnd = matcher.end();
                if (matcher.start() < from) {
                    start = matcher.start();
                    end = matcher.end();
                }
            }
            if (start < 0) {
                start = lastStart;
                end = lastEnd;
                wrapped = start >= 0;
            }
        } else {
            if (matcher.find(from)) {
                start = matcher.start();
                end = matcher.end();
            } else if (matcher.find(0)) {
                start = matcher.start();
                end = matcher.end();
                wrapped = true;
            }
        }
        if (start < 0) {
            result.setText("No match");
            return false;
        }
        frame.text.setSelection(start, end);
        frame.text.showSelection();
        result.setText(wrapped ? "Search wrapped" : "");
        return true;
    }

    private void replaceOne(Event event) {
        if (!frame.isUserEditable()) return;
        if (query.getText().isEmpty()) return;
        Pattern pattern = searchPattern();
        if (!pattern.matcher(frame.text.getSelectionText()).matches() && !search(false, false)) return;
        Point selection = frame.text.getSelectionRange();
        String value = replacement.getText();
        frame.undo.begin();
        try {
            frame.text.replaceTextRange(selection.x, selection.y, value);
            frame.text.setSelection(selection.x + value.length());
        } finally {
            frame.undo.end();
        }
        search(false, false);
    }

    private void replaceAll(Event event) {
        if (!frame.isUserEditable()) return;
        if (query.getText().isEmpty()) return;
        String source = frame.text.getText();
        Matcher matcher = searchPattern().matcher(source);
        StringBuilder changed = new StringBuilder();
        int last = 0;
        int count = 0;
        while (matcher.find()) {
            changed.append(source, last, matcher.start()).append(replacement.getText());
            last = matcher.end();
            count++;
        }
        if (count == 0) {
            result.setText("No match");
            return;
        }
        changed.append(source, last, source.length());
        int caret = frame.text.getCaretOffset();
        frame.undo.begin();
        try {
            frame.text.replaceTextRange(0, source.length(), changed.toString());
            frame.text.setSelection(Math.min(caret, changed.length()));
        } finally {
            frame.undo.end();
        }
        result.setText("Replaced " + count + " occurrences");
    }

    @Override
    protected void checkSubclass() {}
}
