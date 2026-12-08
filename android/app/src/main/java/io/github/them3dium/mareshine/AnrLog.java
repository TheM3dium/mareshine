package io.github.them3dium.mareshine;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

// "Mareshine isn't responding" (an ANR) leaves no trace in game.log: the app
// hangs, and Android ends it. Android keeps the stack of every thread at that
// moment, and from Android 11 an app may read it back. At the next start the
// app writes each new one as logs/anr-<date>-<time>.txt (with logs on), which
// Settings → OTHER → LOGS → Share log sends along. Where Android kept no
// stacks, what it still knows goes in: how visible the process was, the note
// the process left (Crumb), and how the app's other processes ended.
final class AnrLog {
    private static final String PREFS = "anr_log", SEEN = "seen";
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    private AnrLog() {}

    private static final android.os.Handler sMain = new android.os.Handler(android.os.Looper.getMainLooper());
    private static boolean sCollected;  // on the main thread
    private static final java.util.ArrayList<Runnable> sWaiting = new java.util.ArrayList<>();

    // in the background: reading the traces can take a moment
    static void collect(Context ctx) {
        if (Build.VERSION.SDK_INT < 30) {
            sCollected = true;
            return;
        }
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                run(app);
            } catch (Throwable ignored) {}
            sMain.post(() -> {
                sCollected = true;
                for (Runnable r : sWaiting) r.run();
                sWaiting.clear();
            });
        }, "AnrLog").start();
    }

    // `r` on the main thread once the reports are written (Send to developer
    // offers them); at once when they already are
    static void whenCollected(Runnable r) {
        if (sCollected) r.run();
        else sWaiting.add(r);
    }

    private static void run(Context c) throws Exception {
        if (Build.VERSION.SDK_INT < 30 || !CrashLog.isEnabled(c)) return;
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return;
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long seen = p.getLong(SEEN, 0), newest = seen;
        List<ApplicationExitInfo> exits = am.getHistoricalProcessExitReasons(c.getPackageName(), 0, 10);
        File dir = CrashLog.dir(c);
        for (ApplicationExitInfo e : exits) {
            if (e.getReason() != ApplicationExitInfo.REASON_ANR || e.getTimestamp() <= seen) continue;
            newest = Math.max(newest, e.getTimestamp());
            dir.mkdirs();
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date(e.getTimestamp()));
            File out = new File(dir, "anr-" + stamp + ".txt");
            try (OutputStream o = new FileOutputStream(out)) {
                String head = "Mareshine " + CrashLog.BuildConfigInfo.version(c) + ", " + Build.MANUFACTURER + " "
                    + Build.MODEL + ", Android " + Build.VERSION.RELEASE + "\n"
                    + CrashLog.setup(c) + "\n"
                    + "process " + e.getProcessName() + ", pid " + e.getPid() + "\n"
                    + "reason: " + e.getDescription() + "\n"
                    + "importance when it ended: " + importance(e.getImportance()) + "\n"
                    + "the process's note: " + Crumb.read(e.getProcessStateSummary(), e.getTimestamp()) + "\n"
                    + others(exits, e) + "\n";
                o.write(head.getBytes("UTF-8"));
                String start = StartLog.of(c, e.getPid());
                if (start != null)
                    o.write(("the process's start (ms since Android started it):\n" + start + "\n").getBytes("UTF-8"));
                try (InputStream in = e.getTraceInputStream()) {
                    if (in == null) {
                        o.write("(Android kept no thread stacks for this one)\n".getBytes("UTF-8"));
                    } else {
                        byte[] buf = new byte[1 << 16];
                        int n, total = 0;
                        while ((n = in.read(buf)) > 0 && total < MAX_BYTES) {
                            o.write(buf, 0, n);
                            total += n;
                        }
                    }
                }
            }
        }
        if (newest != seen) p.edit().putLong(SEEN, newest).apply();
    }

    // How visible the process was to the player, as Android saw it.
    private static String importance(int i) {
        String s;
        if (i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) s = "foreground";
        else if (i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) s = "visible";
        else if (i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE) s = "background, kept (service or the like)";
        else if (i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED) s = "background, cached";
        else s = "gone";
        return s + " (" + i + ")";
    }

    private static String reason(int r) {
        switch (r) {
            case ApplicationExitInfo.REASON_EXIT_SELF: return "exit self";
            case ApplicationExitInfo.REASON_SIGNALED: return "signaled";
            case ApplicationExitInfo.REASON_LOW_MEMORY: return "low memory";
            case ApplicationExitInfo.REASON_CRASH: return "crash";
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return "native crash";
            case ApplicationExitInfo.REASON_ANR: return "ANR";
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "initialization failure";
            case ApplicationExitInfo.REASON_PERMISSION_CHANGE: return "permission change";
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "excessive resource usage";
            case ApplicationExitInfo.REASON_USER_REQUESTED: return "user requested";
            case ApplicationExitInfo.REASON_USER_STOPPED: return "user stopped";
            case ApplicationExitInfo.REASON_DEPENDENCY_DIED: return "dependency died";
            case ApplicationExitInfo.REASON_OTHER: return "other";
            default: return "reason " + r;  // newer ones (freezer, package change): by number
        }
    }

    // The app's other recent ends, around this one: what else Android did to it.
    private static String others(List<ApplicationExitInfo> exits, ApplicationExitInfo self) {
        StringBuilder sb = new StringBuilder("the app's other recent ends (seconds before this one; negative: after it):\n");
        int n = 0;
        for (ApplicationExitInfo x : exits) {
            if (x == self) continue;
            n++;
            String name = x.getProcessName();
            sb.append("  ").append((self.getTimestamp() - x.getTimestamp()) / 1000).append(" s: ")
                .append(name).append(", ").append(reason(x.getReason()));
            if (x.getDescription() != null) sb.append(" (").append(x.getDescription()).append(')');
            sb.append(", ").append(importance(x.getImportance())).append('\n');
        }
        if (n == 0) sb.append("  none\n");
        return sb.toString();
    }
}
