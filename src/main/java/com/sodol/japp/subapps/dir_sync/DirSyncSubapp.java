package com.sodol.japp.subapps.dir_sync;

import com.sodol.japp.core.App;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_No_UI_Gen;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.ToolbarButton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One-way directory sync: each job watches a source tree and copies changes into a destination.
 *
 * <p>The jobs live here rather than on the frame on purpose. A sync is a background service, and
 * a service that stopped because you closed a tab would fail silently at exactly the moment you
 * stopped looking at it. {@link DirSyncFrame} is a control panel over these jobs, and closing it
 * changes nothing about what is running.
 */
public class DirSyncSubapp extends Subapp implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Keyed by job name. Hidden from the generated options UI: jobs are edited in the frame,
    // where the directory pickers and the running state are.
    @DS_ORM(elementClass = DirSyncJobCfg.class)
    @DS_No_UI_Gen
    protected Map<String, DirSyncJobCfg> jobCfgs = new LinkedHashMap<>();

    private final Map<String, DirSyncJob> jobs = new LinkedHashMap<>();

    private DirSyncFrame frame;
    private ToolbarButton toolbarButton;

    public DirSyncSubapp(App app) {
        super(app);
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {
        loadCfg();

        for (DirSyncJobCfg cfg : jobCfgs.values()) {
            jobs.put(cfg.getName(), new DirSyncJob(cfg, this, this::onJobChanged));
        }

        frame = new DirSyncFrame(this);
        toolbarButton = app.getToolbar().getSubappsSection().addButton(
                "Sy", "DirSync", this::showFrame);

        for (DirSyncJob job : jobs.values()) {
            if (job.getCfg().isAutoStart()) {
                job.start();
            }
        }

        log.debug("DirSyncSubapp initialized with {} jobs", jobs.size());
    }

    @Override
    public void stopSubapp() {
        for (DirSyncJob job : jobs.values()) {
            job.stop();
        }
        jobs.clear();

        saveCfg();

        if (frame != null && !frame.isDisposed()) {
            getApp().removeFrame(frame);
            frame = null;
        }
        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            app.getToolbar().requestLayout();
        }

        log.debug("DirSyncSubapp stopped");
    }

    @Override
    public void saveSubapp() {
        saveCfg();
    }

    public void showFrame() {
        if (frame != null) {
            app.showAndActivateFrame(frame);
        }
    }

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "DirSync";
    }

    // =========================================================================
    // Jobs
    // =========================================================================

    public Collection<DirSyncJob> getJobs() {
        return new ArrayList<>(jobs.values());
    }

    public DirSyncJob getJob(String name) {
        return jobs.get(name);
    }

    /**
     * Add a job for a directory pair. The name is derived from the source folder and made unique,
     * because it is the key the job map is stored under.
     *
     * @return the new job, or null if a job for that exact pair already exists
     */
    public DirSyncJob addJob(Path from, Path to) {
        for (DirSyncJob existing : jobs.values()) {
            if (from.equals(existing.getCfg().getFrom()) && to.equals(existing.getCfg().getTo())) {
                log.debug("DirSync job for {} -> {} already exists", from, to);
                return null;
            }
        }

        String name = uniqueName(from);
        DirSyncJobCfg cfg = new DirSyncJobCfg(name, from, to);
        jobCfgs.put(name, cfg);

        DirSyncJob job = new DirSyncJob(cfg, this, this::onJobChanged);
        jobs.put(name, job);
        saveCfg();

        log.info("Added DirSync job '{}': {} -> {}", name, from, to);
        return job;
    }

    /** Stop and forget a job. The destination directory is left exactly as it is. */
    public void removeJob(String name) {
        DirSyncJob job = jobs.remove(name);
        if (job != null) {
            job.stop();
        }
        jobCfgs.remove(name);
        saveCfg();
        log.info("Removed DirSync job '{}'", name);
    }

    /** Persist job settings edited in the frame. */
    public void saveJobs() {
        saveCfg();
    }

    public void startAll() {
        for (DirSyncJob job : jobs.values()) {
            job.start();
        }
    }

    public void stopAll() {
        for (DirSyncJob job : jobs.values()) {
            job.stop();
        }
    }

    private String uniqueName(Path from) {
        Path leaf = from.getFileName();
        String base = leaf == null ? "sync" : leaf.toString();
        if (!jobCfgs.containsKey(base)) {
            return base;
        }
        for (int i = 2; ; i++) {
            String candidate = base + " (" + i + ")";
            if (!jobCfgs.containsKey(candidate)) {
                return candidate;
            }
        }
    }

    /**
     * A job reporting progress, from its own thread. Handing it straight to the frame would touch
     * widgets off the UI thread, so the frame is the one that marshals.
     */
    private void onJobChanged() {
        if (frame != null && !frame.isDisposed()) {
            frame.scheduleRefresh();
        }
    }

    /** Job names in a stable order, for the frame's table. */
    public List<String> getJobNames() {
        return new ArrayList<>(jobs.keySet());
    }
}
