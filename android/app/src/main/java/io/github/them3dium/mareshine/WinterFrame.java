package io.github.them3dium.mareshine;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// The winter cutscene frame is not in the APK (6.5 MB): assets/winter-frame.json
// lists its images (url, SHA-256, size), published as release assets. Turning
// the winter event on fetches them into cutscenes/winter/ (CutscenePack.frameFor
// takes them from there); only files whose SHA-256 matches are kept. Offline,
// the normal frame stays, and the next launcher start in the event tries again.
final class WinterFrame {
    static final class Item {
        String name, url, sha256;
        long size;
    }

    private static volatile boolean sRunning;

    private WinterFrame() {}

    static File dir(Context c) { return new File(CutscenePack.dir(c), "winter"); }

    static List<Item> list(Context c) {
        List<Item> out = new ArrayList<>();
        try (InputStream in = c.getAssets().open("winter-frame.json")) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 14];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            JSONArray a = new JSONObject(b.toString("UTF-8")).getJSONArray("files");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Item it = new Item();
                it.name = o.getString("name");
                it.url = Fetch.base(c, o.getString("url"));
                it.sha256 = o.getString("sha256").toLowerCase(Locale.ROOT);
                it.size = o.optLong("size");
                if (it.name.matches("overlay[A-Za-z0-9_]*\\.png") && it.sha256.length() == 64) out.add(it);
            }
        } catch (Exception ignored) {
            // a build without the list
        }
        return out;
    }

    /** True when every listed image is in place (size checked; the SHA-256 was checked on download). */
    static boolean complete(Context c) {
        List<Item> l = list(c);
        if (l.isEmpty()) return false;
        for (Item it : l) {
            File f = new File(dir(c), it.name);
            if (!f.isFile() || (it.size > 0 && f.length() != it.size)) return false;
        }
        return true;
    }

    /** In the background, once at a time: fetch what is missing, when the event is on or the frame style is Winter. */
    static void fetchIfNeeded(Context c) {
        Context app = c.getApplicationContext();
        boolean wanted = Winter.on(Settings.read(app)) || CutscenePack.frameStyle(app).equals("winter");
        if (sRunning || !wanted || complete(app)) return;
        sRunning = true;
        new Thread(() -> {
            try {
                fetch(app);
            } finally {
                sRunning = false;
            }
        }, "winter-frame").start();
    }

    /** Blocking. True when all images are in place afterwards. */
    static boolean fetch(Context c) {
        File d = dir(c);
        if (!d.isDirectory() && !d.mkdirs()) return false;
        boolean all = true;
        for (Item it : list(c)) {
            File dst = new File(d, it.name);
            if (it.sha256.equals(Fetch.sha256(dst))) continue;
            File part = new File(d, it.name + ".part");
            try {
                Fetch.download(it.url, part, it.size);
                if (!it.sha256.equals(Fetch.sha256(part))) throw new IOException("SHA-256 differs");
                dst.delete();
                if (!part.renameTo(dst)) throw new IOException("cannot move to " + dst);
                android.util.Log.i("Mareshine", "winter frame: " + it.name + " fetched");
            } catch (IOException e) {
                android.util.Log.i("Mareshine", "winter frame: " + it.name + " not fetched (" + e.getMessage() + ")");
                part.delete();
                all = false;
            }
        }
        return all;
    }
}
