package com.sodol.japp.dsml.properties_ui;

import com.sodol.japp.dsml.core.DsmlGenericDocument;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Composite;

/**
 * Properties panel for DsmlGenericDocument (root document).
 * Currently inherits base behavior; document-level properties can be added later.
 */
public class DsmlDocumentPropertiesPanel extends BlockPropertiesPanel {

    public DsmlDocumentPropertiesPanel(Composite parent, DsmlGenericDocument block, Font headerFont, Runnable onPropertyChanged) {
        super(parent, block, headerFont, onPropertyChanged);
    }
}
