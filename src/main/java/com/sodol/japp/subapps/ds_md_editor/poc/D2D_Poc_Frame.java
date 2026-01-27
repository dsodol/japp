package com.sodol.japp.subapps.ds_md_editor.poc;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import com.sodol.japp.ui.DS_Canvas2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * POC frame demonstrating Direct2D text rendering and backend switching.
 *
 * <p>Shows:</p>
 * <ul>
 *   <li>DirectWrite text rendering via DS_Canvas2</li>
 *   <li>Multiple fonts (normal, bold, italic)</li>
 *   <li>Character position measurement</li>
 *   <li>Runtime font switching</li>
 * </ul>
 */
public class D2D_Poc_Frame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private D2D_TextDemo_Canvas canvas;
    private Label statusLabel;
    private int currentFontIndex = 0;

    public D2D_Poc_Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "D2D Text POC";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        log.info("Creating D2D Text POC frame content");

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 4;
        layout.marginHeight = 4;
        layout.verticalSpacing = 4;
        setLayout(layout);

        // Top bar with controls
        Composite topBar = new Composite(this, SWT.NONE);
        topBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        GridLayout topLayout = new GridLayout(4, false);
        topLayout.marginWidth = 0;
        topLayout.marginHeight = 0;
        topBar.setLayout(topLayout);

        // Status label
        statusLabel = new Label(topBar, SWT.NONE);
        statusLabel.setText("D2D + DirectWrite Text Demo");
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Font switch button
        Button fontButton = new Button(topBar, SWT.PUSH);
        fontButton.setText("Switch Font");
        fontButton.addListener(SWT.Selection, e -> switchFont());

        // Redraw button
        Button redrawButton = new Button(topBar, SWT.PUSH);
        redrawButton.setText("Redraw");
        redrawButton.addListener(SWT.Selection, e -> canvas.redraw());

        // D2D canvas fills the rest
        canvas = new D2D_TextDemo_Canvas(this, SWT.BORDER, new LogicalFontData("Consolas", 14));
        canvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        log.info("D2D Text POC frame content created");
    }

    private void switchFont() {
        currentFontIndex = (currentFontIndex + 1) % 4;

        LogicalFontData fontData = switch (currentFontIndex) {
            case 0 -> new LogicalFontData("Consolas", 14);
            case 1 -> new LogicalFontData("Consolas", 14).setBold(true);
            case 2 -> new LogicalFontData("Segoe UI", 16);
            case 3 -> new LogicalFontData("Segoe UI", 16).setBold(true).setItalic(true);
            default -> new LogicalFontData("Consolas", 14);
        };

        IFontRef fontRef = canvas.getOrCreateFontRef(fontData);
        canvas.setFont(fontRef);
        canvas.setCurrentFontName(fontData.getName() +
                (fontData.isBold() ? " Bold" : "") +
                (fontData.isItalic() ? " Italic" : "") +
                " " + fontData.getSize() + "pt");
        canvas.redraw();

        statusLabel.setText("Font: " + canvas.getCurrentFontName());
        log.info("Switched to font: {}", fontData);
    }

    @Override
    public void dispose() {
        log.info("Disposing D2D Text POC frame");
        super.dispose();
    }
}

/**
 * Demo canvas showing DirectWrite text rendering capabilities.
 */
class D2D_TextDemo_Canvas extends DS_Canvas2 {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private String currentFontName = "Consolas 14pt";
    private int frameCount = 0;

    public D2D_TextDemo_Canvas(Composite parent, int style, LogicalFontData defaultFont) {
        super(parent, style, defaultFont);
    }

    public void setCurrentFontName(String name) {
        this.currentFontName = name;
    }

    public String getCurrentFontName() {
        return currentFontName;
    }

    @Override
    protected void paint(IDrawingSurface surface) {
        frameCount++;

        // Light gray background
        surface.setBackgroundColor(240, 240, 240);
        surface.fillBackground();

        int y = 20;
        int lineHeight = surface.getTextHeight() + 4;

        // Title
        surface.setTextColor(0, 0, 128);
        surface.drawText(20, y, "DirectWrite Text Rendering Demo");
        y += lineHeight + 10;

        // Current font info
        surface.setTextColor(0, 0, 0);
        surface.drawText(20, y, "Current font: " + currentFontName);
        y += lineHeight;

        // Font metrics
        IFontRef font = getCurrentFont();
        String metricsText = String.format("Height: %d, Ascent: %d, Descent: %d",
                font.getHeight(), font.getAscent(), font.getDescent());
        surface.drawText(20, y, metricsText);
        y += lineHeight + 10;

        // Sample text with character positions
        String sampleText = "Hello, DirectWrite!";
        surface.setTextColor(0, 0, 0);
        surface.drawText(20, y, sampleText);

        // Draw character position markers
        int[] positions = font.getCharacterPositions(sampleText);
        surface.setLineColor(255, 0, 0);
        int markerY = y + font.getHeight() + 2;
        for (int i = 0; i < positions.length; i++) {
            int x = 20 + positions[i];
            surface.drawLine(x, markerY, x, markerY + 4);
        }
        y += lineHeight + 15;

        // Width measurement demo
        String widthText = "Width test: MMMMM = " + surface.getTextWidth("MMMMM") + "px, iiiii = " + surface.getTextWidth("iiiii") + "px";
        surface.setTextColor(64, 64, 64);
        surface.drawText(20, y, widthText);
        y += lineHeight + 10;

        // Colored text
        surface.setTextColor(192, 0, 0);
        surface.drawText(20, y, "Red text");
        surface.setTextColor(0, 128, 0);
        surface.drawText(120, y, "Green text");
        surface.setTextColor(0, 0, 192);
        surface.drawText(240, y, "Blue text");
        y += lineHeight + 10;

        // Frame counter
        surface.setTextColor(128, 128, 128);
        surface.drawText(20, y, "Frame: " + frameCount);

        // Draw some shapes to show mixed rendering
        y += lineHeight + 10;
        surface.setFillColor(255, 200, 200);
        surface.fillRect(20, y, 80, 30);
        surface.setFillColor(200, 255, 200);
        surface.fillRect(110, y, 80, 30);
        surface.setFillColor(200, 200, 255);
        surface.fillRect(200, y, 80, 30);

        // Labels on shapes
        surface.setTextColor(0, 0, 0);
        surface.drawText(35, y + 8, "Shape 1");
        surface.drawText(125, y + 8, "Shape 2");
        surface.drawText(215, y + 8, "Shape 3");
    }

    public int getFrameCount() {
        return frameCount;
    }
}
