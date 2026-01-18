package com.sodol.japp.ui.options;

import com.sodol.japp.core.cfg.DS_Cfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Options dialog that auto-generates UI from DS_Cfg objects.
 * 
 * Tab producers register via the static registry. When the dialog opens,
 * it creates a tab for each producer and generates editors from their Cfg.
 * Edits are buffered until OK is pressed.
 */
public class OptionsDialog extends Dialog {
    
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    
    // Static registry for tab producers
    private static final List<OptionsDlgTabProducer> producers = new ArrayList<>();

    /**
     * Register a tab producer. Call during app initialization.
     */
    public static void addTabProducer(OptionsDlgTabProducer producer) {
        producers.add(producer);
        log.debug("Added tab producer: {}", producer.getTabName());
    }

    /**
     * Unregister a tab producer. Call during cleanup.
     */
    public static void removeTabProducer(OptionsDlgTabProducer producer) {
        producers.remove(producer);
        log.debug("Removed tab producer: {}", producer.getTabName());
    }

    /**
     * Get the current list of producers (for testing/inspection).
     */
    public static List<OptionsDlgTabProducer> getProducers() {
        return new ArrayList<>(producers);
    }
    
    // Instance fields
    private Shell dialogShell;
    private TabFolder tabFolder;
    private boolean okPressed = false;
    private OptionsDlgTabProducer singleProducer; // null = multi-tab mode, non-null = single producer mode

    // Maps producer -> edit info for applying edits on OK (legacy flow)
    private final Map<OptionsDlgTabProducer, CfgEditInfo> editInfoMap = new LinkedHashMap<>();

    // Maps producer -> CfgUI for CfgUI-based flow
    private final Map<OptionsDlgTabProducer, CfgUI> cfgUIMap = new LinkedHashMap<>();

    /**
     * Create dialog showing all registered tab producers.
     */
    public OptionsDialog(Shell parent) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.singleProducer = null;
    }

    /**
     * Create dialog showing a single producer (no tabs).
     */
    public OptionsDialog(Shell parent, OptionsDlgTabProducer producer) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.singleProducer = producer;
    }
    
    /**
     * Open the dialog. Returns true if OK was pressed.
     */
    public boolean open() {
        Shell parent = getParent();

        dialogShell = new Shell(parent, getStyle());
        if (singleProducer != null) {
            dialogShell.setText(singleProducer.getTabName() + " Options");
        } else {
            dialogShell.setText("Options");
        }
        dialogShell.setMinimumSize(400, 300);
        
        createContents();
        
        dialogShell.pack();

        // Compute best size with constraints
        Point packedSize = dialogShell.getSize();
        Monitor monitor = parent.getDisplay().getPrimaryMonitor();
        Rectangle screenArea = monitor.getClientArea();

        int maxWidth = (int)(screenArea.width * 0.8);
        int maxHeight = (int)(screenArea.height * 0.8);

        int width = Math.min(Math.max(packedSize.x, 400), maxWidth);
        int height = Math.min(Math.max(packedSize.y, 300), maxHeight);

        dialogShell.setSize(width, height);
        centerOnScreen(dialogShell, monitor);

        dialogShell.open();
        
        Display display = parent.getDisplay();
        while (!dialogShell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
        
        return okPressed;
    }
    
    private void createContents() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 10;
        layout.marginHeight = 10;
        dialogShell.setLayout(layout);

        if (singleProducer != null) {
            // Single producer mode: no tabs, content directly in dialog
            createProducerContent(dialogShell, singleProducer);
        } else {
            // Multi-tab mode: TabFolder with all registered producers
            tabFolder = new TabFolder(dialogShell, SWT.NONE);
            tabFolder.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

            for (OptionsDlgTabProducer producer : producers) {
                createTab(producer);
            }
        }

        // Button bar
        Composite buttonBar = new Composite(dialogShell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.BOTTOM, true, false));
        GridLayout buttonLayout = new GridLayout(2, true);
        buttonLayout.marginWidth = 0;
        buttonBar.setLayout(buttonLayout);
        
        Button okButton = new Button(buttonBar, SWT.PUSH);
        okButton.setText("OK");
        GridData okGd = new GridData(SWT.FILL, SWT.CENTER, false, false);
        okGd.widthHint = 80;
        okButton.setLayoutData(okGd);
        okButton.addSelectionListener(new org.eclipse.swt.events.SelectionAdapter() {
            @Override
            public void widgetSelected(org.eclipse.swt.events.SelectionEvent e) {
                handleOk();
            }
        });
        
        Button cancelButton = new Button(buttonBar, SWT.PUSH);
        cancelButton.setText("Cancel");
        GridData cancelGd = new GridData(SWT.FILL, SWT.CENTER, false, false);
        cancelGd.widthHint = 80;
        cancelButton.setLayoutData(cancelGd);
        cancelButton.addSelectionListener(new org.eclipse.swt.events.SelectionAdapter() {
            @Override
            public void widgetSelected(org.eclipse.swt.events.SelectionEvent e) {
                handleCancel();
            }
        });
        
        dialogShell.setDefaultButton(okButton);
    }
    
    private void createTab(OptionsDlgTabProducer producer) {
        TabItem tabItem = new TabItem(tabFolder, SWT.NONE);
        tabItem.setText(producer.getTabName());

        // Scrollable container for tab content
        ScrolledComposite scrolled = new ScrolledComposite(tabFolder, SWT.V_SCROLL | SWT.H_SCROLL);
        scrolled.setExpandHorizontal(true);
        scrolled.setExpandVertical(true);

        Composite content = new Composite(scrolled, SWT.NONE);
        GridLayout contentLayout = new GridLayout(2, false);
        contentLayout.marginWidth = 10;
        contentLayout.marginHeight = 10;
        content.setLayout(contentLayout);

        // Try CfgUI flow first (library approach)
        CfgUI cfgUI = producer.createCfgUI(content);
        if (cfgUI != null) {
            cfgUIMap.put(producer, cfgUI);
        } else {
            // Legacy flow: build edit info from Cfg
            DS_Cfg cfg = producer.getCfg();
            CfgEditInfo editInfo = null;

            if (cfg != null) {
                editInfo = CfgEditUtils.toEditInfo(cfg);
                editInfoMap.put(producer, editInfo);
            }

            // Create content
            if (producer.hasCustomUI()) {
                producer.createContent(content, editInfo);
            } else if (editInfo != null) {
                CfgEditUtils.createEditors(content, editInfo);
            } else {
                Label noContent = new Label(content, SWT.NONE);
                noContent.setText("No configuration available.");
                GridData gd = new GridData(SWT.LEFT, SWT.TOP, false, false);
                gd.horizontalSpan = 2;
                noContent.setLayoutData(gd);
            }
        }

        scrolled.setContent(content);
        scrolled.setMinSize(content.computeSize(SWT.DEFAULT, SWT.DEFAULT));

        tabItem.setControl(scrolled);
    }

    /**
     * Create content for a single producer (no tab wrapper).
     */
    private void createProducerContent(Composite parent, OptionsDlgTabProducer producer) {
        // Scrollable container
        ScrolledComposite scrolled = new ScrolledComposite(parent, SWT.V_SCROLL | SWT.H_SCROLL);
        scrolled.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        scrolled.setExpandHorizontal(true);
        scrolled.setExpandVertical(true);

        Composite content = new Composite(scrolled, SWT.NONE);
        GridLayout contentLayout = new GridLayout(2, false);
        contentLayout.marginWidth = 10;
        contentLayout.marginHeight = 10;
        content.setLayout(contentLayout);

        // Try CfgUI flow first (library approach)
        CfgUI cfgUI = producer.createCfgUI(content);
        if (cfgUI != null) {
            cfgUIMap.put(producer, cfgUI);
        } else {
            // Legacy flow: build edit info from Cfg
            DS_Cfg cfg = producer.getCfg();
            CfgEditInfo editInfo = null;

            if (cfg != null) {
                editInfo = CfgEditUtils.toEditInfo(cfg);
                editInfoMap.put(producer, editInfo);
            }

            // Create content
            if (producer.hasCustomUI()) {
                producer.createContent(content, editInfo);
            } else if (editInfo != null) {
                CfgEditUtils.createEditors(content, editInfo);
            } else {
                Label noContent = new Label(content, SWT.NONE);
                noContent.setText("No configuration available.");
                GridData gd = new GridData(SWT.LEFT, SWT.TOP, false, false);
                gd.horizontalSpan = 2;
                noContent.setLayoutData(gd);
            }
        }

        scrolled.setContent(content);
        scrolled.setMinSize(content.computeSize(SWT.DEFAULT, SWT.DEFAULT));
    }

    private void handleOk() {
        // CfgUI flow: pass CfgUI back to producer for apply
        for (Map.Entry<OptionsDlgTabProducer, CfgUI> entry : cfgUIMap.entrySet()) {
            OptionsDlgTabProducer producer = entry.getKey();
            CfgUI cfgUI = entry.getValue();
            producer.onApply(cfgUI);
            producer.onConfigUpdated();
            log.debug("Applied CfgUI for tab: {}", producer.getTabName());
        }

        // Legacy flow: apply edits from edit info map
        for (Map.Entry<OptionsDlgTabProducer, CfgEditInfo> entry : editInfoMap.entrySet()) {
            OptionsDlgTabProducer producer = entry.getKey();
            CfgEditInfo editInfo = entry.getValue();
            DS_Cfg cfg = producer.getCfg();

            if (cfg != null && editInfo != null) {
                CfgEditUtils.applyEdits(cfg, editInfo);
                producer.onConfigUpdated();
                log.debug("Applied edits for tab: {}", producer.getTabName());
            }
        }

        // For single producer with custom UI (no editInfo or cfgUI), still call onConfigUpdated
        if (singleProducer != null && !editInfoMap.containsKey(singleProducer) && !cfgUIMap.containsKey(singleProducer)) {
            singleProducer.onConfigUpdated();
            log.debug("Applied edits for: {}", singleProducer.getTabName());
        }

        okPressed = true;
        dialogShell.dispose();
    }
    
    private void handleCancel() {
        okPressed = false;
        dialogShell.dispose();
    }
    
    private void centerOnScreen(Shell dialog, Monitor monitor) {
        Rectangle screenArea = monitor.getClientArea();
        Point dialogSize = dialog.getSize();

        int x = screenArea.x + (screenArea.width - dialogSize.x) / 2;
        int y = screenArea.y + (screenArea.height - dialogSize.y) / 2;

        dialog.setLocation(x, y);
    }
}
