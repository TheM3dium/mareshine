package io.github.them3dium.mareshine;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import java.util.Map;

import static io.github.them3dium.mareshine.L.t;

// One part of the settings screen (SettingsActivity): a tab's rows, or what a
// row opens. The kinds of rows and the panel on the right are described here;
// the activity draws them.
abstract class SettingsSection {
    final SettingsActivity s;
    final Map<String, String> mSettings;  // the activity's own map
    final boolean mInGame;

    SettingsSection(SettingsActivity s) {
        this.s = s;
        mSettings = s.mSettings;
        mInGame = s.mInGame;
    }

    // adds this section's rows to the list
    abstract void build();

    // --- the frame's doing, under the names the sections use ------------------

    void section(String title) { s.section(title); }
    void add(Row r) { s.add(r); }
    void saved() { s.saved(); }
    void refreshValues() { s.refreshValues(); }
    void rebuild() { s.showTab(s.mTab); }  // the open tab, built again
    void openOptions(Choice c) { s.openOptions(c); }
    void openSlider(Slider sl) { s.openSlider(sl); }
    void openPanel(Panel p) { s.openPanel(p, 0); }
    void openPanel(Panel p, int focusIndex) { s.openPanel(p, focusIndex); }
    void closeOptions(boolean refocusRow) { s.closeOptions(refocusRow); }
    void startActivity(Intent i) { s.startActivity(i); }
    Context ctx() { return s; }
    DlDialog dialog() { return new DlDialog(s); }

    // --- a row --------------------------------------------------------------

    abstract class Row {
        final String label, desc;
        View view;
        TextView valueView;
        boolean enabled = true;

        Row(String label, String desc) {
            this.label = t(label);
            this.desc = t(desc);
        }

        String value() { return ""; }
        void step(int dir) {}           // left/right
        void click() { step(1); }       // tap / OK
        boolean hasArrow() { return false; }
    }

    // A setting from settings.txt with a fixed list of values.
    class Choice extends Row {
        final String key;
        String[] values, labels;
        final String def;

        Choice(String key, String label, String desc, String def, String[] values, String[] labels) {
            super(label, desc);
            this.key = key;
            this.def = def;
            this.values = values;
            this.labels = labels;
            for (int i = 0; i < labels.length; i++) labels[i] = t(labels[i]);
        }

        void reload() {} // lists that change (connected controllers)

        int index() {
            reload();
            String v = mSettings.getOrDefault(key, def);
            for (int i = 0; i < values.length; i++) if (values[i].equals(v)) return i;
            for (int i = 0; i < values.length; i++) if (values[i].equals(def)) return i;
            return 0;
        }

        @Override String value() {
            int i = index(); // reloads the lists first
            return labels[i];
        }

        @Override void step(int dir) {
            int i = (index() + dir + values.length) % values.length;
            set(i);
        }

        void set(int i) {
            mSettings.put(key, values[i]);
            saved();
        }

        // OK / tap: the choices open in the panel on the right
        @Override void click() { openOptions(this); }

        // actions listed under the choices in the panel (the game language's
        // extra entries); none by default
        String[] extras() { return null; }
        void extra(int i) {}
    }

    // On/off settings; `inverted` for the disable_* keys ("Shadows: On" = 0).
    class Toggle extends Choice {
        Toggle(String key, String label, String desc, boolean defOn, boolean inverted) {
            super(key, label, desc, (defOn ^ inverted) ? "1" : "0",
                new String[] {"0", "1"}, inverted ? new String[] {"On", "Off"} : new String[] {"Off", "On"});
        }

        @Override void click() { step(1); } // on/off flips at once
    }

    // A percentage from settings.txt: left/right steps on the row; OK opens a
    // slider and a number field on the right for any value in [min, max].
    class Slider extends Row {
        final String key;
        final int min, max, stepSize, def;

        Slider(String key, String label, String desc, int def, int min, int max, int stepSize) {
            super(label, desc);
            this.key = key;
            this.def = def;
            this.min = min;
            this.max = max;
            this.stepSize = stepSize;
        }

        int get() {
            try {
                return clamp(Math.round(Float.parseFloat(mSettings.getOrDefault(key, Integer.toString(def)))));
            } catch (NumberFormatException e) {
                return def;
            }
        }

        int clamp(int v) { return Math.max(min, Math.min(max, v)); }

        void set(int v) {
            mSettings.put(key, Integer.toString(clamp(v)));
            saved();
        }

        @Override String value() { return get() + "%" + (get() == def ? t(" (default)") : ""); }
        // past either end it wraps round: left from the lowest goes to the highest
        @Override void step(int dir) {
            int v = get();
            if (dir < 0 && v <= min) set(max);
            else if (dir > 0 && v >= max) set(min);
            else {  // to the next whole step (94 goes to 100 or 90)
                int base = Math.floorDiv(v - min, stepSize) * stepSize + min;
                set(dir > 0 ? base + stepSize : (base == v ? v - stepSize : base));
            }
        }
        @Override void click() { openSlider(this); }
    }

    class Action extends Row {
        final Runnable run;
        final java.util.function.Supplier<String> val;

        Action(String label, String desc, java.util.function.Supplier<String> val, Runnable run) {
            super(label, desc);
            this.val = val;
            this.run = run;
        }

        @Override String value() { return val != null ? val.get() : ""; }
        @Override void click() { run.run(); }
        @Override void step(int dir) {}
        @Override boolean hasArrow() { return val == null; }
    }

    // A row's options in the right panel (the texture pack's, the cutscenes'):
    // a short intro, rows with a value each, and the longer text below them.
    // The values change in place, so the focus stays where it is.
    static final class Panel {
        Row row;
        String intro, more;
        String note; // a second paragraph after `more`, translated apart
        String[] labels;
        String[] sections;
        java.util.function.Supplier<String>[] values;
        java.util.function.BooleanSupplier[] gold; // the value is shown gold (switched on)
        java.util.function.BooleanSupplier[] dim;  // the row is greyed (it needs another switch); null: none
        Runnable[] acts;
        boolean orderedNavigation;
        Slider inlineSlider;   // shown in the panel itself, under a heading of its own name
        int inlineAfter;       // after this row
        String rowNote;        // a line under the first row
        Slider inlineSlider2;  // a second one, after inlineAfter2 (null: none now)
        int inlineAfter2;
        Slider inlineSlider3;  // a third one, after inlineAfter3
        int inlineAfter3;
    }
}
