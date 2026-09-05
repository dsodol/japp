package com.sodol.japp.subapps.chatgpt;

import com.sodol.japp.core.App;
import com.sodol.japp.core.IconCache;
import com.sodol.japp.shared.WebChatFrame;
import com.sodol.japp.shared.WebChatSubapp;

/**
 * Subapp managing {@link ChatGptFrame} instances. Behaviour lives in {@link WebChatSubapp};
 * this class only names the site and supplies the frame constructor.
 *
 * <p>Discovered automatically by BaseApp (any {@code com.sodol.japp.subapps.*Subapp}) and
 * disabled until enabled under Options -> Subapps, same as every other optional subapp.
 */
public class ChatGptSubapp extends WebChatSubapp {

    public ChatGptSubapp(App app) {
        super(app);
    }

    @Override
    protected WebChatFrame createFrameInstance() {
        return new ChatGptFrame(this);
    }

    @Override
    protected Class<? extends WebChatFrame> getFrameClass() {
        return ChatGptFrame.class;
    }

    @Override
    protected String getSiteLabel() {
        return "ChatGPT";
    }

    @Override
    protected IconCache.IconDef getIconDef() {
        return IconCache.GPT;
    }
}
