package com.sodol.japp.snippets_app;

import com.sodol.infra.windows.User32;
import com.sodol.japp.subapps.default_subapp.snippets.Snippet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Pure Win32 modal dialog for adding/editing a snippet.
 * NOT WS_EX_NOACTIVATE — this dialog takes focus normally so the user can type.
 */
public class SnippetEditDialog {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String WINDOW_CLASS = "DS_SnippetEditDialog";
    private static final int ID_TITLE_EDIT = 200;
    private static final int ID_CONTENT_EDIT = 201;
    private static final int ID_BTN_OK = 202;
    private static final int ID_BTN_CANCEL = 203;

    private static boolean classRegistered = false;
    private static SnippetEditDialog currentDialog;

    private final long hWndOwner;
    private final long hFont;

    private long hDialog;
    private long hTitleEdit;
    private long hContentEdit;
    private long hBtnOk;

    private boolean confirmed;
    private String resultTitle;
    private String resultContent;

    public SnippetEditDialog(long hWndOwner, long hFont) {
        this.hWndOwner = hWndOwner;
        this.hFont = hFont;
    }

    public Snippet openForAdd() {
        return open("Add Snippet", "", "");
    }

    public Snippet openForEdit(Snippet snippet) {
        Snippet result = open("Edit Snippet",
                snippet.getTitle() != null ? snippet.getTitle() : "",
                snippet.getContent());
        if (result != null) {
            result.setId(snippet.getId());
            result.setOrder(snippet.getOrder());
        }
        return result;
    }

    private Snippet open(String dialogTitle, String initialTitle, String initialContent) {
        confirmed = false;
        currentDialog = this;

        registerClass();

        // Disable owner window (modal behavior)
        User32.EnableWindow(hWndOwner, false);

        // All sizes derived from the font
        int fontH = User32.GetFontHeight(hFont);
        int childStyle = User32.WS_CHILD | User32.WS_VISIBLE;
        int margin = fontH;
        int labelH = fontH;
        int editH = fontH + 6;
        int contentEditH = fontH * 10;
        int btnH = fontH + 8;
        int btnW = fontH * 5;
        int btnGap = fontH / 3;
        int contentW = fontH * 28;
        int clientW = contentW + margin * 2;

        // Compute total client height from layout
        int y = margin;
        y += labelH + 2 + editH + margin;              // Title label + edit + margin
        y += labelH + 2 + contentEditH + margin;        // Content label + edit + margin
        y += btnH + margin;                              // Buttons + bottom margin
        int clientH = y;

        // Compute window size from client area
        int style = User32.WS_CAPTION | User32.WS_SYSMENU;
        int[] wr = User32.AdjustWindowRectEx(clientW, clientH, style, 0);
        int dlgW = wr[2] - wr[0];
        int dlgH = wr[3] - wr[1];

        // Center on screen
        int screenW = User32.GetSystemMetrics(User32.SM_CXSCREEN);
        int screenH = User32.GetSystemMetrics(User32.SM_CYSCREEN);
        int dlgX = (screenW - dlgW) / 2;
        int dlgY = (screenH - dlgH) / 2;

        // Create dialog window (non-resizable)
        hDialog = User32.CreateWindowEx(0, WINDOW_CLASS, style | User32.WS_VISIBLE,
                dlgX, dlgY, dlgW, dlgH, hWndOwner);

        if (hDialog == 0) {
            log.error("Failed to create edit dialog");
            User32.EnableWindow(hWndOwner, true);
            currentDialog = null;
            return null;
        }

        User32.SetWindowText(hDialog, dialogTitle);

        // Place controls
        y = margin;

        // "Title (optional):" label
        long hLabel1 = User32.CreateChildControl("STATIC", "Title (optional):",
                childStyle, 0, margin, y, contentW, labelH, hDialog, 0);
        User32.SetFont(hLabel1, hFont);
        y += labelH + 2;

        // Title edit
        hTitleEdit = User32.CreateChildControl("EDIT", initialTitle,
                childStyle | User32.WS_BORDER | User32.ES_AUTOHSCROLL,
                0, margin, y, contentW, editH, hDialog, ID_TITLE_EDIT);
        User32.SetFont(hTitleEdit, hFont);
        y += editH + margin;

        // "Content:" label
        long hLabel2 = User32.CreateChildControl("STATIC", "Content:",
                childStyle, 0, margin, y, contentW, labelH, hDialog, 0);
        User32.SetFont(hLabel2, hFont);
        y += labelH + 2;

        // Content edit (multiline)
        hContentEdit = User32.CreateChildControl("EDIT", initialContent,
                childStyle | User32.WS_BORDER | User32.WS_VSCROLL |
                        User32.ES_MULTILINE | User32.ES_WANTRETURN,
                0, margin, y, contentW, contentEditH, hDialog, ID_CONTENT_EDIT);
        User32.SetFont(hContentEdit, hFont);
        y += contentEditH + margin;

        // OK and Cancel buttons
        hBtnOk = User32.CreateChildControl("BUTTON", "OK",
                childStyle | User32.WS_TABSTOP,
                0, clientW - margin - btnW - btnGap - btnW, y, btnW, btnH, hDialog, ID_BTN_OK);
        User32.SetFont(hBtnOk, hFont);

        long hBtnCancel = User32.CreateChildControl("BUTTON", "Cancel",
                childStyle | User32.WS_TABSTOP,
                0, clientW - margin - btnW, y, btnW, btnH, hDialog, ID_BTN_CANCEL);
        User32.SetFont(hBtnCancel, hFont);

        // Disable OK if content is empty
        User32.EnableWindow(hBtnOk, !initialContent.isEmpty());

        // Run modal message loop
        Arena loopArena = Arena.ofConfined();
        MemorySegment msg = loopArena.allocate(User32.MSG_SIZE);
        User32.RunMessageLoop(msg);
        loopArena.close();

        // Re-enable owner
        User32.EnableWindow(hWndOwner, true);
        currentDialog = null;

        if (confirmed && resultContent != null && !resultContent.isEmpty()) {
            return new Snippet(
                    resultTitle != null && !resultTitle.isEmpty() ? resultTitle : null,
                    resultContent);
        }
        return null;
    }

    private void registerClass() {
        if (classRegistered) return;

        Arena globalArena = Arena.global();
        try {
            MethodHandle wndProcMethod = MethodHandles.lookup().findStatic(
                    SnippetEditDialog.class,
                    "dialogWndProc",
                    MethodType.methodType(long.class, long.class, int.class, long.class, long.class)
            );

            MemorySegment wndProcStub = User32.getLinker().upcallStub(
                    wndProcMethod,
                    User32.WNDPROC_DESCRIPTOR,
                    globalArena
            );

            short atom = User32.RegisterClassEx(globalArena, WINDOW_CLASS, 0, wndProcStub);
            if (atom == 0) {
                throw new RuntimeException("Failed to register dialog window class");
            }
            classRegistered = true;

        } catch (NoSuchMethodException | IllegalAccessException e) {
            throw new RuntimeException("Failed to create dialog wndProc upcall", e);
        }
    }

    @SuppressWarnings("unused")
    private static long dialogWndProc(long hWnd, int msg, long wParam, long lParam) {
        if (currentDialog == null) {
            return User32.DefWindowProc(hWnd, msg, wParam, lParam);
        }

        switch (msg) {
            case User32.WM_COMMAND: {
                int id = (int) (wParam & 0xFFFF);
                int notifyCode = (int) ((wParam >> 16) & 0xFFFF);

                if (id == ID_BTN_OK && notifyCode == User32.BN_CLICKED) {
                    currentDialog.resultTitle = User32.GetWindowText(currentDialog.hTitleEdit).trim();
                    currentDialog.resultContent = User32.GetWindowText(currentDialog.hContentEdit);
                    currentDialog.confirmed = true;
                    User32.DestroyWindow(hWnd);
                    return 0;
                }
                if (id == ID_BTN_CANCEL && notifyCode == User32.BN_CLICKED) {
                    currentDialog.confirmed = false;
                    User32.DestroyWindow(hWnd);
                    return 0;
                }
                if (id == ID_CONTENT_EDIT && notifyCode == User32.EN_CHANGE) {
                    // Enable/disable OK based on content
                    String text = User32.GetWindowText(currentDialog.hContentEdit);
                    User32.EnableWindow(currentDialog.hBtnOk, !text.isEmpty());
                    return 0;
                }
                break;
            }

            case User32.WM_CLOSE:
                currentDialog.confirmed = false;
                User32.DestroyWindow(hWnd);
                return 0;

            case User32.WM_DESTROY:
                User32.PostQuitMessage(0);
                return 0;
        }

        return User32.DefWindowProc(hWnd, msg, wParam, lParam);
    }
}
