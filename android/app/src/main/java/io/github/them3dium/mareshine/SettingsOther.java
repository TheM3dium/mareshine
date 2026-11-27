package io.github.them3dium.mareshine;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.them3dium.mareshine.L.t;

// The OTHER tab: tour, winter event, app language, notices, sync, updates,
// performance, logs, reset; SettingsCredits adds what follows.
final class SettingsOther extends SettingsSection {
    SettingsOther(SettingsActivity s) { super(s); }

    @Override
    void build() {
        if (!mInGame) {
            section("TOUR");
            add(new Action("Tour", "Watch the app's tour again: all of it or only the newest features.", null, s::askTour));
        }
        if (!mInGame && Winter.inSeason(s)) {
            section("WINTER");
            // music, snow and lights have their switches under the launcher's logo
            add(new WinterToggle(Winter.ON, "Winter event",
                "Until 6 January: the winter logo with its lights, light snow in the menus and Christmas music. "
                    + "Music, snow and lights have their own switches under the logo on the main screen."));
        }
        section("CONTROLLER");
        add(new Toggle(MenuKeys.KEY, "Swap A and B in menus", "For Nintendo-style controllers: B confirms and A goes back in the app's menus. The game's own buttons stay as they are.", false, false) {
            @Override void click() {
                super.click();
                MenuKeys.set("1".equals(mSettings.get(MenuKeys.KEY)));
            }
            @Override void step(int dir) {
                super.step(dir);
                MenuKeys.set("1".equals(mSettings.get(MenuKeys.KEY)));
            }
        });
        section("APP LANGUAGE");
        add(new Choice("", "App language",
            "The language of this app's menus and settings. System follows the device's language. The game's own "
                + "text is set separately under GAME → Language.",
            L.SYSTEM, L.CODES.clone(), appLanguageNames()) {
            @Override int index() {
                String v = L.chosen(ctx());
                for (int i = 0; i < values.length; i++) if (values[i].equals(v)) return i;
                return 0;
            }
            @Override void set(int i) { switchLanguage(values[i]); }
        });

        section("NOTICES");
        add(new Toggle(SunshineActivity.SHADER_POPUP_SETTING, "Shader compiling in game",
            "While the app compiles shaders in the background, a small box at the bottom left of the game shows how far it is. Until it is done, places you visit for the first time can stutter briefly.", true, false));
        add(new Toggle(SunshineActivity.MENU_HINT_SETTING, "How to open the quick menu",
            "When the game starts and the quick menu closes, a short notice at the top says how to open the quick "
                + "menu (Select on a controller, a three-finger swipe on touch).", true, false));

        section("SYNC");
        String syncNote = "\n\n" + t("Quit to the main menu to sync.");
        Row syncFile = new Action("Sync file",
            t("Keeps your game saves, save states and achievements the same on several devices, through one file "
                + "in Google Drive, Dropbox or any other storage your device offers. Create it on the first device, "
                + "then choose the same file on the others (or use the Wi-Fi sync below).\n\nMareshine syncs when "
                + "it starts and when you leave the game. Anything it replaces is kept in sync-backups/ in your "
                + "data folder.")
                + (mInGame ? syncNote : ""),
            () -> {
                String n = Sync.fileName(ctx());
                return n == null ? t("Off") : n;
            },
            this::chooseSyncFile);
        syncFile.enabled = !mInGame;
        add(syncFile);
        Row wifi = new Action("Sync with a device in the same Wi-Fi",
            t("Without a cloud: open this on both devices, choose the other one and enter the code it shows. "
                + "Works on TVs too.") + (mInGame ? syncNote : ""),
            null, () -> startActivity(new Intent(s, WifiSyncActivity.class)));
        wifi.enabled = !mInGame;
        add(wifi);
        add(new Toggle(Sync.SETTING_STATES, "Sync save states",
            "Save states can be large, which makes each sync take longer. On another device a save state loads "
                + "the place it was saved at.", true, false));
        Row syncNow = new Action("Sync now",
            t("Syncs at once and says what changed.") + (mInGame ? syncNote : ""),
            () -> {
                long l = Sync.lastSync(ctx());
                return l == 0 ? "" : java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
                    java.text.DateFormat.SHORT).format(new java.util.Date(l));
            },
            () -> {
                if (!Sync.configured(ctx())) { chooseSyncFile(); return; }
                android.widget.Toast.makeText(s, t("Syncing…"), android.widget.Toast.LENGTH_SHORT).show();
                Sync.run(s, (msg, changed) -> {
                    if (msg != null) android.widget.Toast.makeText(s, msg, android.widget.Toast.LENGTH_LONG).show();
                    refreshValues();
                });
            });
        syncNow.enabled = !mInGame;
        add(syncNow);

        section("UPDATES");
        add(new Toggle(Updates.SETTING, "Check for updates automatically",
            "Each time the app starts, Mareshine looks for a newer version and offers it. Nothing is installed "
                + "without your OK.", true, false));
        add(new Toggle(Updates.BETA_SETTING, "Offer beta versions",
            "Test versions before they are finished. Off, you get the next stable version once it is out, and it "
                + "replaces the beta. Your data stays.",
            Updates.isBeta(CrashLog.BuildConfigInfo.version(ctx())), false));
        if (Updates.isBeta(CrashLog.BuildConfigInfo.version(s)))
            add(new Action("Back to stable version",
                "Installs the latest stable version over this beta. Your saves, mods and settings stay.",
                null, () -> Updates.backToStable(s)));
        add(new Action("Check for updates now",
            "Looks for a newer version now. It is downloaded and installed only after you confirm it.",
            () -> Updates.found(ctx()) != null
                ? t("New Update!") + "  (" + Updates.version(Updates.found(ctx())) + ")"
                : CrashLog.BuildConfigInfo.version(ctx()),
            () -> {
                Updates.Release r = Updates.found(s);
                if (r != null) Updates.ask(s, r, this::refreshValues);
                else Updates.manualCheck(s);
            }));

        section("PERFORMANCE");
        add(new Toggle("SMS_OVERLAY", "Performance overlay",
            "Shows the frame rate and rendering counters. Detailed timing is optional. Applies the next time the game starts.",
            false, false));
        add(new Toggle("SMS_GX_DETAILED_TIMERS", "Detailed performance timings",
            "Measures rendering phases for diagnostics. Can reduce FPS. Restart the game after changing this.",
            false, false));
        add(new Choice("SMS_GX_PERSISTENT_BUFFER", "Persistent GPU buffer (test)",
            "Automatic enables it on supported Adreno GPUs. Restart the game after changing this.",
            Settings.def("SMS_GX_PERSISTENT_BUFFER", "auto"),
            new String[] {"auto", "0", "1"}, new String[] {"Automatic (Adreno)", "Off", "On"}));

        section("LOGS");
        add(new Row("Logs and crash reports",
            "Writes the game's log and, when it crashes, a crash report to logs/ in your data folder. "
                + "Useful when something goes wrong.") {
            @Override String value() { return CrashLog.isEnabled(ctx()) ? "On" : "Off"; }
            @Override void step(int dir) { CrashLog.setEnabled(ctx(), !CrashLog.isEnabled(ctx())); refreshValues(); }
        });
        add(new Action("Share log",
            "Sends the game's log and the latest crash reports to another app, for example to attach them to a "
                + "bug report on GitHub.",
            () -> "", () -> LogShare.share(s)));
        add(new Action("Save log",
            "Saves the game's log and the latest crash reports as one file, for example in Downloads, to attach "
                + "it to a bug report from the browser.",
            () -> "", () -> LogShare.save(s, SettingsActivity.REQUEST_SAVE_LOG)));
        add(new Action("Copy log",
            "Copies the game's log to the clipboard, to paste it into a bug report.",
            () -> "", () -> LogShare.copy(s)));
        if (!Ratings.URL.isEmpty()) add(new Action("Send to developer",
            "Sends the game's log and the latest crash and freeze reports straight to the developer, with the "
                + "names of your files and folders taken out. You can add a note and see first what is sent.",
            () -> "", () -> ReportSend.ask(s, "manual")));
        if (!Ratings.URL.isEmpty()) add(new Toggle(DeviceInfo.KEY, "Anonymous device info",
            "Sends anonymous info about your device once after each install and update: device model, graphics chip, "
                + "Android and app version, a few settings and the active mod; and which achievements you unlock, "
                + "to find ones that do not work.", false, false));
        section("RESET");
        add(new Action("Reset all settings",
            "Sets every setting back to its default: video (Recommended (HD)), controller, button mapping, "
                + "stick calibration, touch layout, and starting the game automatically.\n\n"
                + "Your disc image, data folder and save games are kept.",
            () -> "", this::confirmResetAll));
        new SettingsCredits(s).build();
    }

    // The winter event's switches (Winter): snow and music change at once.
    class WinterToggle extends Toggle {
        // the event is off until turned on; snow and music are on within it
        WinterToggle(String key, String label, String desc) { super(key, label, desc, !Winter.ON.equals(key), false); }

        @Override void set(int i) {
            super.set(i);
            if (Winter.ON.equals(key)) {
                // turned on here: snow and music too; either way the question is answered for the season
                if ("1".equals(values[i])) { mSettings.put(Winter.SNOW, "1"); mSettings.put(Winter.LIGHTS, "1"); mSettings.put(Winter.MUSIC, "100"); }
                mSettings.put(Winter.ASKED, Integer.toString(Winter.season(mSettings)));
                Settings.write(s, mSettings);
                if ("1".equals(values[i])) {
                    WinterFrame.fetchIfNeeded(s);
                    s.fetchWinterMusic(null);
                }
                refreshValues();
            }
            s.updateWinter();
        }
    }

    // each language in its own name; English, the default, says so (for support)
    static String[] appLanguageNames() {
        String[] n = L.NAMES.clone();
        n[0] = t(n[0]);
        n[1] = n[1] + " (" + t("Default") + ")";
        return n;
    }

    // the new language shows at once: this screen is built again, on the same tab
    void switchLanguage(String code) {
        if (code.equals(L.chosen(s))) { closeOptions(true); return; }
        L.choose(s, code);
        s.recreate();
    }

    void confirmResetAll() {
        new DlDialog(s)
            .setTitle(t("Reset all settings?"))
            .setMessage(t("Every setting goes back to its default. Your disc image, data folder and save games are kept."))
            .setPositiveButton(t("Reset"), (d, w) -> {
                Map<String, String> was = new LinkedHashMap<>(mSettings);
                mSettings.clear();
                mSettings.putAll(Settings.defaults(s));
                Intro.keepSeen(was, mSettings);
                saved();
                s.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE).edit().remove(SettingsActivity.PREF_AUTOSTART).apply();
                CrashLog.setEnabled(s, true);
                refreshValues();
                android.widget.Toast.makeText(s, t("All settings reset to their defaults."), android.widget.Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton(t("Cancel"), null)
            .show();
    }

    void chooseSyncFile() {
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        items.add(t("Create a new sync file"));
        acts.add(() -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE, "mareshine-sync.zip");
            startSyncPicker(i, SettingsActivity.REQUEST_SYNC_CREATE);
        });
        items.add(t("Use an existing sync file"));
        acts.add(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startSyncPicker(i, SettingsActivity.REQUEST_SYNC_OPEN);
        });
        if (Sync.configured(s)) {
            items.add(t("Stop syncing"));
            acts.add(() -> { Sync.forget(s); refreshValues(); });
        }
        dialog().setTitle(t("Sync file"))
            .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
            .setNegativeButton(t("Cancel"), null).show();
    }

    void startSyncPicker(Intent i, int request) {
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            s.startActivityForResult(i, request);
        } catch (android.content.ActivityNotFoundException e) {
            android.widget.Toast.makeText(s, t("This device has no file picker."), android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
