package io.github.them3dium.mareshine;

import android.app.Application;

// Loads the app's language (L), watches the main thread (HangWatch) and leaves
// a note of what the process is doing (Crumb) in each of the app's processes; in the main one, also writes an ANR from the last
// session to the logs (AnrLog).
public class SunshineApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Notice.watch(this);
        StartLog.tidy(this);
        StartLog.mark(this, "app starting" + (android.os.Build.VERSION.SDK_INT >= 28 ? " (" + getProcessName() + ")" : ""));
        L.init(this);
        HangWatch.start(this);
        Crumb.watch(this);
        if (android.os.Build.VERSION.SDK_INT >= 28 && getPackageName().equals(getProcessName()))
            AnrLog.collect(this);
        StartLog.mark(this, "app started");
    }
}
