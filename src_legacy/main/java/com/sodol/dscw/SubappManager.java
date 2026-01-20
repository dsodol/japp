package com.sodol.dscw;

import com.sodol.dscw.layouts.DSLayout;
import com.sodol.dscw.layouts.LayoutName;
import org.eclipse.swt.widgets.Menu;

import java.util.List;

public interface SubappManager {

/*
private SubappManager() {

}
*/

    void initializeEnabled();

    void enableSubapp(Class<?> subappClass);

    void disableSubapp(Class<?> subappClass);

    List<Subapp> getAllSubapps();

    List<Subapp> getEnabledSubapps();

    Subapp getSubapp(String id);

    @SuppressWarnings("unchecked")
    <T extends Subapp> T getSubapp(String id, Class<T> type);

    <T extends Subapp> T getSubapp(Class<T> clazz);

    Subapp findSubappForFrameId(FrameId frameId);

    void restoreFrames();


    void saveFrameStates();

    void stopSubapps();

    void closeFrame(ContentFrame frame);

    void populateNewMenu(Menu newMenu);

    /**
     * Create a new frame interactively.
     * Shows appropriate dialog based on subapp type.
     */
     void createFrameInteractive(Subapp subapp);
}
