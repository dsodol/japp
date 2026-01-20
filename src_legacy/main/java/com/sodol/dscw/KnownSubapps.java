package com.sodol.dscw;

import com.sodol.dscw.subapps.claude.ClaudeSubapp;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubapp;
import com.sodol.dscw.subapps.far.FarSubapp;
import com.sodol.dscw.subapps.file_viewer.FileViewerSubapp;
import com.sodol.dscw.subapps.gitgui.GitGuiSubapp;
import com.sodol.dscw.subapps.gitwatch.GitWatchSubapp;
import com.sodol.dscw.subapps.headlessrider.HeadlessRiderSubapp;
import com.sodol.dscw.subapps.kleopatra.KleopatraSubapp;
import com.sodol.dscw.subapps.md_editor.MD_EditorSubapp;
import com.sodol.dscw.subapps.mayak.MayakSubapp;
import com.sodol.dscw.subapps.redaktor.RedaktorMcpSubapp;
import com.sodol.dscw.subapps.terminal.TerminalSubapp;
import com.sodol.dscw.subapps.texteditor.TextEditorSubapp;

public class KnownSubapps {

    public static final SubappInfo[] knownSubApps = {
            new SubappInfo(ClaudeSubapp.class, "Claude", "Claude.ai browser instances"),
            new SubappInfo(TextEditorSubapp.class, "Text Editor", "Simple text file editor"),
            new SubappInfo(FileViewerSubapp.class, "File Viewer", "View files with rendering for HTML, Markdown, and images"),
            new SubappInfo(HeadlessRiderSubapp.class, "Headless Rider", "Claude Code chat client"),
            new SubappInfo(KleopatraSubapp.class, "Kleopatra", "Claude API chat client"),
            new SubappInfo(RedaktorMcpSubapp.class, "Redaktor", "Sandboxed file listing MCP server"),
            new SubappInfo(MayakSubapp.class, "Mayak", "MCP proxy server"),
            new SubappInfo(GitGuiSubapp.class, "Git GUI", "Local git changes viewer"),
            new SubappInfo(GitWatchSubapp.class, "Git Watch", "Auto-commit file changes"),
            new SubappInfo(TerminalSubapp.class, "Terminal", "Windows terminal emulator"),
            new SubappInfo(FarSubapp.class, "Far", "Dual-panel file manager with terminal"),
            new SubappInfo(MD_EditorSubapp.class, "Markdown Editor", "Edit Markdown with Toast UI Editor"),
    };

}
