package com.sodol.dscw;

import java.nio.file.Path;

/**
 * Interface for components that want to receive file selection notifications.
 *
 * Used by FrameManager to broadcast file selections from FileBrowser2
 * to interested frames like QuickViewFrame.
 */
public interface FileSelectionListener {

    /**
     * Called when a file is selected in FileBrowser2.
     *
     * @param path Path to the selected file, or null if selection cleared
     */
    void onFileSelectionChanged(Path path);
}
