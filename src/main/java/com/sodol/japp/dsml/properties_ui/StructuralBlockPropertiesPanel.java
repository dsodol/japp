package com.sodol.japp.dsml.properties_ui;

import com.sodol.japp.dsml.core.StructuralBlock;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Composite;

/**
 * Properties panel for generic StructuralBlock instances.
 * Used as fallback when no specific panel exists for a structural block type.
 */
public class StructuralBlockPropertiesPanel extends BlockPropertiesPanel {

    public StructuralBlockPropertiesPanel(Composite parent, StructuralBlock block, Font headerFont, Runnable onPropertyChanged) {
        super(parent, block, headerFont, onPropertyChanged);
    }
}
