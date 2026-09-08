package com.sodol.japp.shared;

import com.sodol.japp.core.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Editor for file sets: the permanent library plus the calling frame's own local set.
 *
 * <p>The set list on the left carries a tick per row saying whether the calling frame uses that
 * set. The local set is always the first row and is always ticked — it is that frame's own, and
 * cannot be handed back or removed. Everything else about it is ordinary, which is what makes
 * "Make permanent" a copy rather than a conversion.
 *
 * <p>Edits go to working copies and reach disk only on OK, so Cancel really cancels. The caller
 * reads back {@link #getLocalSet()} and {@link #getChosenIds()} when {@link #open()} returns true.
 */
public class FileSetsDialog extends Dialog {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final FileSetStore store;

    // Working copies. The caller's local set and the library file are untouched until OK.
    private final FileSet localSet = new FileSet("");
    private final List<FileSet> library;
    private final List<String> chosenIds = new ArrayList<>();

    private boolean applied = false;

    private Shell shell;
    private Table setsTable;
    private Text nameText;
    private Text prefixText;
    private Text replacementText;
    private Text templateText;
    private Text previewText;
    private org.eclipse.swt.widgets.List filesList;
    private Button deleteSetButton;
    private Button promoteButton;

    /** The set currently shown in the details pane. Never null once the dialog is built. */
    private FileSet current;

    public FileSetsDialog(Shell parent, App app, FileSet frameLocalSet, List<String> frameChosenIds) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        this.store = new FileSetStore(app);
        this.localSet.copyContentFrom(frameLocalSet);
        this.library = store.load();
        this.chosenIds.addAll(frameChosenIds);
    }

    /** The frame's local set as edited here. Meaningful only when {@link #open()} returned true. */
    public FileSet getLocalSet() {
        return localSet;
    }

    /** Ids of the permanent sets the frame should use. Ids of deleted sets are dropped. */
    public List<String> getChosenIds() {
        List<String> live = new ArrayList<>();
        for (String id : chosenIds) {
            for (FileSet set : library) {
                if (set.getId().equals(id)) {
                    live.add(id);
                    break;
                }
            }
        }
        return live;
    }

    /**
     * Show the dialog.
     *
     * @return true if the user pressed OK, in which case the library has been saved
     */
    public boolean open() {
        Shell parent = getParent();
        Display display = parent.getDisplay();

        shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("File sets");
        shell.setLayout(new GridLayout(2, false));

        createSetsColumn(shell);
        createDetailsGroup(shell);
        createButtonBar(shell);

        refreshSetsTable();
        showDetails(localSet);
        selectInTable(localSet);

        shell.setSize(820, 560);
        centreOnParent(parent);

        shell.open();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
        return applied;
    }

    // =========================================================================
    // Layout
    // =========================================================================

    private void createSetsColumn(Composite parent) {
        Composite column = new Composite(parent, SWT.NONE);
        column.setLayout(new GridLayout(1, false));
        GridData columnData = new GridData(SWT.FILL, SWT.FILL, false, true);
        columnData.widthHint = 260;
        column.setLayoutData(columnData);

        Label hint = new Label(column, SWT.NONE);
        hint.setText("Sets (ticked ones are used by this chat)");

        setsTable = new Table(column, SWT.CHECK | SWT.BORDER | SWT.SINGLE | SWT.V_SCROLL);
        setsTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        setsTable.addListener(SWT.Selection, e -> {
            if (e.detail == SWT.CHECK) {
                handleCheck((TableItem) e.item);
                return;
            }
            TableItem[] selection = setsTable.getSelection();
            if (selection.length == 1) {
                flushDetails();
                showDetails((FileSet) selection[0].getData());
            }
        });

        Composite buttons = new Composite(column, SWT.NONE);
        buttons.setLayout(new GridLayout(3, true));
        buttons.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Button newSetButton = new Button(buttons, SWT.PUSH);
        newSetButton.setText("New");
        newSetButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        newSetButton.addListener(SWT.Selection, e -> createSet());

        deleteSetButton = new Button(buttons, SWT.PUSH);
        deleteSetButton.setText("Delete");
        deleteSetButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        deleteSetButton.addListener(SWT.Selection, e -> deleteSet());

        promoteButton = new Button(buttons, SWT.PUSH);
        promoteButton.setText("Make permanent");
        promoteButton.setToolTipText("Copy the local files into a new permanent set under the name above");
        promoteButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        promoteButton.addListener(SWT.Selection, e -> promoteLocalSet());
    }

    private void createDetailsGroup(Composite parent) {
        Group details = new Group(parent, SWT.NONE);
        details.setText("Set details");
        details.setLayout(new GridLayout(2, false));
        details.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        nameText = labelledText(details, "Name:", null);

        prefixText = labelledText(details, "Strip prefix:",
                "Local path prefix to cut off, e.g. C:\\Users\\me\\project\\elog\\elog_design");
        replacementText = labelledText(details, "Replace with:",
                "What to put in its place. Leave empty to keep the rest of the path as it is.");
        templateText = labelledText(details, "Instruction:",
                "Wording sent to the chat. " + FileSet.PATH_PLACEHOLDER + " stands for the rewritten path.");

        new Label(details, SWT.NONE).setText("Preview:");
        previewText = new Text(details, SWT.READ_ONLY | SWT.SINGLE | SWT.BORDER);
        previewText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        prefixText.addListener(SWT.Modify, e -> updatePreview());
        replacementText.addListener(SWT.Modify, e -> updatePreview());
        templateText.addListener(SWT.Modify, e -> updatePreview());

        Label filesLabel = new Label(details, SWT.NONE);
        filesLabel.setText("Files:");
        filesLabel.setLayoutData(spanBoth(false));

        filesList = new org.eclipse.swt.widgets.List(details,
                SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        filesList.setLayoutData(spanBoth(true));
        filesList.addListener(SWT.Selection, e -> updatePreview());

        Composite fileButtons = new Composite(details, SWT.NONE);
        fileButtons.setLayout(new GridLayout(2, false));
        fileButtons.setLayoutData(spanBoth(false));

        Button addFilesButton = new Button(fileButtons, SWT.PUSH);
        addFilesButton.setText("Add files...");
        addFilesButton.addListener(SWT.Selection, e -> addFiles());

        Button removeFilesButton = new Button(fileButtons, SWT.PUSH);
        removeFilesButton.setText("Remove");
        removeFilesButton.addListener(SWT.Selection, e -> removeFiles());
    }

    private void createButtonBar(Composite parent) {
        Composite bar = new Composite(parent, SWT.NONE);
        bar.setLayout(new GridLayout(2, true));
        GridData barData = new GridData(SWT.END, SWT.CENTER, true, false);
        barData.horizontalSpan = 2;
        bar.setLayoutData(barData);

        Button okButton = new Button(bar, SWT.PUSH);
        okButton.setText("OK");
        okButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        okButton.addListener(SWT.Selection, e -> {
            flushDetails();
            store.save(library);
            applied = true;
            log.info("File sets saved: {} in library, {} used by this chat, {} local files",
                    library.size(), getChosenIds().size(), localSet.getFiles().size());
            shell.close();
        });

        Button cancelButton = new Button(bar, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        cancelButton.addListener(SWT.Selection, e -> {
            applied = false;
            shell.close();
        });

        shell.setDefaultButton(okButton);
    }

    private Text labelledText(Composite parent, String label, String tooltip) {
        Label lbl = new Label(parent, SWT.NONE);
        lbl.setText(label);
        Text text = new Text(parent, SWT.SINGLE | SWT.BORDER);
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        if (tooltip != null) {
            lbl.setToolTipText(tooltip);
            text.setToolTipText(tooltip);
        }
        return text;
    }

    private GridData spanBoth(boolean grabVertical) {
        GridData data = new GridData(SWT.FILL, grabVertical ? SWT.FILL : SWT.TOP, true, grabVertical);
        data.horizontalSpan = 2;
        return data;
    }

    private void centreOnParent(Shell parent) {
        org.eclipse.swt.graphics.Rectangle parentBounds = parent.getBounds();
        org.eclipse.swt.graphics.Rectangle own = shell.getBounds();
        shell.setLocation(
                parentBounds.x + (parentBounds.width - own.width) / 2,
                parentBounds.y + (parentBounds.height - own.height) / 2);
    }

    // =========================================================================
    // Set list
    // =========================================================================

    private void refreshSetsTable() {
        setsTable.removeAll();

        TableItem localItem = new TableItem(setsTable, SWT.NONE);
        localItem.setText(localLabel());
        localItem.setChecked(true);
        localItem.setGrayed(true);
        localItem.setData(localSet);

        library.sort((a, b) -> a.getDisplayName().compareToIgnoreCase(b.getDisplayName()));
        for (FileSet set : library) {
            TableItem item = new TableItem(setsTable, SWT.NONE);
            item.setText(set.getDisplayName() + "  (" + set.getFiles().size() + ")");
            item.setChecked(chosenIds.contains(set.getId()));
            item.setData(set);
        }
    }

    private String localLabel() {
        String name = localSet.getName().trim();
        String base = name.isEmpty() ? "Local files (this chat)" : "Local files: " + name;
        return base + "  (" + localSet.getFiles().size() + ")";
    }

    private void selectInTable(FileSet set) {
        for (TableItem item : setsTable.getItems()) {
            if (item.getData() == set) {
                setsTable.setSelection(item);
                return;
            }
        }
    }

    /**
     * A tick means "this frame uses that set". The local set's tick is forced back on: it belongs
     * to the frame and there is nowhere for it to go.
     */
    private void handleCheck(TableItem item) {
        FileSet set = (FileSet) item.getData();
        if (set == localSet) {
            item.setChecked(true);
            return;
        }
        if (item.getChecked()) {
            if (!chosenIds.contains(set.getId())) {
                chosenIds.add(set.getId());
            }
        } else {
            chosenIds.remove(set.getId());
        }
    }

    private void createSet() {
        flushDetails();
        FileSet set = new FileSet("New set");
        library.add(set);
        chosenIds.add(set.getId());
        refreshSetsTable();
        showDetails(set);
        selectInTable(set);
        nameText.selectAll();
        nameText.setFocus();
    }

    private void deleteSet() {
        if (current == localSet) {
            return;
        }
        MessageBox confirm = new MessageBox(shell, SWT.ICON_QUESTION | SWT.YES | SWT.NO);
        confirm.setText("Delete set");
        confirm.setMessage("Delete the set \"" + current.getDisplayName()
                + "\"? Every chat using it will stop showing its files.");
        if (confirm.open() != SWT.YES) {
            return;
        }
        chosenIds.remove(current.getId());
        library.remove(current);
        refreshSetsTable();
        showDetails(localSet);
        selectInTable(localSet);
    }

    /**
     * Copy the local set into the library under its current name and empty it. The frame keeps
     * seeing the same files, now through a reference, so they become editable from any chat.
     */
    private void promoteLocalSet() {
        flushDetails();
        if (current != localSet) {
            showDetails(localSet);
            selectInTable(localSet);
        }
        String name = localSet.getName().trim();
        if (name.isEmpty()) {
            warn("Name the local set first", "Type a name in the Name field, then press Make permanent.");
            nameText.setFocus();
            return;
        }
        if (localSet.getFiles().isEmpty()) {
            warn("Nothing to promote", "The local set has no files in it.");
            return;
        }

        FileSet promoted = localSet.duplicateWithNewId();
        library.add(promoted);
        chosenIds.add(promoted.getId());

        localSet.getFiles().clear();
        localSet.setName("");
        localSet.setPrefixToStrip("");
        localSet.setReplacement("");
        localSet.setLineTemplate(FileSet.DEFAULT_LINE_TEMPLATE);

        refreshSetsTable();
        showDetails(promoted);
        selectInTable(promoted);
        log.info("Promoted local set to permanent set \"{}\" with {} files", name, promoted.getFiles().size());
    }

    // =========================================================================
    // Details pane
    // =========================================================================

    private void showDetails(FileSet set) {
        current = set;
        nameText.setText(set.getName());
        prefixText.setText(set.getPrefixToStrip());
        replacementText.setText(set.getReplacement());
        templateText.setText(set.getLineTemplate());
        refreshFilesList();
        updatePreview();

        boolean isLocal = set == localSet;
        deleteSetButton.setEnabled(!isLocal);
        promoteButton.setEnabled(isLocal);
    }

    /** Write the pane's fields back into the set it is showing. Called before anything re-reads it. */
    private void flushDetails() {
        if (current == null) {
            return;
        }
        current.setName(nameText.getText().trim());
        current.setPrefixToStrip(prefixText.getText().trim());
        current.setReplacement(replacementText.getText());
        current.setLineTemplate(templateText.getText());
    }

    private void refreshFilesList() {
        filesList.removeAll();
        if (current == null) {
            return;
        }
        current.sortFiles();
        for (TrackedFileCfg file : current.getFiles()) {
            filesList.add(file.getPath());
        }
    }

    /**
     * Show what the current wording would produce. The probe set is built from the widgets rather
     * than from {@link #current} so the preview tracks typing, before any flush.
     */
    private void updatePreview() {
        if (current == null) {
            return;
        }
        String sample = "";
        if (filesList.getSelectionCount() > 0) {
            sample = filesList.getSelection()[0];
        } else if (!current.getFiles().isEmpty()) {
            sample = current.getFiles().get(0).getPath();
        }
        if (sample.isEmpty()) {
            previewText.setText("(add a file to see how the instruction will read)");
            return;
        }

        FileSet probe = new FileSet("");
        probe.setPrefixToStrip(prefixText.getText().trim());
        probe.setReplacement(replacementText.getText());
        probe.setLineTemplate(templateText.getText());
        previewText.setText(probe.renderReReadLine(sample));
    }

    private void addFiles() {
        if (current == null) {
            return;
        }
        FileDialog fd = new FileDialog(shell, SWT.OPEN | SWT.MULTI);
        fd.setText("Add files to " + (current == localSet ? "the local set" : current.getDisplayName()));
        if (fd.open() == null) {
            return;
        }
        String filterPath = fd.getFilterPath();
        for (String name : fd.getFileNames()) {
            current.addPath(Path.of(filterPath, name).toString());
        }
        afterFileChange();
    }

    private void removeFiles() {
        if (current == null || filesList.getSelectionCount() == 0) {
            return;
        }
        for (String path : filesList.getSelection()) {
            current.removePath(path);
        }
        afterFileChange();
    }

    /** Refresh both panes: the set list shows file counts, so it goes stale too. */
    private void afterFileChange() {
        flushDetails();
        refreshFilesList();
        updatePreview();
        FileSet shown = current;
        refreshSetsTable();
        selectInTable(shown);
    }

    private void warn(String title, String message) {
        MessageBox box = new MessageBox(shell, SWT.ICON_INFORMATION | SWT.OK);
        box.setText(title);
        box.setMessage(message);
        box.open();
    }
}
