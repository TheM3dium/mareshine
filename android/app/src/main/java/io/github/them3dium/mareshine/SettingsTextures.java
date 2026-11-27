package io.github.them3dium.mareshine;

import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

import static io.github.them3dium.mareshine.L.t;

// The texture pack's panel in the VIDEO tab and its questions; TexturePackActivity
// does the downloading.
final class SettingsTextures extends SettingsSection {
    SettingsTextures(SettingsActivity s) { super(s); }

    @Override void build() {}  // opened from the VIDEO tab's row

    static final String TEXTURE_INTRO = "Sharper textures from a texture pack. Restart the game after changing packs.";
    // several texture sources at once (this pack and mods with textures)
    static final String TEXTURE_MIX = "Texture packs from mods load after this one and win where both replace the same "
        + "texture. Several packs at once can clash: textures that do not match, or more video memory and longer "
        + "loading. If something looks wrong, switch the other packs off.";

    static final String TEXTURE_MORE =
        "Download the Super Mario Sunshine UHD Texture Pack by qashto and razius, in HD (1080p) or Ultra HD "
            + "(4K). Or use your own pack: copy it into textures/ in your data folder (a Dolphin pack for the North "
            + "American version).\n\n"
            + "The HD extras add HD text and menus for the other languages. They also work with your own pack, "
            + "but replace some of its textures.";

    boolean texturesOn() { return !"0".equals(mSettings.getOrDefault("SMS_HD_TEXTURES", "1")); }

    String packLabel() {
        String p = TexturePackActivity.installedPack(s);
        return p == null ? "No pack" : p.equals("1080") ? "HD 1080p" : p.equals("4k") ? "Ultra HD 4K" : "Your own pack";
    }

    @SuppressWarnings("unchecked")
    Panel texturePanel(Row row) {
        Panel p = new Panel();
        p.row = row;
        p.intro = TEXTURE_INTRO;
        p.more = TEXTURE_MORE;
        if (Mods.MENU) p.note = TEXTURE_MIX;
        p.labels = new String[] {"Texture pack", "Download texture pack", "Download HD extras"};
        p.values = new java.util.function.Supplier[] {
            () -> texturesOn() ? "On" : "Off",
            this::packLabel,
            () -> TexturePackActivity.extrasInstalled(s) ? "Installed" : "Not installed"};
        p.gold = new java.util.function.BooleanSupplier[] {this::texturesOn, () -> false, () -> false};
        p.acts = new Runnable[] {
            () -> {
                boolean now = !texturesOn();
                mSettings.put("SMS_HD_TEXTURES", now ? "1" : "0");
                saved();
                if (now) afterTexturesOn();
            },
            this::choosePack,
            this::chooseExtras};
        return p;
    }

    void startPackJob(String job) {
        startActivity(new Intent(s, TexturePackActivity.class).putExtra(TexturePackActivity.EXTRA_JOB, job));
    }

    void choosePack() {
        String cur = TexturePackActivity.installedPack(s);
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if ("1080".equals(cur) || "4k".equals(cur)) {
            items.add(t("Install again"));
            acts.add(() -> startPackJob("4k".equals(cur) ? TexturePackActivity.JOB_4K : TexturePackActivity.JOB_1080));
        }
        items.add(t("Download HD, 1080p  (156 MB, recommended)"));
        acts.add(() -> startPackJob(TexturePackActivity.JOB_1080));
        items.add(t("Download Ultra HD, 4K  (986 MB, 3.2 GB on the device)"));
        acts.add(() -> startPackJob(TexturePackActivity.JOB_4K));
        if ("1080".equals(cur) || "4k".equals(cur)) {
            items.add(t("Remove the installed pack"));
            acts.add(() -> dialog().setTitle(t("Remove the texture pack?"))
                .setMessage(t("Deletes textures/GMS from your data folder. Your own packs and the extras stay."))
                .setPositiveButton(t("Remove"), (d, w) -> {
                    TexturePackActivity.remove(new java.io.File(DataDir.texturesDir(s), "GMS"));
                    refreshValues();
                })
                .setNegativeButton(t("Cancel"), null).show());
        }
        dialog().setTitle(t("Texture pack: HD or Ultra HD"))
            .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
            .setNegativeButton(t("Cancel"), null)
            .show();
    }

    void chooseExtras() {
        if (TexturePackActivity.extrasInstalled(s)) {
            dialog().setTitle(t("HD extras"))
                .setItems(new String[] {t("Install again"), t("Remove")}, (d, w) -> {
                    if (w == 0) startPackJob(TexturePackActivity.JOB_EXTRAS);
                    else {
                        TexturePackActivity.remove(new java.io.File(DataDir.texturesDir(s), TexturePackActivity.EXTRAS.installDir));
                        refreshValues();
                    }
                })
                .setNegativeButton(t("Cancel"), null).show();
        } else {
            askExtras(t("Install the HD extras?"));
        }
    }

    void askExtras(String title) {
        dialog().setTitle(title)
            .setMessage(t("208 extra HD textures the default texture pack does not cover, 64 MB.\n\n"
                + "Caution: if you use your own texture pack, the extras can replace some of its textures."))
            .setPositiveButton(t("Install"), (d, w) -> startPackJob(TexturePackActivity.JOB_EXTRAS))
            .setNegativeButton(t("Not now"), null)
            .show();
    }

    // HD textures just turned on: offer what is missing
    void afterTexturesOn() {
        String pack = TexturePackActivity.installedPack(s);
        if (pack == null) {
            dialog().setTitle(t("No texture pack installed"))
                .setMessage(t("Download the texture pack now (HD 1080p or Ultra HD 4K)? You can also add your own pack to textures/ "
                    + "in your data folder instead."))
                .setPositiveButton(t("Choose a pack"), (d, w) -> choosePack())
                .setNegativeButton(t("Later"), null)
                .show();
        } else if (!TexturePackActivity.extrasInstalled(s)) {
            askExtras(t("The HD extras seem not to be installed. Install them?"));
        }
    }
}
