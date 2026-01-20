package com.sodol.dscw;

import com.sodol.dscw.subapps.headlessrider.HeadlessRiderSubapp;

/**
 * Standalone HeadlessRider application.
 * Extends DSBaseApp with only HeadlessRider subapp enabled.
 */
public class HeadlessRiderApp extends BaseApp {

    @Override
    public boolean isSubAppEnabledByDefault(Class clazz) {
        return clazz == HeadlessRiderSubapp.class;
    }
}
