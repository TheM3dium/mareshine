package io.github.them3dium.mareshine;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.Toast;

// A short notice at the bottom of the screen, over whatever shows (dialogs
// too). It is a toast with a view of its own: Android 12 and later cut a plain
// text toast after two lines, and many of the app's notices are longer.
final class Notice {
    private Notice() {}

    private static Toast sShown;
    private static int sResumed;  // this process's screens in front (main thread)

    /** Once per process (SunshineApp): counts the screens in front. */
    static void watch(android.app.Application app) {
        app.registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(android.app.Activity a) { sResumed++; }
            @Override public void onActivityPaused(android.app.Activity a) { sResumed--; }
            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) {}
            @Override public void onActivityStarted(android.app.Activity a) {}
            @Override public void onActivityStopped(android.app.Activity a) {}
            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) {}
            @Override public void onActivityDestroyed(android.app.Activity a) {}
        });
    }

    /** Shows `text` for about two seconds, or about four with `longer`. From any thread. */
    static void show(Context c, CharSequence text, boolean longer) {
        if (c == null || text == null) return;
        final Context app = c.getApplicationContext();
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> show(app, text, longer));
            return;
        }
        try {
            // Android shows a toast with a view only while one of the app's
            // screens is in front (resumed), and drops it without a word
            // otherwise: then it is the plain one
            if (sResumed <= 0) {
                Toast.makeText(app, text, longer ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
                return;
            }
            float d = app.getResources().getDisplayMetrics().density;
            TextView v = new TextView(app);
            v.setText(text);
            v.setTextColor(0xFFF4F8FF);
            v.setTextSize(16);
            v.setTypeface(Typeface.create("sans-serif-condensed", Typeface.NORMAL));
            v.setLineSpacing(0, 1.15f);
            v.setGravity(Gravity.CENTER);
            v.setMaxWidth(Math.round(520 * d));
            v.setPadding(Math.round(22 * d), Math.round(12 * d), Math.round(22 * d), Math.round(12 * d));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xF20D2540);
            bg.setCornerRadius(18 * d);
            bg.setStroke(Math.round(1.5f * d), 0xFF2FB8C9);
            v.setBackground(bg);
            Toast t = new Toast(app);
            t.setView(v);
            t.setDuration(longer ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT);
            // one at a time: a new notice replaces the one still showing
            if (sShown != null) sShown.cancel();
            sShown = t;
            t.show();
        } catch (RuntimeException e) {
            // a device that refuses a toast with a view: the plain one, cut or not
            Toast.makeText(app, text, longer ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
        }
    }
}
