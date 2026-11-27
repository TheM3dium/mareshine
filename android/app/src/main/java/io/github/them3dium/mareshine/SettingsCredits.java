package io.github.them3dium.mareshine;

import android.widget.ScrollView;
import android.widget.TextView;

import static io.github.them3dium.mareshine.L.t;

// The end of the OTHER tab: version, credits and the disclaimer.
final class SettingsCredits extends SettingsSection {
    SettingsCredits(SettingsActivity s) { super(s); }

    // ABOUT, CREDITS and LEGAL, at the end of the OTHER tab
    @Override
    void build() {
        section("ABOUT");
        add(new Action("Version", "Mareshine, a Super Mario Sunshine port for Android.",
            () -> CrashLog.BuildConfigInfo.version(ctx()), () -> {}));

        section("CREDITS");
        add(new Action("Decompilation",
            "The Super Mario Sunshine decompilation (doldecomp/sms): years of careful, largely hand-done work by "
                + "its contributors, turning the game back into source code function by function. Mareshine, like "
                + "most other ports of the game I know of, is built on it. I want to thank them for that.",
            () -> "doldecomp", this::showFoundation));
        add(new Action("PC port and Android base",
            "The native PC port and its Android branch, the base Mareshine runs on (sms-pc-port), and the English "
                + "decompilation fork it uses.",
            () -> "chasem-dev", () -> {}));
        add(new Action("Early Android port",
            "The Android port Mareshine 1.x started from (sms-android). Its code was rewritten step by step as Mareshine 2.x was optimized.",
            () -> "jbcgames", () -> {}));
        add(new Action("GameCube button shapes",
            "The shapes of the GameCube touch button style, traced from m-overlay's controller pictures (MIT license). "
                + "L, R and R+ are Mareshine's own.",
            () -> "Bkacjios", () -> {}));
        add(new Action("Mod code",
            "BetterSunshineEngine and the code of Super Mario Eclipse and Super Mario Sunburn, built into the app "
                + "so these mods can be played (GPL-3.0 license). With them the app as a whole is distributed under the GPL-3.0.",
            () -> "JoshuaMKW", () -> {}));
        add(new Action("Libraries",
            "SDL2 (input, audio, window), stb (images), Dear ImGui and bcdec (graphics layer).",
            () -> "SDL2, stb, ImGui", () -> {}));
        add(new Action("Mareshine and improvements",
            "The app around this Android port: the mod manager and the integration of hacks such as Super Mario Eclipse and "
                + "Sunburn, major port fixes and improvements for a wide range of devices, the data folder, disc "
                + "check, settings and menus, controller and stick options, touch layout editor, crash logs "
                + "and everything else that makes Mareshine what it is.",
            () -> "TheM3dium", () -> {}));

        section("LEGAL");
        add(new Action("Disclaimer",
            "Unofficial fan project, not affiliated with Nintendo. Super Mario Sunshine and all rights to it "
                + "belong to Nintendo. No game data is included; you need your own copy of the game.\n\n"
                + "Press OK or tap to read the full disclaimer.",
            null, this::showDisclaimer));
    }

    static final String DISCLAIMER =
        "This app is an unofficial, non-commercial fan project. It is not affiliated with, endorsed, sponsored "
            + "or approved by Nintendo Co., Ltd. or any of its subsidiaries.\n\n"
            + "Super Mario Sunshine, Mario, Nintendo and Nintendo GameCube are trademarks of Nintendo. All rights to "
            + "Super Mario Sunshine, including its characters, names, graphics, sound, music and program code, "
            + "belong to Nintendo. Their names are used here only to say which game this app runs.\n\n"
            + "No game data is included with this app: no graphics, models, textures, sound, music, videos or text "
            + "of the game are shipped. Everything is read at runtime from a disc image that you provide. Only use a "
            + "disc image that you made yourself from a copy of the game that you legally own. This app does not "
            + "provide, link to or help to obtain copies of the game.\n\n"
            + "The program is based on a community decompilation of the game (doldecomp/sms) and its PC and Android "
            + "ports. It is provided \"as is\", without warranty of any kind. Use it at your own risk; the "
            + "contributors are not liable for any damage or loss, including lost save data.\n\n"
            + "The optional HD cutscenes are not part of this app: they are downloaded from the PC port's release on "
            + "GitHub (chasem-dev/sms-pc-port), and that download may stop being available at any time.";

    void showDisclaimer() {
        TextView t = new TextView(s);
        t.setText(t(DISCLAIMER));
        t.setTextColor(SettingsActivity.TEXT);
        t.setTypeface(s.condensed(false));
        t.setTextSize(17);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(s.dp(24), s.dp(16), s.dp(24), s.dp(8));
        ScrollView sv = new ScrollView(s);
        sv.addView(t);
        new DlDialog(s)
            .setTitle(t("Disclaimer"))
            .setView(sv)
            .setPositiveButton(t("OK"), null)
            .show();
    }

    // Where Mareshine comes from, said plainly: the decompilation's years of work
    // are the base, Mareshine's part is the app and its fixes, made with AI's help.
    void showFoundation() {
        new DlDialog(s)
            .setTitle(t("Built on the decompilation"))
            .setMessage(t("Super Mario Sunshine runs in Mareshine because of the decompilation project "
                + "(doldecomp/sms). Its contributors spent years turning the game back into source code, function by "
                + "function, largely by hand, and naming its functions and variables. That work is the base of Mareshine and of "
                + "most other ports of Super Mario Sunshine I know of.\n\nMareshine's own part is the Android app around it: the launcher, "
                + "controls, menus, mods and the fixes that make the game run well on Android devices. These are built with the "
                + "help of AI.\n\nI want to thank them for that."))
            .setNeutralButton(t("Open the project"), (d, w) -> ModFlows.openPage(s, "https://github.com/doldecomp/sms"))
            .setPositiveButton(t("OK"), null)
            .show();
    }
}
