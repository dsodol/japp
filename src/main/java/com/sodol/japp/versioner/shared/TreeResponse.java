package com.sodol.japp.versioner.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

import java.util.ArrayList;
import java.util.List;

/**
 * Response structure for GET /api/roots/{id}/tree endpoint.
 * Contains all directories and files for a root.
 */
public class TreeResponse implements DS_Cfg {

    @DS_ORM(elementClass = DirEntry.class)
    protected List<DirEntry> dirs = new ArrayList<>();

    @DS_ORM(elementClass = FileInfo.class)
    protected List<FileInfo> files = new ArrayList<>();

    public TreeResponse() {
    }

    public List<DirEntry> getDirs() {
        return dirs;
    }

    public void setDirs(List<DirEntry> dirs) {
        this.dirs = dirs;
    }

    public List<FileInfo> getFiles() {
        return files;
    }

    public void setFiles(List<FileInfo> files) {
        this.files = files;
    }

    @Override
    public String toString() {
        return "TreeResponse{dirs=" + dirs.size() + ", files=" + files.size() + "}";
    }
}
