package com.sodol.win_gui.poc;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.infra.AppLogger;
import com.sodol.win_gui.core.FontData;
import com.sodol.win_gui.core.WinApp;
import com.sodol.win_gui.core.WinWindow;
import com.sodol.win_gui.dialogs.FontDialog;
import com.sodol.win_gui.widgets.Button;
import com.sodol.win_gui.widgets.ComboBox;
import com.sodol.win_gui.widgets.Label;

import ch.qos.logback.classic.Level;

/**
 * Demo application for win_gui framework.
 */
public class WinGuiDemo {

    protected static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    protected static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    public static void main(String[] args) {
        AppLogger.initializeWithConsole(WORKING_DIR, WinGuiDemo.class, Level.DEBUG);

        log.debug("WinGuiDemo starting");

        WinApp app = new WinApp();

        WinWindow window = new WinWindow(app, "Win GUI Demo", 100, 100, 400, 350);

        // Set default font to size 30 (testing DPI awareness)
        window.setFontData(new FontData("Segoe UI", 12));

        // Add a label
        Label label = new Label("Hello, Win32 FFM!", 20, 20, 200, 25);
        window.addControl(label);

        // Add a button that updates the label
        Button button = new Button("Click Me", 20, 60, 100, 30) {
            @Override
            protected void onClick() {
                log.debug("Button clicked!");
                label.setText("Button was clicked!");
            }
        };
        window.addControl(button);

        // Add a combo box
        ComboBox combo = new ComboBox(20, 110, 150, 200) {
            @Override
            protected void onSelectionChanged() {
                int idx = getSelectedIndex();
                log.debug("ComboBox selection: {}", idx);
                label.setText("Selected: " + idx);
            }
        };
        window.addControl(combo);
        combo.addItem("Option 1");
        combo.addItem("Option 2");
        combo.addItem("Option 3");
        combo.setSelectedIndex(0);

        // Add a button to change font
        Button fontButton = new Button("Change Font...", 20, 170, 120, 30) {
            @Override
            protected void onClick() {
                log.debug("Font button clicked");
                FontData currentFont = window.getFontData();
                FontData newFont = FontDialog.show(window, currentFont);
                if (newFont != null) {
                    log.debug("New font selected: {}", newFont);
                    window.setFontData(newFont);
                }
            }
        };
        window.addControl(fontButton);

        window.show();

        log.debug("Entering message loop");
        app.run();

        log.debug("WinGuiDemo finished");
    }
}
