package com.sodol.dscw.subapps.terminal;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for TerminalFrame (multi-instance).
 *
 * Persists per-instance:
 * - Initial working directory
 */
public class TerminalFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected String initialWorkingDirectory = "";

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

    public String getInitialWorkingDirectory() { return initialWorkingDirectory; }
    public void setInitialWorkingDirectory(String dir) { this.initialWorkingDirectory = dir; }
}
