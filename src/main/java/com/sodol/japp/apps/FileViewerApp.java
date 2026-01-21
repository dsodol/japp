package com.sodol.japp.apps;

import com.sodol.japp.core.BaseApp;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.file_viewer.FileViewerSubapp;
import com.sodol.japp.subapps.mayak.MayakSubapp;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.MessageBox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class FileViewerApp extends BaseApp {

    @Override
    protected boolean isSubappAlwaysEnabled(String className) {
        if (className.equalsIgnoreCase(FileViewerSubapp.class.getName())) {
            return true;
        }
        return false;
    }

    @Override
    protected void init(String[] args) {
        super.init(args);

        // Check for file path in remaining args
        List<String> remaining = getAppArgs().getRemaining();
        if (!remaining.isEmpty()) {
            Path path = Path.of(remaining.get(0));
            if (Files.isRegularFile(path)) {
                FileViewerSubapp fileViewerSubapp = (FileViewerSubapp) subapps.get(FileViewerSubapp.class.getName());
                fileViewerSubapp.openFile(path);
            }
        }
    }


    public static void main(String[] args) {
        new FileViewerApp().run(args);
    }

}
