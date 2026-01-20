package com.sodol.dscw.apps;

import com.sodol.dscw.BaseApp;
import com.sodol.dscw.ContentFrame;
import com.sodol.dscw.FrameId;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubapp;
import com.sodol.dscw.subapps.mayak.MayakMonitorFrame;
import com.sodol.dscw.subapps.mayak.MayakSubapp;
import com.sodol.dscw.subapps.mayak.MayakSubappSettings;

public class MayakApp extends BaseApp {

    public static void main(String[] args) {
        new MayakApp().run(args);
    }

    @Override
    public boolean isSubAppEnabledByDefault(Class clazz) {
        if (clazz == DefaultSubapp.class) return true;
        if (clazz == MayakSubapp.class) return true;
        return false;
    }

    @Override
    protected void init(String[] args) {
        super.init(args);

        // On fresh start, configure MayakSubapp
        if (AppSettings2.isFreshStart()) {
            MayakSubapp mayak = getSubapp(MayakSubapp.class);
            if (mayak != null) {
                // Configure and start proxy
                MayakSubappSettings settings = mayak.getSubappSettings();
                settings.setAutoStart(true);
                mayak.updateSettings(settings);
                mayak.startProxy();

                // Pin and route monitor frame
                ContentFrame monitor = mayak.findExistingFrame(
                    FrameId.of(MayakSubapp.class, MayakMonitorFrame.class, "singleton"));
                if (monitor != null) {
                    monitor.setPinned(true);
                    getFrameManager().route(monitor.getId(), monitor.getDefaultPanel());
                }
            }
        }
    }
}
