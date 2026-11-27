package io.github.them3dium.mareshine;

import android.content.Intent;

import static io.github.them3dium.mareshine.L.t;

// The cutscenes' panel in the VIDEO tab: HD movies, MP4s, the frame around them;
// CutsceneActivity does the work.
final class SettingsCutscenes extends SettingsSection {
    SettingsCutscenes(SettingsActivity s) { super(s); }

    @Override void build() {}  // opened from the VIDEO tab's row

    static final String CUTSCENE_INTRO =
        "The game's movies in HD. Restart the game after changing this.";
    static final String CUTSCENE_MORE =
        "The game's 21 movies, upscaled with AI by chasem-dev. The app downloads 5.7 GB and builds the movies "
            + "from your own disc image; they take about 5.8 GB in your data folder.\n\n"
            + "If the HD movies stutter on this device, Convert to MP4 makes lighter videos of them (about 1 GB, "
            + "10–20 minutes); the large original files can be deleted after that.\n\n"
            + "Frame around cutscenes fills the black bars beside the movies with an image. You can replace it with "
            + "your own (cutscenes/overlay.png in your data folder, best 1920×1080).\n\n"
            + "Frame style picks the normal or the winter frame; Automatic shows the winter one during the winter "
            + "event. A mod can bring a frame of its own (a frames folder with overlay.png); while it is on, its "
            + "frame is used.\n\n"
            + "Wide movies across the screen shows the wide movies larger, across the whole widescreen.";

    boolean cutscenesOn() {
        String v = mSettings.getOrDefault(CutscenePack.SETTING, "0");
        return !v.equals("0") && !v.isEmpty() && CutscenePack.complete(s);
    }

    boolean mp4On() {
        String v = mSettings.getOrDefault(CutsceneActivity.MP4_SETTING, "0");
        return !v.equals("0") && !v.isEmpty() && mp4Ready();
    }

    boolean mp4Ready() { return CutsceneActivity.mp4Count(s) == CutsceneActivity.streamedCount(s); }

    String cutsceneModeLabel() { return mp4On() ? "HD (MP4)" : cutscenesOn() ? "HD (THP)" : "Original"; }

    // Original -> HD (THP) -> HD (MP4) -> Original, as far as installed
    void nextCutsceneMode() {
        if (!CutscenePack.complete(s) && !mp4Ready()) { askCutscenes(); return; }
        String mode = mp4On() ? "mp4" : cutscenesOn() ? "thp" : "off";
        String next;
        if (mode.equals("off")) next = CutscenePack.complete(s) ? "thp" : "mp4";
        else if (mode.equals("thp")) next = mp4Ready() ? "mp4" : "off";
        else next = "off";
        mSettings.put(CutscenePack.SETTING, next.equals("thp") ? CutscenePack.dir(s).getAbsolutePath() : "0");
        mSettings.put(CutsceneActivity.MP4_SETTING, next.equals("mp4") ? CutsceneActivity.mp4Dir(s).getAbsolutePath() : "0");
        saved();
        restartNote();
    }

    // In the game's menu: a setting the game reads when it starts
    void restartNote() {
        if (mInGame)
            android.widget.Toast.makeText(s, t("Takes effect after the game restarts."), android.widget.Toast.LENGTH_LONG).show();
    }

    String cutsceneState() {
        int n = CutscenePack.installedCount(s);
        if (CutscenePack.complete(s)) return "Installed";
        return n == 0 ? "Not installed" : t("%d of 21", n);
    }

    String mp4State() {
        int n = CutsceneActivity.mp4Count(s);
        if (mp4Ready()) return "Converted";
        return n == 0 ? "Not converted" : t("%d of %d", n, CutsceneActivity.streamedCount(s));
    }

    @SuppressWarnings("unchecked")
    Panel cutscenePanel(Row row) {
        Panel p = new Panel();
        p.row = row;
        p.intro = CUTSCENE_INTRO;
        p.more = CUTSCENE_MORE;
        p.labels = new String[] {"HD cutscenes", "Download HD cutscenes", "Convert to MP4 (for weaker devices)",
            "Frame around cutscenes", "Frame style", "Wide movies across the screen", "Skip movies"};
        p.values = new java.util.function.Supplier[] {this::cutsceneModeLabel, this::cutsceneState, this::mp4State,
            () -> frameOn() ? "On" : "Off", this::frameStyleLabel, () -> fillOn() ? "On" : "Off",
            () -> skipMoviesOn() ? "On" : "Off"};
        p.gold = new java.util.function.BooleanSupplier[] {() -> mp4On() || cutscenesOn(), () -> false, () -> false,
            this::frameOn, () -> false, this::fillOn, this::skipMoviesOn};
        // the style only counts with the frame on: greyed until then
        p.dim = new java.util.function.BooleanSupplier[] {null, null, null, null, () -> !frameOn(), null, null};
        p.acts = new Runnable[] {this::nextCutsceneMode, this::chooseCutscenes, this::chooseMp4, this::toggleFrame,
            this::nextFrameStyle,
            () -> { mSettings.put(FILL_SETTING, fillOn() ? "0" : "1"); saved(); },
            () -> { mSettings.put(SKIP_MOVIES_SETTING, skipMoviesOn() ? "0" : "1"); saved(); }};
        return p;
    }

    // --- the frame around cutscenes (SMS_CUTSCENE_FRAME, gx_render.cpp) -------

    static final String FRAME_SETTING = "SMS_CUTSCENE_FRAME";
    static final String FILL_SETTING = "SMS_MOVIE_FILL"; // wide (2:1) movies across the widened screen; on by default

    static final String SKIP_MOVIES_SETTING = "SMS_SKIP_MOVIES"; // the game's movies end at once; off by default

    boolean skipMoviesOn() { return "1".equals(mSettings.get(SKIP_MOVIES_SETTING)); }

    boolean fillOn() { return !"0".equals(mSettings.getOrDefault(FILL_SETTING, "1")); }

    java.io.File frameFile() { return new java.io.File(CutscenePack.dir(s), "overlay.png"); }

    boolean frameOn() {
        String v = mSettings.getOrDefault(FRAME_SETTING, "0");
        return !v.equals("0") && !v.isEmpty();
    }

    // which frame: a mod's (it comes first), else automatic (the winter one
    // during the winter event), normal or winter
    String frameStyleLabel() {
        String mod = Mods.frameModName(s);
        if (mod != null) return t("Mod: %s", mod);
        String st = mSettings.getOrDefault(CutscenePack.FRAME_STYLE_SETTING, "auto");
        return st.equals("normal") ? "Normal" : st.equals("winter") ? "Winter" : "Automatic";
    }

    long mFrameHint;  // when the hint "the frame is off" was last shown

    void nextFrameStyle() {
        // with the frame off the style does nothing: a hint first, the second tap turns the frame on
        if (!frameOn()) {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - mFrameHint < 4000) {
                mFrameHint = 0;
                toggleFrame();
            } else {
                mFrameHint = now;
                android.widget.Toast.makeText(s, t(CutscenePack.FRAME_OFF_HINT), android.widget.Toast.LENGTH_LONG).show();
            }
            return;
        }
        String mod = Mods.frameModName(s);
        if (mod != null) {
            android.widget.Toast.makeText(s, t("The frame of the mod %s is used. Turn the mod off to choose here.", mod),
                android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String st = mSettings.getOrDefault(CutscenePack.FRAME_STYLE_SETTING, "auto");
        mSettings.put(CutscenePack.FRAME_STYLE_SETTING, st.equals("auto") ? "normal" : st.equals("normal") ? "winter" : "auto");
        saved();
        WinterFrame.fetchIfNeeded(s);
        restartNote();
    }

    boolean ensureFrameFile() {
        CutscenePack.installFrames(s);
        return frameFile().isFile();
    }

    void toggleFrame() {
        if (frameOn()) {
            mSettings.put(FRAME_SETTING, "0");
            saved();
            return;
        }
        if (!ensureFrameFile()) {
            android.widget.Toast.makeText(s, t("Put a PNG image at %s first.", frameFile().getAbsolutePath()),
                android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        mSettings.put(FRAME_SETTING, frameFile().getAbsolutePath());
        saved();
    }

    void chooseMp4() {
        if (mInGame && mp4Ready() && !mp4On()) {  // switching to the converted MP4s needs no main menu
            mSettings.put(CutscenePack.SETTING, "0");
            mSettings.put(CutsceneActivity.MP4_SETTING, CutsceneActivity.mp4Dir(s).getAbsolutePath());
            saved();
            restartNote();
            return;
        }
        if (mInGame) {
            android.widget.Toast.makeText(s, t("Quit to the main menu to change this."), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (!mp4Ready()) {
            if (!CutscenePack.complete(s)) {
                android.widget.Toast.makeText(s, t("Install the HD cutscenes first."), android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            dialog().setTitle(t("Convert the HD cutscenes to MP4?"))
                .setMessage(t("Makes H.264 videos of the 20 HD movies with this device's video encoder, about 1 GB. "
                    + "It takes 10–20 minutes; keep the app open. The game then plays them with the hardware video "
                    + "decoder, which is much lighter than the HD pack's THPs."))
                .setPositiveButton(t("Convert"), (d, w) -> startActivity(new Intent(s, CutsceneActivity.class)
                    .putExtra(CutsceneActivity.EXTRA_JOB, CutsceneActivity.JOB_CONVERT)))
                .setNegativeButton(t("Not now"), null).show();
            return;
        }
        boolean thps = CutscenePack.complete(s);
        String[] items = thps ? new String[] {t("Delete the HD pack's THPs (keep the MP4s)"), t("Remove the MP4s")}
                              : new String[] {t("Remove the MP4s")};
        dialog().setTitle(t("Convert to MP4 (for weaker devices)"))
            .setItems(items, (d, w) -> {
                if (thps && w == 0) {
                    dialog().setTitle(t("Delete the HD pack's THPs?"))
                        .setMessage(t("Frees %s. The HD cutscenes keep playing from the MP4s; HD (THP) is no longer available until you install the pack again.",
                            CutsceneActivity.gb(CutscenePack.size(CutscenePack.thpDir(s)))))
                        .setPositiveButton(t("Delete"), (d2, w2) -> {
                            TexturePackActivity.remove(new java.io.File(CutscenePack.dir(s), "files"));
                            TexturePackActivity.remove(new java.io.File(CutscenePack.dir(s), ".checked"));
                            new java.io.File(CutscenePack.dir(s), CutscenePack.MARKER).delete();
                            mSettings.put(CutscenePack.SETTING, "0");
                            mSettings.put(CutsceneActivity.MP4_SETTING, CutsceneActivity.mp4Dir(s).getAbsolutePath());
                            saved();
                        })
                        .setNegativeButton(t("Cancel"), null).show();
                } else {
                    TexturePackActivity.remove(CutsceneActivity.mp4Dir(s));
                    mSettings.put(CutsceneActivity.MP4_SETTING, "0");
                    saved();
                }
            })
            .setNegativeButton(t("Cancel"), null).show();
    }

    void askCutscenes() {
        if (mInGame) {
            android.widget.Toast.makeText(s, t("Quit to the main menu to change this."), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        dialog().setTitle(t("Install the HD cutscenes?"))
            .setMessage(t("Downloads 5.7 GB of patches and builds the 21 HD movies from your own disc image. "
                + "Needs about 6.8 GB free while installing and 5.8 GB afterwards. It can take a while; an "
                + "interrupted installation continues where it stopped."))
            .setPositiveButton(t("Install"), (d, w) -> startActivity(new Intent(s, CutsceneActivity.class)))
            .setNegativeButton(t("Not now"), null)
            .show();
    }

    void chooseCutscenes() {
        if (!CutscenePack.complete(s) && CutscenePack.installedCount(s) == 0) { askCutscenes(); return; }
        String[] items = CutscenePack.complete(s)
            ? new String[] {t("Remove the HD cutscenes")}
            : new String[] {t("Continue the installation"), t("Remove the HD cutscenes")};
        dialog().setTitle(t("HD cutscenes"))
            .setItems(items, (d, w) -> {
                if (items.length == 2 && w == 0) { askCutscenes(); return; }
                dialog().setTitle(t("Remove the HD cutscenes?"))
                    .setMessage(t("Deletes cutscenes/ from your data folder (%s). The game plays its original movies again.",
                        CutsceneActivity.gb(CutscenePack.size(CutscenePack.dir(s)))))
                    .setPositiveButton(t("Remove"), (d2, w2) -> {
                        TexturePackActivity.remove(CutscenePack.dir(s));
                        mSettings.put(CutscenePack.SETTING, "0");
                        mSettings.put(CutsceneActivity.MP4_SETTING, "0");
                        saved();
                    })
                    .setNegativeButton(t("Cancel"), null).show();
            })
            .setNegativeButton(t("Cancel"), null).show();
    }
}
