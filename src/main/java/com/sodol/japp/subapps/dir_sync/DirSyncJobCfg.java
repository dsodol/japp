package com.sodol.japp.subapps.dir_sync;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;

import java.nio.file.Path;

/**
 * One configured one-way sync: watch {@code from}, mirror changes into {@code to}.
 *
 * <p>Persisted as part of {@link DirSyncSubapp}'s job map, keyed by name. The job lives on the
 * subapp rather than on the frame so that closing the DirSync tab does not stop the sync.
 *
 * <p>{@code deleteExtraneous} is off by default and deliberately so: copying a file that should
 * not have been copied wastes space, whereas deleting a file that should not have been deleted
 * destroys work. See {@link DirSyncJob} for when deletions are allowed to happen at all.
 */
public class DirSyncJobCfg implements DS_Cfg {

    /** Build output, version control and editor scratch files, which nobody wants mirrored. */
    public static final String DEFAULT_EXCLUDES = ".git;out;target;build;node_modules;*.class;*.tmp;*~;*.swp";

    @DS_ORM @DS_Key protected String name = "";
    @DS_ORM protected Path from;
    @DS_ORM protected Path to;
    @DS_ORM protected boolean autoStart = false;
    @DS_ORM protected boolean deleteExtraneous = false;
    @DS_ORM protected String excludes = DEFAULT_EXCLUDES;

    /** Required by the ORM, which instantiates rows reflectively before loading them. */
    public DirSyncJobCfg() {
    }

    public DirSyncJobCfg(String name, Path from, Path to) {
        this.name = name;
        this.from = from;
        this.to = to;
    }

    public String getName() {
        return name == null ? "" : name;
    }

    public void setName(String name) {
        this.name = name == null ? "" : name;
    }

    public Path getFrom() {
        return from;
    }

    public void setFrom(Path from) {
        this.from = from;
    }

    public Path getTo() {
        return to;
    }

    public void setTo(Path to) {
        this.to = to;
    }

    public boolean isAutoStart() {
        return autoStart;
    }

    public void setAutoStart(boolean autoStart) {
        this.autoStart = autoStart;
    }

    public boolean isDeleteExtraneous() {
        return deleteExtraneous;
    }

    public void setDeleteExtraneous(boolean deleteExtraneous) {
        this.deleteExtraneous = deleteExtraneous;
    }

    public String getExcludes() {
        return excludes == null ? "" : excludes;
    }

    public void setExcludes(String excludes) {
        this.excludes = excludes == null ? "" : excludes;
    }

    @Override
    public String toString() {
        return getName() + ": " + from + " -> " + to;
    }
}
