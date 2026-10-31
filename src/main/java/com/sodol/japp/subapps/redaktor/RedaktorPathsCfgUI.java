package com.sodol.japp.subapps.redaktor;

import com.sodol.japp.subapps.redaktor.RedaktorPathsCfg.PathMode;
import com.sodol.japp.ui.options.CfgUI;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;

import java.util.List;

/**
 * Options UI for {@link RedaktorPathsCfg}: path mode and default root, both picked from
 * read-only lists. The default root list is the file roots table above it, kept in step
 * with Add, Edit and Delete before OK; it is only enabled for real paths.
 */
public class RedaktorPathsCfgUI extends CfgUI {

    private static final String NONE = "(none)";

    private final RedaktorPathsCfg cfg;
    private final FileRootsCfgUI fileRootsUI;
    private final Combo modeCombo;
    private final Combo defaultRootCombo;

    public RedaktorPathsCfgUI(Composite parent, RedaktorPathsCfg cfg, FileRootsCfgUI fileRootsUI) {
        super(createPanel(parent));
        this.cfg = cfg;
        this.fileRootsUI = fileRootsUI;

        Group group = new Group(getPanel(), SWT.NONE);
        group.setText("Paths");
        group.setLayout(new GridLayout(2, false));
        group.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        new Label(group, SWT.NONE).setText("Path mode:");
        modeCombo = new Combo(group, SWT.DROP_DOWN | SWT.READ_ONLY);
        modeCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        for (PathMode mode : PathMode.values()) {
            modeCombo.add(label(mode));
        }
        modeCombo.select(cfg.getPathMode().ordinal());

        new Label(group, SWT.NONE).setText("Default root:");
        defaultRootCombo = new Combo(group, SWT.DROP_DOWN | SWT.READ_ONLY);
        defaultRootCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        defaultRootCombo.setToolTipText("Real paths only. Relative paths and build tools without 'path' "
                + "resolve against this root. With (none), clients use absolute paths.");
        fillDefaultRoots(cfg.getDefaultRoot());

        modeCombo.addListener(SWT.Selection, e -> updateEnabled());
        updateEnabled();

        fileRootsUI.setOnRootsChanged(this::onRootsChanged);
    }

    private static Composite createPanel(Composite parent) {
        Composite panel = new Composite(parent, SWT.NONE);
        panel.setLayout(new GridLayout(1, false));
        panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
        return panel;
    }

    private static String label(PathMode mode) {
        return switch (mode) {
            case VIRTUAL -> "Virtual: /alias paths, real paths hidden";
            case REAL -> "Real paths, as in HeadlessRider";
        };
    }

    /** Refill from the roots table, keeping the selection if that root still exists, else (none). */
    private void fillDefaultRoots(String selected) {
        defaultRootCombo.removeAll();
        defaultRootCombo.add(NONE);
        int index = 0;
        List<String> aliases = fileRootsUI.getAliases();
        for (int i = 0; i < aliases.size(); i++) {
            defaultRootCombo.add(aliases.get(i));
            if (aliases.get(i).equals(selected)) {
                index = i + 1;
            }
        }
        defaultRootCombo.select(index);
    }

    /** Roots table changed: a renamed default root stays selected under its new alias. */
    private void onRootsChanged(String oldAlias, String newAlias) {
        String current = selectedDefaultRoot();
        if (oldAlias != null && oldAlias.equals(current)) {
            current = newAlias;
        }
        fillDefaultRoots(current);
    }

    private PathMode selectedMode() {
        return PathMode.values()[modeCombo.getSelectionIndex()];
    }

    /** Selected alias, or "" for (none). */
    private String selectedDefaultRoot() {
        int index = defaultRootCombo.getSelectionIndex();
        return index <= 0 ? "" : defaultRootCombo.getItem(index);
    }

    private void updateEnabled() {
        defaultRootCombo.setEnabled(selectedMode() == PathMode.REAL);
    }

    @Override
    public void apply() {
        cfg.setPathMode(selectedMode());
        cfg.setDefaultRoot(selectedDefaultRoot());
    }
}
