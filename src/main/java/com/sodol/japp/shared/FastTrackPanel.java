package com.sodol.japp.shared;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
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
 * A chat's fast track: a short list picked from its tracked files, kept beside the transcript.
 * Double-click (or Enter) inserts the same re-read lines as the Tracked files tab. The list is
 * stored per chat with the tracked selections, so it belongs to the chat, not to this widget.
 */
public class FastTrackPanel extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final TrackedFilesPanel tracked;
    private final org.eclipse.swt.widgets.List list;

    public FastTrackPanel(Composite parent, TrackedFilesPanel tracked) {
        super(parent, SWT.NONE);
        this.tracked = tracked;
        GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 4;
        layout.marginHeight = 2;
        setLayout(layout);
        list = new org.eclipse.swt.widgets.List(this, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        list.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        list.setToolTipText("Double-click to insert re-read instructions for the selected files");
        list.addListener(SWT.DefaultSelection, e -> runAction(this::insertSelection));
        list.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.DEL) runAction(this::removeSelection);
        });
        Composite buttons = new Composite(this, SWT.NONE);
        GridLayout buttonLayout = new GridLayout(1, true);
        buttonLayout.marginWidth = buttonLayout.marginHeight = 0;
        buttons.setLayout(buttonLayout);
        buttons.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));
        button(buttons, "Add...", "Pick tracked files for fast track", this::addFiles);
        button(buttons, "Remove", "Take the selected files off fast track; they stay tracked", this::removeSelection);
        refresh();
    }

    private void button(Composite parent, String label, String tooltip, Runnable action) {
        Button button = new Button(parent, SWT.PUSH);
        button.setText(label);
        button.setToolTipText(tooltip);
        button.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        button.addListener(SWT.Selection, e -> runAction(action));
    }

    private void runAction(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException failure) {
            log.error("Fast track action failed for {}", tracked.frameKey(), failure);
            MessageBox error = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
            error.setText("Fast track");
            error.setMessage("Could not update fast track: " + failure.getMessage());
            error.open();
        }
    }

    public void refresh() {
        if (isDisposed()) return;
        List<String> selected = List.of(list.getSelection());
        List<String> paths = tracked.store().loadFastTrack(tracked.frameKey());
        list.setItems(paths.toArray(String[]::new));
        List<Integer> keep = new ArrayList<>();
        for (int i = 0; i < paths.size(); i++) {
            if (selected.contains(paths.get(i))) keep.add(i);
        }
        list.setSelection(keep.stream().mapToInt(Integer::intValue).toArray());
    }

    private void insertSelection() {
        if (list.getSelectionCount() > 0) tracked.insertReReadLines(List.of(list.getSelection()));
    }

    private void removeSelection() {
        if (list.getSelectionCount() == 0) return;
        tracked.store().removeFastTrack(tracked.frameKey(), List.of(list.getSelection()));
        refresh();
    }

    private void addFiles() {
        tracked.refresh(); // pick up tracked-file edits made elsewhere since the tab was last shown
        List<String> current = tracked.store().loadFastTrack(tracked.frameKey());
        List<String> candidates = new ArrayList<>();
        for (Path path : tracked.getTrackedPaths()) {
            String text = path.toString();
            if (current.stream().noneMatch(text::equalsIgnoreCase)) candidates.add(text);
        }
        candidates.sort(PathOrder::comparePaths);
        if (candidates.isEmpty()) {
            MessageBox info = new MessageBox(getShell(), SWT.ICON_INFORMATION | SWT.OK);
            info.setText("Fast track");
            info.setMessage(tracked.getTrackedPaths().isEmpty()
                    ? "This chat has no tracked files. Add some in the Tracked files tab first."
                    : "Every tracked file is already on fast track.");
            info.open();
            return;
        }
        List<String> picked = pick(candidates);
        if (picked.isEmpty()) return;
        tracked.store().addFastTrack(tracked.frameKey(), picked);
        refresh();
    }

    /** Modal multi-select list of tracked files; empty when cancelled. */
    private List<String> pick(List<String> candidates) {
        Shell dialog = new Shell(getShell(), SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        dialog.setText("Add tracked files to fast track");
        dialog.setLayout(new GridLayout(1, false));
        org.eclipse.swt.widgets.List choices =
                new org.eclipse.swt.widgets.List(dialog, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        choices.setItems(candidates.toArray(String[]::new));
        choices.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        Composite bar = new Composite(dialog, SWT.NONE);
        bar.setLayout(new GridLayout(2, true));
        bar.setLayoutData(new GridData(SWT.END, SWT.CENTER, true, false));
        Button ok = new Button(bar, SWT.PUSH);
        ok.setText("Add");
        ok.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Button cancel = new Button(bar, SWT.PUSH);
        cancel.setText("Cancel");
        cancel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        List<String> result = new ArrayList<>();
        Runnable accept = () -> {
            result.addAll(List.of(choices.getSelection()));
            dialog.close();
        };
        ok.addListener(SWT.Selection, e -> accept.run());
        choices.addListener(SWT.DefaultSelection, e -> accept.run());
        cancel.addListener(SWT.Selection, e -> dialog.close());
        dialog.setDefaultButton(ok);
        Point size = dialog.computeSize(SWT.DEFAULT, SWT.DEFAULT);
        dialog.setSize(Math.max(520, Math.min(size.x, 1000)), Math.max(320, Math.min(size.y, 700)));
        Rectangle owner = getShell().getBounds();
        dialog.setLocation(owner.x + (owner.width - dialog.getSize().x) / 2,
                owner.y + (owner.height - dialog.getSize().y) / 2);
        dialog.open();
        Display display = getDisplay();
        while (!dialog.isDisposed()) {
            if (!display.readAndDispatch()) display.sleep();
        }
        return result;
    }
}
