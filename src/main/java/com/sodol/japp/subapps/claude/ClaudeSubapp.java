package com.sodol.japp.subapps.claude;

import com.sodol.japp.core.App;
import com.sodol.japp.core.IconCache;
import com.sodol.japp.shared.WebChatFrame;
import com.sodol.japp.shared.WebChatSubapp;

/**
 * Subapp managing {@link ClaudeFrame} instances. Behaviour lives in {@link WebChatSubapp};
 * this class only names the site and supplies the frame constructor.
 */
public class ClaudeSubapp extends WebChatSubapp {

    public ClaudeSubapp(App app) {
        super(app);
    }

    @Override
    protected WebChatFrame createFrameInstance() {
        return new ClaudeFrame(this);
    }

    @Override
    protected Class<? extends WebChatFrame> getFrameClass() {
        return ClaudeFrame.class;
    }

    @Override
    protected String getSiteLabel() {
        return "Claude";
    }

    @Override
    protected IconCache.IconDef getIconDef() {
        return IconCache.SPARK;
    }
}
