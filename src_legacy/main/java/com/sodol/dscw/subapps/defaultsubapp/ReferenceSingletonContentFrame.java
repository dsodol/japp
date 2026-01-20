package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.SingletonFrame;
import com.sodol.dscw.Subapp;
import com.sodol.dscw.FrameId;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.AppSettings2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

/**
 * Reference implementation of a singleton ContentFrame.
 *
 * Use this as a template when creating new single-instance frames.
 *
 * Key characteristics:
 * - getId() returns class name only (single instance)
 * - Uses explicit parent/style constructor
 * - Minimal UI with just a label
 */
public class ReferenceSingletonContentFrame extends SingletonFrame {

    private ReferenceSingletonContentFrameSettings settings;

    public ReferenceSingletonContentFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public FrameId getId() {
        return FrameId.of(DefaultSubapp.class, ReferenceSingletonContentFrame.class, "singleton");
    }

    @Override
    public String getTitle() {
        return "Reference";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public void saveInnerUISettings() {
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = AppSettings2.load(new ReferenceSingletonContentFrameSettings());

        setLayout(new FillLayout());

        Label label = new Label(this, SWT.CENTER);
        label.setText("This is reference frame implementation");
    }
}
