package com.sodol.japp.dsml.properties_ui;

import com.sodol.japp.dsml.core.SoftPar;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Composite;

/**
 * Properties panel for SoftPar blocks.
 * Currently inherits base behavior; block-specific properties can be added later.
 */
public class SoftParPropertiesPanel extends BlockPropertiesPanel {

    public SoftParPropertiesPanel(Composite parent, SoftPar block, Font headerFont, Runnable onPropertyChanged) {
        super(parent, block, headerFont, onPropertyChanged);
    }
}
