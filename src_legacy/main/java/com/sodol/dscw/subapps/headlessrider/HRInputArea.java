package com.sodol.dscw.subapps.headlessrider;

import com.sodol.dscw.App;
import com.sodol.dscw.shared.ChatInputArea;
import org.eclipse.swt.widgets.Composite;

/**
 * HeadlessRider input area extending ChatInputArea.
 * Uses the same 4 buttons (Send, History, Blurb, Excavate/Export).
 * The Excavate button is repurposed as Export by HeadlessRiderFrame.
 */
public class HRInputArea extends ChatInputArea {

    public HRInputArea(Composite parent, int style, App app) {
        super(parent, style, app);
    }
}
