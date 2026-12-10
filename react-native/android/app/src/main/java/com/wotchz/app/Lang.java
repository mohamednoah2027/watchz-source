/*
 * watchz (React Native version) - Lang.java
 *
 * In the Android Java version the language lives in MainActivity.lang().
 * The React Native version has no WebView MainActivity, so this tiny class holds
 * the same value. It is the only change made to the shared engine files.
 */
package com.wotchz.app;

public class Lang {
    private static volatile String code = "ar";

    public static String code() { return code; }

    public static void set(String c) { code = (c == null || c.isEmpty()) ? "ar" : c; }
}
