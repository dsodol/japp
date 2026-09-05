package com.sodol.japp.subapps.chatgpt;

import com.sodol.japp.core.IconCache;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.shared.WebChatFrame;

import java.nio.file.Path;

/**
 * ChatGPT content frame: embedded browser for chatgpt.com, text input area, message history and
 * tracked files. All the machinery lives in {@link WebChatFrame}; this class only says what is
 * particular to chatgpt.com.
 */
public class ChatGptFrame extends WebChatFrame {

    private static final String CHATGPT_URL = "https://chatgpt.com";

    /**
     * Create a ChatGPT frame.
     * Call setFrameUuid() and setDisplayNumber() before createContent().
     */
    public ChatGptFrame(Subapp owner) {
        super(owner);
    }

    @Override
    protected String getHomeUrl() {
        return CHATGPT_URL;
    }

    @Override
    protected String getSiteName() {
        return "ChatGPT";
    }

    @Override
    protected String getAssistantLabel() {
        return "ChatGPT";
    }

    @Override
    protected Path getUserDataDir() {
        // Its own directory, separate from Claude's: WebView2 keys cookies and sessions off this
        // path, so sharing it would mean sharing a login.
        String localAppData = System.getenv("LOCALAPPDATA");
        return localAppData != null
            ? Path.of(localAppData, "DS_ChatGptClient", "WebView2")
            : getApp().getWorkingDirectory().resolve("data_runtime").resolve("webview2_chatgpt");
    }

    @Override
    protected String getBackupDirName() {
        return "chatgpt_input_backup";
    }

    @Override
    protected String[] getEditorSelectors() {
        // ChatGPT's composer is ProseMirror too, but it carries an id, which is the most stable
        // handle on the page. The generic contenteditable catch-all stays last.
        return new String[]{
            "#prompt-textarea",
            "div.ProseMirror",
            "[contenteditable=\"true\"]"
        };
    }

    @Override
    protected String[] getSendButtonSelectors() {
        return new String[]{
            "button[data-testid=\"send-button\"]",
            "#composer-submit-button",
            "button[aria-label=\"Send prompt\"]"
        };
    }

    @Override
    protected String[] getStopButtonSelectors() {
        return new String[]{
            "button[data-testid=\"stop-button\"]",
            "button[aria-label=\"Stop streaming\"]",
            "button[aria-label=\"Stop generating\"]"
        };
    }

    @Override
    protected IconCache.IconDef getTabIconDef() {
        return IconCache.GPT;
    }

    @Override
    protected String getExcavateScript() {
        // ChatGPT tags every turn with its author, so unlike claude.ai there is no need to climb
        // the tree looking for a common container.
        return
            "(function(){" +
            "  var nodes = document.querySelectorAll('[data-message-author-role]');" +
            "  if (!nodes.length) return JSON.stringify({error:'no messages'});" +
            "  var result = [];" +
            "  for (var i = 0; i < nodes.length; i++) {" +
            "    var role = nodes[i].getAttribute('data-message-author-role');" +
            "    var t = nodes[i].textContent.trim();" +
            "    if (!t) continue;" +
            "    result.push({role: role === 'user' ? 'human' : 'assistant', text: t});" +
            "  }" +
            "  return JSON.stringify(result);" +
            "})()";
    }
}
