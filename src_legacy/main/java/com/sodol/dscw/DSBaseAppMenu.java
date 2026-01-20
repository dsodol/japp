package com.sodol.dscw;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Menu for DSBaseApp.
 * Creates File menu with visibility toggles, Options, and Exit.
 * Subclasses extend to add more menus.
 */
public class DSBaseAppMenu {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final Menu menuBar;
    protected Menu fileMenu;
    protected Menu newMenu;
    protected Menu gitMenu;
    protected MenuItem optionsItem;
    protected MenuItem exitItem;

    // Save/Save As (shared across subapps)
    private MenuItem saveItem;
    private MenuItem saveAsItem;
    private Runnable saveHandler;
    private Runnable saveAsHandler;

    protected final App app;

    public App getApp() {
        return app;
    }


    public DSBaseAppMenu(App app) {
        this.app = app;

        this.menuBar = new Menu(getApp().getShell(), SWT.BAR);
        getApp().getShell().setMenuBar(menuBar);

        createFileMenu();
    }


    protected void createFileMenu() {
        MenuItem fileItem = new MenuItem(menuBar, SWT.CASCADE);
        fileItem.setText("&File");
        fileMenu = new Menu(this.getApp().getShell(), SWT.DROP_DOWN);
        fileItem.setMenu(fileMenu);

        // New submenu (subapps add their items here)
        MenuItem newItem = new MenuItem(fileMenu, SWT.CASCADE);
        newItem.setText("&New");
        newMenu = new Menu(this.getApp().getShell(), SWT.DROP_DOWN);
        newItem.setMenu(newMenu);

        // Separator after New
        new MenuItem(fileMenu, SWT.SEPARATOR);

        // Save (shared, controlled by active frame)
        saveItem = new MenuItem(fileMenu, SWT.PUSH);
        saveItem.setText("&Save\tCtrl+S");
        saveItem.setAccelerator(SWT.CTRL | 'S');
        saveItem.setEnabled(false);
        saveItem.addListener(SWT.Selection, e -> {
            if (saveHandler != null) saveHandler.run();
        });

        // Save As (shared, controlled by active frame)
        saveAsItem = new MenuItem(fileMenu, SWT.PUSH);
        saveAsItem.setText("Save &As...");
        saveAsItem.setEnabled(false);
        saveAsItem.addListener(SWT.Selection, e -> {
            if (saveAsHandler != null) saveAsHandler.run();
        });

        // Separator before Options
        new MenuItem(fileMenu, SWT.SEPARATOR);

        // Options
        optionsItem = new MenuItem(fileMenu, SWT.PUSH);
        optionsItem.setText("&Options...");

        // Separator
        new MenuItem(fileMenu, SWT.SEPARATOR);

        // Exit
        exitItem = new MenuItem(fileMenu, SWT.PUSH);
        exitItem.setText("E&xit");
    }

    /**
     * Get the menu bar.
     */
    public Menu getMenuBar() {
        return menuBar;
    }

    /**
     * Get the File menu.
     */
    public Menu getFileMenu() {
        return fileMenu;
    }

    /**
     * Get the New submenu (File → New).
     * Subapps add their menu items here.
     */
    public Menu getNewMenu() {
        return newMenu;
    }

    /**
     * Get the Options menu item.
     */
    public MenuItem getOptionsItem() {
        return optionsItem;
    }

    /**
     * Get the Exit menu item.
     */
    public MenuItem getExitItem() {
        return exitItem;
    }

    // =========================================================================
    // Git Menu
    // =========================================================================

    // =========================================================================
    // Save/Save As Handlers (set by frames on focus change)
    // =========================================================================

    /**
     * Set Save handler. Enables item if handler is non-null, disables if null.
     * Called by frames when gaining/losing focus.
     */
    public void setSaveHandler(Runnable handler) {
        this.saveHandler = handler;
        saveItem.setEnabled(handler != null);
    }

    /**
     * Set Save As handler. Enables item if handler is non-null, disables if null.
     * Called by frames when gaining/losing focus.
     */
    public void setSaveAsHandler(Runnable handler) {
        this.saveAsHandler = handler;
        saveAsItem.setEnabled(handler != null);
    }

}
