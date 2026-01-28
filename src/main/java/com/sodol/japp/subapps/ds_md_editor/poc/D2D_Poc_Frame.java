package com.sodol.japp.subapps.ds_md_editor.poc;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.DS_Canvas2;
import com.sodol.japp.ui.LogicalFontData;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * POC frame for comparing GDI and D2D rendering side-by-side.
 *
 * <p>Tab 1 (Comparison): Shows two canvases with identical content - one using GDI, one using D2D.
 * The "Switch Engine" button swaps which side uses which engine to verify
 * that rendering is identical regardless of position.</p>
 *
 * <p>Tab 2 (Font Magnifier): Shows pixel-level comparison of three rendering backends:
 * DS_Canvas (SWT/GDI), DS_Canvas2+GDI, DS_Canvas2+D2D. Each control displays
 * text, magnified pixel grid, and metrics in three regions.</p>
 */
public class D2D_Poc_Frame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String[] LABELS = {
            "DS_Canvas (SWT/GDI)",
            "DS_Canvas2 + GDI",
            "DS_Canvas2 + D2D"
    };

    // Tab folder
    private TabFolder tabFolder;

    // Tab 2: Font Magnifier controls
    private Combo fontCombo;
    private Spinner sizeSpinner;
    private Text sampleTextInput;
    private Combo magnificationCombo;

    // Magnifier controls array (all implement IMagnifierControl)
    private IMagnifierControl[] magnifierControls;

    // Shared state
    private LogicalFontData currentFontData = new LogicalFontData("Segoe UI", 12);

    public D2D_Poc_Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "GDI vs D2D Comparison";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        log.info("Creating GDI vs D2D comparison frame with tabs");

        GridLayout mainLayout = new GridLayout(1, false);
        mainLayout.marginWidth = 0;
        mainLayout.marginHeight = 0;
        setLayout(mainLayout);

        // Create tab folder
        tabFolder = new TabFolder(this, SWT.TOP);
        tabFolder.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Tab 1: Comparison
        new ComparisonTab(tabFolder);

        // Tab 2: Font Magnifier
        createMagnifierTab();

        // Tab 3: Rect Test
        createRectTestTab();

        // Select Font Magnifier tab by default
        tabFolder.setSelection(1);

        log.info("GDI vs D2D comparison frame created with {} tabs", tabFolder.getItemCount());
    }

    // =========================================================================
    // Tab 2: Font Magnifier
    // =========================================================================

    private void createMagnifierTab() {
        TabItem tabItem = new TabItem(tabFolder, SWT.NONE);
        tabItem.setText("Font Magnifier");

        Composite container = new Composite(tabFolder, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 4;
        layout.marginHeight = 4;
        layout.verticalSpacing = 8;
        container.setLayout(layout);

        // Controls row
        createMagnifierControls(container);

        // Labels row
        Composite labelRow = new Composite(container, SWT.NONE);
        labelRow.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        labelRow.setLayout(createThreeColumnLayout());

        for (String labelText : LABELS) {
            Label label = new Label(labelRow, SWT.CENTER);
            label.setText(labelText);
            label.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        }

        // Magnifier controls row (self-contained: text + grid + metrics)
        Composite controlsRow = new Composite(container, SWT.NONE);
        controlsRow.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        controlsRow.setLayout(createThreeColumnLayout());

        magnifierControls = new IMagnifierControl[3];

        // Control 0: DS_Canvas (SWT/GDI)
        MagnifierControlA controlA = new MagnifierControlA(controlsRow, SWT.BORDER, 0, currentFontData);
        controlA.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        magnifierControls[0] = controlA;

        // Control 1: DS_Canvas2 + GDI
        MagnifierControlB controlB_GDI = new MagnifierControlB(controlsRow, SWT.BORDER, 1, currentFontData);
        controlB_GDI.setBackend(DS_Canvas2.Backend.GDI);
        controlB_GDI.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        magnifierControls[1] = controlB_GDI;

        // Control 2: DS_Canvas2 + D2D
        MagnifierControlB controlB_D2D = new MagnifierControlB(controlsRow, SWT.BORDER, 2, currentFontData);
        controlB_D2D.setBackend(DS_Canvas2.Backend.D2D);
        controlB_D2D.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        magnifierControls[2] = controlB_D2D;

        tabItem.setControl(container);
    }

    private GridLayout createThreeColumnLayout() {
        GridLayout layout = new GridLayout(3, true);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        return layout;
    }

    private void createMagnifierControls(Composite parent) {
        Composite controls = new Composite(parent, SWT.NONE);
        controls.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        GridLayout layout = new GridLayout(11, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        controls.setLayout(layout);

        // Font
        new Label(controls, SWT.NONE).setText("Font:");
        fontCombo = new Combo(controls, SWT.READ_ONLY);
        fontCombo.setItems("Segoe UI", "Consolas", "Arial", "Tahoma", "Courier New", "Times New Roman");
        fontCombo.select(0);
        fontCombo.addListener(SWT.Selection, e -> updateFontData());

        // Size
        new Label(controls, SWT.NONE).setText("Size:");
        sizeSpinner = new Spinner(controls, SWT.BORDER);
        sizeSpinner.setMinimum(8);
        sizeSpinner.setMaximum(72);
        sizeSpinner.setSelection(12);
        sizeSpinner.addListener(SWT.Selection, e -> updateFontData());

        // Text
        new Label(controls, SWT.NONE).setText("Text:");
        sampleTextInput = new Text(controls, SWT.BORDER);
        sampleTextInput.setText("Ag");
        GridData textGd = new GridData(SWT.FILL, SWT.CENTER, false, false);
        textGd.widthHint = 100;
        sampleTextInput.setLayoutData(textGd);

        // Magnification
        new Label(controls, SWT.NONE).setText("Mag:");
        magnificationCombo = new Combo(controls, SWT.READ_ONLY);
        magnificationCombo.setItems("1x", "2x", "4x", "8x", "12x", "16x", "20x", "24x", "32x");
        magnificationCombo.select(3);  // 8x
        magnificationCombo.addListener(SWT.Selection, e -> updateMagnification());

        // Draw button
        Button drawButton = new Button(controls, SWT.PUSH);
        drawButton.setText("Draw");
        drawButton.setToolTipText("Redraw text in all controls");
        drawButton.addListener(SWT.Selection, e -> performDraw());

        // Magnify button
        Button magnifyButton = new Button(controls, SWT.PUSH);
        magnifyButton.setText("Magnify");
        magnifyButton.setToolTipText("Capture and magnify text from all controls");
        magnifyButton.addListener(SWT.Selection, e -> performMagnify());
    }

    private void updateFontData() {
        String fontName = fontCombo.getText();
        int fontSize = sizeSpinner.getSelection();
        currentFontData = new LogicalFontData(fontName, fontSize);

        for (IMagnifierControl ctrl : magnifierControls) {
            ctrl.setFontData(currentFontData);
        }
    }

    private void updateMagnification() {
        String sel = magnificationCombo.getText();
        int mag = Integer.parseInt(sel.replace("x", ""));
        for (IMagnifierControl ctrl : magnifierControls) {
            ctrl.setMagnification(mag);
        }
    }

    private void performDraw() {
        String text = sampleTextInput.getText();
        if (text.isEmpty()) {
            text = "Ag";
            sampleTextInput.setText(text);
        }

        for (IMagnifierControl ctrl : magnifierControls) {
            ctrl.setText(text);
            ctrl.drawText();
        }
        log.info("Drew text '{}' on all magnifier controls", text);
    }

    private void performMagnify() {
        String text = sampleTextInput.getText();
        if (text.isEmpty()) {
            text = "Ag";
            sampleTextInput.setText(text);
        }

        for (IMagnifierControl ctrl : magnifierControls) {
            ctrl.setText(text);
            ctrl.magnify();
        }
        log.info("Magnified text '{}' on all magnifier controls", text);
    }

    @Override
    public void dispose() {
        log.info("Disposing GDI vs D2D comparison frame");
        super.dispose();
    }

    // =========================================================================
    // Tab 3: Rect Test
    // =========================================================================

    private void createRectTestTab() {
        TabItem tabItem = new TabItem(tabFolder, SWT.NONE);
        tabItem.setText("Rect Test");

        Composite container = new Composite(tabFolder, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 4;
        layout.marginHeight = 4;
        layout.verticalSpacing = 4;
        container.setLayout(layout);

        // Labels row
        Composite labelRow = new Composite(container, SWT.NONE);
        labelRow.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        GridLayout labelLayout = new GridLayout(2, true);
        labelLayout.marginWidth = 0;
        labelLayout.marginHeight = 0;
        labelRow.setLayout(labelLayout);

        Label gdiLabel = new Label(labelRow, SWT.CENTER);
        gdiLabel.setText("GDI");
        gdiLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label d2dLabel = new Label(labelRow, SWT.CENTER);
        d2dLabel.setText("D2D");
        d2dLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Canvas row
        Composite canvasRow = new Composite(container, SWT.NONE);
        canvasRow.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        GridLayout canvasLayout = new GridLayout(2, true);
        canvasLayout.marginWidth = 0;
        canvasLayout.marginHeight = 0;
        canvasLayout.horizontalSpacing = 4;
        canvasRow.setLayout(canvasLayout);

        RectTestCanvas gdiCanvas = new RectTestCanvas(canvasRow, SWT.BORDER);
        gdiCanvas.setBackend(DS_Canvas2.Backend.GDI);
        gdiCanvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        RectTestCanvas d2dCanvas = new RectTestCanvas(canvasRow, SWT.BORDER);
        d2dCanvas.setBackend(DS_Canvas2.Backend.D2D);
        d2dCanvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        tabItem.setControl(container);
    }
}

// =============================================================================
// Rect Test Canvas
// =============================================================================

class RectTestCanvas extends DS_Canvas2 {

    RectTestCanvas(Composite parent, int style) {
        super(parent, style, new LogicalFontData("Segoe UI", 12));
    }

    @Override
    protected void paint() {
        setBackgroundColor(240, 240, 240);
        fillBackground();

        setFillColor(100, 100, 255);
        fillRect(20, 20, 100, 60);
    }
}
