package com.sodol.japp.subapps.tinymce_editor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class TinyMceBackup {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final DateTimeFormatter TS =
            DateTimeFormatter.ofPattern("yyyy_MM_dd_HH_mm_ss_SSS");

    private static final String BACKUP_SUBDIR = "data_runtime/japp_tmc_backups";

    private TinyMceBackup() {}

    public static Path write(Path workingDir, Path originalFile, String body) {
        try {
            Path backupDir = workingDir.resolve(BACKUP_SUBDIR);
            Files.createDirectories(backupDir);

            String fileName = originalFile.getFileName().toString();
            int dot = fileName.lastIndexOf('.');
            String base = dot >= 0 ? fileName.substring(0, dot) : fileName;
            String ext = dot >= 0 ? fileName.substring(dot) : "";

            String stamp = LocalDateTime.now().format(TS);
            Path target = backupDir.resolve(base + "." + stamp + ext);

            Files.writeString(target, TinyMceEnvelope.wrap(body));
            log.trace("Backup written: {}", target);
            return target;
        } catch (IOException e) {
            log.error("Backup failed for {}", originalFile, e);
            return null;
        }
    }
}
