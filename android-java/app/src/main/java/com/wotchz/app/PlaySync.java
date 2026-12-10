/*
 * watchz - PlaySync.java
 *
 * The small shared play state (index, position, playing, duration, file name) that
 * PlayerActivity publishes so guests follow the same playback.
 */
package com.wotchz.app;

/**
 * Playback state the host phone publishes so the receivers can follow it.
 * Static because the host player, the server and the UI all live in one process.
 */
public final class PlaySync {

    public static volatile int index = -1;
    public static volatile long position = 0;
    public static volatile boolean playing = false;
    public static volatile long duration = 0;
    public static volatile String title = "";
    public static volatile long seq = 0;

    private PlaySync() { }

    public static void publish(int i, long pos, boolean play, long dur, String name) {
        index = i;
        position = pos < 0 ? 0 : pos;
        playing = play;
        duration = dur < 0 ? 0 : dur;
        if (name != null) title = name;
        seq++;
    }

    public static void clear() {
        index = -1;
        position = 0;
        playing = false;
        duration = 0;
        seq++;
    }

    public static String json() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"i\":").append(index)
          .append(",\"p\":").append(position)
          .append(",\"play\":").append(playing)
          .append(",\"d\":").append(duration)
          .append(",\"s\":").append(seq)
          .append(",\"title\":\"").append(esc(title)).append("\"}");
        return sb.toString();
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }
}
