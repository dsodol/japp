package com.sodol.japp.dsml.properties_ui;

import com.sodol.japp.dsml.core.HardPar;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Composite;

/**
 * Properties panel for HardPar blocks.
 * Currently inherits base behavior; block-specific properties (alignment) can be added later.
 */
public class HardParPropertiesPanel extends BlockPropertiesPanel {

    public HardParPropertiesPanel(Composite parent, HardPar block, Font headerFont, Runnable onPropertyChanged) {
        super(parent, block, headerFont, onPropertyChanged);
    }
}
