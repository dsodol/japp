package com.sodol.japp.shared;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Edits the common library and chooses the sets used by one chat.
 * Working copies reach disk only on OK; Cancel leaves both library and selection alone.
 */
public class FileSetsDialog extends Dialog {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final FileSetStore store;
    private final String frameKey;
    private final boolean applyTransform;
    private final List<FileSet> library;
    private final List<FileSet> original = new ArrayList<>();
    private final List<String> chosenIds;
    private boolean applied;

    private Shell shell;
    private Table setsTable;
    private Group details;
    private Text nameText;
    private Text prefixText;
    private Text replacementText;
    private Text templateText;
    private Text previewText;
    private org.eclipse.swt.widgets.List filesList;
    private Button deleteButton;
    private FileSet current;

    public FileSetsDialog(Shell parent, FileSetStore store, String frameKey, boolean applyTransform) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        this.store = store;
        this.frameKey = frameKey;
        this.applyTransform = applyTransform;
        library = store.load();
        for (FileSet set : library) {
            FileSet copy = new FileSet();
            copy.loadFromNode(set.saveToNode(), null);
            original.add(copy);
        }
        List<String> selected = store.loadChosenIds(frameKey);
        chosenIds = selected == null ? new ArrayList<>() : new ArrayList<>(selected);
    }

    public boolean open() {
        Shell parent = getParent();
        shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("File sets");
        shell.setLayout(new GridLayout(2, false));
        createSetsColumn();
        createDetails();
        createButtonBar();
        refreshSetsTable();
        FileSet first = library.stream().filter(s -> chosenIds.contains(s.getId())).findFirst()
                .orElse(library.isEmpty() ? null : library.get(0));
        showDetails(first);
        selectInTable(first);
        shell.setSize(820, 560);
        var bounds = parent.getBounds();
        var own = shell.getBounds();
        shell.setLocation(bounds.x + (bounds.width - own.width) / 2,
                bounds.y + (bounds.height - own.height) / 2);
        shell.open();
        Display display = parent.getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) display.sleep();
        }
        return applied;
    }

    private void createSetsColumn() {
        Composite column = new Composite(shell, SWT.NONE);
        column.setLayout(new GridLayout(1, false));
        GridData data = new GridData(SWT.FILL, SWT.FILL, false, true);
        data.widthHint = 260;
        column.setLayoutData(data);
        new Label(column, SWT.NONE).setText("Shared sets (tick to use in this chat)");
        setsTable = new Table(column, SWT.CHECK | SWT.BORDER | SWT.SINGLE | SWT.V_SCROLL);
        setsTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        setsTable.addListener(SWT.Selection, e -> {
            TableItem item = (TableItem) e.item;
            if (item == null) return;
            FileSet set = (FileSet) item.getData();
            if (e.detail == SWT.CHECK) {
                chosenIds.remove(set.getId());
                if (item.getChecked()) chosenIds.add(set.getId());
            } else {
                flushDetails();
                showDetails(set);
            }
        });
        Composite buttons = new Composite(column, SWT.NONE);
        buttons.setLayout(new GridLayout(2, true));
        buttons.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        Button create = button(buttons, "New");
        create.addListener(SWT.Selection, e -> {
            flushDetails();
            FileSet set = new FileSet("New set");
            library.add(set);
            chosenIds.add(set.getId());
            refreshSetsTable();
            showDetails(set);
            selectInTable(set);
            nameText.selectAll();
            nameText.setFocus();
        });
        deleteButton = button(buttons, "Delete");
        deleteButton.addListener(SWT.Selection, e -> deleteSet());
    }

    private void createDetails() {
        details = new Group(shell, SWT.NONE);
        details.setText("Shared set details");
        details.setLayout(new GridLayout(2, false));
        details.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        nameText = labelledText("Name:");
        prefixText = labelledText("Strip prefix:");
        replacementText = labelledText("Replace with:");
        templateText = labelledText("Instruction:");
        prefixText.setEnabled(applyTransform);
        replacementText.setEnabled(applyTransform);
        templateText.setEnabled(applyTransform);
        templateText.setToolTipText(FileSet.PATH_PLACEHOLDER + " stands for the rewritten path.");
        if (!applyTransform) {
            Label hint = new Label(details, SWT.WRAP);
            hint.setText("This agent uses original local paths. Web chat wording is preserved.");
            hint.setLayoutData(spanBoth(false));
        }
        previewText = labelledText("Preview:");
        previewText.setEditable(false);
        prefixText.addListener(SWT.Modify, e -> updatePreview());
        replacementText.addListener(SWT.Modify, e -> updatePreview());
        templateText.addListener(SWT.Modify, e -> updatePreview());
        Label filesLabel = new Label(details, SWT.NONE);
        filesLabel.setText("Files (edits apply to every chat using this set):");
        filesLabel.setLayoutData(spanBoth(false));
        filesList = new org.eclipse.swt.widgets.List(details,
                SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        filesList.setLayoutData(spanBoth(true));
        filesList.addListener(SWT.Selection, e -> updatePreview());
        Composite buttons = new Composite(details, SWT.NONE);
        buttons.setLayout(new GridLayout(2, false));
        buttons.setLayoutData(spanBoth(false));
        button(buttons, "Add files...").addListener(SWT.Selection, e -> addFiles());
        button(buttons, "Remove").addListener(SWT.Selection, e -> {
            if (current == null) return;
            for (String path : filesList.getSelection()) current.removePath(path);
            afterFileChange();
        });
    }

    private void createButtonBar() {
        Composite bar = new Composite(shell, SWT.NONE);
        bar.setLayout(new GridLayout(2, true));
        GridData data = new GridData(SWT.END, SWT.CENTER, true, false);
        data.horizontalSpan = 2;
        bar.setLayoutData(data);
        Button ok = button(bar, "OK");
        ok.addListener(SWT.Selection, e -> {
            try {
                flushDetails();
                chosenIds.removeIf(id -> library.stream().noneMatch(s -> s.getId().equals(id)));
                store.saveChanges(original, library);
                store.saveChosenIds(frameKey, chosenIds);
                applied = true;
                shell.close();
            } catch (RuntimeException failure) {
                log.error("Failed to save file sets", failure);
                MessageBox error = new MessageBox(shell, SWT.ICON_ERROR | SWT.OK);
                error.setText("File sets");
                error.setMessage("Could not save file sets: " + failure.getMessage());
                error.open();
            }
        });
        button(bar, "Cancel").addListener(SWT.Selection, e -> shell.close());
        shell.setDefaultButton(ok);
    }

    private Button button(Composite parent, String label) {
        Button button = new Button(parent, SWT.PUSH);
        button.setText(label);
        button.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        return button;
    }

    private Text labelledText(String label) {
        new Label(details, SWT.NONE).setText(label);
        Text text = new Text(details, SWT.SINGLE | SWT.BORDER);
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        return text;
    }

    private GridData spanBoth(boolean fill) {
        GridData data = new GridData(SWT.FILL, fill ? SWT.FILL : SWT.TOP, true, fill);
        data.horizontalSpan = 2;
        return data;
    }

    private void refreshSetsTable() {
        setsTable.removeAll();
        library.sort((a, b) -> a.getDisplayName().compareToIgnoreCase(b.getDisplayName()));
        for (FileSet set : library) {
            TableItem item = new TableItem(setsTable, SWT.NONE);
            item.setText(set.getDisplayName() + "  (" + set.getFiles().size() + ")");
            item.setChecked(chosenIds.contains(set.getId()));
            item.setData(set);
        }
    }

    private void selectInTable(FileSet set) {
        for (TableItem item : setsTable.getItems()) {
            if (item.getData() == set) {
                setsTable.setSelection(item);
                return;
            }
        }
    }

    private void showDetails(FileSet set) {
        current = set;
        details.setEnabled(set != null);
        deleteButton.setEnabled(set != null);
        nameText.setText(set == null ? "" : set.getName());
        prefixText.setText(set == null ? "" : set.getPrefixToStrip());
        replacementText.setText(set == null ? "" : set.getReplacement());
        templateText.setText(set == null ? "" : set.getLineTemplate());
        refreshFiles();
        updatePreview();
    }

    private void flushDetails() {
        if (current == null) return;
        current.setName(nameText.getText().trim());
        if (applyTransform) {
            current.setPrefixToStrip(prefixText.getText().trim());
            current.setReplacement(replacementText.getText());
            current.setLineTemplate(templateText.getText());
        }
    }

    private void refreshFiles() {
        filesList.removeAll();
        if (current == null) return;
        current.sortFiles();
        for (TrackedFileCfg file : current.getFiles()) filesList.add(file.getPath());
    }

    private void updatePreview() {
        if (previewText == null || filesList == null) return;
        if (current == null || current.getFiles().isEmpty()) {
            previewText.setText("(add a file to preview)");
            return;
        }
        String path = filesList.getSelectionCount() > 0 ? filesList.getSelection()[0]
                : current.getFiles().get(0).getPath();
        FileSet probe = new FileSet("");
        probe.setPrefixToStrip(prefixText.getText().trim());
        probe.setReplacement(replacementText.getText());
        probe.setLineTemplate(templateText.getText());
        previewText.setText(probe.renderReReadLine(path, applyTransform));
    }

    private void addFiles() {
        if (current == null) return;
        FileDialog dialog = new FileDialog(shell, SWT.OPEN | SWT.MULTI);
        dialog.setText("Add files to " + current.getDisplayName());
        if (dialog.open() == null) return;
        for (String name : dialog.getFileNames()) {
            current.addPath(Path.of(dialog.getFilterPath(), name).toString());
        }
        afterFileChange();
    }

    private void afterFileChange() {
        flushDetails();
        refreshFiles();
        updatePreview();
        refreshSetsTable();
        selectInTable(current);
    }

    private void deleteSet() {
        if (current == null) return;
        MessageBox confirm = new MessageBox(shell, SWT.ICON_QUESTION | SWT.YES | SWT.NO);
        confirm.setText("Delete set");
        confirm.setMessage("Delete \"" + current.getDisplayName()
                + "\"? Every chat using this set will stop showing its files.");
        if (confirm.open() != SWT.YES) return;
        chosenIds.remove(current.getId());
        library.remove(current);
        refreshSetsTable();
        showDetails(library.isEmpty() ? null : library.get(0));
        selectInTable(current);
    }
}
