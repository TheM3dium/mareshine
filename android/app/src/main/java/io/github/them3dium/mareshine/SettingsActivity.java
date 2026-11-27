package io.github.them3dium.mareshine;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.them3dium.mareshine.SettingsSection.Choice;
import io.github.them3dium.mareshine.SettingsSection.Panel;
import io.github.them3dium.mareshine.SettingsSection.Row;
import io.github.them3dium.mareshine.SettingsSection.Slider;

import static io.github.them3dium.mareshine.L.t;

// All settings on one screen, in the style of Dusklight's: tabs at the top, a
// list of rows on the left (label, value) and the focused row's description
// on the right. Values change with D-pad left/right or a tap and are saved to
// settings.txt at once; the game reads them when it starts.
//
// This class is the frame: the tabs, the list, the panel on the right with its
// choices and sliders, and the tours. What the tabs hold is in the sections
// (SettingsSection and SettingsGame, SettingsVideo, ...).
//
// GAME-tab actions (disc image, verify, data folder) are done by the launcher:
// this screen returns EXTRA_ACTION. Opened from the in-game menu
// (EXTRA_IN_GAME) those rows are disabled.
public class SettingsActivity extends AppActivity {
    public static final String EXTRA_IN_GAME = "in_game";
    public static final String EXTRA_ACTION = "action";
    public static final String ACTION_PICK_ISO = "pick_iso";
    public static final String ACTION_VERIFY_ISO = "verify_iso";
    public static final String ACTION_DATA_DIR = "data_dir";

    static final String PREFS = "sunshine";
    public static final String PREF_AUTOSTART = "autostart";

    static final int GOLD = 0xFFFFC531, TEXT = 0xFFF4F8FF, DIM = 0xFF8FB4D4;

    // --- state --------------------------------------------------------------

    final Map<String, String> mSettings = new LinkedHashMap<>();
    private final List<String> mTabs = new ArrayList<>();
    private final List<TextView> mTabViews = new ArrayList<>();
    private final List<View> mTabBars = new ArrayList<>();
    private android.widget.HorizontalScrollView mTabScroll;
    int mTab = 0;
    boolean mInGame;
    // opened from the main menu while the game still runs in the background
    // (left with Home): what changes here applies once the game restarts
    private boolean mGameInBackground, mBackgroundNoted;
    private LinearLayout mList;
    private TextView mDesc;
    private LinearLayout mOptList;
    private ScrollView mRightScroll;
    private TextView mScrollDown;
    private boolean mScrollHintSeen;
    private Panel mReturnPanel;
    private int mReturnIndex;
    private View[] mPanelItems;
    private Row mOpen; // the row whose choices (or slider) are shown on the right
    private final List<Row> mRows = new ArrayList<>();
    private View mExactField;     // the open slider's exact-value field, and its controller picker
    private Runnable mExactPick;
    private final Map<View, Runnable> mExactPicks = new java.util.HashMap<>();  // a panel can hold two sliders

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mInGame = getIntent().getBooleanExtra(EXTRA_IN_GAME, false);
        mGameInBackground = !mInGame && gameProcessAlive();
        DataDir.ensureLayout(this);
        mSettings.putAll(Settings.read(this));
        L.init(this);
        buildFrame();
        showTab(savedInstanceState != null ? savedInstanceState.getInt("tab", 0) : 0);
        if (Tour.step(this) != null) tour();
    }

    // the mod manager's intro (Tour): the MODS tab, a finger tapping Open mods
    private Tour mTour;
    private android.app.Dialog mTourDialog;
    private View mInlineBar;  // the open panel's slider, if it has one

    private void tour() {
        String step = Tour.step(this);
        if (Tour.GYRO_SWITCH.equals(step) || Tour.GYRO_BEHAVIOR.equals(step) || Tour.GYRO_CALIBRATE.equals(step)
                || Tour.GYRO_SENSITIVITY.equals(step) || Tour.GYRO_LOOK.equals(step)) {
            tourGyro(step);
            return;
        }
        if (Tour.TOUR_ROW.equals(step)) {
            showTab(mTabs.indexOf("OTHER"));
            tourFinger(Gravity.END | Gravity.BOTTOM, "Tour");
            for (Row r : mRows) {
                if (!r.label.equals("Tour")) continue;
                View row = r.view;
                mTour.beforeNext(1000, (c, p, ms) -> mTour.tap(c, p, mTour.rectOf(row), ms / 1000f, 0.5f));
            }
            return;
        }
        if (Tour.TOUR_CHOICE.equals(step)) {
            showTab(mTabs.indexOf("OTHER"));
            mTour = new Tour(this);
            mTour.show(Gravity.END | Gravity.BOTTOM, 0.42f, (c, p, ms) -> {});
            // the real dialog, only shown: touches and keys go to the tour's buttons
            mTourDialog = tourDialog().show();
            android.view.Window w = mTourDialog.getWindow();
            if (w != null) {
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
                w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                android.view.WindowManager.LayoutParams at = w.getAttributes();
                at.y = -dp(46);  // clear of the step's text
                w.setAttributes(at);
            }
            return;
        }
        if (Tour.AB_SWITCH.equals(step)) {
            showTab(mTabs.indexOf("OTHER"));
            tourFinger(Gravity.END | Gravity.BOTTOM, "Swap A and B in menus");
            return;
        }
        int mods = mTabs.indexOf("MODS");
        if (mods >= 0) showTab(mods);
        mTour = new Tour(this);
        View root = findViewById(android.R.id.content);
        mTour.show(Gravity.END | Gravity.BOTTOM, 0.42f, (c, p, ms) -> {
            View open = Tour.withText(root, t("Open mods"));
            mTour.tap(c, p, mTour.rectOf(open), Tour.loop(ms, 2600), 0.45f);
        });
    }

    // gyro aiming's intro: its rows in INPUT, then the real panel, opened
    private void tourGyro(String step) {
        showTab(mTabs.indexOf("INPUT"));
        Row aiming = null, behavior = null;
        for (Row r : mRows) {
            if (r.label.equals("Gyro aiming")) aiming = r;
            if (r.label.equals("Gyroscope behavior")) behavior = r;
        }
        if (behavior == null) { finish(); return; }
        // the rows are near the end of the tab: scrolled to, as a hand would
        View row = (aiming != null ? aiming : behavior).view;
        row.post(() -> row.requestRectangleOnScreen(new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight() * 3), true));
        if (Tour.GYRO_SWITCH.equals(step)) {
            tourFinger(Gravity.END | Gravity.BOTTOM, "Gyro aiming");
            // Next: a tap on the row that opens the next step's panel
            View open = behavior.view;
            mTour.beforeNext(1000, (c, p, ms) -> mTour.tap(c, p, mTour.rectOf(open), ms / 1000f, 0.5f));
            return;
        }
        openPanel(new SettingsInput(this).gyroBehaviorPanel(behavior));
        if (Tour.GYRO_SENSITIVITY.equals(step)) {
            tourSwipeToSlider();
            return;
        }
        if (Tour.GYRO_LOOK.equals(step)) {
            // the view's own slider, the panel's second
            View bar = mLastInlineBar;
            mTour = new Tour(this);
            mTour.show(Gravity.START | Gravity.BOTTOM, 0.42f, (c, p, ms) ->
                mTour.tap(c, p, mTour.rectOf(bar), Tour.loop(ms, 2600), 0.45f));
            mRightScroll.post(() -> mRightScroll.scrollTo(0, Math.max(0, bar.getTop() + mOptList.getTop() - dp(150))));
            return;
        }
        tourFinger(Gravity.START | Gravity.BOTTOM, Tour.GYRO_BEHAVIOR.equals(step) ? "Invert horizontal (X)" : "Calibrate gyro");
        if (Tour.GYRO_BEHAVIOR.equals(step)) {
            // the invert rows are below the calibration's hint
            mRightScroll.post(() -> {
                View target = Tour.pressable(Tour.withText(findViewById(android.R.id.content), t("Invert horizontal (X)")));
                if (target != null) mRightScroll.scrollTo(0, Math.max(0, target.getTop() + mOptList.getTop() - dp(70)));
            });
        }
    }

    // a finger swipes the open panel down to its slider, the panel going along, and
    // then moves along the slider, which stays as it is
    private void tourSwipeToSlider() {
        mTour = new Tour(this);
        final long swipe = 1400;
        mTour.show(Gravity.START | Gravity.BOTTOM, 0.42f, (c, p, ms) -> {
            int[] at = new int[2];
            mRightScroll.getLocationInWindow(at);
            android.graphics.RectF pane = mTour.rectOf(mRightScroll);
            if (pane == null) return;
            // far enough to show the first slider, whatever follows it
            int most = Math.min(mRightScroll.getChildAt(0).getHeight() - mRightScroll.getHeight(),
                mInlineBar.getTop() + mOptList.getTop() - dp(110));
            if (ms < swipe + 600) {
                float k = Tour.ease(ms, 300, swipe);
                mRightScroll.scrollTo(0, Math.round(most * k));
                float y = pane.bottom - mTour.dp(30) - (pane.height() - mTour.dp(60)) * k;
                mTour.finger(c, p, pane.centerX(), y, Math.min(1f, ms / 200f) * (ms > swipe + 300 ? Math.max(0f, 1f - (ms - swipe - 300) / 300f) : 1f), ms > 300 && ms < swipe, 0);
                return;
            }
            android.graphics.RectF bar = mTour.rectOf(mInlineBar);
            if (bar == null) return;
            float t = Tour.loop(ms - swipe - 600, 2600);
            float x = bar.left + bar.width() * (0.4f + 0.28f * (float) Math.sin(t * Math.PI * 2));
            mTour.finger(c, p, x, bar.centerY(), 1f, true, 0);
        });
    }

    // the step's text at `gravity`, a finger tapping the row of this label
    private void tourFinger(int gravity, String label) {
        mTour = new Tour(this);
        View root = findViewById(android.R.id.content);
        mTour.show(gravity, 0.42f, (c, p, ms) -> {
            // the row itself: a section can have the same name
            View at = null;
            for (Row r : mRows) if (r.label.equals(label)) at = r.view;
            if (at == null) at = Tour.pressable(Tour.withText(root, t(label)));
            mTour.tap(c, p, mTour.rectOf(at), Tour.loop(ms, 2600), 0.45f);
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", mTab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // the button mapping screen writes settings.txt too
        mSettings.clear();
        mSettings.putAll(Settings.read(this));
        refreshValues();
        // back from making language packs: the open list shows the new ones
        if (mOpen instanceof Choice) openOptions((Choice) mOpen);
    }

    // the slider changed last: dragging it or stepping it on counts once
    private String mLastSlider;

    void saved() {
        // the hidden "Fine-Tuner": 120 settings (as many as there are shines) changed in this menu;
        // a slider counts once until something else is changed
        int changed = 0;
        boolean any = false;
        Map<String, String> before = Settings.read(this);
        for (Map.Entry<String, String> e : mSettings.entrySet()) {
            if (e.getValue().equals(before.get(e.getKey()))) continue;
            if (!GameMenuActivity.liveSetting(e.getKey())) any = true;  // touch and controller apply at once
            if (!isSlider(e.getKey())) {
                changed++;
                mLastSlider = null;
            } else if (!e.getKey().equals(mLastSlider)) {
                changed++;
                mLastSlider = e.getKey();
            }
        }
        Settings.write(this, mSettings);
        refreshValues();
        if (any && mGameInBackground && !mBackgroundNoted) {
            mBackgroundNoted = true;
            android.widget.Toast.makeText(this, t("Takes effect after the game restarts."), android.widget.Toast.LENGTH_LONG).show();
        }
        if (changed > 0 && Achievements.addProgress(this, "sms.fun.fine_tuner", changed, 120))
            android.widget.Toast.makeText(this, "✨  " + t("Secret achievement unlocked") + ": "
                + Achievements.title(this, "sms.fun.fine_tuner"), android.widget.Toast.LENGTH_LONG).show();
    }

    private boolean isSlider(String key) {
        if (mOpen instanceof Slider && ((Slider) mOpen).key.equals(key)) return true;
        for (Row r : mRows)
            if (r instanceof Slider && ((Slider) r).key.equals(key)) return true;
        return false;
    }

    private boolean gameProcessAlive() {
        android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        java.util.List<android.app.ActivityManager.RunningAppProcessInfo> ps = am == null ? null : am.getRunningAppProcesses();
        if (ps != null) for (android.app.ActivityManager.RunningAppProcessInfo p : ps)
            if (p.processName != null && p.processName.endsWith(":game")) return true;
        return false;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    Typeface condensed(boolean bold) {
        return Typeface.create("sans-serif-condensed", bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    // --- frame: panel, tabs, list, description ----------------------------

    private void buildFrame() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A1B30);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.dl_panel);
        // the winter event: the window's border glows softly with the music,
        // out into the screen around it (not over the game)
        if (!mInGame && Winter.lights(Settings.read(this))) {
            panel.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                getDrawable(R.drawable.dl_panel), MusicGlowDrawable.border(getResources(), 12)}));
            // a foreground: the background stays a plain colour, which AppActivity
            // carries on under a camera cutout (the glow is only outside the panel)
            root.setForeground(MusicGlowDrawable.around(getResources(), 12, 24, 20));
        }
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        plp.setMargins(dp(24), dp(20), dp(24), dp(20));
        root.addView(panel, plp);

        // tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setPadding(dp(16), 0, dp(8), 0);
        mTabs.add("GAME");
        mTabs.add("VIDEO");
        mTabs.add("INPUT");
        mTabs.add("CHEATS");
        if (Mods.MENU) mTabs.add("MODS");
        mTabs.add("ACHIEVEMENTS");
        mTabs.add("OTHER");
        for (int i = 0; i < mTabs.size(); i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(this);
            t.setText(t(mTabs.get(i)));
            t.setTypeface(condensed(true));
            t.setTextSize(20);
            t.setPadding(dp(20), dp(14), dp(20), dp(10));
            // tapped, or L/R and the D-pad's left/right (onPadTab); not a focus
            // stop, so up from the first entry cannot land on (and open) a tab
            t.setFocusable(false);
            t.setOnClickListener(v -> showTab(idx));
            t.setBackgroundResource(R.drawable.dl_tab);
            cell.addView(t, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            View bar = new View(this);
            cell.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
            tabs.addView(cell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            mTabViews.add(t);
            mTabBars.add(bar);
        }
        // the tabs scroll sideways when they are wider than the panel (a
        // narrow phone, longer labels), so they never push the ✕ off or
        // cover it; the ✕ stays at the right end outside the scrolling part
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        mTabScroll = new android.widget.HorizontalScrollView(this);
        mTabScroll.setHorizontalScrollBarEnabled(false);
        mTabScroll.setFillViewport(true);
        mTabScroll.addView(tabs, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        head.addView(mTabScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(TEXT);
        close.setTextSize(24);
        close.setPadding(dp(18), dp(8), dp(18), dp(8));
        close.setFocusable(false);  // B closes with a controller
        close.setBackgroundResource(R.drawable.dl_tab);
        close.setOnClickListener(v -> finish());
        head.setPadding(0, 0, dp(8), 0);
        head.addView(close, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(head, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View line = new View(this);
        line.setBackgroundColor(0xFF2FB8C9);
        panel.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        // body
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        // the lists stop a little above the window's bottom border, so what
        // scrolls goes under that edge instead of over the border
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        blp.bottomMargin = dp(10);
        panel.addView(body, blp);

        ScrollView scroll = new ScrollView(this);
        mList = new LinearLayout(this);
        mList.setOrientation(LinearLayout.VERTICAL);
        mList.setPadding(dp(20), dp(10), dp(16), dp(20));
        scroll.addView(mList);
        body.addView(scroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        View vline = new View(this);
        vline.setBackgroundColor(0xFF2FB8C9);
        body.addView(vline, new LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout rightFrame = new LinearLayout(this);
        rightFrame.setOrientation(LinearLayout.VERTICAL);
        ScrollView right = new ScrollView(this);
        mRightScroll = right;
        // Repeated controller focus moves must not race an unfinished scroll animation.
        right.setSmoothScrollingEnabled(false);
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setPadding(dp(28), dp(24), dp(28), dp(24));
        right.addView(rightCol);
        mDesc = new TextView(this);
        mDesc.setTextColor(TEXT);
        mDesc.setTypeface(condensed(false));
        mDesc.setTextSize(19);
        mDesc.setLineSpacing(0, 1.2f);
        rightCol.addView(mDesc);
        mOptList = new LinearLayout(this);
        mOptList.setOrientation(LinearLayout.VERTICAL);
        mOptList.setPadding(0, dp(18), 0, 0);
        mOptList.setVisibility(View.GONE);
        rightCol.addView(mOptList);
        // A first-scroll hint sits outside the viewport; the native scrollbar shows progress.
        mScrollDown = scrollArrow("▼");
        rightFrame.addView(right, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        rightFrame.addView(mScrollDown, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));
        right.setVerticalScrollBarEnabled(true);
        right.setScrollbarFadingEnabled(true);
        right.setScrollBarStyle(View.SCROLLBARS_INSIDE_INSET);
        right.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            if (y > oldY) mScrollHintSeen = true;
            updateScrollArrows();
        });
        rightCol.addOnLayoutChangeListener((v, l, t, rr, b, ol, ot, orr, ob) -> updateScrollArrows());
        right.addOnLayoutChangeListener((v, l, t, rr, b, ol, ot, orr, ob) -> updateScrollArrows());
        body.addView(rightFrame, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        setContentView(root);
    }

    private TextView scrollArrow(String symbol) {
        TextView arrow = new TextView(this);
        arrow.setText(symbol);
        arrow.setTextColor(GOLD);
        arrow.setTextSize(14);
        arrow.setGravity(Gravity.CENTER);
        arrow.setFocusable(false);
        arrow.setClickable(false);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.setVisibility(View.INVISIBLE);
        return arrow;
    }

    private void showDescription(CharSequence text) {
        mScrollHintSeen = false;
        mDesc.setText(text);
        mRightScroll.scrollTo(0, 0);
        mRightScroll.post(this::updateScrollArrows);
    }

    private void updateScrollArrows() {
        if (mRightScroll == null || mScrollDown == null) return;
        boolean hint = !mScrollHintSeen && mRightScroll.canScrollVertically(1);
        if (hint && mScrollDown.getVisibility() != View.VISIBLE) {
            android.view.animation.AlphaAnimation pulse = new android.view.animation.AlphaAnimation(0.35f, 1f);
            pulse.setDuration(700);
            pulse.setRepeatMode(android.view.animation.Animation.REVERSE);
            pulse.setRepeatCount(android.view.animation.Animation.INFINITE);
            mScrollDown.setVisibility(View.VISIBLE);
            mScrollDown.startAnimation(pulse);
        } else if (!hint) {
            mScrollDown.clearAnimation();
            mScrollDown.setVisibility(View.INVISIBLE);
        }
    }

    void showTab(int idx) {
        mTab = idx;
        for (int i = 0; i < mTabViews.size(); i++) {
            boolean on = i == idx;
            mTabViews.get(i).setTextColor(on ? 0xFFFFFFFF : 0xFF8FB4D4);
            mTabBars.get(i).setBackgroundColor(on ? GOLD : 0x00000000);
        }
        // L/R can switch to a tab scrolled out of sight: bring it into view
        if (mTabScroll != null && idx < mTabViews.size()) {
            final View cell = (View) mTabViews.get(idx).getParent();
            mTabScroll.post(() -> {
                int x = cell.getLeft() - dp(16);
                int right = cell.getRight() + dp(16) - mTabScroll.getWidth();
                int sx = mTabScroll.getScrollX();
                if (x < sx) mTabScroll.smoothScrollTo(Math.max(0, x), 0);
                else if (right > sx) mTabScroll.smoothScrollTo(right, 0);
            });
        }
        if (mOpen != null) closeOptions(false);
        mList.removeAllViews();
        ((ScrollView) mList.getParent()).scrollTo(0, 0);  // a tapped tab starts at its top
        mRows.clear();
        showDescription("");
        switch (mTabs.get(idx)) {
            case "GAME": new SettingsGame(this).build(); break;
            case "VIDEO": new SettingsVideo(this).build(); break;
            case "INPUT": new SettingsInput(this).build(); break;
            case "CHEATS": new SettingsCheats(this).build(); break;
            case "MODS": new SettingsMods(this).build(); break;
            case "ACHIEVEMENTS": new SettingsAchievements(this).build(); break;
            default: new SettingsOther(this).build(); break;
        }
    }

    void section(String title) {
        TextView t = new TextView(this);
        t.setText(t(title));
        t.setTextColor(0xFF5ED3DD); // turquoise, like the sea around Isle Delfino
        t.setTypeface(condensed(true));
        t.setTextSize(20);
        t.setPadding(0, dp(16), 0, dp(6));
        mList.addView(t);
    }

    // long words (German compounds) break at syllables, not at any letter
    private void hyphenate(TextView v) {
        v.setTextLocale(new java.util.Locale(L.current(this)));
        v.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NORMAL);
        v.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
    }

    void add(Row r) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setBackgroundResource(R.drawable.dl_row);
        v.setPadding(dp(18), dp(12), dp(18), dp(12));
        v.setFocusable(true);
        v.setClickable(true);
        TextView l = new TextView(this);
        l.setText(r.label);
        l.setTextColor(TEXT);
        l.setTypeface(condensed(true));
        l.setTextSize(18);
        l.setAllCaps(true);
        hyphenate(l);
        v.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        TextView val = new TextView(this);
        val.setTextColor(TEXT);
        val.setTypeface(condensed(false));
        val.setTextSize(18);
        val.setGravity(Gravity.END);
        val.setMaxLines(1);
        val.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        v.addView(val, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        mList.addView(v, lp);
        r.view = v;
        r.valueView = val;
        v.setOnClickListener(x -> {
            showDescription(r.desc); // on a touchscreen a row is not focused: tapping it shows what it does
            if (r.enabled) r.click();
        });
        v.setOnFocusChangeListener((x, has) -> {
            if (!has) return;
            if (mOpen != null) closeOptions(false);
            showDescription(r.desc);
        });
        v.setOnKeyListener((x, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN || !r.enabled) return false;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) { r.step(-1); return true; }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { r.step(1); return true; }
            return false;
        });
        mRows.add(r);
        refreshRow(r);
    }

    // --- choices in the right panel ------------------------------------------

    void openOptions(Choice c) {
        closeOptions(false);
        c.reload();
        mOpen = c;
        showDescription(c.desc);
        mOptList.removeAllViews();
        int cur = c.index();
        View focus = null;
        for (int i = 0; i < c.values.length; i++) {
            final int idx = i;
            TextView o = new TextView(this);
            o.setText((i == cur ? "●  " : "     ") + t(c.labels[i]));
            o.setTextColor(i == cur ? 0xFFFFC531 : TEXT);
            o.setTypeface(condensed(i == cur));
            o.setTextSize(18);
            o.setBackgroundResource(R.drawable.dl_row);
            o.setPadding(dp(18), dp(12), dp(18), dp(12));
            o.setFocusable(true);
            o.setClickable(true);
            o.setOnClickListener(v -> {
                c.set(idx);
                closeOptions(true);
            });
            o.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_BACK
                        || code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_ESCAPE) {
                    closeOptions(true);
                    return true;
                }
                return false;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            mOptList.addView(o, lp);
            if (i == cur) focus = o;
        }
        String[] extras = c.extras();
        for (int i = 0; extras != null && i < extras.length; i++) {
            final int idx = i;
            TextView o = new TextView(this);
            o.setText("›  " + extras[i]);
            o.setTextColor(DIM);
            o.setTypeface(condensed(false));
            o.setTextSize(17);
            o.setBackgroundResource(R.drawable.dl_row);
            o.setPadding(dp(18), dp(12), dp(18), dp(12));
            o.setFocusable(true);
            o.setClickable(true);
            o.setOnClickListener(v -> {
                c.extra(idx);
                if (mOpen == c) openOptions(c); // its label may have changed (an on/off entry)
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(i == 0 ? 18 : 6);
            mOptList.addView(o, lp);
        }
        mOptList.setVisibility(View.VISIBLE);
        if (focus != null) focus.requestFocus();
    }

    void openSlider(Slider sl) {
        closeOptions(false);
        mOpen = sl;
        updateScrollArrows();
        mRightScroll.scrollTo(0, 0);
        showDescription(sl.desc);
        mOptList.removeAllViews();
        View bar = addSliderControls(sl);
        mOptList.setVisibility(View.VISIBLE);
        bar.requestFocus();
    }

    // A slider's number, bar and exact field, added to the open list; returns the bar.
    private View addSliderControls(Slider sl) {
        TextView big = new TextView(this);
        big.setTextColor(0xFFFFC531);
        big.setTypeface(condensed(true));
        big.setTextSize(34);
        big.setGravity(Gravity.CENTER);
        mOptList.addView(big);

        android.widget.SeekBar bar = new android.widget.SeekBar(this);
        // in whole steps (10 % for most); the exact field takes any value
        bar.setMax((sl.max - sl.min) / sl.stepSize);
        bar.setProgress(Math.round((sl.get() - sl.min) / (float) sl.stepSize));
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFFFC531));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFB020));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF2A5A85));
        bar.setKeyProgressIncrement(1);
        bar.setPadding(dp(16), dp(14), dp(16), dp(14));
        bar.setBackgroundResource(R.drawable.dl_row);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(10);
        mOptList.addView(bar, blp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView lbl = new TextView(this);
        lbl.setText(t("Exact value"));
        lbl.setTextColor(TEXT);
        lbl.setTypeface(condensed(true));
        lbl.setTextSize(17);
        row.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.EditText field = new android.widget.EditText(this);
        field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        field.setSelectAllOnFocus(true);
        field.setTextColor(TEXT);
        field.setTypeface(condensed(false));
        field.setTextSize(20);
        field.setGravity(Gravity.END);
        field.setEms(4);
        field.setBackgroundResource(R.drawable.dl_row);
        field.setPadding(dp(14), dp(8), dp(14), dp(8));
        row.addView(field, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView pct = new TextView(this);
        pct.setText(" %");
        pct.setTextColor(TEXT);
        pct.setTextSize(20);
        row.addView(pct);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        mOptList.addView(row, rlp);

        TextView hint = new TextView(this);
        hint.setText(t("%d%% to %d%%. Default %d%%.", sl.min, sl.max, sl.def));
        hint.setTextColor(DIM);
        hint.setTypeface(condensed(false));
        hint.setTextSize(14);
        hint.setPadding(0, dp(8), 0, 0);
        mOptList.addView(hint);

        final boolean[] updating = {false};
        Runnable show = () -> {
            updating[0] = true;
            int v = sl.get();
            big.setText(v + "%");
            int p = Math.round((v - sl.min) / (float) sl.stepSize);
            if (bar.getProgress() != p) bar.setProgress(p);
            if (!field.hasFocus()) field.setText(Integer.toString(v));
            updating[0] = false;
        };
        show.run();
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar b, int p, boolean user) {
                if (updating[0]) return;
                sl.set(sl.min + p * sl.stepSize);
                show.run();
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar b) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar b) {}
        });
        Runnable apply = () -> {
            try {
                sl.set(Integer.parseInt(field.getText().toString().trim()));
            } catch (NumberFormatException ignored) {}
            field.setText(Integer.toString(sl.get()));
            show.run();
        };
        field.setOnEditorActionListener((v, action, ev) -> {
            apply.run();
            android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
            bar.requestFocus();
            return true;
        });
        field.setOnFocusChangeListener((v, has) -> { if (!has) apply.run(); });
        View.OnKeyListener back = (v, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_ESCAPE) {
                closeOptions(true);
                return true;
            }
            return false;
        };
        // the D-pad steps like the row does, wrapping round past either end
        bar.setOnKeyListener((v, code, ev) -> {
            if (back.onKey(v, code, ev)) return true;
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            int dir = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            if (dir == 0) return false;
            sl.step(dir);
            show.run();
            return true;
        });
        // a controller's left/right steps by one here, where the bar goes in whole steps
        field.setOnKeyListener((v, code, ev) -> {
            if (back.onKey(v, code, ev)) return true;
            int dir = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            if (dir == 0) return false;
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return true;
            int now = sl.get();
            sl.set(dir < 0 && now <= sl.min ? sl.max : dir > 0 && now >= sl.max ? sl.min : now + dir);
            field.setText(Integer.toString(sl.get()));
            show.run();
            return true;
        });
        mExactField = field;
        mExactPick = () -> pickExact(sl, show, bar, field);
        mExactPicks.put(field, mExactPick);
        return bar;
    }

    // The exact value with a controller (its keyboard cannot be worked with
    // one): the number, left/right by 1, up/down by 10, A takes it, B not.
    private void pickExact(Slider sl, Runnable show, View back, android.widget.EditText field) {
        final float d = getResources().getDisplayMetrics().density;
        final int[] v = {sl.get()};
        final android.app.Dialog dlg = new MenuDialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.dl_panel);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(dp(24), dp(14), dp(24), dp(16));
        TextView title = new TextView(this);
        title.setText(t("Exact value"));
        title.setTextColor(GOLD);
        title.setTypeface(condensed(true));
        title.setTextSize(22);
        title.setSingleLine(true);
        panel.addView(title);
        TextView num = new TextView(this);
        num.setTextColor(0xFFFFFFFF);
        num.setTypeface(condensed(true));
        num.setTextSize(48);
        num.setGravity(Gravity.CENTER);
        num.setBackgroundResource(R.drawable.dl_row);
        num.setPadding(dp(32), dp(6), dp(32), dp(6));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = nlp.bottomMargin = dp(10);
        panel.addView(num, nlp);
        TextView hint = new TextView(this);
        hint.setText(t(MenuKeys.swapped() ? "◀ ▶  ±1     ▲ ▼  ±10     B  OK     A  Cancel" : "◀ ▶  ±1     ▲ ▼  ±10     A  OK     B  Cancel"));
        hint.setTextColor(DIM);
        hint.setTextSize(15);
        panel.addView(hint);
        // three digits, so the number keeps its width (and the panel its size)
        Runnable draw = () -> num.setText(String.format(java.util.Locale.ROOT, "%03d %%", v[0]));
        draw.run();
        dlg.setContentView(panel);
        dlg.setOnKeyListener((x, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return code != KeyEvent.KEYCODE_BACK;
            int step = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1
                : code == KeyEvent.KEYCODE_DPAD_DOWN ? -10 : code == KeyEvent.KEYCODE_DPAD_UP ? 10 : 0;
            if (step != 0) {
                // past either end it wraps round, as the row does
                v[0] = v[0] + step > sl.max ? (v[0] == sl.max ? sl.min : sl.max)
                     : v[0] + step < sl.min ? (v[0] == sl.min ? sl.max : sl.min) : v[0] + step;
                draw.run();
                return true;
            }
            if (code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_DPAD_CENTER
                    || code == KeyEvent.KEYCODE_ENTER) {
                sl.set(v[0]);
                // the field too: it keeps its text while focused, and would
                // set its old value again when the focus leaves it
                field.setText(Integer.toString(sl.get()));
                show.run();
                dlg.dismiss();
                back.requestFocus();
                return true;
            }
            if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                dlg.dismiss();
                back.requestFocus();
                return true;
            }
            return false;
        });
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.setLayout(dp(380), ViewGroup.LayoutParams.WRAP_CONTENT);  // one size, whatever the number
        }
        dlg.show();
    }

    @Override
    protected boolean onPadA(View focused) {
        Runnable pick = focused == null ? null : mExactPicks.get(focused);
        if (pick != null) {
            pick.run();
            return true;
        }
        return false;
    }

    void closeOptions(boolean refocusRow) {
        Panel back = mReturnPanel;
        int backIndex = mReturnIndex;
        mReturnPanel = null;
        mExactField = null;
        mExactPick = null;
        mExactPicks.clear();
        Row c = mOpen;
        mOpen = null;
        mOptList.removeAllViews();
        mOptList.setVisibility(View.GONE);
        if (refocusRow && back != null) { openPanel(back, backIndex); return; }
        if (refocusRow && c != null && c.view != null) c.view.requestFocusFromTouch();
        mRightScroll.post(this::updateScrollArrows);
    }

    @Override
    public void onBackPressed() {
        if (mTour != null) return;  // the intro's buttons alone
        if (mOpen != null) closeOptions(true);
        else super.onBackPressed();
    }

    private void refreshRow(Row r) {
        String v = r.value();
        r.valueView.setText(r.hasArrow() ? "›" : t(v));
        r.view.setAlpha(r.enabled ? 1f : 0.45f);
    }

    void refreshValues() {
        for (Row r : mRows) refreshRow(r);
        if (mOpen != null && mPanel != null && mOpen == mPanel.row) updatePanel();
    }

    // controller: AppActivity's scheme, tabs like Dusklight
    @Override protected boolean usesPadNav() { return true; }

    @Override
    protected boolean onPadTab(int dir, boolean shoulder) {
        if (mTour != null) return shoulder;  // left/right along the intro's buttons
        if (mOpen != null) {
            if (!shoulder) return false;  // the open choices or slider take left/right
            closeOptions(false);
        }
        showTab((mTab + dir + mTabs.size()) % mTabs.size());
        padFocusFirst();
        return true;
    }

    @Override
    protected View padDefault() { return mTour != null ? mTour.padDefault() : null; }

    @Override
    protected List<View> padItems() {
        if (mTour != null) return mTour.padItems();
        if (mOpen != null) {
            if (mPanel != null && mOpen == mPanel.row && mPanel.orderedNavigation && mPanelItems != null)
                return java.util.Arrays.asList(mPanelItems);
            return null; // sliders and other choices use Android's own order
        }
        List<View> v = new ArrayList<>();
        for (Row r : mRows) v.add(r.view);
        return v;
    }

    void finishWith(String action) {
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_ACTION, action));
        finish();
    }

    private Panel mPanel;
    private TextView[] mPanelValues;

    private void openPanel(Panel p) { openPanel(p, 0); }

    // a slider opened from a panel's row: closing it leads back to that row
    void openSliderFrom(Slider sl, Panel back, int backIndex) {
        openSlider(sl);
        mReturnPanel = back;
        mReturnIndex = backIndex;
    }

    void openPanel(Panel p, int focusIndex) {
        closeOptions(false);
        mOpen = p.row;
        mPanel = p;
        showDescription(t(p.intro));
        mOptList.removeAllViews();
        mPanelValues = new TextView[p.labels.length];
        List<View> items = new ArrayList<>();
        View first = null;
        for (int i = 0; i < p.labels.length; i++) {
            final int idx = i;
            if (p.sections != null && p.sections[i] != null) {
                TextView heading = new TextView(this);
                heading.setText(t(p.sections[i]));
                heading.setTextColor(0xFF5ED3DD);
                heading.setTypeface(condensed(true));
                heading.setTextSize(20);
                heading.setPadding(0, dp(18), 0, dp(6));
                heading.setFocusable(false);
                mOptList.addView(heading);
            }
            LinearLayout o = new LinearLayout(this);
            o.setOrientation(LinearLayout.HORIZONTAL);
            o.setGravity(Gravity.CENTER_VERTICAL);
            o.setBackgroundResource(R.drawable.dl_row);
            o.setPadding(dp(18), dp(12), dp(18), dp(12));
            o.setFocusable(true);
            o.setClickable(true);
            TextView l = new TextView(this);
            l.setText(t(p.labels[i]));
            l.setTextColor(TEXT);
            l.setTypeface(condensed(true));
            l.setTextSize(18);
            l.setAllCaps(true);
            hyphenate(l);
            o.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
            TextView v = new TextView(this);
            mPanelValues[i] = v;
            v.setTextColor(TEXT);
            v.setTypeface(condensed(false));
            v.setTextSize(18);
            v.setGravity(Gravity.END);
            o.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            items.add(o);
            if (p.orderedNavigation) o.setOnFocusChangeListener((item, focused) -> {
                if (focused) item.post(() -> item.requestRectangleOnScreen(
                    new android.graphics.Rect(0, 0, item.getWidth(), item.getHeight()), true));
            });
            o.setOnClickListener(x -> p.acts[idx].run());
            o.setOnKeyListener((x, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_BACK
                        || code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_ESCAPE) {
                    closeOptions(true);
                    return true;
                }
                return false;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            mOptList.addView(o, lp);
            if (i == focusIndex) first = o;
            if (p.rowNote != null && i == 0) {
                TextView note = new TextView(this);
                note.setText(t(p.rowNote));
                note.setTextColor(DIM);
                note.setTypeface(condensed(false));
                note.setTextSize(15);
                note.setPadding(0, dp(6), 0, 0);
                mOptList.addView(note);
            }
            if (p.inlineSlider != null && p.inlineAfter == i) {
                addInlineSlider(p.inlineSlider, items);
                mInlineBar = mLastInlineBar;
            }
            if (p.inlineSlider2 != null && p.inlineAfter2 == i) addInlineSlider(p.inlineSlider2, items);
            if (p.inlineSlider3 != null && p.inlineAfter3 == i) addInlineSlider(p.inlineSlider3, items);
        }
        mPanelItems = items.toArray(new View[0]);
        if (p.more != null) {
            TextView more = new TextView(this);
            more.setText(t(p.more) + (p.note != null ? "\n\n" + t(p.note) : ""));
            more.setTextColor(DIM);
            more.setTypeface(condensed(false));
            more.setTextSize(17);
            more.setLineSpacing(0, 1.2f);
            more.setPadding(0, dp(16), 0, 0);
            mOptList.addView(more);
        }
        updatePanel();
        mOptList.setVisibility(View.VISIBLE);
        // Joystick motion does not leave Android touch mode, so a controller
        // forces the focus; after a tap it must not, or the next tap re-enters
        // touch mode, the focus jumps to a list row and that closes the panel.
        if (first != null) {
            if (first.isInTouchMode()) first.requestFocus();
            else first.requestFocusFromTouch();
        }
        mRightScroll.post(this::updateScrollArrows);
    }

    private View mLastInlineBar;

    private void addInlineSlider(Slider sl, List<View> items) {
        TextView heading = new TextView(this);
        heading.setText(t(sl.label));
        heading.setTextColor(0xFF5ED3DD);
        heading.setTypeface(condensed(true));
        heading.setTextSize(20);
        heading.setPadding(0, dp(18), 0, dp(6));
        heading.setFocusable(false);
        mOptList.addView(heading);
        TextView about = new TextView(this);
        about.setText(t(sl.desc));
        about.setTextColor(DIM);
        about.setTypeface(condensed(false));
        about.setTextSize(15);
        about.setPadding(0, 0, 0, dp(4));
        mOptList.addView(about);
        mLastInlineBar = addSliderControls(sl);
        items.add(mLastInlineBar);
        items.add(mExactField);
    }

    private void updatePanel() {
        for (int i = 0; i < mPanelValues.length; i++) {
            boolean g = mPanel.gold[i].getAsBoolean();
            mPanelValues[i].setText(t(mPanel.values[i].get()));
            mPanelValues[i].setTextColor(g ? GOLD : TEXT);
            boolean dim = mPanel.dim != null && mPanel.dim[i] != null && mPanel.dim[i].getAsBoolean();
            ((View) mPanelValues[i].getParent()).setAlpha(dim ? 0.4f : 1f);
        }
    }

    static final int REQUEST_SYNC_CREATE = 41, REQUEST_SYNC_OPEN = 42, REQUEST_SAVE_LOG = 43;

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_SAVE_LOG) {
            if (result == RESULT_OK && data != null && data.getData() != null) LogShare.saveTo(this, data.getData());
            return;
        }
        if ((request == REQUEST_SYNC_CREATE || request == REQUEST_SYNC_OPEN) && result == RESULT_OK
                && data != null && data.getData() != null) {
            Sync.setUri(this, data.getData());
            refreshValues();
            android.widget.Toast.makeText(this, t("Syncing…"), android.widget.Toast.LENGTH_SHORT).show();
            Sync.run(this, (msg, changed) -> {
                if (msg != null) android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show();
                refreshValues();
            });
        }
    }

    // the intros again, as a new install is offered them (not while the game runs)
    @Override
    protected void onDestroy() {
        if (mTourDialog != null) mTourDialog.dismiss();
        super.onDestroy();
    }

    void askTour() { tourDialog().show(); }

    private DlDialog tourDialog() {
        return new DlDialog(this)
            .setTitle(t("Tour"))
            .setMessage(t("Do you want to see the complete tour, only the newest features, or skip it for now?"))
            .setPositiveButton(t("Complete tour"), (d, w) -> startTours(true, false))
            .setNeutralButton(t("Newest features"), (d, w) -> startTours(false, true))
            .setNegativeButton(t("Skip for now"), null);
    }

    private void startTours(boolean all, boolean newest) {
        Intro.choose(this, all, newest);
        String first = Intro.pending(this);
        if (first == null) {
            android.widget.Toast.makeText(this, t("There is nothing new to show on this device right now."), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(new Intent(this, IntroActivity.class).putExtra(IntroActivity.EXTRA_ID, first));
    }

}
