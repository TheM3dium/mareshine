package io.github.them3dium.mareshine;

import android.content.Context;
import android.content.Intent;
import android.view.InputDevice;

import java.util.ArrayList;
import java.util.List;

import static io.github.them3dium.mareshine.L.t;

// The INPUT tab: controller, sticks, touch controls, gyroscope, vibration.
final class SettingsInput extends SettingsSection {
    SettingsInput(SettingsActivity s) { super(s); }

    static boolean isGamepad(InputDevice d) {
        if (d == null || d.isVirtual()) return false;
        int s = d.getSources();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
            || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @SuppressWarnings("unchecked")
    Panel stickBehaviorPanel(Row row) {
        Panel p = new Panel();
        p.row = row;
        p.orderedNavigation = true;
        p.intro = "Stick assignment, inversion, dead zones and sensitivity, and how far L/R go for a full press.";
        p.more = "Camera X inversion is on by default. FLUDD inversion is off by default. The C-stick's inversion "
            + "also applies to the touch C-stick and to swiping, the sensitivities to the touch sticks.";
        String[] keys = {"SMS_CAMERA_INVERT_X", "SMS_CAMERA_INVERT_Y", "SMS_FLUDD_INVERT_X", "SMS_FLUDD_INVERT_Y"};
        p.labels = new String[] {"Swap sticks", "Left stick: dead zone", "Left stick: sensitivity",
            "C-stick: dead zone", "C-stick: sensitivity", "C-stick: horizontal (X)", "C-stick: vertical (Y)",
            "FLUDD aiming: horizontal (X)", "FLUDD aiming: vertical (Y)", "L/R: full press at", "Calibrate sticks"};
        p.sections = new String[] {"Stick assignment", "Left stick", null, "C-stick", null, null, null, "FLUDD aiming", null,
            "Triggers (L/R)", "Calibration"};
        p.values = new java.util.function.Supplier[11];
        p.gold = new java.util.function.BooleanSupplier[11];
        p.acts = new Runnable[11];
        p.gold[0] = () -> StickBehavior.swapped(mSettings);
        p.values[0] = () -> p.gold[0].getAsBoolean() ? "On" : "Off";
        p.acts[0] = () -> { StickBehavior.toggleSwap(mSettings); saved(); };
        Slider[] sliders = {
            new Slider("SMS_STICK_DEADZONE", "Left stick: dead zone",
                "How far the stick can move before Mario reacts, in percent of the full throw. Raise it if Mario "
                    + "walks on his own (a worn or drifting stick); lower it for finer control.", 8, 0, 60, 1),
            new Slider("SMS_STICK_SENSITIVITY", "Left stick: sensitivity",
                "Above 100% Mario reaches full speed with less stick movement; below 100% the stick needs to go "
                    + "further. Useful when a controller's sticks do not reach the rim.", 100, 25, 300, 5),
            new Slider("SMS_CSTICK_DEADZONE", "C-stick: dead zone",
                "How far the camera stick can move before the camera turns, in percent of the full throw.", 8, 0, 60, 1),
            new Slider("SMS_CSTICK_SENSITIVITY", "C-stick: sensitivity",
                "How fast the camera stick reaches full camera speed.", 100, 25, 300, 5)
        };
        for (int i = 0; i < sliders.length; i++) {
            final Slider slider = sliders[i];
            final int index = i + 1;
            p.values[index] = slider::value;
            p.gold[index] = () -> false;
            p.acts[index] = () -> {
                s.openSliderFrom(slider, p, index);
            };
        }
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            final int index = i + 5;
            p.gold[index] = () -> StickBehavior.inverted(mSettings, key);
            p.values[index] = () -> p.gold[index].getAsBoolean() ? "On" : "Off";
            p.acts[index] = () -> { StickBehavior.toggleInversion(mSettings, key); saved(); };
        }
        // the analog L/R's click (pad.cpp, SMS_TRIGGER_CLICK): short-throw
        // triggers reach the default 90% with a light press
        final Slider click = new Slider("SMS_TRIGGER_CLICK", "L/R: full press at",
            "How far an analog L or R trigger has to go before it counts as pressed all the way (the GameCube's "
                + "click: standing still to aim FLUDD, the ground pound with L). Raise it if a light press already "
                + "does that on your controller. Triggers that are only buttons always press all the way.", 90, 50, 100, 1);
        p.values[9] = click::value;
        p.gold[9] = () -> false;
        p.acts[9] = () -> s.openSliderFrom(click, p, 9);
        p.values[10] = () -> (mSettings.containsKey("SMS_CAL_LEFT") || mSettings.containsKey("SMS_CAL_RIGHT"))
            ? "Calibrated" : "Not calibrated";
        p.gold[10] = () -> false;
        p.acts[10] = () -> startActivity(new Intent(s, StickCalibrationActivity.class));
        return p;
    }

    // TOUCH's finer settings, in the panel on the right
    @SuppressWarnings("unchecked")
    Panel touchBehaviorPanel(Row row) {
        Panel p = new Panel();
        p.row = row;
        p.orderedNavigation = true;
        p.intro = "Hiding when idle, the camera's inversion, button feedback and the sensitivity of FLUDD, the C-stick and swiping.";
        p.more = "Swiping on the free part of the screen turns the camera with the finger. The inversion is the "
            + "C-stick's (also under Stick Behavior) and counts for the touch C-stick, swiping and controllers "
            + "alike; the C-stick's and FLUDD's sensitivity count for controllers too. Button feedback pauses "
            + "while the game itself vibrates and stays off when the smartphone's vibration is set to 0%.";
        p.labels = new String[] {"Hide when idle", "Invert horizontal (X)", "Invert vertical (Y)", "Button feedback",
            "Fixed stick centre"};
        p.sections = new String[] {"Display", "Camera (C-stick and swipe)", null, "Feedback", "Touch sticks"};
        p.values = new java.util.function.Supplier[5];
        p.gold = new java.util.function.BooleanSupplier[5];
        p.acts = new Runnable[5];
        // the C-stick's own switches (Stick Behavior shows the same)
        String[] camKeys = {"SMS_CAMERA_INVERT_X", "SMS_CAMERA_INVERT_Y"};
        for (int i = 0; i < camKeys.length; i++) {
            final String key = camKeys[i];
            final int index = i + 1;
            p.gold[index] = () -> StickBehavior.inverted(mSettings, key);
            p.values[index] = () -> p.gold[index].getAsBoolean() ? "On" : "Off";
            p.acts[index] = () -> { StickBehavior.toggleInversion(mSettings, key); saved(); };
        }
        // in the panel itself, as the gyroscope's, under the switches
        p.inlineSlider = new Slider("SMS_FLUDD_SENSITIVITY", "FLUDD aiming: sensitivity",
            "How far the stick has to go while you aim with R+: above 100% FLUDD turns fast with less "
                + "movement. The game limits how fast it can turn.", 100, 25, 300, 5);
        p.inlineAfter = 3;
        p.inlineSlider2 = new Slider("SMS_CSTICK_SENSITIVITY", "C-stick: sensitivity",
            "How fast the touch C-stick turns the camera: above 100% it reaches full speed with less "
                + "movement.", 100, 25, 300, 5);
        p.inlineAfter2 = 3;
        p.inlineSlider3 = new Slider("SMS_SWIPE_SENSITIVITY", "Swipe camera: sensitivity",
            "How far a swipe turns the camera: above 100% a shorter swipe turns it as far.", 100, 25, 300, 5);
        p.inlineAfter3 = 3;
        Choice hide = new Choice("SMS_TOUCH_AUTOHIDE", "Hide when idle", "", "0",
            new String[] {"0", "3", "5", "10"}, new String[] {"Never", "After 3 s", "After 5 s", "After 10 s"});
        p.values[0] = hide::value;
        p.gold[0] = () -> hide.index() != 0;
        p.acts[0] = () -> hide.step(1);
        p.gold[3] = () -> !"0".equals(mSettings.getOrDefault("SMS_TOUCH_HAPTIC", "0"));
        p.values[3] = () -> p.gold[3].getAsBoolean() ? "On" : "Off";
        p.acts[3] = () -> {
            mSettings.put("SMS_TOUCH_HAPTIC", p.gold[3].getAsBoolean() ? "0" : "1");
            saved();
        };
        // off: the touch sticks start where the thumb lands; on: they keep their place (platform/pad/touch.cpp)
        p.gold[4] = () -> !"0".equals(mSettings.getOrDefault("SMS_TOUCH_STICK_FIXED", "0"));
        p.values[4] = () -> p.gold[4].getAsBoolean() ? "On" : "Off";
        p.acts[4] = () -> {
            mSettings.put("SMS_TOUCH_STICK_FIXED", p.gold[4].getAsBoolean() ? "0" : "1");
            saved();
        };
        return p;
    }

    @SuppressWarnings("unchecked")
    Panel gyroBehaviorPanel(Row row) {
        Panel p = new Panel();
        p.row = row;
        p.orderedNavigation = true;
        p.intro = "Inversion, sensitivity and calibration of gyro aiming.";
        p.rowNote = "Calibration is only needed if FLUDD drifts while you hold your phone still.";  // under its first row
        p.labels = new String[] {"Calibrate gyro", "Invert horizontal (X)", "Invert vertical (Y)", "Reset gyro settings"};
        p.sections = new String[] {"Calibration", "Gyroscope", null, "RESET"};
        p.values = new java.util.function.Supplier[4];
        p.gold = new java.util.function.BooleanSupplier[4];
        p.acts = new Runnable[4];
        String[] keys = {"SMS_GYRO_INVERT_X", "SMS_GYRO_INVERT_Y"};
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            final int index = i + 1;
            p.gold[index] = () -> !"0".equals(mSettings.getOrDefault(key, "0"));
            p.values[index] = () -> p.gold[index].getAsBoolean() ? "On" : "Off";
            p.acts[index] = () -> {
                mSettings.put(key, p.gold[index].getAsBoolean() ? "0" : "1");
                saved();
            };
        }
        // steps of 10%; the slider's own number field takes any value in between
        p.inlineSlider = new Slider("SMS_GYRO_SENSITIVITY", "FLUDD sensitivity", "How far FLUDD turns when you turn your phone. A higher value aims faster, as far as the game lets it turn.", 100, 10, 300, 10);
        p.inlineAfter = 2;
        // back to the defaults; a calibration and the on/off switch stay
        p.values[3] = () -> "";
        p.gold[3] = () -> false;
        p.acts[3] = () -> {
            for (String key : new String[] {"SMS_GYRO_INVERT_X", "SMS_GYRO_INVERT_Y", "SMS_GYRO_SENSITIVITY",
                    "SMS_GYRO_LOOK_SENSITIVITY"}) mSettings.remove(key);
            saved();
            openPanel(gyroBehaviorPanel(row), 3);
        };
        {
            p.inlineSlider2 = new Slider("SMS_GYRO_LOOK_SENSITIVITY", "Look around (Y) sensitivity", "How far the view turns when you turn your phone while looking around with Y. The game lets FLUDD turn only 42 degrees a second, but the view can turn as fast as you like. That is why this one starts at 50%.", 50, 10, 300, 10);
            p.inlineAfter2 = 2;
        }
        p.values[0] = () -> mSettings.containsKey("SMS_GYRO_OFFSET") ? "Calibrated" : "Not calibrated";
        p.gold[0] = () -> false;
        p.acts[0] = () -> startActivity(new Intent(s, GyroCalibrateActivity.class));
        return p;
    }

    @Override
    void build() {
        section("CONTROLLER");
        add(new Choice("SMS_PAD_DEVICE", "Controller",
            "Which game controller plays. \"Any controller\" uses every connected one; pick one to ignore the "
                + "others (for example a TV remote). Pair Bluetooth controllers in the Android settings.",
            "", new String[] {""}, new String[] {"Any controller"}) {
            @Override void reload() {
                List<String> names = new ArrayList<>();
                List<String> labels = new ArrayList<>();
                names.add("");
                labels.add("Any controller");
                for (int id : InputDevice.getDeviceIds()) {
                    InputDevice d = InputDevice.getDevice(id);
                    if (isGamepad(d) && !names.contains(d.getName())) {
                        names.add(d.getName());
                        labels.add(d.getName());
                    }
                }
                String cur = mSettings.getOrDefault(key, "");
                if (!names.contains(cur)) {
                    names.add(cur);
                    labels.add(t("%s (not connected)", cur));
                }
                values = names.toArray(new String[0]);
                this.labels = labels.toArray(new String[0]);
            }
        });
        add(new Action("Configure buttons", "Choose which controller button does what: press a row, then the button.",
            null, () -> startActivity(new Intent(s, ControllerSettingsActivity.class))));
        add(new Row("Stick Behavior", "Stick assignment, inversion, dead zones and sensitivity.") {
            @Override void click() { openPanel(stickBehaviorPanel(this)); }
            @Override boolean hasArrow() { return true; }
        });

        section("TOUCH");
        add(new Choice("SMS_TOUCH_STYLE", "Button style",
            "How the on-screen buttons look: Classic discs with letters, or GameCube outlines in the controller's shapes and colours.",
            "gamecube", new String[] {"classic", "gamecube"}, new String[] {"Classic", "GameCube"}));
        add(new Choice("SMS_TOUCH_CONTROLS", "Touch controls",
            "The on-screen buttons. Auto hides them while a controller is connected.",
            "auto", new String[] {"auto", "on", "off"}, new String[] {"Auto", "On", "Off"}) {
            @Override int index() {
                String v = mSettings.getOrDefault(key, def);
                return v.equals("on") || v.equals("1") ? 1 : v.equals("off") || v.equals("0") ? 2 : 0;
            }
        });
        add(new Row("Touch behavior", "Hiding when idle, the camera's inversion, button feedback and the sensitivity of FLUDD, the C-stick and swiping.") {
            @Override void click() { openPanel(touchBehaviorPanel(this)); }
            @Override boolean hasArrow() { return true; }
        });
        add(new Action("Customize layout",
            "Move, resize and hide the on-screen buttons and sticks, and switch on the R+ slider (one R button: "
                + "slide out of its circle for R+). Drag with a finger or the mouse; pinch or use Size −/+ to resize.",
            () -> TouchDraw.isDefault(mSettings) ? "Default" : "Custom",
            () -> startActivity(new Intent(s, TouchLayoutActivity.class))));

        // the phone's gyroscope aims FLUDD and looks around (platform/pad/pad.cpp)
        section("GYROSCOPE");
        boolean gyro = s.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_SENSOR_GYROSCOPE);
        add(new Toggle("SMS_GYRO_AIM", "Gyro aiming", gyro ? "Turn your phone to aim FLUDD with R+ or to look around with Y." : "Not available on this device: it needs a gyroscope.", false, false));
        if (gyro)
            add(new Row("Gyroscope behavior", "Inversion, sensitivity and calibration of gyro aiming.") {
                @Override void click() { openPanel(gyroBehaviorPanel(this)); }
                @Override boolean hasArrow() { return true; }
            });

        // both follow the game's own rumble option (platform/pad/rumble_game.cpp)
        section("VIBRATION");
        add(new Vibration("SMS_VIBRATION_CONTROLLER", "Controller",
            "How strongly the controller vibrates. 0% turns it off."));
        android.os.Vibrator vib = (android.os.Vibrator) s.getSystemService(Context.VIBRATOR_SERVICE);
        if (vib != null && vib.hasVibrator())
            add(new Vibration("SMS_VIBRATION_PHONE", "Smartphone",
                "How strongly the smartphone vibrates, also with a controller. 0% turns it off."));
    }

    // A vibration's strength in percent (platform/pad); 0 is off.
    class Vibration extends Slider {
        Vibration(String key, String label, String desc) { super(key, label, desc, 80, 0, 100, 10); }

        @Override String value() { return get() == 0 ? t("Off") : super.value(); }
    }
}
