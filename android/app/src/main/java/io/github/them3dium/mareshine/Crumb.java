package io.github.them3dium.mareshine;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

import java.util.List;

// What a process was doing when Android ended it. Some freeze reports (Samsung
// on Android 17) come with no thread stacks and no ANR text at all, from a
// launcher that was stopped from outside. So each process leaves a short note
// with Android (ActivityManager.setProcessStateSummary, Android 11 and later)
// whenever one of its screens comes or goes: when it started, when the note
// was written, which screen, whether it was visible, and whether the game's
// process was running. AnrLog reads it back with the exit.
final class Crumb {
    private static final int MAX_BYTES = 128;  // Android takes no more
    private static final long sStart = System.currentTimeMillis();

    private Crumb() {}

    static void watch(Application app) {
        if (Build.VERSION.SDK_INT < 30) return;
        leave(app, "none", false);
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            // the screens that are started, the newest last: one screen stops only
            // after the next one has started, so the last event alone would name
            // the screen that left
            private final java.util.ArrayList<Activity> mStarted = new java.util.ArrayList<>();

            private void note(Activity a) {
                if (mStarted.isEmpty()) leave(a, name(a), false);
                else leave(a, name(mStarted.get(mStarted.size() - 1)), true);
            }

            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {
                mStarted.remove(a);
                mStarted.add(a);
                note(a);
            }
            @Override public void onActivityResumed(Activity a) {
                if (mStarted.remove(a)) mStarted.add(a);
                note(a);
            }
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {
                mStarted.remove(a);
                note(a);
            }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) { mStarted.remove(a); }
        });
    }

    private static String name(Activity a) {
        return a.getClass().getSimpleName();
    }

    private static void leave(Context c, String screen, boolean visible) {
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return;
            String note = "start=" + sStart / 1000 + " at=" + System.currentTimeMillis() / 1000
                + " screen=" + screen + " visible=" + (visible ? 1 : 0) + " game=" + (gameRuns(am) ? 1 : 0);
            byte[] b = note.getBytes("UTF-8");
            if (b.length > MAX_BYTES) b = java.util.Arrays.copyOf(b, MAX_BYTES);
            am.setProcessStateSummary(b);
        } catch (Throwable ignored) {}
    }

    // Android lists an app its own processes only
    private static boolean gameRuns(ActivityManager am) {
        List<ActivityManager.RunningAppProcessInfo> all = am.getRunningAppProcesses();
        if (all == null) return false;
        for (ActivityManager.RunningAppProcessInfo p : all)
            if (p.processName != null && p.processName.endsWith(":game")) return true;
        return false;
    }

    // The note in words, for a report: `exitMs` is when the process ended.
    static String read(byte[] note, long exitMs) {
        if (note == null || note.length == 0) return "(no note: the process left none)";
        try {
            String s = new String(note, "UTF-8");
            long start = 0, at = 0;
            for (String part : s.split(" ")) {
                if (part.startsWith("start=")) start = Long.parseLong(part.substring(6));
                else if (part.startsWith("at=")) at = Long.parseLong(part.substring(3));
            }
            StringBuilder sb = new StringBuilder(s);
            if (start > 0 && at > 0)
                sb.append("\n  the process had run for ").append(exitMs / 1000 - start)
                    .append(" s, and its last screen change was ").append(exitMs / 1000 - at).append(" s before the end");
            return sb.toString();
        } catch (Throwable t) {
            return "(note not readable)";
        }
    }
}
