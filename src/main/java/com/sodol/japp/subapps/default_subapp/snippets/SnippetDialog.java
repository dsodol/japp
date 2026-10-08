package com.sodol.japp.subapps.default_subapp.snippets;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Dialog for adding or editing a snippet.
 */
public class SnippetDialog extends Dialog {

    private final List<Snippet> existing;  // for shortcut conflict check
    private String editingId;              // id of the snippet being edited, null when adding
    private String title;
    private String content;
    private String shortcut;
    private boolean confirmed = false;

    public SnippetDialog(Shell parent, List<Snippet> existing) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        this.existing = existing;
    }

    /**
     * Open the dialog for adding a new snippet.
     * @return Snippet if OK was pressed, null if cancelled
     */
    public Snippet openForAdd() {
        return open("Add Snippet", "", "", "");
    }

    /**
     * Open the dialog for editing an existing snippet.
     * @param snippet The snippet to edit
     * @return Updated snippet if OK was pressed, null if cancelled
     */
    public Snippet openForEdit(Snippet snippet) {
        editingId = snippet.getId();
        Snippet result = open("Edit Snippet",
            snippet.getTitle() != null ? snippet.getTitle() : "",
            snippet.getContent(),
            snippet.getShortcut() != null ? snippet.getShortcut() : "");
        if (result != null) {
            result.setId(snippet.getId());
            result.setOrder(snippet.getOrder());
        }
        return result;
    }

    private Snippet open(String dialogTitle, String initialTitle, String initialContent, String initialShortcut) {
        Shell parent = getParent();
        Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText(dialogTitle);
        shell.setLayout(new GridLayout(2, false));

        // Title label and field
        Label titleLabel = new Label(shell, SWT.NONE);
        titleLabel.setText("Title (optional):");
        titleLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        Text titleText = new Text(shell, SWT.BORDER);
        titleText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        titleText.setText(initialTitle);

        // Shortcut label and recorder field
        Label shortcutLabel = new Label(shell, SWT.NONE);
        shortcutLabel.setText("Shortcut (optional):");
        shortcutLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        Text shortcutText = new Text(shell, SWT.BORDER | SWT.READ_ONLY);
        shortcutText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        shortcutText.setMessage("Press Ctrl/Alt + key here; Backspace clears");
        shortcutText.setText(initialShortcut);
        shortcutText.addListener(SWT.KeyDown, e -> {
            e.doit = false;
            if (e.keyCode == SWT.BS || e.keyCode == SWT.DEL) {
                shortcutText.setText("");
                return;
            }
            String pressed = SnippetsFrame.formatShortcut(e.stateMask, e.keyCode);
            if (pressed != null) {
                shortcutText.setText(pressed);
            }
        });

        // Content label
        Label contentLabel = new Label(shell, SWT.NONE);
        contentLabel.setText("Content:");
        contentLabel.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));

        // Content field (multi-line)
        Text contentText = new Text(shell, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.WRAP);
        GridData contentData = new GridData(SWT.FILL, SWT.FILL, true, true);
        contentData.heightHint = 150;
        contentData.widthHint = 400;
        contentText.setLayoutData(contentData);
        contentText.setText(initialContent);

        // Button composite
        Composite buttonComp = new Composite(shell, SWT.NONE);
        GridData buttonData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        buttonData.horizontalSpan = 2;
        buttonComp.setLayoutData(buttonData);
        buttonComp.setLayout(new GridLayout(2, true));

        // OK button
        Button okButton = new Button(buttonComp, SWT.PUSH);
        okButton.setText("OK");
        GridData okData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        okData.widthHint = 80;
        okButton.setLayoutData(okData);
        okButton.setEnabled(!initialContent.isEmpty());
        okButton.addListener(SWT.Selection, e -> {
            String conflict = findShortcutConflict(shortcutText.getText(), shell.getDisplay());
            if (conflict != null) {
                MessageBox box = new MessageBox(shell, SWT.ICON_WARNING | SWT.OK);
                box.setText("Shortcut In Use");
                box.setMessage(shortcutText.getText() + " is already used by " + conflict + ".");
                box.open();
                shortcutText.setFocus();
                return;
            }
            title = titleText.getText().trim();
            content = contentText.getText();
            shortcut = shortcutText.getText();
            confirmed = true;
            shell.close();
        });

        // Cancel button
        Button cancelButton = new Button(buttonComp, SWT.PUSH);
        cancelButton.setText("Cancel");
        GridData cancelData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        cancelData.widthHint = 80;
        cancelButton.setLayoutData(cancelData);
        cancelButton.addListener(SWT.Selection, e -> {
            confirmed = false;
            shell.close();
        });

        // Update OK button state when content changes
        contentText.addModifyListener(e -> {
            okButton.setEnabled(!contentText.getText().isEmpty());
        });

        // Set default button
        shell.setDefaultButton(okButton);

        // Size and center on parent
        shell.pack();
        shell.setMinimumSize(shell.getSize());

        Rectangle parentBounds = parent.getBounds();
        Rectangle shellBounds = shell.getBounds();
        int x = parentBounds.x + (parentBounds.width - shellBounds.width) / 2;
        int y = parentBounds.y + (parentBounds.height - shellBounds.height) / 2;
        shell.setLocation(x, y);

        // Open and run event loop
        shell.open();
        Display display = parent.getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }

        if (confirmed) {
            Snippet snippet = new Snippet(title.isEmpty() ? null : title, content);
            snippet.setShortcut(shortcut.isEmpty() ? null : shortcut);
            return snippet;
        }
        return null;
    }

    /**
     * @return description of what already uses the shortcut, or null if it is free
     */
    private String findShortcutConflict(String candidate, Display display) {
        if (candidate.isEmpty()) {
            return null;
        }
        for (Snippet other : existing) {
            if (candidate.equals(other.getShortcut()) && !other.getId().equals(editingId)) {
                return "snippet \"" + other.getDisplayText() + "\"";
            }
        }
        if (menuShortcuts(display).contains(candidate)) {
            return "the app menu";
        }
        return null;
    }

    /**
     * Shortcuts the menus take before any KeyDown reaches the snippet filter:
     * Alt+mnemonic of top-level menu bar items and all menu item accelerators.
     */
    private static Set<String> menuShortcuts(Display display) {
        Set<String> result = new HashSet<>();
        for (Shell shell : display.getShells()) {
            Menu bar = shell.getMenuBar();
            if (bar == null) {
                continue;
            }
            for (MenuItem item : bar.getItems()) {
                char m = mnemonic(item.getText());
                if (m != 0) {
                    result.add(SnippetsFrame.formatShortcut(SWT.ALT, Character.toLowerCase(m)));
                }
                collectAccelerators(item.getMenu(), result);
            }
        }
        return result;
    }

    private static void collectAccelerators(Menu menu, Set<String> result) {
        if (menu == null) {
            return;
        }
        for (MenuItem item : menu.getItems()) {
            int acc = item.getAccelerator();
            if (acc != 0) {
                String s = SnippetsFrame.formatShortcut(acc & SWT.MODIFIER_MASK, acc & SWT.KEY_MASK);
                if (s != null) {
                    result.add(s);
                }
            }
            collectAccelerators(item.getMenu(), result);
        }
    }

    /** Character after a single '&' in menu text ("&&" is a literal ampersand), or 0. */
    private static char mnemonic(String text) {
        for (int i = 0; i < text.length() - 1; i++) {
            if (text.charAt(i) == '&') {
                if (text.charAt(i + 1) != '&') {
                    return text.charAt(i + 1);
                }
                i++;
            }
        }
        return 0;
    }
}
