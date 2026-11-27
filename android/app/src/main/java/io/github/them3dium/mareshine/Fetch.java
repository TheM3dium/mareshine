package io.github.them3dium.mareshine;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

// What the small downloads share (WinterFrame, WinterMusic, ModPlugin): each has
// a list in the APK's assets with url, SHA-256 and size per file, loads a file
// with download() and keeps it only when sha256() gives the listed value.
final class Fetch {
    private Fetch() {}

    static final long UNKNOWN_SIZE_LIMIT = 64L << 20;

    // Test builds: SMS_PLUGIN_BASE in settings.txt serves the files from
    // elsewhere (a test server or a file:// folder before they are published);
    // the SHA-256 still decides.
    static String base(Context c, String url) {
        if (!CrashLog.BuildConfigInfo.version(c).contains("dev")) return url;
        String b = Settings.read(c).getOrDefault("SMS_PLUGIN_BASE", "").trim();
        if (b.isEmpty()) return url;
        return (b.endsWith("/") ? b : b + "/") + url.substring(url.lastIndexOf('/') + 1);
    }

    static void download(String url, File to, long size) throws IOException { download(url, to, size, null); }

    /**
     * Loads `url` into `to`, following redirects. More than `size` bytes (or,
     * with no size given, more than UNKNOWN_SIZE_LIMIT) is refused. `bytes`
     * hears of every piece written (for a progress bar).
     */
    static void download(String url, File to, long size, java.util.function.LongConsumer bytes) throws IOException {
        long max = size > 0 ? size : UNKNOWN_SIZE_LIMIT;
        for (int redirects = 0; redirects < 8; redirects++) {
            java.net.URLConnection uc = new URL(url).openConnection();
            uc.setConnectTimeout(15000);
            uc.setReadTimeout(20000);
            HttpURLConnection h = uc instanceof HttpURLConnection ? (HttpURLConnection) uc : null;
            try {
                if (h != null) {
                    h.setInstanceFollowRedirects(false);
                    h.setRequestProperty("User-Agent", "Mareshine");
                    int code = h.getResponseCode();
                    if (code / 100 == 3) {
                        url = new URL(new URL(url), h.getHeaderField("Location")).toString();
                        continue;
                    }
                    if (code != 200) throw new IOException("HTTP " + code);
                }
                try (InputStream in = uc.getInputStream(); OutputStream out = new FileOutputStream(to)) {
                    byte[] buf = new byte[1 << 16];
                    long got = 0;
                    for (int n; (n = in.read(buf)) > 0; ) {
                        got += n;
                        if (got > max) throw new IOException("larger than expected");
                        out.write(buf, 0, n);
                        if (bytes != null) bytes.accept(n);
                    }
                }
                return;
            } finally {
                if (h != null) h.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }

    static String sha256(File f) {
        if (f == null || !f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
            return CutscenePack.hex(md.digest());
        } catch (Exception e) {
            return null;
        }
    }
}
