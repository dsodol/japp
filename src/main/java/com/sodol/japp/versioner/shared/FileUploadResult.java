package com.sodol.japp.versioner.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Response structure for file upload operations.
 * Contains both the file record and the created version.
 */
public class FileUploadResult implements DS_Cfg {

    @DS_ORM
    protected FileInfo file;

    @DS_ORM
    protected FileVersion version;

    public FileUploadResult() {
    }

    public FileUploadResult(FileInfo file, FileVersion version) {
        this.file = file;
        this.version = version;
    }

    public FileInfo getFile() {
        return file;
    }

    public void setFile(FileInfo file) {
        this.file = file;
    }

    public FileVersion getVersion() {
        return version;
    }

    public void setVersion(FileVersion version) {
        this.version = version;
    }

    @Override
    public String toString() {
        return "FileUploadResult{file=" + file + ", version=" + version + "}";
    }
}
