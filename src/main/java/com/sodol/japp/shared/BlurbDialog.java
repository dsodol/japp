package com.sodol.japp.shared;

import com.sodol.japp.core.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Dialog for selecting a blurb to insert.
 * Shows multi-line blurbs with alternating background colors.
 * Single-click selects and closes dialog.
 */
public class BlurbDialog extends Dialog {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final BlurbStore store;
    private final org.eclipse.swt.graphics.Point anchorPoint;
    private List<Blurb> blurbs;
    private String selectedContent = null;
    private int selectedIndex = -1;

    private ScrolledComposite scrolledComp;
    private Composite listComp;
    private Button editButton;
    private Button deleteButton;
    private Font font;
    private Color color1;
    private Color color2;
    private Color selectionColor;

    protected final App app;

    public App getApp() {
        return app;
    }

    public BlurbDialog(Shell parent, org.eclipse.swt.graphics.Point anchorPoint, App app) {
        this(parent, anchorPoint, app, new BlurbStore(app));
    }

    public BlurbDialog(Shell parent, org.eclipse.swt.graphics.Point anchorPoint, App app, String fileName) {
        this(parent, anchorPoint, app, new BlurbStore(app, fileName));
    }

    private BlurbDialog(Shell parent, org.eclipse.swt.graphics.Point anchorPoint, App app, BlurbStore store) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        this.anchorPoint = anchorPoint;
        this.app = app;
        this.store = store;
        this.blurbs = new ArrayList<>(store.load());
    }

    /**
     * Open the dialog.
     * @return Selected blurb content, or null if cancelled
     */
    public String open() {
        Shell parent = getParent();
        Display display = parent.getDisplay();
        Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("Blurbs");
        shell.setLayout(new GridLayout(1, false));

        // Create font from settings
        font = app.createFont();

        // Alternating colors - slight variation
        color1 = new Color(display, 255, 255, 255);      // White
        color2 = new Color(display, 245, 245, 250);      // Very light blue-gray
        selectionColor = new Color(display, 200, 220, 255); // Light blue for selection

        // Scrolled composite for blurb list
        scrolledComp = new ScrolledComposite(shell, SWT.V_SCROLL | SWT.BORDER);
        GridData scrollData = new GridData(SWT.FILL, SWT.FILL, true, true);
        scrollData.heightHint = 300;
        scrollData.widthHint = 400;
        scrolledComp.setLayoutData(scrollData);
        scrolledComp.setExpandHorizontal(true);
        scrolledComp.setExpandVertical(true);

        // Inner composite to hold blurb items
        listComp = new Composite(scrolledComp, SWT.NONE);
        listComp.setLayout(new GridLayout(1, false));
        scrolledComp.setContent(listComp);

        refreshList(shell);

        // Button row
        Composite buttonComp = new Composite(shell, SWT.NONE);
        buttonComp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        buttonComp.setLayout(new GridLayout(5, false));

        // Add button
        Button addButton = new Button(buttonComp, SWT.PUSH);
        addButton.setText("Add");
        addButton.setFont(font);
        addButton.addListener(SWT.Selection, e -> {
            BlurbEditDialog editDialog = new BlurbEditDialog(shell);
            Blurb newBlurb = editDialog.openForAdd();
            if (newBlurb != null) {
                blurbs.add(newBlurb);
                store.save(blurbs);
                refreshList(shell);
                log.info("Added blurb: {}", newBlurb.getId());
            }
        });

        // Edit button
        editButton = new Button(buttonComp, SWT.PUSH);
        editButton.setText("Edit");
        editButton.setFont(font);
        editButton.setEnabled(false);
        editButton.addListener(SWT.Selection, e -> {
            if (selectedIndex >= 0 && selectedIndex < blurbs.size()) {
                Blurb selected = blurbs.get(selectedIndex);
                BlurbEditDialog editDialog = new BlurbEditDialog(shell);
                Blurb updated = editDialog.openForEdit(selected);
                if (updated != null) {
                    updated.touch();
                    blurbs.set(selectedIndex, updated);
                    store.save(blurbs);
                    refreshList(shell);
                    log.info("Edited blurb: {}", updated.getId());
                }
            }
        });

        // Delete button
        deleteButton = new Button(buttonComp, SWT.PUSH);
        deleteButton.setText("Delete");
        deleteButton.setFont(font);
        deleteButton.setEnabled(false);
        deleteButton.addListener(SWT.Selection, e -> {
            if (selectedIndex >= 0 && selectedIndex < blurbs.size()) {
                MessageBox confirm = new MessageBox(shell, SWT.ICON_QUESTION | SWT.YES | SWT.NO);
                confirm.setText("Delete Blurb");
                confirm.setMessage("Are you sure you want to delete this blurb?");
                if (confirm.open() == SWT.YES) {
                    Blurb removed = blurbs.remove(selectedIndex);
                    store.save(blurbs);
                    selectedIndex = -1;
                    refreshList(shell);
                    editButton.setEnabled(false);
                    deleteButton.setEnabled(false);
                    log.info("Deleted blurb: {}", removed.getId());
                }
            }
        });

        // Spacer
        Composite spacer = new Composite(buttonComp, SWT.NONE);
        spacer.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Cancel button
        Button cancelButton = new Button(buttonComp, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setFont(font);
        cancelButton.addListener(SWT.Selection, e -> {
            selectedContent = null;
            shell.close();
        });

        // Dispose resources on close
        shell.addDisposeListener(e -> {
            if (font != null && !font.isDisposed()) font.dispose();
            if (color1 != null && !color1.isDisposed()) color1.dispose();
            if (color2 != null && !color2.isDisposed()) color2.dispose();
            if (selectionColor != null && !selectionColor.isDisposed()) selectionColor.dispose();
        });

        // Size and position near anchor point (blurb button)
        shell.pack();
        shell.setMinimumSize(350, 250);

        Rectangle shellBounds = shell.getBounds();
        Rectangle displayBounds = display.getPrimaryMonitor().getBounds();
        int x, y;

        if (anchorPoint != null) {
            // Try to position to the left of the button
            x = anchorPoint.x - shellBounds.width - 5;
            y = anchorPoint.y;
        } else {
            // Fallback: center on parent
            Rectangle parentBounds = parent.getBounds();
            x = parentBounds.x + (parentBounds.width - shellBounds.width) / 2;
            y = parentBounds.y + (parentBounds.height - shellBounds.height) / 2;
        }

        // Clamp to screen boundaries
        if (x < displayBounds.x) {
            x = displayBounds.x;
        }
        if (x + shellBounds.width > displayBounds.x + displayBounds.width) {
            x = displayBounds.x + displayBounds.width - shellBounds.width;
        }
        if (y < displayBounds.y) {
            y = displayBounds.y;
        }
        // Account for taskbar (approximately 50 pixels)
        int availableHeight = displayBounds.height - 50;
        if (y + shellBounds.height > displayBounds.y + availableHeight) {
            y = displayBounds.y + availableHeight - shellBounds.height;
        }

        shell.setLocation(x, y);

        // Open and run event loop
        shell.open();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }

        return selectedContent;
    }

    private void refreshList(Shell shell) {
        // Clear existing items
        for (Control child : listComp.getChildren()) {
            child.dispose();
        }

        // Add blurb items
        for (int i = 0; i < blurbs.size(); i++) {
            final int index = i;
            Blurb blurb = blurbs.get(i);
            Color bgColor = (i % 2 == 0) ? color1 : color2;

            Composite itemComp = new Composite(listComp, SWT.NONE);
            itemComp.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            itemComp.setLayout(new GridLayout(1, false));
            itemComp.setBackground(bgColor);

            // Multi-line label showing full content
            Label contentLabel = new Label(itemComp, SWT.WRAP);
            contentLabel.setText(blurb.getContent());
            contentLabel.setFont(font);
            contentLabel.setBackground(bgColor);
            GridData labelData = new GridData(SWT.FILL, SWT.TOP, true, false);
            labelData.widthHint = 380;
            contentLabel.setLayoutData(labelData);

            // Click handlers - left click selects and inserts, right click shows context menu
            itemComp.addListener(SWT.MouseDown, e -> handleClick(e, index, shell));
            contentLabel.addListener(SWT.MouseDown, e -> handleClick(e, index, shell));

            // Add separator line (except after last item)
            if (i < blurbs.size() - 1) {
                Label separator = new Label(listComp, SWT.SEPARATOR | SWT.HORIZONTAL);
                separator.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            }
        }

        // Show empty message if no blurbs
        if (blurbs.isEmpty()) {
            Label emptyLabel = new Label(listComp, SWT.NONE);
            emptyLabel.setText("No blurbs. Click Add to create one.");
            emptyLabel.setFont(font);
            emptyLabel.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, true));
        }

        listComp.layout(true, true);
        scrolledComp.setMinSize(listComp.computeSize(SWT.DEFAULT, SWT.DEFAULT));
    }

    private void handleClick(org.eclipse.swt.widgets.Event e, int index, Shell shell) {
        if (e.button == 1) {
            // Left click - select and insert
            selectAndInsert(index, shell);
        } else if (e.button == 3) {
            // Right click - show context menu
            showContextMenu(index, shell, e.x, e.y, (Control) e.widget);
        }
    }

    private void selectAndInsert(int index, Shell shell) {
        if (index >= 0 && index < blurbs.size()) {
            selectedIndex = index;
            selectedContent = blurbs.get(index).getContent();
            log.debug("Blurb selected: index={}", index);
            shell.close();
        }
    }

    private void showContextMenu(int index, Shell shell, int x, int y, Control control) {
        if (index < 0 || index >= blurbs.size()) {
            return;
        }

        Menu contextMenu = new Menu(shell, SWT.POP_UP);

        // Edit menu item
        MenuItem editItem = new MenuItem(contextMenu, SWT.PUSH);
        editItem.setText("Edit");
        editItem.addListener(SWT.Selection, e -> {
            Blurb selected = blurbs.get(index);
            BlurbEditDialog editDialog = new BlurbEditDialog(shell);
            Blurb updated = editDialog.openForEdit(selected);
            if (updated != null) {
                updated.touch();
                blurbs.set(index, updated);
                store.save(blurbs);
                refreshList(shell);
                log.info("Edited blurb: {}", updated.getId());
            }
        });

        // Delete menu item
        MenuItem deleteItem = new MenuItem(contextMenu, SWT.PUSH);
        deleteItem.setText("Delete");
        deleteItem.addListener(SWT.Selection, e -> {
            MessageBox confirm = new MessageBox(shell, SWT.ICON_QUESTION | SWT.YES | SWT.NO);
            confirm.setText("Delete Blurb");
            confirm.setMessage("Are you sure you want to delete this blurb?");
            if (confirm.open() == SWT.YES) {
                Blurb removed = blurbs.remove(index);
                store.save(blurbs);
                selectedIndex = -1;
                refreshList(shell);
                editButton.setEnabled(false);
                deleteButton.setEnabled(false);
                log.info("Deleted blurb: {}", removed.getId());
            }
        });

        // Position and show menu
        org.eclipse.swt.graphics.Point pt = control.toDisplay(x, y);
        contextMenu.setLocation(pt);
        contextMenu.setVisible(true);

        // Dispose menu after it's closed
        while (!contextMenu.isDisposed() && contextMenu.isVisible()) {
            if (!shell.getDisplay().readAndDispatch()) {
                shell.getDisplay().sleep();
            }
        }
        contextMenu.dispose();
    }
}
