package com.sodol.japp.dsml.properties_ui;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.dsml.core.BlockWithOwnHeight;
import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.HardPar;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextBlock;
import com.sodol.japp.dsml.extended.Heading;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.eclipse.swt.graphics.Font;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Singleton frame showing properties of all blocks in the selection's ancestor chain.
 * Each block gets its own panel, stacked vertically with root (Document) at top.
 */
public class DsmlPropertiesFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    @FunctionalInterface
    private interface PanelFactory {
        BlockPropertiesPanel create(Composite parent, BlockWithOwnHeight block, Font headerFont, Runnable onPropertyChanged);
    }

    private static final List<Map.Entry<Class<? extends BlockWithOwnHeight>, PanelFactory>> PANEL_REGISTRY = new ArrayList<>();

    static {
        registerPanel(DsmlGenericDocument.class, (p, b, f, c) -> new DsmlDocumentPropertiesPanel(p, (DsmlGenericDocument) b, f, c));
        registerPanel(Heading.class, (p, b, f, c) -> new HeadingPropertiesPanel(p, (Heading) b, f, c));
        registerPanel(HardPar.class, (p, b, f, c) -> new HardParPropertiesPanel(p, (HardPar) b, f, c));
        registerPanel(SoftPar.class, (p, b, f, c) -> new SoftParPropertiesPanel(p, (SoftPar) b, f, c));
        registerPanel(StructuralBlock.class, (p, b, f, c) -> new StructuralBlockPropertiesPanel(p, (StructuralBlock) b, f, c));
        registerPanel(BlockWithOwnHeight.class, BlockPropertiesPanel::new);

        sortRegistryBySpecificity();
    }

    private static void registerPanel(Class<? extends BlockWithOwnHeight> blockClass, PanelFactory factory) {
        PANEL_REGISTRY.add(Map.entry(blockClass, factory));
    }

    private static void sortRegistryBySpecificity() {
        PANEL_REGISTRY.sort((a, b) -> {
            Class<?> classA = a.getKey();
            Class<?> classB = b.getKey();
            if (classA.isAssignableFrom(classB)) return 1;  // B is more specific
            if (classB.isAssignableFrom(classA)) return -1; // A is more specific
            return 0;
        });
    }

    private ScrolledComposite scrolledComposite;
    private Composite panelContainer;
    private Label emptyLabel;
    private Font headerFont;

    private final List<BlockPropertiesPanel> panels = new ArrayList<>();
    private Runnable onPropertyChanged;

    public DsmlPropertiesFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public void createContent() {
        setLayout(new FillLayout());

        scrolledComposite = new ScrolledComposite(this, SWT.V_SCROLL);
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
     * Walks the ancestor chain and creates a panel for each block.
     * Panels are ordered root-first (Document at top).
     *
     * @param focusedSoftPar the focused SoftPar
     * @param onPropertyChanged callback invoked when a property is changed in any panel
     */
    public void updateFor(SoftPar focusedSoftPar, Runnable onPropertyChanged) {
        this.onPropertyChanged = onPropertyChanged;

        if (focusedSoftPar == null) {
            clear();
            return;
        }

        // Build ancestor chain
        List<BlockWithOwnHeight> ancestors = new ArrayList<>();
        TextBlock current = focusedSoftPar;
        while (current != null) {
            if (current instanceof BlockWithOwnHeight bwh) {
                ancestors.add(bwh);
            }
            current = current.getParent();
        }

        // Reverse to get root-first order
        Collections.reverse(ancestors);

        // Clear existing panels
        disposePanels();

        // Hide empty label if showing
        if (emptyLabel != null && !emptyLabel.isDisposed()) {
            emptyLabel.dispose();
            emptyLabel = null;
        }

        // Create panels for each ancestor
        for (BlockWithOwnHeight block : ancestors) {
            BlockPropertiesPanel panel = createPanelFor(block);
            panel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            panels.add(panel);
        }

        // Update scrolled composite
        panelContainer.layout(true, true);
        scrolledComposite.setMinSize(panelContainer.computeSize(SWT.DEFAULT, SWT.DEFAULT));

        log.trace("Updated properties for {} blocks", ancestors.size());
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
     * Uses registry lookup with automatic subclass-first ordering.
     */
    private BlockPropertiesPanel createPanelFor(BlockWithOwnHeight block) {
        for (var entry : PANEL_REGISTRY) {
            if (entry.getKey().isAssignableFrom(block.getClass())) {
                return entry.getValue().create(panelContainer, block, headerFont, onPropertyChanged);
            }
        }
        return new BlockPropertiesPanel(panelContainer, block, headerFont, onPropertyChanged);
    }
}
