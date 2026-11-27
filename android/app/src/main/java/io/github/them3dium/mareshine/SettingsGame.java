package io.github.them3dium.mareshine;

import android.content.Context;
import android.content.Intent;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static io.github.them3dium.mareshine.L.t;

// The GAME tab: disc image, game language, sound, data folder, autostart.
final class SettingsGame extends SettingsSection {
    SettingsGame(SettingsActivity s) { super(s); }

    @Override
    void build() {
        section("DISC");
        String inGameNote = "\n\n" + t("Quit to the main menu to change this.");
        Row disc = new Action("Disc image",
            t("The Super Mario Sunshine disc image the game starts from (USA, GMSE01, revision 0). "
                + "A picked file is checked first and copied into iso/ in your data folder.") + (mInGame ? inGameNote : ""),
            () -> {
                File iso = DiscFinder.find(ctx());
                return iso != null ? iso.getName() : "None";
            },
            () -> s.finishWith(SettingsActivity.ACTION_PICK_ISO));
        disc.enabled = !mInGame;
        add(disc);
        Row verify = new Action("Verify disc",
            t("Checks that the disc image is a good, complete copy of the game. Takes a moment; the result is "
                + "remembered.") + (mInGame ? inGameNote : ""),
            () -> {
                File iso = DiscFinder.find(ctx());
                if (iso == null) return "—";
                String sha = DiscCheck.cachedSha1(ctx(), iso);
                return sha == null ? "Not checked" : sha.equals(DiscCheck.REDUMP_SHA1) ? "✓ Verified" : "⚠ Differs";
            },
            () -> s.finishWith(SettingsActivity.ACTION_VERIFY_ISO));
        verify.enabled = !mInGame;
        add(verify);

        section("LANGUAGE");
        // the game's language, with the language packs' maker and the cutscene
        // subtitles (one setting with the game's own option) under its choices
        add(new Choice("language", "Game language",
            "The language of the game's text and menus. English is built in; French, German, Spanish and Italian "
                + "can be made from your own European disc image (below the languages).\n\nSubtitles in cutscenes "
                + "is the same setting as the subtitle option in the game's own options.\n\nThe language applies "
                + "the next time the game starts.",
            "en", new String[] {"en"}, new String[] {"English"}) {
            @Override void reload() {
                List<String> v = new ArrayList<>(), l = new ArrayList<>();
                v.add("en");
                l.add("English");
                java.io.File[] fs = DataDir.languagesDir(ctx()).listFiles();
                if (fs != null) {
                    java.util.Arrays.sort(fs);
                    for (java.io.File f : fs)
                        if (new java.io.File(f, "files").isDirectory() && !f.getName().startsWith(".")) {
                            v.add(f.getName());
                            l.add(LanguagePackActivity.languageName(f.getName()));
                        }
                }
                String cur = mSettings.getOrDefault(key, "en");
                if (!v.contains(cur)) {
                    v.add(cur);
                    l.add(t("%s (not installed)", LanguagePackActivity.languageName(cur)));
                }
                values = v.toArray(new String[0]);
                labels = l.toArray(new String[0]);
            }

            boolean subtitles() { return !"0".equals(mSettings.getOrDefault("SMS_SUBTITLES", "1")); }

            @Override String[] extras() {
                java.io.File pal = LanguagePackActivity.europeanDisc(ctx());
                List<String> e = new ArrayList<>();
                e.add(values.length > 1 ? t("Install the languages again from your own EU .iso file")
                                        : t("Extract languages from your own EU .iso file"));
                e.add(t("Subtitles in cutscenes") + ": " + t(subtitles() ? "On" : "Off"));
                if (pal != null) e.add(t("Delete the European disc image (%.1f GB)", pal.length() / 1e9));
                return e.toArray(new String[0]);
            }

            @Override void extra(int i) {
                if (i == 2) {
                    java.io.File pal = LanguagePackActivity.europeanDisc(ctx());
                    if (pal == null) return;
                    dialog().setTitle(t("Delete the European disc image?"))
                        .setMessage(t("The language packs do not need it any more. Delete %s?", pal.getName()))
                        .setPositiveButton(t("Delete it"), (d, w) -> {
                            String err = LanguagePackActivity.deleteDisc(pal);
                            if (err != null)
                                dialog().setTitle(t("The European disc could not be deleted")).setMessage(err)
                                    .setPositiveButton(t("OK"), null).show();
                            refreshValues();
                        })
                        .setNegativeButton(t("Cancel"), null).show();
                    return;
                }
                if (i == 0) {
                    if (mInGame)
                        android.widget.Toast.makeText(ctx(), t("Only in the main menu, not while the game runs."),
                            android.widget.Toast.LENGTH_SHORT).show();
                    else
                        startActivity(new Intent(s, LanguagePackActivity.class));
                } else {
                    mSettings.put("SMS_SUBTITLES", subtitles() ? "0" : "1");
                    saved();
                }
            }
        });

        // the mixer's music and sound effect gains (platform/audio, decomp-patches/audio-05)
        section("SOUND");
        add(new Volume("SMS_MUSIC_VOLUME", "Music",
            "How loud the music is. 0% turns it off."));
        add(new Volume("SMS_SFX_VOLUME", "Sound effects",
            "How loud sound effects and voices are. 0% turns them off."));

        section("DATA");
        Row data = new Action("Data folder",
            t("Where your settings, saves, disc image, texture packs and logs are kept. They are copied over "
                + "when you change it.") + (mInGame ? inGameNote : ""),
            () -> {
                File d = DataDir.get(ctx());
                return DataDir.isCustom(ctx()) ? d.getName() : "App folder";
            },
            () -> s.finishWith(SettingsActivity.ACTION_DATA_DIR));
        data.enabled = !mInGame;
        add(data);

        section("STARTUP");
        add(new Row("Start game automatically",
            "When a working disc image is set, opening the app starts the game straight away, without this "
                + "menu.") {
            boolean on() { return s.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE).getBoolean(SettingsActivity.PREF_AUTOSTART, false); }
            @Override String value() { return on() ? "On" : "Off"; }
            @Override void step(int dir) {
                s.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE).edit().putBoolean(SettingsActivity.PREF_AUTOSTART, !on()).apply();
                refreshValues();
            }
        });
    }

    // A volume in percent (platform/audio/dsp_mixer.cpp); 0 is off.
    class Volume extends Slider {
        Volume(String key, String label, String desc) { super(key, label, desc, 100, 0, 100, 10); }

        @Override String value() { return get() == 0 ? t("Off") : super.value(); }
    }
}
