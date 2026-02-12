package com.sodol.japp.dsml.properties_ui;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.Global_UI_Utils;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.dsml.core.AncestorChain;
import com.sodol.japp.dsml.core.AncestorChainItem;
import com.sodol.japp.dsml.core.BlockWithOwnHeight;
import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.HardPar;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.extended.Heading;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Singleton frame showing properties of all blocks in the selection's ancestor chain.
 * Each block gets its own panel, stacked vertically with root (Document) at top.
 */
public class DsmlPropertiesFrame extends SingletonFrame implements DS_Cfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Map<Class<?>, Class<? extends BlockPropertiesPanel>> PANEL_REGISTRY = new HashMap<>();

    static {
        PANEL_REGISTRY.put(DsmlGenericDocument.class, DsmlDocumentPropertiesPanel.class);
        PANEL_REGISTRY.put(Heading.class, HeadingPropertiesPanel.class);
        PANEL_REGISTRY.put(HardPar.class, HardParPropertiesPanel.class);
        PANEL_REGISTRY.put(SoftPar.class, SoftParPropertiesPanel.class);
        PANEL_REGISTRY.put(StructuralBlock.class, StructuralBlockPropertiesPanel.class);
    }

    private ScrolledComposite scrolledComposite;
    private Composite panelContainer;
    private Label emptyLabel;
    private Font headerFont;

    // Toolbar
    private Button activeCheckbox;
    @DS_ORM protected boolean active = true;

    // Performance tracking
    private int perfCallCount;
    private long perfTotalNanos;
    private long perfMaxNanos;

    private final List<BlockPropertiesPanel> panels = new ArrayList<>();
    private Runnable onPropertyChanged;
    private SoftPar pendingSoftPar;
    private boolean hasPendingUpdate;

    public DsmlPropertiesFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));

        // Toolbar
        SectionedBar3 toolbar = new SectionedBar3(this, getApp().getShell().getFont().getFontData()[0]);

        activeCheckbox = new Button(toolbar.getSectionLeft().getComposite(), SWT.CHECK);
        activeCheckbox.setText("Active");
        activeCheckbox.setSelection(active);
        activeCheckbox.addListener(SWT.Selection, this::onActiveChanged);

        toolbar.getSectionLeft().addButton("Log perf", "Log accumulated performance stats", this::onLogPerfClick);

        // Scrolled content
        scrolledComposite = new ScrolledComposite(this, SWT.V_SCROLL);
        scrolledComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        scrolledComposite.setExpandHorizontal(true);
        scrolledComposite.setExpandVertical(true);

        panelContainer = new Composite(scrolledComposite, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 4;
        layout.marginHeight = 4;
        layout.verticalSpacing = 4;
        panelContainer.setLayout(layout);

        scrolledComposite.setContent(panelContainer);

        // Create header font (bold version of app font)
        Font appFont = getApp().getShell().getFont();
        headerFont = new Font(getDisplay(), appFont.getFontData()[0].getName(),
                appFont.getFontData()[0].getHeight(), SWT.BOLD);

        // Show empty state initially
        showEmptyState();

        addDisposeListener(e -> {
            if (headerFont != null && !headerFont.isDisposed()) {
                headerFont.dispose();
            }
        });
    }

    @Override
    public String getTitle() {
        return "Properties";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.RIGHT_UPPER;
    }

    /**
     * Updates the panel stack for the given focused SoftPar.
     * If frame is not visible, stores the update for later processing.
     *
     * @param focusedSoftPar    the focused SoftPar
     * @param onPropertyChanged callback invoked when a property is changed in any panel
     */
    public void updateFor(SoftPar focusedSoftPar, Runnable onPropertyChanged) {
        this.onPropertyChanged = onPropertyChanged;
        this.pendingSoftPar = focusedSoftPar;

        if (!active) {
            hasPendingUpdate = true;
            return;
        }

        if (!getFrameState().isVisible()) {
            hasPendingUpdate = true;
            return;
        }

        processUpdate();
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.becameVisible() && hasPendingUpdate) {
            hasPendingUpdate = false;
            processUpdate();
        }
    }

    /**
     * Processes the pending update - builds panels for ancestor chain.
     * Reuses existing panels where types match; only layouts when structure changes.
     */
    private void processUpdate() {
        long startNanos = System.nanoTime();

        if (pendingSoftPar == null) {
            clear();
            recordPerfStats(startNanos);
            return;
        }

        boolean layoutNeeded = false;

        // Hide empty label if showing
        if (emptyLabel != null && !emptyLabel.isDisposed()) {
            emptyLabel.dispose();
            emptyLabel = null;
            layoutNeeded = true;
        }

        // Build list of blocks from new chain
        List<BlockWithOwnHeight> newBlocks = new ArrayList<>();
        AncestorChain chain = pendingSoftPar.getAncestorChain();
        for (AncestorChainItem item = chain.getFirst(); item != null; item = item.getNext()) {
            if (item.block instanceof BlockWithOwnHeight bwh) {
                newBlocks.add(bwh);
            }
        }

        // Compare and reuse: walk both lists in parallel
        int reuseCount = 0;
        int minSize = Math.min(panels.size(), newBlocks.size());

        // Reuse panels where types match
        for (int i = 0; i < minSize; i++) {
            BlockPropertiesPanel existingPanel = panels.get(i);
            BlockWithOwnHeight newBlock = newBlocks.get(i);

            if (existingPanel.getBlock().getClass() == newBlock.getClass()) {
                // Same type - reuse panel (updateFor has guarded updates)
                existingPanel.updateFor(newBlock);
                reuseCount++;
            } else {
                // Type mismatch - stop reusing, dispose rest
                break;
            }
        }

        // Dispose panels beyond reuse point
        for (int i = panels.size() - 1; i >= reuseCount; i--) {
            panels.get(i).dispose();
            panels.remove(i);
            layoutNeeded = true;
        }

        // Create new panels for remaining blocks
        for (int i = reuseCount; i < newBlocks.size(); i++) {
            BlockWithOwnHeight block = newBlocks.get(i);
            BlockPropertiesPanel panel = createPanelFor(block);
            panel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            panels.add(panel);
            layoutNeeded = true;
        }

        // Only layout if panels were added or removed
        if (layoutNeeded) {
            panelContainer.layout(true, true);
            scrolledComposite.setMinSize(panelContainer.computeSize(SWT.DEFAULT, SWT.DEFAULT));
        }

        recordPerfStats(startNanos);
    }

    private void recordPerfStats(long startNanos) {
        long elapsedNanos = System.nanoTime() - startNanos;
        perfCallCount++;
        perfTotalNanos += elapsedNanos;
        if (elapsedNanos > perfMaxNanos) {
            perfMaxNanos = elapsedNanos;
        }
    }

    /**
     * Clears all panels and shows empty state.
     */
    public void clear() {
        disposePanels();
        showEmptyState();
    }

    private void disposePanels() {
        for (BlockPropertiesPanel panel : panels) {
            if (!panel.isDisposed()) {
                panel.dispose();
            }
        }
        panels.clear();
    }

    private void showEmptyState() {
        if (emptyLabel != null && !emptyLabel.isDisposed()) {
            return;
        }

        // Clear any existing children
        for (Control child : panelContainer.getChildren()) {
            child.dispose();
        }

        emptyLabel = new Label(panelContainer, SWT.NONE);
        emptyLabel.setText("No selection");
        emptyLabel.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, true));

        panelContainer.layout(true);
        scrolledComposite.setMinSize(panelContainer.computeSize(SWT.DEFAULT, SWT.DEFAULT));
    }

    /**
     * Factory method to create the appropriate panel for a block type.
     * Uses exact class match from registry, falls back to generic BlockPropertiesPanel.
     */
    private BlockPropertiesPanel createPanelFor(BlockWithOwnHeight block) {
        Class<? extends BlockPropertiesPanel> panelClass = PANEL_REGISTRY.get(block.getClass());
        if (panelClass != null) {
            try {
                Constructor<? extends BlockPropertiesPanel> ctor = panelClass.getConstructor(
                        Composite.class, block.getClass(), Font.class, Runnable.class);
                return ctor.newInstance(panelContainer, block, headerFont, onPropertyChanged);
            } catch (Exception e) {
                log.error("Failed to create panel for {}", block.getClass().getSimpleName(), e);
            }
        }
        return new BlockPropertiesPanel(panelContainer, block, headerFont, onPropertyChanged);
    }

    // --- Toolbar handlers ---

    private void onActiveChanged(Event e) {
        active = activeCheckbox.getSelection();
        if (active) {
            if (hasPendingUpdate) {
                hasPendingUpdate = false;
                processUpdate();
            }
        } else {
            clear();
        }
    }

    private void onLogPerfClick() {
        if (perfCallCount == 0) {
            log.info("DsmlPropertiesFrame perf: no updates recorded");
        } else {
            double avgMs = (perfTotalNanos / (double) perfCallCount) / 1_000_000.0;
            double maxMs = perfMaxNanos / 1_000_000.0;
            double totalMs = perfTotalNanos / 1_000_000.0;
            log.info("DsmlPropertiesFrame perf: calls={}, total={}ms, avg={}ms, max={}ms",
                    perfCallCount,
                    String.format("%.2f", totalMs),
                    String.format("%.2f", avgMs),
                    String.format("%.2f", maxMs));
        }
        // Reset
        perfCallCount = 0;
        perfTotalNanos = 0;
        perfMaxNanos = 0;
    }

    // --- Persistence ---

    @Override
    public ObjectNode getPersistenceSuffix() {
        active = activeCheckbox.getSelection();
        return super.getPersistenceSuffix();
    }

    @Override
    public void loadPersistenceSuffix(ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        if (activeCheckbox != null && !activeCheckbox.isDisposed()) {
            activeCheckbox.setSelection(active);
        }
    }
}
