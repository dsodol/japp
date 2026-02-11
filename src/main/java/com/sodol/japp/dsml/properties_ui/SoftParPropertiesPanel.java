package com.sodol.japp.dsml.properties_ui;

import com.sodol.japp.dsml.core.HorizontalAlignment;
import com.sodol.japp.dsml.core.SoftPar;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

/**
 * Properties panel for SoftPar blocks.
 * Allows setting horizontal alignment.
 */
public class SoftParPropertiesPanel extends BlockPropertiesPanel {

    private Combo alignmentCombo;

    public SoftParPropertiesPanel(Composite parent, SoftPar block, Font headerFont, Runnable onPropertyChanged) {
        super(parent, block, headerFont, onPropertyChanged);
    }

    @Override
    protected void createStyleLabels() {
        SoftPar softPar = (SoftPar) block;

        // Alignment selector
        new Label(contentArea, SWT.NONE).setText("Align:");
        alignmentCombo = new Combo(contentArea, SWT.DROP_DOWN | SWT.READ_ONLY);
        alignmentCombo.setItems("Left", "Center", "Right");
        alignmentCombo.select(softPar.getHorizontalAlignment().ordinal());
        alignmentCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        alignmentCombo.addListener(SWT.Selection, e -> {
            HorizontalAlignment newAlign = HorizontalAlignment.values()[alignmentCombo.getSelectionIndex()];
            if (newAlign != softPar.getHorizontalAlignment()) {
                softPar.setHorizontalAlignment(newAlign);
                softPar.getDocument().setContentChanged(true);
                notifyPropertyChanged();
            }
        });

        // Then base style labels
        super.createStyleLabels();
    }

    @Override
    public void refresh() {
        alignmentCombo.select(((SoftPar) block).getHorizontalAlignment().ordinal());
        super.refresh();
    }
}
