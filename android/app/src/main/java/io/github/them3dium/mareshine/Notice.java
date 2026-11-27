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

    /** Shows `text` for about two seconds, or about four with `longer`. From any thread. */
    static void show(Context c, CharSequence text, boolean longer) {
        if (c == null || text == null) return;
        final Context app = c.getApplicationContext();
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> show(app, text, longer));
            return;
        }
        try {
            // Android shows a toast with a view only for an app on the screen;
            // from the background it is the plain one
            android.app.ActivityManager.RunningAppProcessInfo me = new android.app.ActivityManager.RunningAppProcessInfo();
            android.app.ActivityManager.getMyMemoryState(me);
            if (me.importance > android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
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
