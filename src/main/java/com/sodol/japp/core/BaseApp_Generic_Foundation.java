package com.sodol.japp.core;

import com.sodol.infra.AppArgs;
import com.sodol.infra.AppLogger;
import com.sodol.japp.core.cfg.AppCfgJson;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;

public class BaseApp_Generic_Foundation implements DS_Cfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected Path workingDirectory;
    protected boolean noDebugApiFlag;
    protected AppArgs appArgs;

    @DS_ORM
    protected String cloudStoragePath = System.getProperty("user.home")+"\\OneDrive\\.japp";

    @DS_ORM
    protected String perMachineStoragePath = System.getProperty("user.home")+"\\.japp";;

    public void initArgsAndLogging(String[] args) {
        this.appArgs = new AppArgs(args);

        // Consume --wd (required)
        String wdValue = appArgs.consumeOption("--wd");
        if (wdValue == null) {
            throw new RuntimeException("--wd <path> is required");
        }
        this.workingDirectory = Path.of(wdValue);

        if (!Files.exists(workingDirectory)) {
            throw new RuntimeException("Working directory does not exist: " + workingDirectory);
        }
        if (!Files.isDirectory(workingDirectory)) {
            throw new RuntimeException("Working directory path is not a directory: " + workingDirectory);
        }

        // Consume --no-debug-api
        noDebugApiFlag = appArgs.consumeSwitch("--no-debug-api");

        AppLogger.initializeBasic(getWorkingDirectory(), this.getClass());

        //this.debugSettings = new DebugSettings(workingDirectory);

        AppCfgJson.init(getWorkingDirectory().resolve("data_runtime"), this.getClass());

    }

    public AppArgs getAppArgs() {
        return appArgs;
    }

    public boolean isNoDebugApiFlag() {
        return noDebugApiFlag;
    }

    public Path getWorkingDirectory() {
        return workingDirectory;
    }

    public String getAppName() {
        return this.getClass().getSimpleName();
    }
}
