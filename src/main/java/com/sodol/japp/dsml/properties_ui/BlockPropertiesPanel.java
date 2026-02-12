package com.sodol.japp.dsml.properties_ui;

import com.sodol.japp.dsml.core.BlockWithOwnHeight;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingFontStyle;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

/**
 * Base panel for displaying properties of a block in the ancestor chain.
 * Shows block class name and cascading text style.
 * Subclasses can add block-specific properties.
 */
public class BlockPropertiesPanel extends Composite {

    protected BlockWithOwnHeight block;
    protected final Label headerLabel;
    protected final Composite contentArea;
    protected final Runnable onPropertyChanged;

    // Style display labels
    protected Label fontLabel;
    protected Label styleLabel;
    protected Label colorLabel;

    public BlockPropertiesPanel(Composite parent, BlockWithOwnHeight block, Font headerFont, Runnable onPropertyChanged) {
        super(parent, SWT.BORDER);
        this.block = block;
        this.onPropertyChanged = onPropertyChanged;

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 4;
        layout.marginHeight = 4;
        layout.verticalSpacing = 2;
        setLayout(layout);

        // Header with block class name
        headerLabel = new Label(this, SWT.NONE);
        headerLabel.setText(block.getClass().getSimpleName() + " (" + block.getId() + ")");
        headerLabel.setFont(headerFont);
        headerLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Separator
        Label sep = new Label(this, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Content area for style info
        contentArea = new Composite(this, SWT.NONE);
        contentArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
        GridLayout contentLayout = new GridLayout(2, false);
        contentLayout.marginWidth = 0;
        contentLayout.marginHeight = 0;
        contentArea.setLayout(contentLayout);

        createStyleLabels();
        refresh();
    }

    /**
     * Updates this panel to display a different block of the same type.
     * Guarded: only updates controls if values actually changed.
     */
    public void updateFor(BlockWithOwnHeight newBlock) {
        this.block = newBlock;
        String newHeader = newBlock.getClass().getSimpleName() + " (" + newBlock.getId() + ")";
        if (!newHeader.equals(headerLabel.getText())) {
            headerLabel.setText(newHeader);
        }
        refresh();
    }

    protected void createStyleLabels() {
        new Label(contentArea, SWT.NONE).setText("Font:");
        fontLabel = new Label(contentArea, SWT.NONE);
        fontLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        new Label(contentArea, SWT.NONE).setText("Style:");
        styleLabel = new Label(contentArea, SWT.NONE);
        styleLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        new Label(contentArea, SWT.NONE).setText("Color:");
        colorLabel = new Label(contentArea, SWT.NONE);
        colorLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }

    public void refresh() {
        CascadingTextStyle cts = block.getCascadingTextStyle();
        CascadingFontStyle fs = cts.getFontStyle();

        // Font info - guarded
        String fontName = fs.getFontName();
        Integer fontSize = fs.getSize();
        String fontText = (fontName != null ? fontName : "(inherit)") +
                " " + (fontSize != null ? fontSize + "pt" : "(inherit)");
        if (!fontText.equals(fontLabel.getText())) {
            fontLabel.setText(fontText);
        }

        // Style flags - guarded
        StringBuilder styleText = new StringBuilder();
        appendStyleFlag(styleText, "B", fs.getBold());
        appendStyleFlag(styleText, "I", fs.getItalic());
        appendStyleFlag(styleText, "U", fs.getUnderline());
        appendStyleFlag(styleText, "S", fs.getStrike());
        if (styleText.isEmpty()) {
            styleText.append("(none)");
        }
        String styleStr = styleText.toString();
        if (!styleStr.equals(styleLabel.getText())) {
            styleLabel.setText(styleStr);
        }

        // Color - guarded
        String colorText;
        Integer color = cts.getColor();
        if (color != null) {
            int r = color & 0xFF;
            int g = (color >> 8) & 0xFF;
            int b = (color >> 16) & 0xFF;
            colorText = String.format("#%02X%02X%02X", r, g, b);
        } else {
            colorText = "(inherit)";
        }
        if (!colorText.equals(colorLabel.getText())) {
            colorLabel.setText(colorText);
        }
    }

    private void appendStyleFlag(StringBuilder sb, String flag, Boolean value) {
        if (Boolean.TRUE.equals(value)) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append(flag);
        }
    }

    public BlockWithOwnHeight getBlock() {
        return block;
    }

    protected void notifyPropertyChanged() {
        if (onPropertyChanged != null) {
            onPropertyChanged.run();
        }
    }

    @Override
    protected void checkSubclass() {
        // Allow subclassing
    }
}
