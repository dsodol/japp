package com.sodol.dscw.options_dlg;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.settings2.SettingsCopier;
import com.sodol.dscw.subapps.defaultsubapp.FontSettings;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubapp;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubappSettings;
import com.sodol.infra.DebugSettings;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Options dialog for DSBaseApp.
 * Tabs: General, Logging, Layouts, Subapps
 */
public class AppOptionsDlg extends Dialog {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private Shell dialogShell;
    private TabFolder tabFolder;
    //private final BaseApp app;
    private final DebugSettings debugSettings;
    private final Path workingDirectory;

    // General tab controls
    private Button fontButton;
    private Button chatFontButton;
    private Text cloudStorageText;
    private Button minimizeToTrayCheck;
    private Button minimizeOnCloseCheck;
    private Button startMinimizedCheck;

    // Layouts page (separate class)
    private LayoutsPage layoutsPage;

    // Font settings (temp values while dialog open)
    private FontData appFontData;
    private FontData chatInputFontData;

    private boolean okPressed = false;

    // Subapps tab controls
    private Table subappsTable;
    private Button subappsApplyButton;
    private Map<String, Boolean> pendingSubappChanges = new HashMap<>();

    // Work copies for settings
    private DefaultSubappSettings defaultSubappWorkCopy;
    private Map<Subapp, DS_Settings> subappWorkCopies = new HashMap<>();

    // Dialog settings (size, selected tab)
    private AppOptionsDlgSettings dialogSettings;

    protected final App app;

    public App getApp() {
        return app;
    }


    public AppOptionsDlg(Shell parent, App app, DebugSettings debugSettings, Path workingDirectory) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        this.app = app;
        this.debugSettings = debugSettings;
        this.workingDirectory = workingDirectory;
        setText("Options");
    }

    /**
     * Open the dialog.
     * @return true if OK was pressed
     */
    public boolean open() {
        Shell parent = getParent();
        dialogShell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        dialogShell.setText(getText());
        dialogShell.setMinimumSize(500, 400);

        // Load dialog settings
        dialogSettings = AppSettings2.load(new AppOptionsDlgSettings());
        dialogShell.setSize(dialogSettings.getWidth(), dialogSettings.getHeight());

        // Center on parent
        int x = parent.getBounds().x + (parent.getBounds().width - dialogShell.getSize().x) / 2;
        int y = parent.getBounds().y + (parent.getBounds().height - dialogShell.getSize().y) / 2;
        dialogShell.setLocation(x, y);

        createContents();
        loadCurrentSettings();

        // Restore selected tab
        int savedTab = dialogSettings.getSelectedTab();
        if (savedTab >= 0 && savedTab < tabFolder.getItemCount()) {
            tabFolder.setSelection(savedTab);
        }

        // Save dialog size on close (regardless of OK/Cancel)
        dialogShell.addListener(SWT.Close, e -> saveDialogSize());

        dialogShell.open();
        Display display = parent.getDisplay();

        while (!dialogShell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }

        return okPressed;
    }

    /**
     * Create dialog contents.
     */
    private void createContents() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 10;
        layout.marginHeight = 10;
        dialogShell.setLayout(layout);

        // Tab folder
        tabFolder = new TabFolder(dialogShell, SWT.NONE);
        tabFolder.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        createGeneralTab(tabFolder);
        createLoggingTab(tabFolder);
        createLayoutsTab(tabFolder);
        createSubappsTab(tabFolder);
        createSubappOptionsTabs(tabFolder);

        // Button bar
        Composite buttonBar = new Composite(dialogShell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.BOTTOM, true, false));
        buttonBar.setLayout(new GridLayout(2, true));

        Button okButton = new Button(buttonBar, SWT.PUSH);
        okButton.setText("OK");
        okButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        okButton.addListener(SWT.Selection, e -> {
            okPressed = true;
            applyChanges();
            dialogShell.close();
        });

        Button cancelButton = new Button(buttonBar, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        cancelButton.addListener(SWT.Selection, e -> dialogShell.close());

        dialogShell.setDefaultButton(okButton);
    }

    /**
     * Create the General tab.
     */
    private void createGeneralTab(TabFolder tabFolder) {
        TabItem tabItem = new TabItem(tabFolder, SWT.NONE);
        tabItem.setText("General");

        Composite composite = new Composite(tabFolder, SWT.NONE);
        composite.setLayout(new GridLayout(2, false));
        tabItem.setControl(composite);

        // Font section
        Group fontGroup = new Group(composite, SWT.NONE);
        fontGroup.setText("Font");
        fontGroup.setLayout(new GridLayout(2, false));
        GridData fontGroupData = new GridData(SWT.FILL, SWT.TOP, true, false);
        fontGroupData.horizontalSpan = 2;
        fontGroup.setLayoutData(fontGroupData);

        Label fontLabel = new Label(fontGroup, SWT.NONE);
        fontLabel.setText("Application font:");

        fontButton = new Button(fontGroup, SWT.PUSH);
        fontButton.setLayoutData(new GridData(200, SWT.DEFAULT));
        fontButton.addListener(SWT.Selection, e -> openAppFontDialog());

        // Chat input font section
        Group chatFontGroup = new Group(composite, SWT.NONE);
        chatFontGroup.setText("Chat Input Font");
        chatFontGroup.setLayout(new GridLayout(2, false));
        GridData chatFontGroupData = new GridData(SWT.FILL, SWT.TOP, true, false);
        chatFontGroupData.horizontalSpan = 2;
        chatFontGroup.setLayoutData(chatFontGroupData);

        Label chatFontLabel = new Label(chatFontGroup, SWT.NONE);
        chatFontLabel.setText("Chat input font:");

        chatFontButton = new Button(chatFontGroup, SWT.PUSH);
        chatFontButton.setLayoutData(new GridData(200, SWT.DEFAULT));
        chatFontButton.addListener(SWT.Selection, e -> openChatFontDialog());

        // Cloud storage section
        Group cloudGroup = new Group(composite, SWT.NONE);
        cloudGroup.setText("Cloud Storage");
        cloudGroup.setLayout(new GridLayout(2, false));
        GridData cloudGroupData = new GridData(SWT.FILL, SWT.TOP, true, false);
        cloudGroupData.horizontalSpan = 2;
        cloudGroup.setLayoutData(cloudGroupData);

        Label cloudLabel = new Label(cloudGroup, SWT.NONE);
        cloudLabel.setText("Folder for blurbs and snippets:");
        GridData cloudLabelData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        cloudLabelData.horizontalSpan = 2;
        cloudLabel.setLayoutData(cloudLabelData);

        cloudStorageText = new Text(cloudGroup, SWT.BORDER);
        cloudStorageText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Button browseButton = new Button(cloudGroup, SWT.PUSH);
        browseButton.setText("Browse...");
        browseButton.addListener(SWT.Selection, e -> {
            DirectoryDialog dirDialog = new DirectoryDialog(composite.getShell());
            dirDialog.setText("Select Cloud Storage Folder");
            dirDialog.setMessage("Select the folder for blurbs and snippets");
            String currentPath = cloudStorageText.getText().trim();
            if (!currentPath.isEmpty()) {
                dirDialog.setFilterPath(currentPath);
            }
            String selected = dirDialog.open();
            if (selected != null) {
                cloudStorageText.setText(selected);
            }
        });

        Label cloudHint = new Label(cloudGroup, SWT.NONE);
        cloudHint.setText("Stores snippets and blurbs for cloud sync");
        cloudHint.setForeground(composite.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
        GridData cloudHintData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        cloudHintData.horizontalSpan = 2;
        cloudHint.setLayoutData(cloudHintData);

        // System tray section
        Group trayGroup = new Group(composite, SWT.NONE);
        trayGroup.setText("System Tray");
        trayGroup.setLayout(new GridLayout(1, false));
        GridData trayGroupData = new GridData(SWT.FILL, SWT.TOP, true, false);
        trayGroupData.horizontalSpan = 2;
        trayGroup.setLayoutData(trayGroupData);

        minimizeToTrayCheck = new Button(trayGroup, SWT.CHECK);
        minimizeToTrayCheck.setText("Minimize to system tray");

        minimizeOnCloseCheck = new Button(trayGroup, SWT.CHECK);
        minimizeOnCloseCheck.setText("Minimize to tray on close");

        startMinimizedCheck = new Button(trayGroup, SWT.CHECK);
        startMinimizedCheck.setText("Start minimized to tray");
    }

    /**
     * Create the Logging tab.
     */
    private void createLoggingTab(TabFolder tabFolder) {
        TabItem tabItem = new TabItem(tabFolder, SWT.NONE);
        tabItem.setText("Logging");

        Composite composite = new Composite(tabFolder, SWT.NONE);
        composite.setLayout(new GridLayout(1, false));
        tabItem.setControl(composite);

        Label infoLabel = new Label(composite, SWT.NONE);
        infoLabel.setText("Configure logging levels and debug ports.");
        infoLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        Button configureButton = new Button(composite, SWT.PUSH);
        configureButton.setText("Configure Logging...");
        configureButton.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        configureButton.addListener(SWT.Selection, e -> {
            LoggingOptionsDialog loggingDialog = new LoggingOptionsDialog(dialogShell, app, debugSettings);
            loggingDialog.open();
        });
    }

    /**
     * Create the Layouts tab using LayoutsPage.
     */
    private void createLayoutsTab(TabFolder tabFolder) {
        layoutsPage = new LayoutsPage(app);
        layoutsPage.createContent(tabFolder);
    }

    /**
     * Create the Subapps tab for enabling/disabling subapps.
     */
    private void createSubappsTab(TabFolder tabFolder) {
        TabItem tabItem = new TabItem(tabFolder, SWT.NONE);
        tabItem.setText("Subapps");

        Composite composite = new Composite(tabFolder, SWT.NONE);
        composite.setLayout(new GridLayout(1, false));
        tabItem.setControl(composite);

        Label instructions = new Label(composite, SWT.WRAP);
        instructions.setText("Enable or disable subapps.");
        instructions.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        // Table with columns: Enabled (checkbox), Name, Description
        subappsTable = new Table(composite, SWT.BORDER | SWT.FULL_SELECTION | SWT.CHECK);
        subappsTable.setHeaderVisible(true);
        subappsTable.setLinesVisible(true);
        subappsTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        TableColumn enabledCol = new TableColumn(subappsTable, SWT.NONE);
        enabledCol.setText("Enabled");
        enabledCol.setWidth(70);

        TableColumn nameCol = new TableColumn(subappsTable, SWT.NONE);
        nameCol.setText("Name");
        nameCol.setWidth(150);

        TableColumn descCol = new TableColumn(subappsTable, SWT.NONE);
        descCol.setText("Description");
        descCol.setWidth(300);

        // Populate with known subapps (no instantiation - read from SubappInfo)
        // Skip non-disableable subapps (like DefaultSubapp), sort by display name
        List<SubappInfo> sortedSubapps = new ArrayList<>();
        for (SubappInfo info : KnownSubapps.knownSubApps) {
            if (info.canDisable) {
                sortedSubapps.add(info);
            }
        }
        sortedSubapps.sort((a, b) -> a.displayName.compareToIgnoreCase(b.displayName));

        // Get settings from DefaultSubapp (authoritative source for enabled state)
        DefaultSubapp defaultSubapp = this.getApp().getSubappManager().getSubapp(DefaultSubapp.class);
        DefaultSubappSettings settings = defaultSubapp.getDefaultSubappSettings();

        for (SubappInfo info : sortedSubapps) {
            String className = info.clazz.getName();
            boolean enabled = settings.isEnabled(info.clazz.asSubclass(Subapp.class));

            TableItem item = new TableItem(subappsTable, SWT.NONE);
            item.setChecked(enabled);
            item.setText(1, info.displayName);
            item.setText(2, info.description);
            item.setData("className", className);
            item.setData("originalEnabled", enabled);
        }

        // Track checkbox changes (don't save immediately)
        subappsTable.addListener(SWT.Selection, e -> {
            if (e.detail == SWT.CHECK) {
                TableItem item = (TableItem) e.item;
                String className = (String) item.getData("className");
                boolean originalEnabled = (Boolean) item.getData("originalEnabled");
                boolean newEnabled = item.getChecked();

                if (newEnabled != originalEnabled) {
                    pendingSubappChanges.put(className, newEnabled);
                } else {
                    pendingSubappChanges.remove(className);
                }
                updateSubappsApplyButton();
                log.debug("Subapp {} pending change: {}", item.getText(1), newEnabled);
            }
        });

        // Apply button (initially disabled)
        subappsApplyButton = new Button(composite, SWT.PUSH);
        subappsApplyButton.setText("Apply");
        subappsApplyButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        subappsApplyButton.setEnabled(false);
        subappsApplyButton.addListener(SWT.Selection, e -> applySubappChanges());
    }

    /**
     * Update Apply button enabled state based on pending changes.
     */
    private void updateSubappsApplyButton() {
        if (subappsApplyButton != null && !subappsApplyButton.isDisposed()) {
            subappsApplyButton.setEnabled(!pendingSubappChanges.isEmpty());
        }
    }

    /**
     * Apply pending subapp changes.
     */
    private void applySubappChanges() {
        SubappManager subappManager = this.getApp().getSubappManager();
        if (subappManager == null) return;

        // Get settings for persistence
        DefaultSubapp defaultSubapp = subappManager.getSubapp(DefaultSubapp.class);
        DefaultSubappSettings settings = defaultSubapp.getDefaultSubappSettings();
        boolean anyChanged = false;

        for (Map.Entry<String, Boolean> entry : pendingSubappChanges.entrySet()) {
            String className = entry.getKey();
            boolean enable = entry.getValue();

            try {
                Class<?> subappClass = Class.forName(className);
                if (enable) {
                    subappManager.enableSubapp(subappClass);
                } else {
                    subappManager.disableSubapp(subappClass);
                }

                // Persist to settings (both original and work copy)
                settings.setEnabled(subappClass.asSubclass(Subapp.class), enable);
                defaultSubappWorkCopy.setEnabled(subappClass.asSubclass(Subapp.class), enable);
                anyChanged = true;

                // Update originalEnabled for this item
                for (TableItem item : subappsTable.getItems()) {
                    if (className.equals(item.getData("className"))) {
                        item.setData("originalEnabled", enable);
                        break;
                    }
                }
            } catch (ClassNotFoundException e) {
                log.error("Subapp class not found: {}", className, e);
                MessageBox mb = new MessageBox(dialogShell, SWT.ICON_ERROR | SWT.OK);
                mb.setText("Error");
                mb.setMessage("Failed to find subapp class: " + className);
                mb.open();
            } catch (Exception e) {
                log.error("Failed to {} subapp: {}", enable ? "enable" : "disable", className, e);
                MessageBox mb = new MessageBox(dialogShell, SWT.ICON_ERROR | SWT.OK);
                mb.setText("Error");
                mb.setMessage("Failed to " + (enable ? "enable" : "disable") + " subapp: " + e.getMessage());
                mb.open();

                // Revert checkbox to original state
                for (TableItem item : subappsTable.getItems()) {
                    if (className.equals(item.getData("className"))) {
                        boolean originalEnabled = (Boolean) item.getData("originalEnabled");
                        item.setChecked(originalEnabled);
                        break;
                    }
                }
            }
        }

        pendingSubappChanges.clear();
        updateSubappsApplyButton();
        log.info("Applied subapp changes");
    }

    /**
     * Create individual options tabs for each enabled subapp.
     * Creates work copies of subapp settings and passes them to createOptionsPage().
     */
    private void createSubappOptionsTabs(TabFolder tabFolder) {
        SubappManager subappManager = this.getApp().getSubappManager();
        if (subappManager == null) return;

        for (Subapp subapp : subappManager.getEnabledSubapps()) {
            String displayName = getSubappDisplayName(subapp);
            createSubappOptionsTab(tabFolder, subapp, displayName);
        }
    }

    /**
     * Create an options tab for a single subapp.
     * Creates work copy of settings if subapp has settings.
     */
    private void createSubappOptionsTab(TabFolder tabFolder, Subapp subapp, String displayName) {
        // Get subapp settings and create work copy if available
        DS_Settings original = subapp.getOptionsSettings();
        DS_Settings workCopy = null;

        if (original != null) {
            workCopy = createWorkCopy(original);
            if (workCopy != null) {
                subappWorkCopies.put(subapp, workCopy);
            }
        }

        // Only create tab if subapp has options page
        Composite tempParent = new Composite(tabFolder, SWT.NONE);
        Control optionsPage = subapp.createOptionsPage(tempParent, workCopy);
        if (optionsPage == null) {
            tempParent.dispose();
            subappWorkCopies.remove(subapp);
            return;
        }
        tempParent.dispose();

        // Create actual tab
        TabItem tabItem = new TabItem(tabFolder, SWT.NONE);
        tabItem.setText(displayName);

        Composite composite = new Composite(tabFolder, SWT.NONE);
        composite.setLayout(new GridLayout(1, false));
        tabItem.setControl(composite);

        // Create subapp's options page with work copy
        Control page = subapp.createOptionsPage(composite, workCopy);
        if (page != null) {
            page.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        }
    }

    /**
     * Create a work copy of a settings object using reflection.
     */
    private DS_Settings createWorkCopy(DS_Settings original) {
        try {
            DS_Settings copy = original.getClass().getDeclaredConstructor().newInstance();
            SettingsCopier.copy(copy, original);
            return copy;
        } catch (Exception e) {
            log.error("Failed to create work copy of {}", original.getClass().getSimpleName(), e);
            return null;
        }
    }

    /**
     * Get display name for a subapp from SubappInfo.
     */
    private String getSubappDisplayName(Subapp subapp) {
        for (SubappInfo info : KnownSubapps.knownSubApps) {
            if (info.clazz.isInstance(subapp)) {
                return info.displayName;
            }
        }
        return subapp.getClass().getSimpleName();
    }

    /**
     * Load current settings into controls.
     * Creates work copy of DefaultSubappSettings for editing.
     */
    private void loadCurrentSettings() {
        // Get settings from DefaultSubapp and create work copy
        DefaultSubapp defaultSubapp = this.getApp().getSubappManager().getSubapp(DefaultSubapp.class);
        DefaultSubappSettings original = defaultSubapp.getDefaultSubappSettings();

        // Create work copy with same window bounds (will be overwritten by SettingsCopier)
        defaultSubappWorkCopy = new DefaultSubappSettings(app, 0, 0, 800, 600);
        SettingsCopier.copy(defaultSubappWorkCopy, original);

        // App font - load from work copy
        FontSettings appFontSettings = defaultSubappWorkCopy.getAppFont();
        appFontData = new FontData(appFontSettings.getFamily(),
                appFontSettings.getSize(), appFontSettings.getStyle());
        updateFontButtonText(fontButton, appFontData);

        // Chat input font - load from work copy
        FontSettings chatFontSettings = defaultSubappWorkCopy.getChatAreaFont();
        chatInputFontData = new FontData(chatFontSettings.getFamily(),
                chatFontSettings.getSize(), chatFontSettings.getStyle());
        updateFontButtonText(chatFontButton, chatInputFontData);

        // Cloud storage - from work copy
        cloudStorageText.setText(defaultSubappWorkCopy.getCloudStoragePath());

        // Tray settings - from work copy
        minimizeToTrayCheck.setSelection(defaultSubappWorkCopy.isMinimizeToTray());
        minimizeOnCloseCheck.setSelection(defaultSubappWorkCopy.isMinimizeOnClose());
        startMinimizedCheck.setSelection(defaultSubappWorkCopy.isStartMinimized());
    }

    /**
     * Format font button text from FontData.
     */
    private void updateFontButtonText(Button button, FontData fontData) {
        StringBuilder sb = new StringBuilder();
        sb.append(fontData.getName()).append(" ").append(fontData.getHeight());
        if ((fontData.getStyle() & SWT.BOLD) != 0) sb.append(" Bold");
        if ((fontData.getStyle() & SWT.ITALIC) != 0) sb.append(" Italic");
        button.setText(sb.toString());
    }

    /**
     * Open font dialog and return selected FontData (or null if cancelled).
     */
    private FontData openFontDialogFor(FontData currentFontData, String title) {
        FontDialog fontDialog = new FontDialog(dialogShell);
        fontDialog.setText(title);
        fontDialog.setFontList(new FontData[]{currentFontData});

        FontData result = fontDialog.open();
        if (result != null) {
            log.debug("Font selected: {} {} style={}", result.getName(), result.getHeight(), result.getStyle());
        }
        return result;
    }

    /**
     * Open app font dialog.
     */
    private void openAppFontDialog() {
        FontData result = openFontDialogFor(appFontData, "Select Application Font");
        if (result != null) {
            appFontData = result;
            updateFontButtonText(fontButton, appFontData);
        }
    }

    /**
     * Open chat input font dialog.
     */
    private void openChatFontDialog() {
        FontData result = openFontDialogFor(chatInputFontData, "Select Chat Input Font");
        if (result != null) {
            chatInputFontData = result;
            updateFontButtonText(chatFontButton, chatInputFontData);
        }
    }

    /**
     * Save dialog size and selected tab to settings.
     */
    private void saveDialogSize() {
        if (dialogSettings != null && dialogShell != null && !dialogShell.isDisposed()) {
            dialogSettings.setWidth(dialogShell.getSize().x);
            dialogSettings.setHeight(dialogShell.getSize().y);
            dialogSettings.setSelectedTab(tabFolder.getSelectionIndex());
            AppSettings2.save(dialogSettings);
        }
    }

    /**
     * Apply changes and persist to database.
     * Uses work copies and calls updateSettings() on subapps.
     */
    private void applyChanges() {
        // Apply pending subapp enable/disable changes
        if (!pendingSubappChanges.isEmpty()) {
            applySubappChanges();
        }

        // Update work copy with UI values
        // App font
        FontSettings appFontSettings = defaultSubappWorkCopy.getAppFont();
        appFontSettings.setFamily(appFontData.getName());
        appFontSettings.setSize(appFontData.getHeight());
        appFontSettings.setStyle(appFontData.getStyle());

        // Chat input font
        FontSettings chatFontSettings = defaultSubappWorkCopy.getChatAreaFont();
        chatFontSettings.setFamily(chatInputFontData.getName());
        chatFontSettings.setSize(chatInputFontData.getHeight());
        chatFontSettings.setStyle(chatInputFontData.getStyle());

        // Cloud storage path
        defaultSubappWorkCopy.setCloudStoragePath(cloudStorageText.getText().trim());

        // Tray settings
        defaultSubappWorkCopy.setMinimizeToTray(minimizeToTrayCheck.getSelection());
        defaultSubappWorkCopy.setMinimizeOnClose(minimizeOnCloseCheck.getSelection());
        defaultSubappWorkCopy.setStartMinimized(startMinimizedCheck.getSelection());

        // Apply DefaultSubappSettings via updateSettings() — handles copy, runtime, and save
        DefaultSubapp defaultSubapp = this.getApp().getSubappManager().getSubapp(DefaultSubapp.class);
        defaultSubapp.updateSettings(defaultSubappWorkCopy);

        // Apply each subapp's work copy via updateSettings()
        for (Map.Entry<Subapp, DS_Settings> entry : subappWorkCopies.entrySet()) {
            entry.getKey().updateSettings(entry.getValue());
        }

        // Apply layouts page changes
        layoutsPage.apply();

        log.info("Options applied via updateSettings()");
    }
}
