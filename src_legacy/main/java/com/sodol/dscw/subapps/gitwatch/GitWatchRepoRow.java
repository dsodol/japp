package com.sodol.dscw.subapps.gitwatch;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_Settings;

import java.nio.file.Path;

/**
 * Row class for GitWatch repo persistence.
 * Represents a single watched repository.
 */
public class GitWatchRepoRow implements DS_Settings {

    @DS_ORM protected String path;
    @DS_ORM protected String name;
    @DS_ORM protected int pollIntervalMs = WatchedRepo.DEFAULT_POLL_INTERVAL_MS;
    @DS_ORM protected int debounceMs = WatchedRepo.DEFAULT_DEBOUNCE_MS;
    @DS_ORM protected boolean paused = false;

    public GitWatchRepoRow() {}

    public GitWatchRepoRow(WatchedRepo repo) {
        this.path = repo.path().toString();
        this.name = repo.name();
        this.pollIntervalMs = repo.pollIntervalMs();
        this.debounceMs = repo.debounceMs();
        this.paused = repo.paused();
    }

    public WatchedRepo toWatchedRepo() {
        return new WatchedRepo(Path.of(path), name, pollIntervalMs, debounceMs, paused);
    }

    public String getPath() { return path; }
    public void setPath(String p) { this.path = p; }

    public String getName() { return name; }
    public void setName(String n) { this.name = n; }

    public int getPollIntervalMs() { return pollIntervalMs; }
    public void setPollIntervalMs(int ms) { this.pollIntervalMs = ms; }

    public int getDebounceMs() { return debounceMs; }
    public void setDebounceMs(int ms) { this.debounceMs = ms; }

    public boolean isPaused() { return paused; }
    public void setPaused(boolean p) { this.paused = p; }
}
