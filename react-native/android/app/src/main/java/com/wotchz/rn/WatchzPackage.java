/*
 * watchz (React Native version) - WatchzPackage.java
 *
 * Registers WatchzModule with React Native. Every React Native project needs a
 * package class like this to expose a native module to JavaScript.
 */
package com.wotchz.rn;

import com.facebook.react.ReactPackage;
import com.facebook.react.bridge.NativeModule;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.uimanager.ViewManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class WatchzPackage implements ReactPackage {

    @Override
    public List<NativeModule> createNativeModules(ReactApplicationContext ctx) {
        List<NativeModule> mods = new ArrayList<>();
        mods.add(new WatchzModule(ctx));
        return mods;
    }

    @Override
    public List<ViewManager> createViewManagers(ReactApplicationContext ctx) {
        return Collections.emptyList();
    }
}
