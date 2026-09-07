package com.sodol.japp.core;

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
public class BaseAppMenu {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final Menu menuBar;
    protected Menu fileMenu;
    protected Menu newMenu;
    protected Menu optionsMenu;
    protected Menu gitMenu;
    protected MenuItem generalItem;
    protected MenuItem loggingItem;
    protected MenuItem exitItem;

    // Save/Save As (shared across subapps)
    private MenuItem saveItem;
    private MenuItem saveAsItem;
    private MenuItem saveLayoutItem;
    private Runnable saveHandler;
    private Runnable saveAsHandler;

    // Edit menu (shared across subapps)
    protected Menu editMenu;
    private MenuItem undoItem;
    private MenuItem redoItem;
    private MenuItem cutItem;
    private MenuItem copyItem;
    private MenuItem pasteItem;
    private MenuItem selectAllItem;
    private Runnable undoHandler;
    private Runnable redoHandler;
    private Runnable cutHandler;
    private Runnable copyHandler;
    private Runnable pasteHandler;
    private Runnable selectAllHandler;

    protected Shell shell;

    public BaseAppMenu(Shell shell) {
        this.shell = shell;

        this.menuBar = new Menu(shell, SWT.BAR);
        shell.setMenuBar(menuBar);

        createFileMenu();
        createEditMenu();
        createOptionsMenu();
    }


    protected void createFileMenu() {
        MenuItem fileItem = new MenuItem(menuBar, SWT.CASCADE);
        fileItem.setText("&File");
        fileMenu = new Menu(shell, SWT.DROP_DOWN);
        fileItem.setMenu(fileMenu);

        // New submenu (subapps add their items here)
        MenuItem newItem = new MenuItem(fileMenu, SWT.CASCADE);
        newItem.setText("&New");
        newMenu = new Menu(shell, SWT.DROP_DOWN);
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

        // Save Layout (always enabled)
        saveLayoutItem = new MenuItem(fileMenu, SWT.PUSH);
        saveLayoutItem.setText("Save &Layout");

        // Separator before Exit
        new MenuItem(fileMenu, SWT.SEPARATOR);

        // Exit
        exitItem = new MenuItem(fileMenu, SWT.PUSH);
        exitItem.setText("E&xit");
    }

    protected void createEditMenu() {
        MenuItem editMenuItem = new MenuItem(menuBar, SWT.CASCADE);
        editMenuItem.setText("&Edit");
        editMenu = new Menu(shell, SWT.DROP_DOWN);
        editMenuItem.setMenu(editMenu);

        // Undo
        undoItem = new MenuItem(editMenu, SWT.PUSH);
        undoItem.setText("&Undo\tCtrl+Z");
        undoItem.setAccelerator(SWT.CTRL | 'Z');
        undoItem.setEnabled(false);
        undoItem.addListener(SWT.Selection, e -> {
            if (undoHandler != null) undoHandler.run();
        });

        // Redo
        redoItem = new MenuItem(editMenu, SWT.PUSH);
        redoItem.setText("&Redo\tCtrl+Y");
        redoItem.setAccelerator(SWT.CTRL | 'Y');
        redoItem.setEnabled(false);
        redoItem.addListener(SWT.Selection, e -> {
            if (redoHandler != null) redoHandler.run();
        });

        new MenuItem(editMenu, SWT.SEPARATOR);

        // Cut
        cutItem = new MenuItem(editMenu, SWT.PUSH);
        cutItem.setText("Cu&t\tCtrl+X");
        cutItem.setAccelerator(SWT.CTRL | 'X');
        cutItem.setEnabled(false);
        cutItem.addListener(SWT.Selection, e -> {
            if (cutHandler != null) cutHandler.run();
        });

        // Copy
        copyItem = new MenuItem(editMenu, SWT.PUSH);
        copyItem.setText("&Copy\tCtrl+C");
        copyItem.setAccelerator(SWT.CTRL | 'C');
        copyItem.setEnabled(false);
        copyItem.addListener(SWT.Selection, e -> {
            if (copyHandler != null) copyHandler.run();
        });

        // Paste
        pasteItem = new MenuItem(editMenu, SWT.PUSH);
        pasteItem.setText("&Paste\tCtrl+V");
        pasteItem.setAccelerator(SWT.CTRL | 'V');
        pasteItem.setEnabled(false);
        pasteItem.addListener(SWT.Selection, e -> {
            if (pasteHandler != null) pasteHandler.run();
        });

        new MenuItem(editMenu, SWT.SEPARATOR);

        // Select All
        selectAllItem = new MenuItem(editMenu, SWT.PUSH);
        selectAllItem.setText("Select &All\tCtrl+A");
        selectAllItem.setAccelerator(SWT.CTRL | 'A');
        selectAllItem.setEnabled(false);
        selectAllItem.addListener(SWT.Selection, e -> {
            if (selectAllHandler != null) selectAllHandler.run();
        });
    }

    protected void createOptionsMenu() {
        MenuItem optionsMenuItem = new MenuItem(menuBar, SWT.CASCADE);
        optionsMenuItem.setText("&Options");
        optionsMenu = new Menu(shell, SWT.DROP_DOWN);
        optionsMenuItem.setMenu(optionsMenu);

        // General
        generalItem = new MenuItem(optionsMenu, SWT.PUSH);
        generalItem.setText("&General...");

        // Logging
        loggingItem = new MenuItem(optionsMenu, SWT.PUSH);
        loggingItem.setText("&Logging...");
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
     * Get the Options menu.
     */
    public Menu getOptionsMenu() {
        return optionsMenu;
    }

    /**
     * Get the General menu item (Options → General).
     */
    public MenuItem getGeneralItem() {
        return generalItem;
    }

    /**
     * Get the Logging menu item (Options → Logging).
     */
    public MenuItem getLoggingItem() {
        return loggingItem;
    }

    /**
     * Get the Exit menu item.
     */
    public MenuItem getExitItem() {
        return exitItem;
    }

    /**
     * Get the Save Layout menu item.
     */
    public MenuItem getSaveLayoutItem() {
        return saveLayoutItem;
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

    // =========================================================================
    // Edit Handlers (set by frames on focus change)
    // =========================================================================

    public void setUndoHandler(Runnable handler) {
        this.undoHandler = handler;
        undoItem.setEnabled(handler != null);
    }

    /** Update the shared Redo shortcut for the active editor. */
    public void setRedoAccelerator(int accelerator, String shortcutText) {
        redoItem.setAccelerator(accelerator);
        redoItem.setText("&Redo\t" + shortcutText);
    }

    public void setRedoHandler(Runnable handler) {
        this.redoHandler = handler;
        redoItem.setEnabled(handler != null);
    }

    public void setCutHandler(Runnable handler) {
        this.cutHandler = handler;
        cutItem.setEnabled(handler != null);
    }

    public void setCopyHandler(Runnable handler) {
        this.copyHandler = handler;
        copyItem.setEnabled(handler != null);
    }

    public void setPasteHandler(Runnable handler) {
        this.pasteHandler = handler;
        pasteItem.setEnabled(handler != null);
    }

    public void setSelectAllHandler(Runnable handler) {
        this.selectAllHandler = handler;
        selectAllItem.setEnabled(handler != null);
    }

}
