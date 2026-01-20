package com.sodol.dscw.subapps.far;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * File operations for FarFrame (F5 copy, F6 move, F8 delete).
 */
public final class FarFileOps {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private FarFileOps() {}

    /**
     * Copy file/directory with confirmation dialog.
     * @return true if copy was performed
     */
    public static boolean copyWithConfirm(Shell shell, File source, File destDir, Runnable onSuccess) {
        if (source == null || destDir == null || source.getName().equals("..")) {
            return false;
        }

        File dest = new File(destDir, source.getName());

        MessageBox confirm = new MessageBox(shell, SWT.ICON_QUESTION | SWT.YES | SWT.NO);
        confirm.setText("Copy");
        confirm.setMessage("Copy '" + source.getName() + "' to '" + destDir.getAbsolutePath() + "'?");
        if (confirm.open() != SWT.YES) {
            return false;
        }

        try {
            if (source.isDirectory()) {
                copyDirectory(source.toPath(), dest.toPath());
            } else {
                Files.copy(source.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            log.info("Copied: {} -> {}", source, dest);
            if (onSuccess != null) onSuccess.run();
            return true;
        } catch (IOException e) {
            log.error("Copy failed: {}", e.getMessage());
            showError(shell, "Copy Failed", "Failed to copy: " + e.getMessage());
            return false;
        }
    }

    /**
     * Move file/directory with confirmation dialog.
     * @return true if move was performed
     */
    public static boolean moveWithConfirm(Shell shell, File source, File destDir, Runnable onSuccess) {
        if (source == null || destDir == null || source.getName().equals("..")) {
            return false;
        }

        File dest = new File(destDir, source.getName());

        MessageBox confirm = new MessageBox(shell, SWT.ICON_QUESTION | SWT.YES | SWT.NO);
        confirm.setText("Move");
        confirm.setMessage("Move '" + source.getName() + "' to '" + destDir.getAbsolutePath() + "'?");
        if (confirm.open() != SWT.YES) {
            return false;
        }

        try {
            Files.move(source.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            log.info("Moved: {} -> {}", source, dest);
            if (onSuccess != null) onSuccess.run();
            return true;
        } catch (IOException e) {
            log.error("Move failed: {}", e.getMessage());
            showError(shell, "Move Failed", "Failed to move: " + e.getMessage());
            return false;
        }
    }

    /**
     * Delete file/directory with confirmation dialog.
     * @return true if delete was performed
     */
    public static boolean deleteWithConfirm(Shell shell, File file, Runnable onSuccess) {
        if (file == null || file.getName().equals("..")) {
            return false;
        }

        MessageBox confirm = new MessageBox(shell, SWT.ICON_WARNING | SWT.YES | SWT.NO);
        confirm.setText("Delete");
        confirm.setMessage("Delete '" + file.getName() + "'?");
        if (confirm.open() != SWT.YES) {
            return false;
        }

        try {
            if (file.isDirectory()) {
                deleteDirectory(file.toPath());
            } else {
                Files.delete(file.toPath());
            }
            log.info("Deleted: {}", file);
            if (onSuccess != null) onSuccess.run();
            return true;
        } catch (IOException e) {
            log.error("Delete failed: {}", e.getMessage());
            showError(shell, "Delete Failed", "Failed to delete: " + e.getMessage());
            return false;
        }
    }

    /**
     * Copy directory recursively.
     */
    public static void copyDirectory(Path source, Path dest) throws IOException {
        Files.walk(source).forEach(s -> {
            try {
                Path d = dest.resolve(source.relativize(s));
                if (Files.isDirectory(s)) {
                    Files.createDirectories(d);
                } else {
                    Files.copy(s, d, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
    }

    /**
     * Delete directory recursively.
     */
    public static void deleteDirectory(Path dir) throws IOException {
        Files.walk(dir)
            .sorted((a, b) -> b.compareTo(a))
            .forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
    }

    /**
     * Show error dialog.
     */
    public static void showError(Shell shell, String title, String message) {
        MessageBox error = new MessageBox(shell, SWT.ICON_ERROR | SWT.OK);
        error.setText(title);
        error.setMessage(message);
        error.open();
    }
}
