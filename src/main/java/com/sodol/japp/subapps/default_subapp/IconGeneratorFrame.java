package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Singleton frame for generating app icons.
 * Creates text-based icons with configurable colors.
 * Outputs multi-resolution ICO files for Windows.
 */
public class IconGeneratorFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Standard Windows ICO sizes
    private static final int[] ICO_SIZES = {256, 64, 48, 32, 24, 16};

    private IconGeneratorFrameSettings settings;

    // UI controls
    private Text textInput;
    private Text bgColorText;
    private Text fgColorText;
    private Label bgColorSwatch;
    private Label fgColorSwatch;
    private Label fontLabel;
    private Spinner fontSizeSpinner;
    private Composite previewContainer;
    private Label[] previewLabels;
    private Image[] previewImages;

    // Current colors (as hex strings)
    private String bgColor = "#4A90D9";
    private String fgColor = "#FFFFFF";

    // Current font settings
    private String fontFamily = "Arial";
    private int fontStyle = Font.BOLD;
    private int fontSizePercent = 67;  // Percentage of icon size

    // Track swatch colors for disposal
    private Color bgSwatchColor;
    private Color fgSwatchColor;

    public IconGeneratorFrame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "Icon Generator";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        super.onFrameStateChanged(oldState, newState);

        // Became visible (tab selected): generate previews if needed
        boolean becameVisible = (newState == FrameState.ROUTED_FOREGROUND || newState == FrameState.ACTIVE_FOCUS)
                && (oldState == FrameState.STAGING || oldState == FrameState.ROUTED_BACKGROUND);

        if (becameVisible) {
            // First time becoming visible - generate previews if not already done
            if (previewImages[0] == null) {
                updatePreviews();
            }
        }
    }

    @Override
    public void saveInnerUISettings() {
/*
        settings.setBgColor(bgColor);
        settings.setFgColor(fgColor);
        settings.setFontFamily(fontFamily);
        settings.setFontStyle(fontStyle);
        settings.setFontSizePercent(fontSizePercent);
        AppSettings2.save(settings);
*/
    }

    @Override
    public void createContent() {
        settings = new IconGeneratorFrameSettings();

        // Initialize state from settings
        bgColor = settings.getBgColor();
        fgColor = settings.getFgColor();
        fontFamily = settings.getFontFamily();
        fontStyle = settings.getFontStyle();
        fontSizePercent = settings.getFontSizePercent();

        setLayout(new GridLayout(1, false));

        createInputSection();
        createPreviewSection();
        createOutputSection();

        // Previews are deferred until frame becomes visible (onFrameStateChanged)

        // Dispose resources on frame dispose
        addDisposeListener(e -> {
            disposePreviewImages();
            if (bgSwatchColor != null && !bgSwatchColor.isDisposed()) bgSwatchColor.dispose();
            if (fgSwatchColor != null && !fgSwatchColor.isDisposed()) fgSwatchColor.dispose();
        });
    }

    private void createInputSection() {
        Composite inputSection = new Composite(this, SWT.NONE);
        inputSection.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        inputSection.setLayout(new GridLayout(8, false));

        // Text label and input (multi-line)
        Label textLabel = new Label(inputSection, SWT.NONE);
        textLabel.setText("Text:");
        textLabel.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));

        textInput = new Text(inputSection, SWT.BORDER | SWT.MULTI);
        textInput.setText("HR");
        GridData textData = new GridData(SWT.FILL, SWT.FILL, false, false);
        textData.widthHint = 60;
        textData.heightHint = 40;
        textInput.setLayoutData(textData);
        textInput.addModifyListener(e -> updatePreviews());

        // Font button, label, and size spinner
        Composite fontComposite = new Composite(inputSection, SWT.NONE);
        fontComposite.setLayout(new GridLayout(5, false));

        Button fontButton = new Button(fontComposite, SWT.PUSH);
        fontButton.setText("Font...");
        fontButton.addListener(SWT.Selection, e -> pickFont());

        Button browseFontsButton = new Button(fontComposite, SWT.PUSH);
        browseFontsButton.setText("Browse...");
        browseFontsButton.addListener(SWT.Selection, e -> openFontBrowser());

        fontLabel = new Label(fontComposite, SWT.NONE);
        fontLabel.setText(fontFamily);

        Label sizeLabel = new Label(fontComposite, SWT.NONE);
        sizeLabel.setText("Size %:");

        fontSizeSpinner = new Spinner(fontComposite, SWT.BORDER);
        fontSizeSpinner.setMinimum(20);
        fontSizeSpinner.setMaximum(100);
        fontSizeSpinner.setIncrement(5);
        fontSizeSpinner.setSelection(fontSizePercent);
        fontSizeSpinner.addModifyListener(e -> {
            fontSizePercent = fontSizeSpinner.getSelection();
            updatePreviews();
        });

        // Background color
        Label bgLabel = new Label(inputSection, SWT.NONE);
        bgLabel.setText("BG:");

        Composite bgComposite = new Composite(inputSection, SWT.NONE);
        bgComposite.setLayout(new GridLayout(2, false));

        bgColorSwatch = new Label(bgComposite, SWT.BORDER);
        bgColorSwatch.setLayoutData(new GridData(20, 20));
        updateSwatch(bgColorSwatch, bgColor, true);
        bgColorSwatch.addListener(SWT.MouseDown, e -> pickColor(true));

        bgColorText = new Text(bgComposite, SWT.BORDER);
        bgColorText.setText(bgColor);
        GridData bgColorTextData = new GridData(SWT.FILL, SWT.CENTER, false, false);
        bgColorTextData.widthHint = 70;
        bgColorText.setLayoutData(bgColorTextData);
        bgColorText.addModifyListener(e -> {
            bgColor = bgColorText.getText();
            updateSwatch(bgColorSwatch, bgColor, true);
            updatePreviews();
        });

        // Foreground color
        Label fgLabel = new Label(inputSection, SWT.NONE);
        fgLabel.setText("FG:");

        Composite fgComposite = new Composite(inputSection, SWT.NONE);
        fgComposite.setLayout(new GridLayout(2, false));

        fgColorSwatch = new Label(fgComposite, SWT.BORDER);
        fgColorSwatch.setLayoutData(new GridData(20, 20));
        updateSwatch(fgColorSwatch, fgColor, false);
        fgColorSwatch.addListener(SWT.MouseDown, e -> pickColor(false));

        fgColorText = new Text(fgComposite, SWT.BORDER);
        fgColorText.setText(fgColor);
        GridData fgColorTextData = new GridData(SWT.FILL, SWT.CENTER, false, false);
        fgColorTextData.widthHint = 70;
        fgColorText.setLayoutData(fgColorTextData);
        fgColorText.addModifyListener(e -> {
            fgColor = fgColorText.getText();
            updateSwatch(fgColorSwatch, fgColor, false);
            updatePreviews();
        });
    }

    private void createPreviewSection() {
        Group previewGroup = new Group(this, SWT.NONE);
        previewGroup.setText("Preview");
        previewGroup.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        previewGroup.setLayout(new GridLayout(1, false));

        previewContainer = new Composite(previewGroup, SWT.NONE);
        previewContainer.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, true));
        previewContainer.setLayout(new GridLayout(ICO_SIZES.length, false));

        previewLabels = new Label[ICO_SIZES.length];
        previewImages = new Image[ICO_SIZES.length];

        for (int i = 0; i < ICO_SIZES.length; i++) {
            int size = ICO_SIZES[i];

            Composite previewItem = new Composite(previewContainer, SWT.NONE);
            previewItem.setLayout(new GridLayout(1, false));

            // Size label
            Label sizeLabel = new Label(previewItem, SWT.CENTER);
            sizeLabel.setText(size + "px");
            sizeLabel.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, false));

            // Preview image
            previewLabels[i] = new Label(previewItem, SWT.BORDER | SWT.CENTER);
            GridData imgData = new GridData(SWT.CENTER, SWT.CENTER, true, false);
            // Display size capped at 64 for large icons
            int displaySize = Math.min(size, 64);
            imgData.widthHint = displaySize + 4;
            imgData.heightHint = displaySize + 4;
            previewLabels[i].setLayoutData(imgData);
        }
    }

    private void createOutputSection() {
        Composite outputSection = new Composite(this, SWT.NONE);
        outputSection.setLayoutData(new GridData(SWT.CENTER, SWT.BOTTOM, true, false));
        outputSection.setLayout(new GridLayout(1, false));

        Button saveButton = new Button(outputSection, SWT.PUSH);
        saveButton.setText("Save ICO As...");
        saveButton.addListener(SWT.Selection, e -> saveIcoAs());
    }

    private void updateSwatch(Label swatch, String hexColor, boolean isBackground) {
        try {
            java.awt.Color awtColor = java.awt.Color.decode(hexColor);
            Color swtColor = new Color(getDisplay(), awtColor.getRed(), awtColor.getGreen(), awtColor.getBlue());

            // Dispose old tracked color
            if (isBackground) {
                if (bgSwatchColor != null && !bgSwatchColor.isDisposed()) {
                    bgSwatchColor.dispose();
                }
                bgSwatchColor = swtColor;
            } else {
                if (fgSwatchColor != null && !fgSwatchColor.isDisposed()) {
                    fgSwatchColor.dispose();
                }
                fgSwatchColor = swtColor;
            }

            swatch.setBackground(swtColor);
        } catch (NumberFormatException e) {
            // Invalid color, ignore
        }
    }

    private void pickColor(boolean isBackground) {
        ColorDialog dialog = new ColorDialog(getShell());
        dialog.setText(isBackground ? "Select Background Color" : "Select Text Color");

        try {
            java.awt.Color current = java.awt.Color.decode(isBackground ? bgColor : fgColor);
            dialog.setRGB(new RGB(current.getRed(), current.getGreen(), current.getBlue()));
        } catch (NumberFormatException e) {
            // Invalid current color, use default
        }

        RGB result = dialog.open();
        if (result != null) {
            String hex = String.format("#%02X%02X%02X", result.red, result.green, result.blue);
            if (isBackground) {
                bgColor = hex;
                bgColorText.setText(hex);
            } else {
                fgColor = hex;
                fgColorText.setText(hex);
            }
        }
    }

    private void pickFont() {
        FontDialog dialog = new FontDialog(getShell());
        dialog.setText("Select Icon Font");

        // Set current font
        int swtStyle = SWT.NORMAL;
        if ((fontStyle & Font.BOLD) != 0) swtStyle |= SWT.BOLD;
        if ((fontStyle & Font.ITALIC) != 0) swtStyle |= SWT.ITALIC;
        dialog.setFontList(new FontData[]{new FontData(fontFamily, 12, swtStyle)});

        FontData result = dialog.open();
        if (result != null) {
            fontFamily = result.getName();
            // Convert SWT style to AWT style
            fontStyle = Font.PLAIN;
            if ((result.getStyle() & SWT.BOLD) != 0) fontStyle |= Font.BOLD;
            if ((result.getStyle() & SWT.ITALIC) != 0) fontStyle |= Font.ITALIC;

            fontLabel.setText(fontFamily);
            updatePreviews();
        }
    }

    private void openFontBrowser() {
        String text = textInput.getText();
        if (text.isEmpty()) {
            showError("Enter text first.");
            return;
        }

        // Find compatible fonts
        java.awt.GraphicsEnvironment ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment();
        String[] allFonts = ge.getAvailableFontFamilyNames();
        java.util.List<String> compatible = new java.util.ArrayList<>();
        for (String name : allFonts) {
            java.awt.Font font = new java.awt.Font(name, java.awt.Font.PLAIN, 12);
            if (font.canDisplayUpTo(text) == -1) {
                compatible.add(name);
            }
        }

        if (compatible.isEmpty()) {
            showError("No fonts support all characters in: " + text);
            return;
        }

        // Create modal dialog
        Shell dialog = new Shell(getShell(), SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        dialog.setText("Fonts supporting: " + (text.length() > 20 ? text.substring(0, 20) + "..." : text));
        dialog.setLayout(new GridLayout(1, false));

        // Create table
        Table table = new Table(dialog, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        TableColumn colName = new TableColumn(table, SWT.NONE);
        colName.setText("Font Name");
        colName.setWidth(200);

        TableColumn colRegular = new TableColumn(table, SWT.NONE);
        colRegular.setText("Regular");
        colRegular.setWidth(150);

        TableColumn colBold = new TableColumn(table, SWT.NONE);
        colBold.setText("Bold");
        colBold.setWidth(150);

        // Track fonts for disposal
        java.util.List<org.eclipse.swt.graphics.Font> fontsToDispose = new java.util.ArrayList<>();

        // Populate table
        for (String fontName : compatible) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(0, fontName);
            item.setText(1, text);
            item.setText(2, text);
            item.setData(fontName);

            // Create SWT fonts for preview columns
            org.eclipse.swt.graphics.Font regularFont = new org.eclipse.swt.graphics.Font(
                getDisplay(), fontName, 12, SWT.NORMAL);
            org.eclipse.swt.graphics.Font boldFont = new org.eclipse.swt.graphics.Font(
                getDisplay(), fontName, 12, SWT.BOLD);

            item.setFont(1, regularFont);
            item.setFont(2, boldFont);

            fontsToDispose.add(regularFont);
            fontsToDispose.add(boldFont);
        }

        // Double-click to select
        table.addListener(SWT.MouseDoubleClick, e -> {
            TableItem[] selection = table.getSelection();
            if (selection.length > 0) {
                String selectedFont = (String) selection[0].getData();
                fontFamily = selectedFont;
                fontStyle = Font.PLAIN;
                fontLabel.setText(fontFamily);
                updatePreviews();
                dialog.close();
            }
        });

        // Escape to cancel
        dialog.addListener(SWT.Traverse, e -> {
            if (e.detail == SWT.TRAVERSE_ESCAPE) {
                dialog.close();
            }
        });

        // Dispose fonts on dialog close
        dialog.addDisposeListener(e -> {
            for (org.eclipse.swt.graphics.Font f : fontsToDispose) {
                if (!f.isDisposed()) f.dispose();
            }
        });

        // Size and position
        dialog.setSize(550, 400);
        dialog.setLocation(
            getShell().getLocation().x + 50,
            getShell().getLocation().y + 50
        );

        dialog.open();

        // Modal event loop
        Display display = getDisplay();
        while (!dialog.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
    }

    private void updatePreviews() {
        if (previewLabels == null || isDisposed()) return;

        String text = textInput != null ? textInput.getText() : "HR";
        if (text.isEmpty()) text = "?";

        disposePreviewImages();

        for (int i = 0; i < ICO_SIZES.length; i++) {
            int size = ICO_SIZES[i];
            try {
                BufferedImage awtImage = generateIconImage(text, size, bgColor, fgColor);

                // Scale for display (cap at 64px)
                int displaySize = Math.min(size, 64);
                if (displaySize != size) {
                    awtImage = scaleImage(awtImage, displaySize);
                }

                previewImages[i] = convertToSwtImage(awtImage);
                previewLabels[i].setImage(previewImages[i]);
            } catch (Exception e) {
                log.debug("Preview update failed for size {}: {}", size, e.getMessage());
            }
        }
    }

    private void disposePreviewImages() {
        if (previewImages == null) return;
        for (int i = 0; i < previewImages.length; i++) {
            if (previewImages[i] != null && !previewImages[i].isDisposed()) {
                previewImages[i].dispose();
                previewImages[i] = null;
            }
        }
    }

    private BufferedImage generateIconImage(String text, int size, String bgHex, String fgHex) {
        java.awt.Color bg = java.awt.Color.decode(bgHex);
        java.awt.Color fg = java.awt.Color.decode(fgHex);

        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();

        // Enable antialiasing
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        // Fill background
        g.setColor(bg);
        g.fillRect(0, 0, size, size);

        // Split text into lines
        String[] lines = text.split("\n");
        int lineCount = lines.length;

        // Calculate font size based on percentage setting and line count
        int baseFontSize = size * fontSizePercent / 100;
        int fontSize = baseFontSize / Math.max(1, lineCount);
        Font font = new Font(fontFamily, fontStyle, fontSize);
        g.setFont(font);

        // Measure widest line and adjust font if needed
        FontMetrics fm = g.getFontMetrics();
        int maxWidth = 0;
        for (String line : lines) {
            maxWidth = Math.max(maxWidth, fm.stringWidth(line));
        }
        if (maxWidth > size * 0.9) {
            fontSize = (int) (fontSize * (size * 0.9 / maxWidth));
            font = new Font(fontFamily, fontStyle, fontSize);
            g.setFont(font);
            fm = g.getFontMetrics();
        }

        // Calculate total text block height
        int lineHeight = fm.getHeight();
        int totalHeight = lineHeight * lineCount;
        int startY = (size - totalHeight) / 2 + fm.getAscent();

        // Draw each line centered
        g.setColor(fg);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int x = (size - fm.stringWidth(line)) / 2;
            int y = startY + (i * lineHeight);
            g.drawString(line, x, y);
        }

        g.dispose();
        return image;
    }

    private BufferedImage scaleImage(BufferedImage source, int targetSize) {
        BufferedImage result = new BufferedImage(targetSize, targetSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(source, 0, 0, targetSize, targetSize, null);
        g.dispose();
        return result;
    }

    private Image convertToSwtImage(BufferedImage awtImage) {
        int width = awtImage.getWidth();
        int height = awtImage.getHeight();

        ImageData imageData = new ImageData(width, height, 32, new PaletteData(0xFF0000, 0x00FF00, 0x0000FF));
        imageData.alphaData = new byte[width * height];

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = awtImage.getRGB(x, y);
                int alpha = (argb >> 24) & 0xFF;
                int red = (argb >> 16) & 0xFF;
                int green = (argb >> 8) & 0xFF;
                int blue = argb & 0xFF;

                imageData.setPixel(x, y, (red << 16) | (green << 8) | blue);
                imageData.alphaData[y * width + x] = (byte) alpha;
            }
        }

        return new Image(getDisplay(), imageData);
    }

    private void saveIcoAs() {
        String text = textInput.getText();
        if (text.isEmpty()) {
            showError("Please enter icon text.");
            return;
        }

        // Open Save As dialog
        FileDialog dialog = new FileDialog(getShell(), SWT.SAVE);
        dialog.setText("Save Icon As");
        dialog.setFilterExtensions(new String[]{"*.ico"});
        dialog.setFilterNames(new String[]{"ICO Files (*.ico)"});

        // Default directory and filename
        Path wd = this.getApp().getWorkingDirectory();
        Path defaultDir = wd.resolve("data/icons");
        dialog.setFilterPath(defaultDir.toString());
        // Sanitize filename: replace newlines with underscore, remove other invalid chars
        String safeFilename = text.toLowerCase().replace("\n", "_").replaceAll("[^a-z0-9_-]", "");
        if (safeFilename.isEmpty()) safeFilename = "icon";
        dialog.setFileName(safeFilename + ".ico");
        dialog.setOverwrite(true);

        String result = dialog.open();
        if (result == null) {
            return;  // User cancelled
        }

        try {
            Path icoPath = Path.of(result);

            // Create parent directories
            Files.createDirectories(icoPath.getParent());

            // Generate and save ICO
            saveMultiResolutionIco(text, bgColor, fgColor, icoPath);

            log.info("Saved icon: {}", icoPath);
            showInfo("Icon saved: " + icoPath.getFileName());

        } catch (Exception e) {
            log.error("Failed to save icon: {}", e.getMessage(), e);
            showError("Failed to save icon: " + e.getMessage());
        }
    }

    private void saveMultiResolutionIco(String text, String bgHex, String fgHex, Path icoPath) throws IOException {
        // Generate images at each size
        byte[][] pngData = new byte[ICO_SIZES.length][];
        for (int i = 0; i < ICO_SIZES.length; i++) {
            BufferedImage image = generateIconImage(text, ICO_SIZES[i], bgHex, fgHex);
            pngData[i] = imageToPngBytes(image);
        }

        // Write ICO file
        writeIcoFile(icoPath, ICO_SIZES, pngData);
    }

    private byte[] imageToPngBytes(BufferedImage image) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", baos);
        return baos.toByteArray();
    }

    private void writeIcoFile(Path file, int[] sizes, byte[][] pngData) throws IOException {
        ByteArrayOutputStream icoData = new ByteArrayOutputStream();
        int count = sizes.length;

        // ICONDIR header (6 bytes)
        writeShortLE(icoData, 0);     // Reserved
        writeShortLE(icoData, 1);     // Type: ICO
        writeShortLE(icoData, count); // Image count

        // Calculate offsets
        int offset = 6 + (count * 16);

        // ICONDIRENTRY for each image (16 bytes each)
        for (int i = 0; i < count; i++) {
            int size = sizes[i];
            icoData.write(size == 256 ? 0 : size);  // Width (0 = 256)
            icoData.write(size == 256 ? 0 : size);  // Height (0 = 256)
            icoData.write(0);                        // Color palette
            icoData.write(0);                        // Reserved
            writeShortLE(icoData, 1);               // Color planes
            writeShortLE(icoData, 32);              // Bits per pixel
            writeIntLE(icoData, pngData[i].length); // Image size
            writeIntLE(icoData, offset);            // Offset
            offset += pngData[i].length;
        }

        // Write PNG data
        for (byte[] data : pngData) {
            icoData.write(data);
        }

        Files.write(file, icoData.toByteArray());
    }

    private void writeShortLE(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
    }

    private void writeIntLE(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 24) & 0xFF);
    }

    private void showError(String message) {
        MessageBox mb = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
        mb.setText("Error");
        mb.setMessage(message);
        mb.open();
    }

    private void showInfo(String message) {
        MessageBox mb = new MessageBox(getShell(), SWT.ICON_INFORMATION | SWT.OK);
        mb.setText("Success");
        mb.setMessage(message);
        mb.open();
    }

    public class IconGeneratorFrameSettings {

        @DS_ORM protected String bgColor = "#4A90D9";
        @DS_ORM protected String fgColor = "#FFFFFF";
        @DS_ORM protected String fontFamily = "Arial";
        @DS_ORM protected int fontStyle = Font.BOLD;
        @DS_ORM protected int fontSizePercent = 67;  // Percentage of icon size (default 67%)
        @DS_ORM
        protected String lastSaveDirectory = "";

        public String getBgColor() { return bgColor; }
        public void setBgColor(String bgColor) { this.bgColor = bgColor; }

        public String getFgColor() { return fgColor; }
        public void setFgColor(String fgColor) { this.fgColor = fgColor; }

        public String getFontFamily() { return fontFamily; }
        public void setFontFamily(String fontFamily) { this.fontFamily = fontFamily; }

        public int getFontStyle() { return fontStyle; }
        public void setFontStyle(int fontStyle) { this.fontStyle = fontStyle; }

        public int getFontSizePercent() { return fontSizePercent; }
        public void setFontSizePercent(int fontSizePercent) { this.fontSizePercent = fontSizePercent; }

        public String getLastSaveDirectory() { return lastSaveDirectory; }
        public void setLastSaveDirectory(String lastSaveDirectory) { this.lastSaveDirectory = lastSaveDirectory; }
    }

}
