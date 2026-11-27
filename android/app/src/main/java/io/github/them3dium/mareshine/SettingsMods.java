package io.github.them3dium.mareshine;

import android.content.Intent;

import java.util.List;

import static io.github.them3dium.mareshine.L.t;

// The MODS tab: the mod manager (Mods, ModsActivity), its settings and tidying up its files.
final class SettingsMods extends SettingsSection {
    SettingsMods(SettingsActivity s) { super(s); }

    @Override
    void build() {
        section("MODS");
        add(new Action("Open mods",
            "Mod packages that change the game's files and textures, and games made from your disc such as Super "
                + "Mario Eclipse: switch them on or off, set their order, find and import new ones. Changes apply when "
                + "the game starts.",
            () -> {
                int on = 0, all = 0;
                for (Mods.Mod m : Mods.list(ctx())) {
                    all++;
                    if (m.enabled) on++;
                }
                return all == 0 ? t("None") : t("%d of %d on", on, all);
            },
            () -> startActivity(new Intent(s, ModsActivity.class))) {
            @Override boolean hasArrow() { return true; }
        });
        add(new Action("Check for mod updates",
            "Looks for newer versions of your mods (each part of Super Mario Eclipse on its own) and asks which to "
                + "install.",
            null, () -> startActivity(new Intent(s, ModsActivity.class).putExtra(ModsActivity.EXTRA_UPDATES, true))));
        add(new Toggle(ModsActivity.AUTO_UPDATES_KEY, "Look for updates automatically",
            "Once a day, when the app starts, it looks for mod updates and tells you only when there are some.",
            true, false));
        add(new Choice("SMS_MODS_PER_PAGE", "Mods per page", "How many mods the mod list shows at a time.", "8",
            new String[] {"5", "8", "10", "15"}, new String[] {"5", "8", "10", "15"}));
        add(new Toggle(ModsActivity.UNTESTED_KEY, "Show untested mods",
            "Search Mods also lists mods we have not checked yet. They may not work.", false, false));

        section("TIDY UP");
        add(new Action("Switch all mods off",
            "Plays Super Mario Sunshine as it is, without uninstalling anything. Switch them on again in the mod "
                + "list.",
            () -> {
                int on = 0;
                for (Mods.Mod m : Mods.list(ctx())) if (m.enabled) on++;
                return on == 0 ? t("All off") : t("%d on", on);
            },
            () -> {
                List<Mods.Mod> all = Mods.list(ctx());
                for (Mods.Mod m : all) m.enabled = false;
                Mods.save(ctx(), all);
                mSettings.putAll(Settings.read(s));
                rebuild();
            }));
        add(new Action("Delete leftover downloads",
            "Downloads that were stopped half way and the pictures of mod pages kept for later. Nothing installed "
                + "is touched.",
            later(() -> mb(Mods.leftovers(ctx()))),
            () -> {
                Mods.deleteLeftovers(ctx());
                rebuild();
            }));
        add(new Action("Uninstall all mods",
            "Deletes every mod and its files from mods/ in your data folder, Super Mario Eclipse's games among them. "
                + "Your saves stay.",
            later(() -> mb(Mods.size(Mods.dir(ctx())))),
            () -> s.choice(t("Uninstall all mods?"), t("Every mod is deleted (%s). This cannot be undone.",
                    mb(Mods.size(Mods.dir(ctx())))),
                new String[] {t("Uninstall all")}, new Runnable[] {() -> {
                    Mods.uninstallAll(ctx());
                    mSettings.remove(Mods.KEY);
                    mSettings.remove(Mods.OPTIONS_KEY);
                    mSettings.putAll(Settings.read(s));
                    rebuild();
                }})));
    }

    // a row's value that takes a while (sizes of many files): "…" until it is
    // worked out off the main thread, then shown
    java.util.function.Supplier<String> later(java.util.function.Supplier<String> slow) {
        final String[] got = {null};
        final boolean[] started = {false};
        return () -> {
            if (got[0] != null) return got[0];
            if (!started[0]) {
                started[0] = true;
                new Thread(() -> {
                    String v = slow.get();
                    s.runOnUiThread(() -> {
                        got[0] = v;
                        refreshValues();
                    });
                }, "settings-value").start();
            }
            return "…";
        };
    }

    static String mb(long bytes) {
        return bytes >= 1e9 ? String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1e9)
            : String.format(java.util.Locale.ROOT, "%.0f MB", bytes / 1e6);
    }
}
