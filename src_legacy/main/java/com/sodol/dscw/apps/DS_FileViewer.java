package com.sodol.dscw.apps;

import com.sodol.dscw.BaseApp;
import com.sodol.dscw.subapps.file_viewer.FileViewerSubapp;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.MessageBox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class DS_FileViewer extends BaseApp {

    public static void main(String[] args) {
        new DS_FileViewer().run(args);
    }

    @Override
    protected void initPostUi() {
        super.initPostUi();

        // Check for file path in remaining args
        List<String> remaining = getAppArgs().getRemaining();
        if (!remaining.isEmpty()) {
            Path path = Path.of(remaining.get(0));
            if (Files.isRegularFile(path)) {
                openFileFromArg(path);
            }
        }
    }

    private void openFileFromArg(Path path) {
        FileViewerSubapp subapp = getSubappManager().getSubapp(FileViewerSubapp.class);

        if (subapp != null) {
            subapp.openFile(path);
        } else {
            // Subapp disabled - ask user
            MessageBox mb = new MessageBox(getShell(), SWT.ICON_QUESTION | SWT.YES | SWT.NO);
            mb.setText("Enable File Viewer?");
            mb.setMessage("File Viewer subapp is disabled.\n\nEnable it to open:\n" + path.getFileName());

            if (mb.open() == SWT.YES) {
                getSubappManager().enableSubapp(FileViewerSubapp.class);
                FileViewerSubapp enabled = getSubappManager().getSubapp(FileViewerSubapp.class);
                if (enabled != null) {
                    enabled.openFile(path);
                }
            }
        }
    }
}
