package com.sodol.japp.subapps.ds_md_editor;

import com.sodol.japp.core.App;
import com.sodol.japp.core.Subapp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public class DS_MD_Editor_Subapp extends Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<Path, DS_MD_Editor_Frame> frames = new HashMap<>();

    public DS_MD_Editor_Subapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {

    }

    @Override
    public void stopSubapp() {

    }


}
