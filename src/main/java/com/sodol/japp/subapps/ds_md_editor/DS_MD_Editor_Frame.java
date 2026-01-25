package com.sodol.japp.subapps.ds_md_editor;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;

public class DS_MD_Editor_Frame extends ContentFrame {

    public DS_MD_Editor_Frame(Subapp owner) {
        super(owner);
    }

    @Override
    public void createContent() {

    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

}
