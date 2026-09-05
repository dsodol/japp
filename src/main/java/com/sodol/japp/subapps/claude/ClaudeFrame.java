package com.sodol.japp.subapps.claude;

import com.sodol.japp.core.IconCache;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.shared.WebChatFrame;

import java.nio.file.Path;

/**
 * Claude content frame: embedded browser for claude.ai, text input area, message history and
 * tracked files. All the machinery lives in {@link WebChatFrame}; this class only says what is
 * particular to claude.ai.
 */
public class ClaudeFrame extends WebChatFrame {

    private static final String CLAUDE_URL = "https://claude.ai";

    /**
     * Create a Claude frame.
     * Call setFrameUuid() and setDisplayNumber() before createContent().
     */
    public ClaudeFrame(Subapp owner) {
        super(owner);
    }

    @Override
    protected String getHomeUrl() {
        return CLAUDE_URL;
    }

    @Override
    protected String getSiteName() {
        return "Claude.ai";
    }

    @Override
    protected String getAssistantLabel() {
        return "Claude";
    }

    @Override
    protected Path getUserDataDir() {
        // Persistent per-user session storage for cookies/login. DS_WebView2 rejects a relative
        // path, so the fallback is resolved against the working directory.
        String localAppData = System.getenv("LOCALAPPDATA");
        return localAppData != null
            ? Path.of(localAppData, "DS_ClaudeClient", "WebView2")
            : getApp().getWorkingDirectory().resolve("data_runtime").resolve("webview2_claude");
    }

    @Override
    protected String getBackupDirName() {
        return "claude_input_backup";
    }

    @Override
    protected String[] getSendButtonSelectors() {
        // The composer differs by page: claude.ai chat uses aria-label "Send message",
        // Claude Code on the web uses "Send".
        return new String[]{
            "button[aria-label=\"Send message\"]",
            "button[aria-label=\"Send\"]"
        };
    }

    @Override
    protected String[] getStopButtonSelectors() {
        return new String[]{
            "button[aria-label=\"Stop response\"]",
            "button[aria-label=\"Stop\"]",
            "button[aria-label=\"Cancel\"]"
        };
    }

    @Override
    protected String getComposerShortcutSelector() {
        // Claude Code on the web wraps the composer in .epitaxy-prompt (no sticky/form ancestor).
        // claude.ai chat has no such class and falls back to the sticky/form walk.
        return ".epitaxy-prompt";
    }

    @Override
    protected IconCache.IconDef getTabIconDef() {
        return IconCache.SPARK;
    }

    @Override
    protected String getExcavateScript() {
        return
            "(function(){" +
            "  var msg = document.querySelector('[data-testid=\"user-message\"]');" +
            "  if (!msg) return JSON.stringify({error:'no messages'});" +
            "  var p = msg;" +
            "  for (var i = 0; i < 6; i++) p = p.parentElement;" +
            "  var container = p.parentElement;" +
            "  var result = [];" +
            "  for (var i = 0; i < container.children.length; i++) {" +
            "    var c = container.children[i];" +
            "    var userMsg = c.querySelector('[data-testid=\"user-message\"]');" +
            "    if (userMsg) {" +
            "      result.push({role:'human', text:userMsg.textContent});" +
            "    } else {" +
            "      var replOutputs = c.querySelectorAll('[data-testid=\"repl-output\"]');" +
            "      if (replOutputs.length > 0) {" +
            "        var clone = c.cloneNode(true);" +
            "        clone.querySelectorAll('[data-testid=\"repl-output\"]').forEach(function(el){el.remove();});" +
            "        var t = clone.textContent.trim();" +
            "        t = t.replace(/Presented file[^\\n]*/g, '').trim();" +
            "        t = t.replace(/Image [^\\n]*/gi, '').trim();" +
            "        t = t.replace(/Download\\s*$/gm, '').trim();" +
            "        t = t.replace(/\\d+ steps?\\s*/gi, '').trim();" +
            "        if (t && t.length > 20 && !t.startsWith('Claude is AI'))" +
            "          result.push({role:'assistant', text:t});" +
            "      } else {" +
            "        var t = c.textContent.trim();" +
            "        if (t && t.length > 20 && !t.startsWith('Claude is AI'))" +
            "          result.push({role:'assistant', text:t});" +
            "      }" +
            "    }" +
            "  }" +
            "  return JSON.stringify(result);" +
            "})()";
    }
}
