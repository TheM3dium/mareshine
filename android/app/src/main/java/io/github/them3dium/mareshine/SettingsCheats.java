package io.github.them3dium.mareshine;

import static io.github.them3dium.mareshine.L.t;

// The CHEATS tab: the PC port's cheats (its F9 menu), read when the game starts
// (platform/misc/port_cheats.cpp, decomp-patches/port-03 to port-08, port-15 and port-16).
final class SettingsCheats extends SettingsSection {
    SettingsCheats(SettingsActivity s) { super(s); }

    static final String CHEAT_NOTE = "\n\nTakes effect the next time the game starts.";
    @Override
    void build() {
        section("PLAYER");
        add(new Toggle("SMS_CHEAT_GOD_MODE", "God mode",
            "Mario takes no damage and his health stays full." + CHEAT_NOTE, false, false));
        add(new Toggle("SMS_CHEAT_INFINITE_LIVES", "Infinite lives",
            "Losing a life does not lower the lives counter." + CHEAT_NOTE, false, false));
        add(new Toggle("SMS_CHEAT_INFINITE_FLUDD", "Infinite FLUDD",
            "FLUDD uses no water. Hover, Rocket and Turbo nozzles stay on while R is held." + CHEAT_NOTE, false, false));
        add(new Toggle("SMS_CHEAT_INFINITE_AIR", "Infinite air",
            "Mario's air stays full under water, so he cannot drown." + CHEAT_NOTE, false, false));
        section("MOVEMENT");
        add(new Choice("SMS_CHEAT_MOVEMENT_SPEED", "Movement speed",
            "Mario runs, swims and hovers faster." + CHEAT_NOTE, "1",
            new String[] {"1", "2", "4"}, new String[] {"Off", "2x", "4x"}));
        add(new Choice("SMS_CHEAT_JUMP_HEIGHT", "Jump height",
            "Normal, double and triple jumps go higher." + CHEAT_NOTE, "1",
            new String[] {"1", "2", "4", "6", "8"}, new String[] {"Off", "2x", "4x", "6x", "8x"}));
        add(new Choice("SMS_CHEAT_LOW_GRAVITY", "Low gravity",
            "Mario falls more slowly and jumps higher." + CHEAT_NOTE, "1",
            new String[] {"1", "2", "4"}, new String[] {"Off", "1/2", "1/4"}));
        add(new Toggle("SMS_CHEAT_MOON_JUMP", "Moon jump",
            "Holding A in the air lifts Mario, so he can fly up anywhere." + CHEAT_NOTE, false, false));
        section("ITEMS");
        add(new Choice("SMS_CHEAT_COIN_MULTIPLIER", "Coin multiplier",
            "Each yellow coin counts several times. Blue and red coins are not changed." + CHEAT_NOTE, "1",
            new String[] {"1", "2", "5", "10"}, new String[] {"Off", "2x", "5x", "10x"}));
    }
}
