package io.github.them3dium.mareshine;

import android.util.DisplayMetrics;

import java.util.ArrayList;
import java.util.List;

import static io.github.them3dium.mareshine.L.t;

// The VIDEO tab: profile, resolution, picture, quality, effects, graphics driver.
// The texture pack's and the cutscenes' rows open SettingsTextures and SettingsCutscenes.
final class SettingsVideo extends SettingsSection {
    SettingsVideo(SettingsActivity s) { super(s); }

    final SettingsTextures mTextures = new SettingsTextures(s);
    final SettingsCutscenes mCutscenes = new SettingsCutscenes(s);

    static final String[][] PRESETS = {
        // name, render_scale, frame_rate, widescreen, widescreen_hud, draw_distance, msaa, anisotropic, fxaa, shadows/reflections/water/shimmer disabled
        {"Recommended (HD)", "1.5", "30", "16:9", "edges", "1.0", "0", "4", "0", "0", "0", "0", "0"},
        {"Low", "0.5", "30", "16:9", "centre", "0.7", "0", "0", "0", "1", "1", "1", "1"},
        {"Medium", "1.0", "30", "16:9", "edges", "1.0", "0", "2", "0", "0", "0", "0", "1"},
        {"High", "1.5", "30", "16:9", "edges", "1.5", "2", "4", "1", "0", "0", "0", "0"},
        {"Ultra", "4.0", "60", "16:9", "edges", "3.0", "8", "16", "1", "0", "0", "0", "0"},
    };
    static final String[] PRESET_KEYS = {"render_scale", "frame_rate", "widescreen", "widescreen_hud",
        "draw_distance", "msaa", "anisotropic", "fxaa", "disable_shadows", "disable_reflections",
        "disable_water_anim", "disable_shimmer"};

    int currentPreset() {
        for (int p = 0; p < PRESETS.length; p++) {
            boolean all = true;
            for (int k = 0; k < PRESET_KEYS.length && all; k++)
                all = PRESETS[p][k + 1].equals(mSettings.getOrDefault(PRESET_KEYS[k], Settings.def(PRESET_KEYS[k], "")));
            if (all) return p;
        }
        return -1;
    }

    String screenRatio() {
        DisplayMetrics dm = s.getResources().getDisplayMetrics();
        int w = Math.max(dm.widthPixels, dm.heightPixels), h = Math.min(dm.widthPixels, dm.heightPixels);
        int a = w, b = h;
        while (b != 0) { int t = a % b; a = b; b = t; }
        return a > 0 ? (w / a) + ":" + (h / a) : "16:9";
    }

    // the screen's shape as players know it: the nearest of the usual ones
    // (2142x960 is exactly 357:160, about 20:9)
    static String roughRatio(String exact) {
        String[] known = {"4:3", "16:10", "16:9", "18:9", "19.5:9", "20:9", "21:9", "32:9"};
        float r = ratio(exact);
        String best = exact;
        float diff = Float.MAX_VALUE;
        for (String k : known) {
            float d = Math.abs(ratio(k) - r);
            if (d < diff) { diff = d; best = k; }
        }
        return best.equals(exact) ? exact : "≈ " + best;
    }

    static float ratio(String s) {
        String[] p = s.split(":");
        try { return Float.parseFloat(p[0]) / Float.parseFloat(p[1]); } catch (Exception e) { return 0; }
    }
    @Override
    void build() {
        section("PROFILE");
        add(new Row("Profile", "") {
            @Override String value() { int p = currentPreset(); return p < 0 ? "Custom" : PRESETS[p][0]; }
            @Override void step(int dir) {
                int p = currentPreset();
                int n = p < 0 ? 0 : (p + dir + PRESETS.length) % PRESETS.length;
                for (int k = 0; k < PRESET_KEYS.length; k++) mSettings.put(PRESET_KEYS[k], PRESETS[n][k + 1]);
                saved();
            }
        });

        section("RESOLUTION");
        add(new Choice("render_scale", "Internal resolution",
            "How sharp the game is drawn. 2× is about Full HD (1080p). Higher looks sharper but needs a faster "
                + "device.",
            Settings.def("render_scale", "1.5"),
            new String[] {"0.5", "0.75", "1.0", "1.5", "2.0", "3.0", "4.0"},
            new String[] {"0.5× (264p)", "0.75× (396p)", "1× (528p, GameCube)", "1.5× (792p, ~720p)",
                "2× (1056p, ~1080p)", "3× (1584p)", "4× (2112p, ~4K)"}));
        add(new Choice("frame_rate", "Frame rate",
            "30 FPS is the game's own. 60 FPS is smoother in levels but needs a fast device; 120 FPS also needs "
                + "a 120 Hz screen. The game runs at the same speed either way; menus and videos stay at 30.",
            "30", new String[] {"30", "60", "120"}, new String[] {"30 FPS", "60 FPS", "120 FPS"}));

        section("PICTURE");
        String auto = screenRatio(), rough = roughRatio(auto);
        List<String> wv = new ArrayList<>(java.util.Arrays.asList("16:9", "16:10", "20:9", "21:9", "off"));
        List<String> wl = new ArrayList<>(java.util.Arrays.asList("16:9", "16:10", "20:9", "21:9", "Off (4:3)"));
        if (!wv.contains(auto)) { wv.add(1, auto); wl.add(1, t("This screen (%s)", rough)); }
        add(new Choice("widescreen", "Widescreen",
            t("The game camera shows a wider view; nothing is stretched. Choose your screen's shape "
                + "(this screen is %s). Cutscene videos stay 4:3.", rough),
            "16:9", wv.toArray(new String[0]), wl.toArray(new String[0])));
        add(new Choice("widescreen_hud", "HUD position",
            "Where coins, the water gauge and lives are shown in widescreen.",
            "edges", new String[] {"edges", "centre"}, new String[] {"Screen edges", "4:3 area"}));

        section("QUALITY");
        add(new Choice("draw_distance", "Draw distance",
            "How far away objects are still drawn. 1.0 is the original; 1.5 shows clearly more.",
            Settings.def("draw_distance", "1.0"), new String[] {"0.7", "1.0", "1.5", "2.0", "3.0", "5.0"},
            new String[] {"0.7×", "1× (original)", "1.5×", "2×", "3×", "5×"}));
        add(new Choice("msaa", "Anti-aliasing (MSAA)",
            "Smooths jagged edges. Higher values need more GPU power.",
            Settings.def("msaa", "0"), new String[] {"0", "2", "4", "8"}, new String[] {"Off", "2×", "4×", "8×"}));
        add(new Choice("anisotropic", "Texture filtering",
            "Keeps the ground and walls sharp at an angle.",
            "4", new String[] {"0", "2", "4", "8", "16"}, new String[] {"Off", "2×", "4×", "8×", "16×"}));
        add(new Toggle("fxaa", "FXAA",
            "A soft extra edge filter. Usually not needed with MSAA.", false, false));

        section("TEXTURE PACK AND CUTSCENES");
        Row[] pack = new Row[1];
        pack[0] = new Action("Texture pack settings", t(SettingsTextures.TEXTURE_INTRO) + "\n\n" + t(SettingsTextures.TEXTURE_MORE) + (Mods.MENU ? "\n\n" + t(SettingsTextures.TEXTURE_MIX) : ""),
            () -> !mTextures.texturesOn() ? t("Off") : t(mTextures.packLabel()) + (TexturePackActivity.extrasInstalled(ctx()) ? t(" + extras") : ""),
            () -> openPanel(mTextures.texturePanel(pack[0])));
        add(pack[0]);
        Row[] cut = new Row[1];
        cut[0] = new Action("Cutscene settings", t(SettingsCutscenes.CUTSCENE_INTRO) + "\n\n" + t(SettingsCutscenes.CUTSCENE_MORE),
            () -> t(mCutscenes.cutsceneModeLabel()),
            () -> openPanel(mCutscenes.cutscenePanel(cut[0])));
        add(cut[0]);

        section("EFFECTS");
        add(new Toggle("disable_shadows", "Shadows", "Character and object shadows. Off is faster.", true, true));
        add(new Toggle("disable_reflections", "Reflections", "Reflections on water and shiny surfaces.", true, true));
        add(new Toggle("disable_water_anim", "Water animation", "The animated water surface.", true, true));
        add(new Toggle("disable_shimmer", "Heat shimmer", "The shimmer and glow effects.", true, true));
        add(new Toggle("copy_writeback", "Copy write-back",
            "Copies what the game draws into its own textures back to the game's memory, as on the GameCube. Turning it off can raise FPS on weaker devices; the goop map is always copied, so cleaning goop still works. Restart the game after changing this.",
            true, false));
        section("PERFORMANCE");
        add(new Toggle(PerformanceOffer.KEY, "Performance mode",
            "Turns on multithreading: keeps the game on your device's fastest CPU cores and gives the graphics "
                + "driver a core of its own. Helps most on cheaper devices with only two fast cores; on fast "
                + "devices it changes little. "
                + "If the picture stays black after switching apps, turn it off. Restart the game after changing this.",
            false, false));
        section("GRAPHICS DRIVER");
        final boolean angleBroken = AngleOffer.available() && AngleOffer.broken(s);
        Toggle angle = new Toggle("SMS_ANGLE", "ANGLE (Vulkan) – Alpha",
            angleBroken
                ? "Not available on this device: ANGLE crashed here before the game could start drawing, so it stays off "
                    + "until your device or Mareshine gets an update. The game uses your device's own graphics driver."
                : AngleOffer.available()
                ? "Draws the game through ANGLE on Vulkan instead of your device's own graphics driver. Only briefly tested: "
                    + "it may help on devices whose driver shows glitches or runs slowly (often Mali GPUs), or make "
                    + "things worse. Turned off by itself if the game has a problem with it. Restart the game after "
                    + "changing this."
                : "Not available on this device: it needs the ANGLE that Android 15 and later carry. The game uses "
                    + "your device's own graphics driver.",
            false, false);
        angle.enabled = !angleBroken;
        add(angle);
        section("RESET");
        add(new Action("Reset video settings", "Sets the VIDEO tab back to Recommended (HD).", () -> "", () -> {
            for (int k = 0; k < PRESET_KEYS.length; k++) mSettings.put(PRESET_KEYS[k], PRESETS[0][k + 1]);
            mSettings.put("aspect", "keep");
            saved();
            Notice.show(s, t("Video settings reset to Recommended (HD)."), false);
        }));
    }
}
