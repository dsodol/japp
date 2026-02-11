package com.sodol.japp.dsml.properties_ui;

import com.sodol.japp.dsml.core.HardPar;
import com.sodol.japp.dsml.core.HorizontalAlignment;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

/**
 * Properties panel for HardPar blocks.
 * Allows setting horizontal alignment (propagates to child SoftPars).
 */
public class HardParPropertiesPanel extends BlockPropertiesPanel {

    private Combo alignmentCombo;

    public HardParPropertiesPanel(Composite parent, HardPar block, Font headerFont, Runnable onPropertyChanged) {
        super(parent, block, headerFont, onPropertyChanged);
    }

    @Override
    protected void createStyleLabels() {
        HardPar hardPar = (HardPar) block;

        // Alignment selector
        new Label(contentArea, SWT.NONE).setText("Align:");
        alignmentCombo = new Combo(contentArea, SWT.DROP_DOWN | SWT.READ_ONLY);
        alignmentCombo.setItems("Left", "Center", "Right");
        alignmentCombo.select(hardPar.getHorizontalAlignment().ordinal());
        alignmentCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        alignmentCombo.addListener(SWT.Selection, e -> {
            HorizontalAlignment newAlign = HorizontalAlignment.values()[alignmentCombo.getSelectionIndex()];
            if (newAlign != hardPar.getHorizontalAlignment()) {
                hardPar.setHorizontalAlignment(newAlign);
                hardPar.getDocument().setContentChanged(true);
                notifyPropertyChanged();
            }
        });

        // Then base style labels
        super.createStyleLabels();
    }

    @Override
    public void refresh() {
        alignmentCombo.select(((HardPar) block).getHorizontalAlignment().ordinal());
        super.refresh();
    }
}
