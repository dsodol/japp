package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_MultiRowCollection;
import com.sodol.japp.core.cfg.DS_Rows;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Collection of pinned frames.
 *
 * <p>Stores which frames are pinned and their panel/tab positions
 * for restoration on app restart.
 */
public class PinnedFramesCfg implements DS_MultiRowCollection {

    @DS_Rows(PinnedFrameRowCfg.class)
    private Map<FrameIdCfg, PinnedFrameRowCfg> rows = new LinkedHashMap<>();

    public Map<FrameIdCfg, PinnedFrameRowCfg> getRows() {
        return rows;
    }
}
