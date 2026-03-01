package com.sodol.japp.snippets_app;

import com.sodol.infra.windows.Comdlg32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.core.BaseApp_Win32_Foundation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Pure Win32 modal dialog for editing general options.
 * Shows the same settings as BaseApp_GUI_Foundation's General tab:
 * tray/minimize checkboxes and storage path fields.
 */
public class OptionsDialog {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String WINDOW_CLASS = "DS_OptionsDialog";

    private static final int ID_CHK_MINIMIZE_TO_TRAY = 300;
    private static final int ID_CHK_MINIMIZE_ON_CLOSE = 301;
    private static final int ID_CHK_START_MINIMIZED = 302;
    private static final int ID_CHK_ALWAYS_SHOW_TRAY = 303;
    private static final int ID_EDIT_CLOUD_PATH = 304;
    private static final int ID_EDIT_MACHINE_PATH = 305;
    private static final int ID_BTN_OK = 310;
    private static final int ID_BTN_CANCEL = 311;
    private static final int ID_BTN_FONT = 312;

    private static boolean classRegistered = false;
    private static OptionsDialog currentDialog;

    private final long hWndOwner;
    private final long hFont;
    private final BaseApp_Win32_Foundation app;

    private long hDialog;
    private long hChkMinimizeToTray;
    private long hChkMinimizeOnClose;
    private long hChkStartMinimized;
    private long hChkAlwaysShowTray;
    private long hEditCloudPath;
    private long hEditMachinePath;
    private long hFontPreview;

    private boolean confirmed;
    private Comdlg32.FontChoice pendingFontChoice;

    // Values captured from controls before window destruction
    private boolean valMinimizeToTray;
    private boolean valMinimizeOnClose;
    private boolean valStartMinimized;
    private boolean valAlwaysShowTray;
    private String valCloudPath;
    private String valMachinePath;

    public OptionsDialog(BaseApp_Win32_Foundation app) {
        this.app = app;
        this.hWndOwner = app.getHwnd();
        this.hFont = app.getDefaultFont();
    }

    public void open() {
        confirmed = false;
        currentDialog = this;

        registerClass();

        // Disable owner window (modal behavior)
        User32.EnableWindow(hWndOwner, false);

        // All sizes derived from the font
        int fontH = User32.GetFontHeight(hFont);
        int childStyle = User32.WS_CHILD | User32.WS_VISIBLE;
        int margin = fontH;
        int checkH = fontH + 4;
        int labelH = fontH;
        int editH = fontH + 6;
        int btnH = fontH + 8;
        int gap = fontH / 3;
        int labelGap = fontH / 6;
        int btnW = fontH * 5;
        int contentW = fontH * 25;
        int clientW = contentW + margin * 2;

        // Compute total client height from layout
        int y = margin;
        y += (checkH + gap) * 4 - gap + margin;  // 4 checkboxes + margin after last
        y += btnH + margin;                        // Font row (preview + button) + margin
        y += labelH + 2 + editH + gap;            // Cloud path label + edit + gap
        y += labelH + 2 + editH + margin;         // Machine path label + edit + margin
        y += btnH + margin;                        // Buttons + bottom margin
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
            log.error("Failed to create options dialog");
            User32.EnableWindow(hWndOwner, true);
            currentDialog = null;
            return;
        }

        User32.SetWindowText(hDialog, "General Options");

        // Place controls
        y = margin;

        hChkMinimizeToTray = User32.CreateChildControl("BUTTON", "Minimize To Tray",
                childStyle | User32.BS_AUTOCHECKBOX,
                0, margin, y, contentW, checkH, hDialog, ID_CHK_MINIMIZE_TO_TRAY);
        User32.SetFont(hChkMinimizeToTray, hFont);
        User32.SetCheck(hChkMinimizeToTray, app.isMinimizeToTray());
        y += checkH + gap;

        hChkMinimizeOnClose = User32.CreateChildControl("BUTTON", "Minimize On Close",
                childStyle | User32.BS_AUTOCHECKBOX,
                0, margin, y, contentW, checkH, hDialog, ID_CHK_MINIMIZE_ON_CLOSE);
        User32.SetFont(hChkMinimizeOnClose, hFont);
        User32.SetCheck(hChkMinimizeOnClose, app.isMinimizeOnClose());
        y += checkH + gap;

        hChkStartMinimized = User32.CreateChildControl("BUTTON", "Start Minimized",
                childStyle | User32.BS_AUTOCHECKBOX,
                0, margin, y, contentW, checkH, hDialog, ID_CHK_START_MINIMIZED);
        User32.SetFont(hChkStartMinimized, hFont);
        User32.SetCheck(hChkStartMinimized, app.isStartMinimized());
        y += checkH + gap;

        hChkAlwaysShowTray = User32.CreateChildControl("BUTTON", "Always Show Tray Icon",
                childStyle | User32.BS_AUTOCHECKBOX,
                0, margin, y, contentW, checkH, hDialog, ID_CHK_ALWAYS_SHOW_TRAY);
        User32.SetFont(hChkAlwaysShowTray, hFont);
        User32.SetCheck(hChkAlwaysShowTray, app.isAlwaysShowTrayIcon());
        y += checkH + margin;

        // Font row: preview label + "Font..." button
        int fontBtnW = btnW;
        int previewW = contentW - fontBtnW - gap;
        hFontPreview = User32.CreateChildControl("STATIC", app.getFontDescription(),
                childStyle,
                0, margin, y, previewW, btnH, hDialog, 0);
        User32.SetFont(hFontPreview, hFont);

        long hBtnFont = User32.CreateChildControl("BUTTON", "Font...",
                childStyle | User32.WS_TABSTOP,
                0, margin + previewW + gap, y, fontBtnW, btnH, hDialog, ID_BTN_FONT);
        User32.SetFont(hBtnFont, hFont);
        y += btnH + margin;

        // Cloud Storage Path
        long hLabel1 = User32.CreateChildControl("STATIC", "Cloud Storage Path:",
                childStyle, 0, margin, y, contentW, labelH, hDialog, 0);
        User32.SetFont(hLabel1, hFont);
        y += labelH + 2;

        hEditCloudPath = User32.CreateChildControl("EDIT", app.getCloudStoragePath(),
                childStyle | User32.WS_BORDER | User32.ES_AUTOHSCROLL,
                0, margin, y, contentW, editH, hDialog, ID_EDIT_CLOUD_PATH);
        User32.SetFont(hEditCloudPath, hFont);
        y += editH + gap;

        // Per Machine Storage Path
        long hLabel2 = User32.CreateChildControl("STATIC", "Per Machine Storage Path:",
                childStyle, 0, margin, y, contentW, labelH, hDialog, 0);
        User32.SetFont(hLabel2, hFont);
        y += labelH + 2;

        hEditMachinePath = User32.CreateChildControl("EDIT", app.getPerMachineStoragePathDir(),
                childStyle | User32.WS_BORDER | User32.ES_AUTOHSCROLL,
                0, margin, y, contentW, editH, hDialog, ID_EDIT_MACHINE_PATH);
        User32.SetFont(hEditMachinePath, hFont);
        y += editH + margin;

        // OK and Cancel buttons
        long hBtnOk = User32.CreateChildControl("BUTTON", "OK",
                childStyle | User32.WS_TABSTOP,
                0, clientW - margin - btnW - gap - btnW, y, btnW, btnH, hDialog, ID_BTN_OK);
        User32.SetFont(hBtnOk, hFont);

        long hBtnCancel = User32.CreateChildControl("BUTTON", "Cancel",
                childStyle | User32.WS_TABSTOP,
                0, clientW - margin - btnW, y, btnW, btnH, hDialog, ID_BTN_CANCEL);
        User32.SetFont(hBtnCancel, hFont);

        // Run modal message loop
        Arena loopArena = Arena.ofConfined();
        MemorySegment msg = loopArena.allocate(User32.MSG_SIZE);
        User32.RunMessageLoop(msg);
        loopArena.close();

        // Re-enable owner
        User32.EnableWindow(hWndOwner, true);
        currentDialog = null;

        if (confirmed) {
            applySettings();
        }
    }

    private void captureValues() {
        valMinimizeToTray = User32.GetCheck(hChkMinimizeToTray);
        valMinimizeOnClose = User32.GetCheck(hChkMinimizeOnClose);
        valStartMinimized = User32.GetCheck(hChkStartMinimized);
        valAlwaysShowTray = User32.GetCheck(hChkAlwaysShowTray);
        valCloudPath = User32.GetWindowText(hEditCloudPath).trim();
        valMachinePath = User32.GetWindowText(hEditMachinePath).trim();
    }

    private void applySettings() {
        app.setMinimizeToTray(valMinimizeToTray);
        app.setMinimizeOnClose(valMinimizeOnClose);
        app.setStartMinimized(valStartMinimized);
        app.setAlwaysShowTrayIcon(valAlwaysShowTray);
        app.setCloudStoragePathDir(valCloudPath);
        app.setPerMachineStoragePathDir(valMachinePath);

        if (pendingFontChoice != null) {
            app.applyCustomFont(
                    pendingFontChoice.faceName(),
                    pendingFontChoice.lfHeight(),
                    pendingFontChoice.weight(),
                    pendingFontChoice.italic());
        } else {
            app.saveCfg();
        }

        log.info("General options saved");
    }

    private void registerClass() {
        if (classRegistered) return;

        Arena globalArena = Arena.global();
        try {
            MethodHandle wndProcMethod = MethodHandles.lookup().findStatic(
                    OptionsDialog.class,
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
                throw new RuntimeException("Failed to register options dialog window class");
            }
            classRegistered = true;

        } catch (NoSuchMethodException | IllegalAccessException e) {
            throw new RuntimeException("Failed to create options dialog wndProc upcall", e);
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
                    currentDialog.captureValues();
                    currentDialog.confirmed = true;
                    User32.DestroyWindow(hWnd);
                    return 0;
                }
                if (id == ID_BTN_CANCEL && notifyCode == User32.BN_CLICKED) {
                    currentDialog.confirmed = false;
                    User32.DestroyWindow(hWnd);
                    return 0;
                }
                if (id == ID_BTN_FONT && notifyCode == User32.BN_CLICKED) {
                    Comdlg32.FontChoice choice = Comdlg32.ChooseFont(
                            hWnd, currentDialog.app.getDefaultFont());
                    if (choice != null) {
                        currentDialog.pendingFontChoice = choice;
                        User32.SetWindowText(currentDialog.hFontPreview,
                                choice.faceName() + ", " + (choice.pointSize() / 10) + "pt");
                    }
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
