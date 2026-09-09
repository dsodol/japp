package com.sodol.japp.subapps.elog_editor;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.elog.ElogFile;
import com.sodol.japp.elog.ElogProjectIndex;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persistent project registrations are owned by the subapp, independently of this frame. */
public final class ElogProjectsFrame extends ContentFrame {
    private SectionedBar3 toolbar;
    private Table table;
    private Text projectName;
    private org.eclipse.swt.widgets.List sourceDirectories;
    private Text syslibDirectory;
    private Text lexerFile;
    private Text parserFile;
    private Label status;
    private String selectedId = "";

    public ElogProjectsFrame(ElogEditorSubapp owner) { super(owner); }

    @Override
    public ElogEditorSubapp getOwnerSubapp() { return (ElogEditorSubapp) super.getOwnerSubapp(); }

    @Override
    public String getTitle() { return "Elog projects"; }

    @Override
    public PanelName getDefaultPanel() { return PanelName.CENTER_LEFT; }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));
        toolbar = new SectionedBar3(this, getApp().getAppFontDataCfg().toFontData());
        toolbar.getSectionCenter().addButton("New", "Add a project registration", this::newProject);
        toolbar.getSectionCenter().addButton("Save project", "Save the project fields below", this::saveProject);
        toolbar.getSectionCenter().addButton("Remove project", "Remove the selected registration; files remain on disk", this::removeProject);
        toolbar.getSectionCenter().addButton("Reindex", "Re-read project and syslib files", getOwnerSubapp()::reindexProjects);

        table = new Table(this, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE | SWT.V_SCROLL | SWT.H_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        column("Project", 150);
        column("Source directories", 380);
        column("Syslib directory", 300);
        column("Status", 230);
        table.addListener(SWT.Selection, this::projectSelected);

        Group project = new Group(this, SWT.NONE);
        project.setText("Project");
        project.setLayout(new GridLayout(3, false));
        project.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        new Label(project, SWT.NONE).setText("Name");
        projectName = new Text(project, SWT.BORDER);
        projectName.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        sourceDirectoriesRow(project);
        syslibDirectory = directoryRow(project, "Syslib directory");
        syslibDirectory.setToolTipText("Optional. All .elog files below this directory contribute library descriptions.");

        Group grammar = new Group(this, SWT.NONE);
        grammar.setText("Editor grammar — applies to all Elog projects and documents");
        grammar.setLayout(new GridLayout(3, false));
        grammar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        lexerFile = fileRow(grammar, "Lexer file");
        parserFile = fileRow(grammar, "Parser file");
        lexerFile.setText(getOwnerSubapp().lexerGrammarFile);
        parserFile.setText(getOwnerSubapp().parserGrammarFile);
        Button apply = new Button(grammar, SWT.PUSH);
        apply.setText("Apply grammar files");
        apply.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 3, 1));
        apply.addListener(SWT.Selection, this::applyGrammar);

        status = new Label(this, SWT.WRAP);
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        addListener(SWT.Dispose, this::disposed);
        onAppConfigChanged();
        refreshStatus();
    }

    private void column(String title, int width) {
        TableColumn column = new TableColumn(table, SWT.NONE);
        column.setText(title);
        column.setWidth(width);
    }

    private void sourceDirectoriesRow(Composite parent) {
        Label label = new Label(parent, SWT.NONE);
        label.setText("Source directories");
        label.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));
        sourceDirectories = new org.eclipse.swt.widgets.List(parent, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        sourceDirectories.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
        sourceDirectories.setToolTipText("All listed directories and their subdirectories share project assistance and syslib.");
        Composite actions = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        actions.setLayout(layout);
        actions.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
        Button add = new Button(actions, SWT.PUSH);
        add.setText("Add directory…");
        add.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        add.addListener(SWT.Selection, this::addSourceDirectory);
        Button remove = new Button(actions, SWT.PUSH);
        remove.setText("Remove selected");
        remove.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        remove.addListener(SWT.Selection, this::removeSourceDirectories);
    }

    private void addSourceDirectory(Event event) {
        DirectoryDialog dialog = new DirectoryDialog(getShell());
        dialog.setText("Add Elog project source directory");
        int selectedIndex = sourceDirectories.getSelectionIndex();
        if (selectedIndex >= 0) dialog.setFilterPath(sourceDirectories.getItem(selectedIndex));
        else if (sourceDirectories.getItemCount() > 0) dialog.setFilterPath(sourceDirectories.getItem(0));
        String selected = dialog.open();
        if (selected == null) return;
        try {
            String path = directory(selected).toString();
            int existing = sourceDirectories.indexOf(path);
            if (existing < 0) {
                sourceDirectories.add(path);
                existing = sourceDirectories.getItemCount() - 1;
            }
            sourceDirectories.setSelection(existing);
            sourceDirectories.showSelection();
        } catch (IOException | RuntimeException ex) {
            getOwnerSubapp().showError("Cannot add Elog source directory", ex.getMessage());
        }
    }

    private void removeSourceDirectories(Event event) {
        int[] selected = sourceDirectories.getSelectionIndices();
        if (selected.length == 0) return;
        sourceDirectories.remove(selected);
        if (sourceDirectories.getItemCount() > 0) {
            sourceDirectories.setSelection(Math.min(selected[0], sourceDirectories.getItemCount() - 1));
        }
    }

    private Text directoryRow(Composite parent, String label) {
        Text text = row(parent, label);
        Button browse = new Button(parent, SWT.PUSH);
        browse.setText("Browse…");
        browse.setData(text);
        browse.addListener(SWT.Selection, this::chooseDirectory);
        return text;
    }

    private Text fileRow(Composite parent, String label) {
        Text text = row(parent, label);
        Button browse = new Button(parent, SWT.PUSH);
        browse.setText("Browse…");
        browse.setData(text);
        browse.addListener(SWT.Selection, this::chooseFile);
        return text;
    }

    private Text row(Composite parent, String label) {
        new Label(parent, SWT.NONE).setText(label);
        Text text = new Text(parent, SWT.BORDER);
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        return text;
    }

    private void chooseDirectory(Event event) {
        Text target = (Text) event.widget.getData();
        DirectoryDialog dialog = new DirectoryDialog(getShell());
        dialog.setText("Choose Elog directory");
        if (!target.getText().isBlank()) dialog.setFilterPath(target.getText());
        String selected = dialog.open();
        if (selected != null) target.setText(selected);
    }

    private void chooseFile(Event event) {
        Text target = (Text) event.widget.getData();
        FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
        dialog.setText("Choose Elog grammar file");
        dialog.setFilterExtensions(new String[]{"*.g4", "*.*"});
        dialog.setFileName(target.getText());
        String selected = dialog.open();
        if (selected != null) target.setText(selected);
    }

    private void projectSelected(Event event) {
        int index = table.getSelectionIndex();
        if (index < 0) return;
        ElogProjectIndex.Project project = (ElogProjectIndex.Project) table.getItem(index).getData();
        selectedId = project.id();
        projectName.setText(project.name());
        sourceDirectories.setItems(project.roots().stream().map(Path::toString).toArray(String[]::new));
        syslibDirectory.setText(project.syslib() == null ? "" : project.syslib().toString());
        String errors = getOwnerSubapp().projectErrors(project);
        table.setToolTipText(String.join("\n", sourceDirectories.getItems()) + (errors.isEmpty() ? "" : "\n\n" + errors));
    }

    private void newProject() {
        selectedId = "";
        table.deselectAll();
        projectName.setText("");
        sourceDirectories.removeAll();
        table.setToolTipText(null);
        syslibDirectory.setText("");
        projectName.setFocus();
    }

    private void saveProject() {
        try {
            String name = projectName.getText().strip();
            if (name.isEmpty()) throw new IOException("Enter a project name.");
            if (sourceDirectories.getItemCount() == 0) throw new IOException("Add at least one source directory.");
            List<Path> roots = new ArrayList<>();
            for (String text : sourceDirectories.getItems()) roots.add(directory(text));
            Path library = syslibDirectory.getText().isBlank() ? null : directory(syslibDirectory.getText());
            List<ElogProjectIndex.Project> replacement = new ArrayList<>();
            for (ElogProjectIndex.Project project : getOwnerSubapp().projects()) {
                if (project.id().equals(selectedId)) continue;
                for (Path root : roots) {
                    if (project.roots().contains(root)) {
                        throw new IOException("Source directory " + root + " is already registered as " + project.name());
                    }
                }
                replacement.add(project);
            }
            String id = selectedId.isEmpty() ? UUID.randomUUID().toString() : selectedId;
            replacement.add(new ElogProjectIndex.Project(id, name, roots, library));
            getOwnerSubapp().saveProjects(replacement);
            selectedId = id;
            refreshStatus();
        } catch (IOException | RuntimeException ex) {
            getOwnerSubapp().showError("Cannot save Elog project", ex.getMessage());
        }
    }

    private Path directory(String text) throws IOException {
        if (text.isBlank()) throw new IOException("Choose a directory.");
        Path path = ElogFile.canonicalPath(getApp().getWorkingDirectory().resolve(text.strip()));
        if (!Files.isDirectory(path)) throw new IOException("Directory is unavailable: " + path);
        return path;
    }

    private void removeProject() {
        if (selectedId.isEmpty()) return;
        List<ElogProjectIndex.Project> replacement = new ArrayList<>();
        for (ElogProjectIndex.Project project : getOwnerSubapp().projects()) {
            if (!project.id().equals(selectedId)) replacement.add(project);
        }
        try {
            getOwnerSubapp().saveProjects(replacement);
            newProject();
            refreshStatus();
        } catch (IOException ex) {
            getOwnerSubapp().showError("Cannot remove Elog project", ex.getMessage());
        }
    }

    private void applyGrammar(Event event) {
        try {
            if (lexerFile.getText().isBlank() || parserFile.getText().isBlank()) {
                throw new IOException("Choose both a lexer grammar file and a parser grammar file.");
            }
            getOwnerSubapp().setGrammarFiles(lexerFile.getText().strip(), parserFile.getText().strip());
            refreshStatus();
        } catch (IOException | RuntimeException ex) {
            getOwnerSubapp().showError("Cannot apply Elog grammar", ex.getMessage());
        }
    }

    void refreshStatus() {
        if (table == null || table.isDisposed()) return;
        table.setRedraw(false);
        try {
            table.removeAll();
            for (ElogProjectIndex.Project project : getOwnerSubapp().projects()) {
                TableItem item = new TableItem(table, SWT.NONE);
                item.setData(project);
                item.setText(new String[]{project.name(), String.join("; ", project.roots().stream().map(Path::toString).toList()),
                        project.syslib() == null ? "" : project.syslib().toString(), getOwnerSubapp().projectStatus(project)});
                if (project.id().equals(selectedId)) table.setSelection(item);
            }
        } finally {
            table.setRedraw(true);
        }
        String error = getOwnerSubapp().projectConfigurationError();
        status.setText(error.isEmpty() ? getOwnerSubapp().grammarStatus() : error);
        layout(true, true);
    }

    @Override
    public void onAppConfigChanged() {
        if (toolbar == null || toolbar.isDisposed()) return;
        toolbar.updateFont(getApp().getAppFontDataCfg().toFontData());
        applyFont(this);
        ((GridData) sourceDirectories.getLayoutData()).heightHint = sourceDirectories.getItemHeight() * 4;
        layout(true, true);
    }

    private void applyFont(Composite parent) {
        for (Control child : parent.getChildren()) {
            child.setFont(toolbar.getBarFont());
            if (child instanceof Composite composite) applyFont(composite);
        }
    }

    private void disposed(Event event) {
        toolbar.getBarFont().dispose();
        getOwnerSubapp().onFrameClosed(this);
    }
}
