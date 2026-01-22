package com.sodol.win_gui.widgets;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;

import com.sodol.win_gui.core.WinControl;
import com.sodol.win_gui.ffm.Windows_h;

/**
 * Dropdown combo box.
 */
public class ComboBox extends WinControl {

    public ComboBox(int x, int y, int width, int height) {
        super("", x, y, width, height);
    }

    @Override
    protected String windowClass() {
        return "COMBOBOX";
    }

    @Override
    protected int windowStyle() {
        return Windows_h.WS_CHILD() | Windows_h.WS_VISIBLE() | Windows_h.CBS_DROPDOWNLIST();
    }

    @Override
    public void handleCommand(int notificationCode) {
        if (notificationCode == Windows_h.CBN_SELCHANGE()) {
            onSelectionChanged();
        }
    }

    /**
     * Add an item to the combo box.
     */
    public void addItem(String item) {
        Arena arena = parent.app().arena();
        MemorySegment itemSeg = arena.allocateFrom(item, StandardCharsets.UTF_16LE);
        MemorySegment itemZ = arena.allocate(itemSeg.byteSize() + 2);
        itemZ.copyFrom(itemSeg);

        Windows_h.SendMessageW(hwnd, Windows_h.CB_ADDSTRING(), 0, itemZ.address());
    }

    /**
     * Get the selected index (-1 if none).
     */
    public int getSelectedIndex() {
        return (int) Windows_h.SendMessageW(hwnd, Windows_h.CB_GETCURSEL(), 0, 0);
    }

    /**
     * Set the selected index.
     */
    public void setSelectedIndex(int index) {
        Windows_h.SendMessageW(hwnd, Windows_h.CB_SETCURSEL(), index, 0);
    }

    /**
     * Called when selection changes. Override in subclass or anonymous class.
     */
    protected void onSelectionChanged() {
        log.debug("ComboBox selection changed: index={}", getSelectedIndex());
    }
}
