package io.github.them3dium.mareshine;

import android.content.Intent;

import static io.github.them3dium.mareshine.L.t;

// The ACHIEVEMENTS tab.
final class SettingsAchievements extends SettingsSection {
    SettingsAchievements(SettingsActivity s) { super(s); }

    @Override
    void build() {
        section("ACHIEVEMENTS");
        add(new Toggle(Achievements.SETTING, "Achievements",
            "If you have already done something in an older save, you get the matching achievements as soon as "
                + "you load it.\n\nOff: nothing is tracked or unlocked; what you have unlocked stays.\n\n"
                + "Applies the next time the game starts.",
            true, false));
        add(new Action("Show achievements",
            "All achievements, what you have unlocked and how far you are. Secret ones show as ??? until unlocked. "
                + "In the game they are in the quick menu too.",
            () -> {
                int[] n = Achievements.count(Achievements.load(ctx()));
                return n[0] + " / " + n[1];
            },
            () -> startActivity(new Intent(ctx(), AchievementsActivity.class)
                .putExtra(SettingsActivity.EXTRA_IN_GAME, s.mInGame))));  // from the game's settings: as over the game
    }
}
