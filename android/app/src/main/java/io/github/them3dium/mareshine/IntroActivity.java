package io.github.them3dium.mareshine;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.them3dium.mareshine.TouchDraw.Elem;

import static io.github.them3dium.mareshine.L.t;

// Shows an intro (Intro): its pages one after another over a moving picture,
// with Skip at the bottom. A page either goes on (Next) or offers choices; a
// choice page is shown only when the intro asks (an update), and Skip goes
// straight to it.
public class IntroActivity extends AppActivity {
    static final String EXTRA_ID = "intro";
    static final String EXTRA_BEFORE = "intro_before";  // the intro this one came right after

    // one page: its text, its picture (drawn every frame, ms since the page
    // came), and its choices (none: Next)
    private static final class Page {
        final String title, text;
        final Picture picture;
        final List<String> choices = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        boolean asks;  // a choice page: only when the intro asks
        boolean back;  // a Back button, to the choice before
        String link;   // a button in the middle of the picture, and what it does
        Runnable linkAction;
        String next;   // the orange button's own word (null: Next, or Got it on the last page)
        boolean logo;  // the winter logo with its lights as the picture
        boolean middle; // the text in the middle of the screen, see-through (the fireworks are above it)
        int textDelay;  // ms the text waits before it fades in, for a picture that tells it first

        Page(String title, String text, Picture picture) {
            this.title = title;
            this.text = text;
            this.picture = picture;
        }

        Page choice(String label, Runnable action) {
            choices.add(label);
            actions.add(action);
            asks = true;
            return this;
        }
    }

    private interface Picture {
        void draw(Canvas c, Paint p, float w, float h, long ms);
    }

    private String mId;
    private boolean mAsks;
    private final List<Page> mPages = new ArrayList<>();
    private int mIndex = -1;
    private long mPageStart;
    private PictureView mView;
    LinearLayout mPanel, mButtons;
    private final IntroPictures mPics = new IntroPictures(this);
    private final IntroFireworks mFireworks = new IntroFireworks(this, mPics);
    private Button mLink;
    private TextView mTitle, mText;
    private Button mMain;      // the page's orange button, lit now and then
    private final Runnable mPulse = this::pulse;
    private String mStyle;   // the choice made (null: as before)
    String mSlider;
    private String mOrigStyle, mOrigSlider;  // the settings before it (null: not set)

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        L.init(this);
        mId = getIntent().getStringExtra(EXTRA_ID);
        if (mId == null) { finish(); return; }
        mAsks = Intro.asks(this, mId) || Intro.WELCOME.equals(mId) || Intro.WINTER_UPDATE.equals(mId);
        // the winter event's music plays behind these two, once it is on
        mMusic = Intro.WINTER_UPDATE.equals(mId) || Intro.isNewYear(mId);
        pages();
        for (int i = mPages.size() - 1; i >= 0; i--) if (mPages.get(i).asks && !mAsks) mPages.remove(i);
        if (mPages.isEmpty()) { finishIntro(); return; }
        if (getIntent().getStringExtra(EXTRA_BEFORE) != null && mPages.get(0).choices.isEmpty()) mPages.get(0).back = true;
        buildUi();
        hideSystemUi();
        show(0);
        // faded in, softly
        View root = findViewById(android.R.id.content);
        root.setAlpha(0f);
        root.animate().alpha(1f).setStartDelay(150).setDuration(700).start();
    }

    boolean mMusic;
    private SnowView mIntroSnow;

    @Override
    protected void onResume() {
        super.onResume();
        if (mMusic) {
            if (!mFireworks.mQuiet) Winter.screenShown(this);
            updateIntroSnow();
        }
    }

    // It snows over these intros too while the event's snow is on (AppActivity
    // leaves it out on screens laid out like the game's, as this one is).
    private void updateIntroSnow() {
        boolean snow = mMusic && Winter.snow(Settings.read(this));
        if (snow && mIntroSnow == null) {
            mIntroSnow = new SnowView(this);
            ((ViewGroup) getWindow().getDecorView()).addView(mIntroSnow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (!snow && mIntroSnow != null) {
            ((ViewGroup) mIntroSnow.getParent()).removeView(mIntroSnow);
            mIntroSnow = null;
        }
    }

    // a swipe is a gust of wind for the snow
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (mIntroSnow != null) mIntroSnow.touch(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mMusic && !mFireworks.mQuiet) Winter.screenHidden();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    // a controller moves along the buttons and presses them (AppActivity's scheme)
    @Override protected boolean usesPadNav() { return true; }

    @Override
    protected List<View> padItems() {
        List<View> items = new ArrayList<>();
        if (mLink != null && mLink.getVisibility() == View.VISIBLE) items.add(mLink);
        if (mButtons != null) for (int i = 0; i < mButtons.getChildCount(); i++) items.add(mButtons.getChildAt(i));
        if (mFireworks.mSound != null) items.add(mFireworks.mSound);
        return items;
    }

    // a controller starts on the orange button (Next, Got it, a choice's first)
    @Override protected View padDefault() { return mMain; }

    // the whole display, as the game has it, so the buttons are where they will be
    @Override protected boolean keepClearOfSystemUi() { return false; }

    private void hideSystemUi() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    // back: to the choice from the page after it, else as Skip
    @Override
    public void onBackPressed() {
        if (mIndex >= 0 && mPages.get(mIndex).back) back();
        else skip();
    }

    // --- the intros' pages ----------------------------------------------------

    private float dp(float v) { return mPics.dp(v); }

    private void pages() {
        switch (mId) {
            case Intro.GAMECUBE_TOUCH: gamecubeTouch(); break;
            case Intro.EDITOR_FOLD: editorFold(); break;
            case Intro.MOD_MANAGER: modManager(); break;
            case Intro.SKIP_MOVIES: skipMovies(); break;
            case Intro.GYRO_AIMING: gyroAiming(); break;
            case Intro.SWAP_AB: swapAb(); break;
            case Intro.TOUR_AGAIN: tourAgain(); break;
            case Intro.WELCOME: welcome(); break;
            case Intro.WINTER_UPDATE: winterUpdate(); break;
            default:
                if (Intro.isNewYear(mId)) newYear();
                break;
        }
    }

    // --- the mod manager ------------------------------------------------------

    private int mTourAfter = -1;  // the page Tour's steps on the real screens follow (-1: none)
    private String[] mTourSteps = Tour.MODS;
    private boolean mTouring;
    private static final int REQUEST_TOUR = 1;

    private android.graphics.Bitmap asset(String path) {
        try (java.io.InputStream in = getAssets().open(path)) {
            return android.graphics.BitmapFactory.decodeStream(in);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private void modManager() {
        mPics.mEclipseDisc = asset(EclipseMod.DISC_ASSET);
        mPics.mSunburnDisc = asset("mods/sunburn-disc.png");
        mPages.add(new Page(t("New: Mods"),
            t("Super Mario Sunburn (SMSB) and Super Mario Eclipse (SME) now run in Mareshine, made from your own "
                + "disc. SMSB in every language of the app, SME in English and German for now (more to come)."),
            mPics::drawDiscs));
        Page menu = new Page(t("The mod menu"),
            t("Everything about mods is in the mod menu: install mods from SEARCH MODS, or make your own and import "
                + "it. The next pages show you around, on the app's own screens."),
            mPics::drawPreviews);
        menu.back = true;
        mPages.add(menu);
        // then the app's own screens, with an example mod (Tour)
        mTourAfter = mPages.size() - 1;
        Page own = new Page(t("Make your own mods"),
            t("Change stages, textures or music and share it as a mod. The guide on GitHub shows how, step by step."),
            (c, p, w, h, ms) -> TouchDraw.background(c, p, w, h));
        own.link = t("Open the guide");
        own.linkAction = () -> choice(t("Open GitHub?"), t("The guide to making mods opens in your browser."),
            new String[] {t("Open")}, new Runnable[] {() -> {
                try {
                    startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(ModsActivity.GUIDE)));
                } catch (android.content.ActivityNotFoundException e) {
                    choice(t("No browser"), ModsActivity.GUIDE, new String[] {t("OK")}, new Runnable[] {null});
                }
            }});
        own.back = true;  // to the steps' last
        mPages.add(own);
    }

    private void gamecubeTouch() {
        List<Elem> elems = TouchDraw.defaults();
        for (Elem e : elems) e.reset(true);
        // the buttons as they are now, shown when they stay
        Map<String, String> m = Settings.read(this);
        mOrigStyle = m.get("SMS_TOUCH_STYLE");
        mOrigSlider = m.get("SMS_TOUCH_R_SLIDER");
        boolean ownGc = !"classic".equals(mOrigStyle), ownSlider = !"0".equals(mOrigSlider);
        List<Elem> own = TouchDraw.defaults();
        TouchDraw.reset(own, ownGc, ownSlider);
        TouchDraw.applyLayout(own, m.get(ownGc ? "SMS_TOUCH_LAYOUT_GAMECUBE" : "SMS_TOUCH_LAYOUT"));
        mPages.add(new Page(t("New: the GameCube button style"),
            t("The touch buttons now have the shapes and colours of the GameCube controller, and sit where it has them."),
            (c, p, w, h, ms) -> mPics.drawLayout(c, p, elems, w, h, Math.min(1f, ms / 1400f), null)));
        mPages.add(new Page(t("R and R+ on one button"),
            t("Press R and swipe down: past the dashed circle R becomes R+, pressed all the way in."),
            (c, p, w, h, ms) -> mPics.drawRSlide(c, p, elems, w, h, ms)));
        Page ask = new Page(t("Switch to the new buttons?"),
            t("You are updating: your touch buttons stay as they were unless you switch."),
            (c, p, w, h, ms) -> mPics.drawLayout(c, p, elems, w, h, 1f, null));
        ask.choice(t("Yes"), () -> chooseTouch("gamecube", "1"))
            .choice(t("Yes, with a separate R+ button"), () -> chooseTouch("gamecube", "0"))
            .choice(t("No"), () -> chooseTouch(null, null));
        mPages.add(ask);
        Page done = new Page(t("All set"),
            t("You can change this at any time: Settings, Input, Touch (Button style, and the R+ slider under Customize layout)."),
            (c, p, w, h, ms) -> {
                if (mStyle == null) mPics.drawOwn(c, p, own, ownGc, ownSlider, w, h, Math.min(1f, ms / 600f));
                else mPics.drawLayout(c, p, elems, w, h, 1f, null);
            });
        done.asks = true;
        done.back = true;
        mPages.add(done);
    }

    private void skipMovies() {
        mPages.add(new Page(t("New: skip the movies"),
            t("Seen them all? Settings, VIDEO, Cutscene settings, Skip movies: the game's movies end at once. Your disc and your HD cutscenes stay as they are, and you can switch it back at any time."),
            mPics::drawSkip));
    }

    private void gyroAiming() {
        mPages.add(new Page(t("New: gyro aiming"), t("Turn your phone to aim FLUDD with R+ or to look around with Y. Your stick still works as well."), mPics::drawGyroPhone));
        mTourAfter = 0;
        mTourSteps = Tour.GYRO;
    }

    private void welcome() {
        Page page = new Page(t("Welcome to Mareshine!"), t("Mareshine can show you its features since version 2.1 in a short tour. Do you want to see all of it, only the newest features, or skip it? You can watch the tour at any time under OTHER, Tour."), mPics::drawLogo);
        page.choice(t("Complete tour"), () -> chooseTours(true, false));
        page.choice(t("Newest features"), () -> chooseTours(false, true));
        page.choice(t("Skip for now"), () -> chooseTours(false, false));
        mPages.add(page);
    }

    private void chooseTours(boolean all, boolean newest) {
        Intro.choose(this, all, newest);
        finishIntro();
    }

    private void tourAgain() {
        mPages.add(new Page(t("Missed a tour?"), t("You can watch every tour again at any time."), mPics::drawLogo));
        mTourAfter = 0;
        mTourSteps = Tour.AGAIN;
    }

    // --- the winter update (2.2) ----------------------------------------------

    private WinterLogoView mWinterLogo;

    private static final String WINTER_TEXT = "Until 6 January winter moves into Mareshine, and it gets Christmassy. "
        + "During the winter event snow falls, the Mareshine logo and parts of the menu light up, and three pieces of "
        + "music made exclusively for the event play, inspired by the instruments of Super Mario Sunshine. All of it can be "
        + "switched off as you like.";

    private void winterUpdate() {
        // the event's question first, so the music plays only for those who want it
        if (Winter.needsAsking(this)) {
            Page ask = new Page(t("❄️ It is getting frosty in Mareshine"),
                t(WINTER_TEXT) + "\n\n" + t("Turn it on?"),
                (c, p, w, h, ms) -> { });
            ask.logo = true;
            ask.choice(t("Turn on"), () -> answerWinter(true)).choice(t("No, thanks"), () -> answerWinter(false));
            mPages.add(ask);
        } else if (Winter.inSeason(this)) {
            // already answered (a test build, or the question came before this intro): the event all the same
            Page event = new Page(t("❄️ It is getting frosty in Mareshine"),
                t(WINTER_TEXT),
                (c, p, w, h, ms) -> { });
            event.logo = true;
            mPages.add(event);
        }
        mPics.mEclipseDisc = asset(EclipseMod.DISC_ASSET);
        mPics.mSunburnDisc = asset("mods/sunburn-disc.png");
        mPics.mTfDisc = asset("mods/tropicalfreeze-disc.png");
        if (Mods.MENU && mPics.mTfDisc != null) {
            Page gift = new Page(t("It stays frosty"),
                t("We have a present for you. Open it!"),
                (c, p, w, h, ms) -> mPics.drawGift(c, p, w, h, ms, false));
            gift.next = t("Open");
            gift.back = !mPages.isEmpty() && mPages.get(0).choices.isEmpty();
            mPages.add(gift);
            Page tf = new Page("Super Mario Tropical Freeze!",
                t("The mod by Super Mario Elements now runs in Mareshine: Isle Delfino frozen over, with icy "
                    + "floors, fog and new music. You find it in the mod menu under SEARCH MODS."),
                (c, p, w, h, ms) -> mPics.drawGift(c, p, w, h, ms, true));
            tf.back = true;
            tf.textDelay = 1900;  // the present opens and the disc comes up first, then what it is
            mPages.add(tf);
            // a new install that skipped the tours: the event and the present, not an update's changes
            if (Intro.brief(this, mId) && !mPages.isEmpty()) return;
            Page ach = new Page(t("More achievements"),
                t("Super Mario Sunburn, Super Mario Eclipse and Super Mario Tropical Freeze now have achievements of their own."),
                mPics::drawTrophy);
            ach.back = true;
            mPages.add(ach);
        }
        if (Intro.brief(this, mId) && !mPages.isEmpty()) return;
        if (AppActivity.isTouch(this)) {
            Page stick = new Page(t("A more precise touch stick"),
                t("The touch stick is more precise now: walking slowly and running fast now flow into each other. The "
                    + "stick you hold also grows, which gives your thumb more room.\n\nAt players' "
                    + "request: the stick's centre can now be fixed instead of following your thumb. "
                    + "Settings → Input → Touch behavior → Fixed stick centre."),
                mPics::drawStick);
            stick.back = !mPages.isEmpty();
            mPages.add(stick);
        }
        Page speed = new Page(t("More speed on weaker devices"),
            t("With Mareshine 2.2.0 we have looked after weaker devices. They are often weak on a single core but mostly "
                + "have several CPU cores, and the performance mode uses exactly those for Mareshine. On a Moto G15 "
                + "this gives nearly steady 30 FPS at 1.5 times the resolution, instead of about 20.\n\nMareshine "
                + "suggests the performance mode by itself on devices it suits. Otherwise turn it on under "
                + "Settings → Video → Performance mode."),
            mPics::drawGauge);
        speed.back = !mPages.isEmpty();
        mPages.add(speed);
        Page fixes = new Page(t("Steadier than before"),
            t("Mali-G52 devices with an outdated driver version crashed together with ANGLE. This is a bug on older "
                + "Android versions, which Mareshine now gets round with an exclusive workaround. Other crashes and "
                + "bugs are fixed, and the freeze report no longer comes up by mistake.\n\nOur test farm has grown, "
                + "and more devices will follow, to give you the best possible performance on every device."),
            mPics::drawCheck);
        fixes.back = !mPages.isEmpty();
        mPages.add(fixes);
    }

    private void answerWinter(boolean on) {
        Winter.answer(this, on);
        updateIntroSnow();
        // turned on: the music is a download; the next page comes with it playing
        final int next = mIndex + 1;
        fetchWinterMusic(() -> {
            Winter.updateMusic(this);
            show(next);
        });
    }

    // --- a happy new year -----------------------------------------------------

    private void newYear() {
        String year = mId.substring(mId.lastIndexOf('_') + 1);
        mPages.add(new Page(t("Happy New Year!"),
            t("TheM3dium wishes all of you a happy new year. Thank you for using Mareshine!"),
            (c, p, w, h, ms) -> mFireworks.drawFireworks(c, p, w, h, ms, year)));
        mPages.get(mPages.size() - 1).middle = true;
        // soft sounds for the rockets, for those who have the event's music on;
        // the others can turn them on with the speaker in the corner
        mFireworks.start(Winter.music(Settings.read(this)));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mFireworks.release();
    }


    private void swapAb() {
        mPages.add(new Page(t("New: swap A and B"), t("Would you rather confirm with B and go back with A, as on a Nintendo controller? The game's own buttons stay as they are."), mPics::drawSwapAb));
        mTourAfter = 0;
        mTourSteps = Tour.AB;
    }

    private void editorFold() {
        List<Elem> elems = TouchDraw.defaults();
        Map<String, String> m = Settings.read(this);
        boolean gc = !"classic".equals(m.get("SMS_TOUCH_STYLE"));
        TouchDraw.reset(elems, gc, !"0".equals(m.get("SMS_TOUCH_R_SLIDER")));
        mPages.add(new Page(t("Fold the layout editor's toolbar"),
            t("In Customize layout, tap ◀ under the button's name: the toolbar folds up out of the way. ▶ opens it again."),
            (c, p, w, h, ms) -> mPics.drawFold(c, p, elems, gc, w, h, ms)));
    }

    // the choice: the style and the R+ slider (null: as they were before the
    // intro, also after another choice and Back)
    private void chooseTouch(String style, String slider) {
        mStyle = style;
        mSlider = slider;
        Map<String, String> m = Settings.read(this);
        put(m, "SMS_TOUCH_STYLE", style != null ? style : mOrigStyle);
        put(m, "SMS_TOUCH_R_SLIDER", slider != null ? slider : mOrigSlider);
        Settings.write(this, m);
        show(mIndex + 1);
    }

    private static void put(Map<String, String> m, String key, String value) {
        if (value != null) m.put(key, value);
        else m.remove(key);
    }
    private class PictureView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        PictureView(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            if (mIndex < 0 || mIndex >= mPages.size()) return;
            mPages.get(mIndex).picture.draw(c, p, getWidth(), getHeight(), SystemClock.uptimeMillis() - mPageStart);
            postInvalidateOnAnimation();
        }
    }

    // --- the page around it ---------------------------------------------------

    private Button button(String text, boolean main) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(true);
        b.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        b.setTextSize(15);
        b.setStateListAnimator(null);
        b.setBackgroundResource(R.drawable.dl_row);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(Math.round(dp(18)), Math.round(dp(8)), Math.round(dp(18)), Math.round(dp(8)));
        if (main) {
            // solid orange (dl_row is see-through), a light rim while focused
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dp(10));
            bg.setColor(MAIN);
            b.setBackground(bg);
            b.setOnFocusChangeListener((v, has) -> bg.setStroke(has ? Math.round(dp(2)) : 0, 0xFFFFF3C4));
            b.setTextColor(0xFF0A1B30);
        } else {
            b.setTextColor(0xFFF4F8FF);
        }
        return b;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        mView = new PictureView(this);
        root.addView(mView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // the winter logo, its lights running along the chain or dancing to the music
        mWinterLogo = new WinterLogoView(this, null);
        mWinterLogo.setWinter(true, true);
        mWinterLogo.setChase(true);
        mWinterLogo.setAdjustViewBounds(true);
        mWinterLogo.setVisibility(View.GONE);
        root.addView(mWinterLogo, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            Math.round(getResources().getDisplayMetrics().heightPixels * 0.4f), Gravity.CENTER_HORIZONTAL | Gravity.TOP));

        // the text, at the top between the shoulder buttons
        mPanel = new LinearLayout(this);
        mPanel.setOrientation(LinearLayout.VERTICAL);
        mPanel.setBackgroundResource(R.drawable.dl_panel);
        int pad = Math.round(dp(16));
        mPanel.setPadding(pad, Math.round(dp(12)), pad, Math.round(dp(14)));
        mTitle = new TextView(this);
        mTitle.setTextColor(0xFFFFC531);
        mTitle.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        mTitle.setTextSize(22);
        mPanel.addView(mTitle);
        mText = new TextView(this);
        mText.setTextColor(0xFFF4F8FF);
        mText.setTextSize(16);
        mText.setPadding(0, Math.round(dp(6)), 0, 0);
        mPanel.addView(mText);
        int panelW = Math.round(getResources().getDisplayMetrics().widthPixels * 0.5f);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(panelW, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        plp.topMargin = Math.round(getResources().getDisplayMetrics().heightPixels * 0.17f);  // below the top row
        root.addView(mPanel, plp);

        // a page's button in the middle of its picture
        mLink = button("", true);
        mLink.setTextSize(20);
        mLink.setVisibility(View.GONE);
        mLink.setOnClickListener(v -> {
            Page page = mPages.get(mIndex);
            if (page.linkAction != null) page.linkAction.run();
        });
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        llp.topMargin = Math.round(getResources().getDisplayMetrics().heightPixels * 0.62f);
        root.addView(mLink, llp);

        // the buttons, at the bottom in the middle
        mButtons = new LinearLayout(this);
        mButtons.setOrientation(LinearLayout.HORIZONTAL);
        mButtons.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        blp.bottomMargin = Math.round(dp(14));
        root.addView(mButtons, blp);
        if (Intro.isNewYear(mId)) {
            View mSound = mFireworks.soundButton();
            int size = Math.round(dp(52)), edge = Math.round(dp(18));
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.END);
            slp.setMargins(0, 0, edge, edge);
            root.addView(mSound, slp);
        }
        setContentView(root);
    }

    private void addButton(Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Math.round(dp(6)), 0, Math.round(dp(6)), 0);
        mButtons.addView(b, lp);
    }

    private void show(int index) {
        if (index >= mPages.size()) { finishIntro(); return; }
        mIndex = index;
        mPageStart = SystemClock.uptimeMillis();
        Page page = mPages.get(index);
        mTitle.setText(page.title);
        mText.setText(page.text);
        mLink.setText(page.link != null ? page.link : "");
        mLink.setVisibility(page.link != null ? View.VISIBLE : View.GONE);
        mWinterLogo.setVisibility(page.logo ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams panel = (FrameLayout.LayoutParams) mPanel.getLayoutParams();
        panel.topMargin = Math.round(getResources().getDisplayMetrics().heightPixels * (page.middle ? 0.4f : 0.17f));
        mPanel.setLayoutParams(panel);
        mPanel.getBackground().mutate().setAlpha(page.middle ? 150 : 255);
        if (page.logo) mPanel.post(() -> {  // between the text and the buttons, once they are laid out
            float h = mView.getHeight(), top = mPics.areaTop(h), bottom = mPics.areaBottom(h);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mWinterLogo.getLayoutParams();
            lp.topMargin = Math.round(top);
            lp.height = Math.max(1, Math.round(bottom - top));
            mWinterLogo.setLayoutParams(lp);
        });
        mPanel.setAlpha(0f);
        // the mods' first page: the text after the discs have landed
        // (a page's own wait: the present opens first)
        long wait = index == 0 && Intro.MOD_MANAGER.equals(mId) ? IntroPictures.LAND + 300 : page.textDelay;
        mPanel.animate().alpha(1f).setStartDelay(wait).setDuration(page.textDelay > 0 ? 700 : 350).start();
        mButtons.removeAllViews();
        Button first;
        if (!page.choices.isEmpty()) {
            first = null;
            for (int i = 0; i < page.choices.size(); i++) {
                Button b = button(page.choices.get(i), i == 0);
                Runnable action = page.actions.get(i);
                b.setOnClickListener(v -> action.run());
                addButton(b);
                if (first == null) first = b;
            }
        } else {
            boolean last = index == mPages.size() - 1 && index != mTourAfter;
            if (page.back) {
                Button back = button(t("Back"), false);
                back.setOnClickListener(v -> back());
                addButton(back);
            }
            if (!last) {
                Button skip = button(t("Skip"), false);
                skip.setOnClickListener(v -> skip());
                addButton(skip);
            }
            first = button(page.next != null ? page.next : t(last ? "Got it" : "Next"), true);
            first.setOnClickListener(v -> {
                if (mIndex == mTourAfter) startTour();
                else show(mIndex + 1);
            });
            addButton(first);
        }
        first.requestFocus();
        mView.invalidate();
        // easily missed among the moving pictures: after a few seconds the orange
        // button (Next, Got it, a choice's first) lights up, now and then
        mButtons.removeCallbacks(mPulse);
        mMain = first;
        mButtons.postDelayed(mPulse, 3000);
    }

    private static final int MAIN = 0xFFFFA41C, MAIN_LIT = 0xFFFFE45C;

    // the main button grows a little and lights up, and settles again
    private void pulse() {
        Button b = mMain;
        if (b == null || !b.isAttachedToWindow()) return;
        android.graphics.drawable.GradientDrawable bg = (android.graphics.drawable.GradientDrawable) b.getBackground();
        android.animation.ValueAnimator glow = android.animation.ValueAnimator.ofArgb(MAIN, MAIN_LIT, MAIN);
        glow.setDuration(700);
        glow.addUpdateListener(a -> bg.setColor((int) a.getAnimatedValue()));
        glow.start();
        b.animate().scaleX(1.12f).scaleY(1.12f).setDuration(300).withEndAction(() ->
            b.animate().scaleX(1f).scaleY(1f).setDuration(400).start()).start();
        mButtons.postDelayed(mPulse, 4000);
    }

    // Back: to the choice before this page, else the page before
    private void back() {
        String before = getIntent().getStringExtra(EXTRA_BEFORE);
        if (mIndex == 0 && before != null) {  // the first page: the intro before this one
            startActivity(new android.content.Intent(this, IntroActivity.class).putExtra(EXTRA_ID, before));
            finish();
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            return;
        }
        if (mTourAfter >= 0 && mIndex == mTourAfter + 1) {  // the page after the steps: their last again
            startTour(mTourSteps.length - 1);
            return;
        }
        for (int i = mIndex - 1; i >= 0; i--)
            if (!mPages.get(i).choices.isEmpty()) { show(i); return; }
        if (mIndex > 0) show(mIndex - 1);  // no choice before it: the page before
    }

    // Skip: to the choice when there is one still to make, else done
    private void skip() {
        for (int i = mIndex + 1; i < mPages.size(); i++)
            if (!mPages.get(i).choices.isEmpty()) { show(i); return; }
        if (mIndex >= 0 && !mPages.get(mIndex).choices.isEmpty()) return;  // the choice itself: choose
        finishIntro();
    }

    // the steps on the real screens; they come back here when skipped or done
    private void startTour() { startTour(0); }

    private void startTour(int step) {
        if (mTouring) return;
        mTouring = true;
        if (mTourSteps == Tour.MODS) Mods.tourStart(this);
        startActivityForResult(Tour.intent(this, mTourSteps, step), REQUEST_TOUR);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    @Override
    protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST_TOUR) return;
        if (mTourSteps == Tour.MODS) Mods.tourEnd(this);
        mTouring = false;
        if (result == Tour.RESULT_BACK) {  // Back on its first step: the page before the steps
            if (mIndex != mTourAfter) show(mTourAfter);
            return;
        }
        if (result == Tour.RESULT_DONE) {  // Next on its last: the page after it
            show(mTourAfter + 1);
            return;
        }
        finishIntro();
    }

    // done: faded out, to the next intro (it fades itself in) or to the launcher
    private void finishIntro() {
        Intro.done(this, mId);
        String next = Intro.pending(this);
        View root = findViewById(android.R.id.content);
        if (mView == null || root == null) {
            if (next != null) startActivity(new android.content.Intent(this, IntroActivity.class).putExtra(EXTRA_ID, next).putExtra(EXTRA_BEFORE, mId));
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        mButtons.setEnabled(false);
        root.animate().alpha(0f).setDuration(450).withEndAction(() -> {
            if (next != null) {
                startActivity(new android.content.Intent(this, IntroActivity.class).putExtra(EXTRA_ID, next).putExtra(EXTRA_BEFORE, mId));
                finish();
                overridePendingTransition(0, 0);
            } else {
                LauncherActivity.sFadeIn = true;  // the main menu fades in after the last intro
                finish();
                overridePendingTransition(0, 0);
            }
        }).start();
    }
}
