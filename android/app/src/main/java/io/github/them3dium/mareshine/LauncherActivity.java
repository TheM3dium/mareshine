package io.github.them3dium.mareshine;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

import static io.github.them3dium.mareshine.L.t;

// The main menu: the logo, the disc's state, PLAY (or RESUME and RESTART while
// the game runs in the background), SETTINGS and QUIT. The disc itself is
// LauncherDisc's: finding it, taking in one the player picks, and checking it
// before it plays. Once the disc is accepted the menu starts the game
// (SunshineActivity) after whatever comes first: the data folder's access, a
// sync, a mod's conversion, plugin or language.
// It also shows what waits after a start: intros, a crash or freeze from the
// last session, updates of the app and of mods, and syncing after a game.
public class LauncherActivity extends AppActivity implements LauncherDisc.Host {
    // Set by the in-game menu's "Restart game": start the game again at once.
    public static final String EXTRA_AUTOSTART = "autostart";

    private static final int REQUEST_PICK_DATA_DIR = 1002;
    private static final int REQUEST_ALL_FILES = 1003;
    private static final int REQUEST_SETTINGS = 1004;
    // Set by the in-game menu's "Quit": show this menu, do not start the game again.
    public static final String EXTRA_FROM_GAME = "from_game";

    private LauncherDisc mDisc;
    private Button btnGame, btnRestart;  // btnGame: PLAY, or RESUME while the game runs
    private Button btnSettings;
    private View panelInfo;
    private TextView tvDataDir;

    private static boolean sStartMarked;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StartLog.mark(this, "launcher opening");
        CrashLog.install(this);
        L.init(this);
        mLang = L.current(this);
        setContentView(R.layout.activity_launcher);
        L.translate(findViewById(android.R.id.content));

        mDisc = new LauncherDisc(this, this);
        btnGame = findViewById(R.id.btnGame);
        btnRestart = findViewById(R.id.btnRestart);
        btnRestart.setOnClickListener(v -> new DlDialog(this)
            .setTitle(t("Restart the game?"))
            .setMessage(t("Unsaved progress is lost. Save in the game first."))
            .setPositiveButton(t("Yes"), (d, w) -> restartGame())
            .setNegativeButton(t("No"), null)
            .show());
        btnSettings = findViewById(R.id.btnSettings);
        tvDataDir = findViewById(R.id.tvDataDir);
        panelInfo = findViewById(R.id.messagePanel);
        if (AppActivity.isTouch(this)) {
            // held close: the message panel's text a little larger, the panel wider
            ((TextView) findViewById(R.id.discDetails)).setTextSize(16);
            tvDataDir.setTextSize(14);
            ((TextView) findViewById(R.id.waitText)).setTextSize(16);
            panelInfo.getLayoutParams().width = Math.round(580 * getResources().getDisplayMetrics().density);
        }
        // The logo sits in the middle on the left; while the message panel shows
        // and would reach it (a low screen), it moves up just clear of it.
        View logo = findViewById(R.id.logoBox);
        View messages = (View) panelInfo.getParent();
        messages.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            float gap = 10 * getResources().getDisplayMetrics().density;
            float overlap = logo.getBottom() + gap - messages.getTop();
            float top = logo.getTop() - gap;  // never above the screen
            logo.setTranslationY(overlap > 0 ? -Math.min(overlap, Math.max(0, top)) : 0);
        });
        ((TextView) findViewById(R.id.tvVersion)).setText(t("Version %s", CrashLog.BuildConfigInfo.version(this))
            + "\n" + getString(R.string.build_stamp));
        findViewById(R.id.btnQuit).setOnClickListener(v -> quit());

        btnGame.setOnClickListener(v -> play());

        btnSettings.setOnClickListener(v ->
            startActivityForResult(new Intent(this, SettingsActivity.class), REQUEST_SETTINGS));

        lookAtDisc();
        // something new to show (Intro), once the settings are up to date:
        // Settings.upgrade tells an update from a new install
        // A data folder of its own the app cannot reach (after a reinstall,
        // Android's backup brings back the folder but not "All files access"):
        // asked about first, or nothing seen or set would ever be kept.
        String intro = null;
        if (isDataDirProblem()) {
            if (savedInstanceState == null) askLostDataDir();
        } else {
            DataDir.ensureLayout(this);
            if (savedInstanceState == null) {
                Intro.newStart(this);
                intro = showPendingIntro();
            }
        }
        // the winter event's question, once a season; not behind an intro (the
        // winter update's intro asks it itself, and after another one the
        // next start does)
        boolean askWinter = savedInstanceState == null && intro == null && !isDataDirProblem() && Winter.needsAsking(this);
        if (askWinter) askWinter();
        boolean restarting = getIntent() != null && getIntent().getBooleanExtra(EXTRA_AUTOSTART, false);
        handleAutostart(getIntent());
        // "Start game automatically" (Settings → GAME): straight into the game
        // when a working disc is set, except when coming back from it.
        boolean fromGame = getIntent() != null && getIntent().getBooleanExtra(EXTRA_FROM_GAME, false);
        if (fromGame) syncAfterGame();
        if (savedInstanceState == null && !fromGame
                && getSharedPreferences("sunshine", MODE_PRIVATE).getBoolean(SettingsActivity.PREF_AUTOSTART, false)
                && mDisc.usable() && !restarting && intro == null && !askWinter && !isDataDirProblem()) {
            later(this::play, 0);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_FROM_GAME, false)) syncAfterGame();
        handleAutostart(intent);
    }

    private void handleAutostart(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_AUTOSTART, false)) return;
        intent.removeExtra(EXTRA_AUTOSTART);
        CrashLog.takeLastSessionProblem(this); // a restart is not a crash
        // the old game process needs a moment to go away
        later(() -> {
            lookAtDisc();
            play();
        }, 600);
    }

    // on the main thread, once the menu is on screen
    private void later(Runnable r, long afterMs) {
        getWindow().getDecorView().postDelayed(r, afterMs);
    }


    private boolean isDataDirProblem() {
        if (!DataDir.isCustom(this)) return false;
        if (!hasAllFilesAccess()) return true;
        File dir = DataDir.get(this);
        return !(dir.isDirectory() || dir.mkdirs()) || !dir.canWrite();
    }

    // the next intro, if any, started; its id
    private String showPendingIntro() {
        String intro = Intro.pending(this);
        if (intro != null) {
            startActivity(new Intent(this, IntroActivity.class).putExtra(IntroActivity.EXTRA_ID, intro));
            overridePendingTransition(0, 0);  // the intro fades itself in
        }
        return intro;
    }

    private boolean mAllFilesForLostDir;

    // The data folder the player picked cannot be opened: access back, or the app's own folder.
    private void askLostDataDir() {
        boolean access = hasAllFilesAccess();
        new DlDialog(this)
            .setTitle(t("Data folder not reachable"))
            .setMessage(t("Your saves and settings are kept in:\n%s\n\nMareshine cannot open this folder. After a "
                + "reinstall Android brings the folder back, but not \"All files access\". Allow it again to keep "
                + "playing with what is there, or use the app's own folder and start fresh (the old folder stays as it is).",
                DataDir.get(this).getAbsolutePath()))
            .setCancelable(false)
            .setPositiveButton(access ? t("Try again") : t("Allow access"), (d, w) -> {
                if (access) {
                    if (isDataDirProblem()) askLostDataDir();
                    else dataDirFixed();
                    return;
                }
                mAllFilesForLostDir = true;
                requestAllFilesAccess();
            })
            .setNeutralButton(t("Use app folder"), (d, w) -> {
                DataDir.reset(this);
                dataDirFixed();
            })
            .show();
    }

    private void dataDirFixed() {
        DataDir.ensureLayout(this);
        refreshDataDirUi();
        lookAtDisc();
        showPendingIntro();
    }

    private String mLang;

    // the background shader compile (ShaderService): its progress at the bottom left
    private final BroadcastReceiver mShaderProgress = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int done = i.getIntExtra(ShaderService.EXTRA_DONE, 0), total = i.getIntExtra(ShaderService.EXTRA_TOTAL, 0);
            View panel = findViewById(R.id.panelShaders);
            if (total <= 0 || done >= total) { panel.setVisibility(View.GONE); return; }
            ((TextView) findViewById(R.id.tvShaders)).setText(t("Compiling shaders: %d of %d", done, total));
            panel.setVisibility(View.VISIBLE);
        }
    };

    // The "new update" box, once per start of the app: its bar runs down for
    // 10 s, then it fades out; focusing or touching it keeps it.
    private static boolean sBadgeShown;
    private android.animation.ObjectAnimator mBadgeTimer;

    private void showUpdateBadge(Updates.Release r) {
        if (sBadgeShown) return;
        sBadgeShown = true;
        View badge = findViewById(R.id.updateBadge);
        ((TextView) findViewById(R.id.updateBadgeText)).setText("⬆  " + t("New update: version %s", Updates.version(r)));
        ProgressBar bar = findViewById(R.id.updateBadgeBar);
        badge.setAlpha(1f);
        badge.setVisibility(View.VISIBLE);
        Runnable keep = () -> { if (mBadgeTimer != null) mBadgeTimer.cancel(); bar.setVisibility(View.GONE); };
        badge.setOnFocusChangeListener((v, has) -> { if (has) keep.run(); });
        badge.setOnClickListener(v -> {
            keep.run();
            Updates.ask(this, r, () -> badge.setVisibility(View.GONE));
        });
        mBadgeTimer = android.animation.ObjectAnimator.ofInt(bar, "progress", 1000, 0);
        mBadgeTimer.setDuration(10000);
        mBadgeTimer.setInterpolator(new android.view.animation.LinearInterpolator());
        mBadgeTimer.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (!cancelled) badge.animate().alpha(0f).setDuration(400).withEndAction(() -> badge.setVisibility(View.GONE));
            }
        });
        mBadgeTimer.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mAutoFoldHandler.removeCallbacks(mAutoFold);
        mAutoFoldArmed = false;
        try { unregisterReceiver(mShaderProgress); } catch (IllegalArgumentException ignored) {}
    }

    // set by the last intro as it ends: the main menu fades in instead of jumping in
    static boolean sFadeIn;

    @Override
    protected void onResume() {
        super.onResume();
        if (sFadeIn) {  // back from the last intro, which faded out
            sFadeIn = false;
            // the winter switches are out once more, to be seen (they fold away by themselves)
            if (Winter.on(io.github.them3dium.mareshine.Settings.read(this))) Winter.set(this, Winter.FOLDED, false);
            View root = findViewById(android.R.id.content);
            if (root != null) {
                root.setAlpha(0f);
                root.animate().alpha(1f).setDuration(800).start();
            }
        }
        final boolean firstStart = !sStartMarked;  // the process's first launcher: StartLog
        sStartMarked = true;
        if (firstStart) StartLog.mark(this, "launcher resuming");
        L.init(this);
        if (!L.current(this).equals(mLang)) { recreate(); return; } // the app language changed
        IntentFilter progress = new IntentFilter(ShaderService.ACTION_PROGRESS);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(mShaderProgress, progress, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(mShaderProgress, progress);
        ShaderService.start(this);
        Updates.autoCheck(this, this::showUpdateBadge);
        modUpdates();
        if (firstStart) StartLog.mark(this, "launcher: services and update check started");
        lookAtDisc();
        gameButtons();
        showWinter();
        WinterFrame.fetchIfNeeded(this);  // after a start offline: try again
        WinterMusic.fetchIfNeeded(this);
        if (firstStart) {
            StartLog.mark(this, "launcher: disc looked at");
            getWindow().getDecorView().post(() -> StartLog.mark(this, "launcher shown"));
        }
        View first = btnGame.getVisibility() == View.VISIBLE && btnGame.isEnabled() ? btnGame : btnSettings;
        if (getCurrentFocus() == null || getCurrentFocus().getVisibility() != View.VISIBLE) first.requestFocus();
        String problem = CrashLog.isEnabled(this) ? CrashLog.takeLastSessionProblem(this) : null;
        if (problem != null) {
            new DlDialog(this)
                .setTitle(t("⚠️ The game closed unexpectedly"))
                .setMessage(problem)
                .setPositiveButton(t("OK"), (d, w) -> {
                    ReportSend.offerAfterProblem(this);
                    AngleOffer.afterProblem(this);
                })
                .show();
        } else {
            // a freeze leaves no problem above: AnrLog reads it in the background
            AnrLog.whenCollected(() -> {
                if (isFinishing() || isDestroyed()) return;
                ReportSend.offerAfterProblem(this);
                AngleOffer.afterProblem(this);
                if (!DeviceInfo.onLauncher(this)) PerformanceOffer.offer(this);
            });
        }
    }

    private void refreshDataDirUi() {
        File dir = DataDir.get(this);
        String state = DataDir.isCustom(this) ? "" : t(" (default)");
        String warn = "";
        if (DataDir.isCustom(this) && !hasAllFilesAccess()) {
            warn = "\n⚠️ " + t("\"All files access\" permission missing");
        } else if (!dir.canWrite()) {
            warn = "\n⚠️ " + t("Folder is not writable");
        }
        tvDataDir.setText(t("Data folder") + state + ": " + dir.getAbsolutePath() + warn);
    }

    private boolean hasAllFilesAccess() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager();
    }

    private void requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:" + getPackageName()));
            startActivityForResult(i, REQUEST_ALL_FILES);
        } catch (Exception e) {
            startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), REQUEST_ALL_FILES);
        }
    }

    private void showDataDirDialog() {
        new DlDialog(this)
            .setTitle(t("📁 Data folder"))
            .setMessage(t("Current:\n%s\n\nCreated automatically in the chosen folder:\n"
                + "• saves/  (save games)\n"
                + "• textures/  (texture packs, Dolphin format)\n"
                + "• iso/  (optional: GMSE01.iso)\n"
                + "• logs/  (game log and crash reports)\n"
                + "• settings.txt\n\n"
                + "Existing settings and saves are copied over; nothing is overwritten.", DataDir.get(this).getAbsolutePath()))
            .setPositiveButton(t("Choose folder"), (d, w) -> {
                if (!hasAllFilesAccess()) {
                    new DlDialog(this)
                        .setTitle(t("All files access"))
                        .setMessage(t("The game needs \"All files access\" to read and write textures and saves in the chosen folder. "
                            + "Please enable it on the next screen and come back."))
                        .setPositiveButton(t("OK"), (d2, w2) -> requestAllFilesAccess())
                        .setNegativeButton(t("Cancel"), null)
                        .show();
                } else {
                    openDataDirPicker();
                }
            })
            .setNeutralButton(t("Use default"), (d, w) -> {
                File old = DataDir.get(this);
                DataDir.reset(this);
                DataDir.ensureLayout(this);
                DataDir.migrate(old, DataDir.get(this));
                refreshDataDirUi();
                lookAtDisc();
            })
            .setNegativeButton(t("Cancel"), null)
            .show();
    }

    private void openDataDirPicker() {
        Pickers.start(this, new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQUEST_PICK_DATA_DIR);
    }

    private void applyDataDir(Uri treeUri) {
        File dir = DataDir.fromTreeUri(treeUri);
        if (dir == null) {
            Toast.makeText(this, t("This folder is not supported"), Toast.LENGTH_LONG).show();
            return;
        }
        File old = DataDir.get(this);
        DataDir.set(this, dir);
        // the folders, the readme and the copied saves off the main thread: on
        // slow storage they took over 3 s and froze the launcher (report 9ee13fbf)
        new Thread(() -> {
            boolean ok = DataDir.ensureLayout(this);
            if (ok) DataDir.migrate(old, dir);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!ok) {
                    DataDir.set(this, old);
                    new DlDialog(this)
                        .setTitle(t("Error"))
                        .setMessage(t("Cannot write to this folder:\n%s\n\nCheck \"All files access\" or choose another folder.",
                            dir.getAbsolutePath()))
                        .setPositiveButton(t("OK"), null)
                        .show();
                    return;
                }
                Toast.makeText(this, t("Data folder:\n%s", dir.getAbsolutePath()), Toast.LENGTH_LONG).show();
                refreshDataDirUi();
                lookAtDisc();
            });
        }, "DataDir").start();
    }

    // the data folder's line and the disc's state, both as they are now
    private void lookAtDisc() {
        refreshDataDirUi();
        mDisc.look();
    }

    @Override public boolean dataFolderProblem() { return isDataDirProblem(); }

    // SETTINGS waits while a disc is copied or checked (LauncherDisc)
    @Override public void discBusy(boolean busy) { btnSettings.setEnabled(!busy); }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (mDisc.onActivityResult(requestCode, resultCode, data)) return;
        if (requestCode == REQUEST_SETTINGS) {
            String action = data != null ? data.getStringExtra(SettingsActivity.EXTRA_ACTION) : null;
            if (SettingsActivity.ACTION_PICK_ISO.equals(action)) mDisc.pick();
            else if (SettingsActivity.ACTION_VERIFY_ISO.equals(action)) mDisc.hashDisc(false);
            else if (SettingsActivity.ACTION_DATA_DIR.equals(action)) showDataDirDialog();
            return;
        }
        if (requestCode == REQUEST_ALL_FILES && mAllFilesForLostDir) {
            mAllFilesForLostDir = false;
            if (isDataDirProblem()) askLostDataDir();
            else dataDirFixed();
            return;
        }
        if (requestCode == REQUEST_ALL_FILES && mAllFilesForPlayOnly) {
            mAllFilesForPlayOnly = false;
            lookAtDisc();
            return;
        }
        if (requestCode == REQUEST_ALL_FILES) {
            if (hasAllFilesAccess()) {
                openDataDirPicker();
            } else {
                Toast.makeText(this, t("Without \"All files access\" the default folder is kept"), Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (requestCode == REQUEST_PICK_DATA_DIR && resultCode == RESULT_OK && data != null) {
            applyDataDir(data.getData());
            return;
        }
    }

    // PLAY: the disc's checks first (LauncherDisc.play), then discAccepted
    private void play() {
        mModPluginTried = false;
        mDisc.play();
    }

    // The disc may be played: the data folder is looked at next.
    @Override
    public void discAccepted() {
        File disc = mDisc.file();
        if (disc != null && disc.exists()) {
            // A chosen data folder needs "All files access" (it may have been
            // revoked in the Android settings since): without it saves would
            // silently fail.
            if (DataDir.isCustom(this) && (!hasAllFilesAccess() || !DataDir.ensureLayout(this))) {
                new DlDialog(this)
                    .setTitle(t("⚠️ Data folder not writable"))
                    .setMessage(t("The game cannot write to your data folder:\n%s"
                        + "\n\nSave games would be lost. Allow \"All files access\" again, or choose another data folder.",
                        DataDir.get(this).getAbsolutePath()))
                    .setPositiveButton(t("Allow access"), (d, w) -> requestAllFilesAccessOnly())
                    .setNeutralButton(t("Play anyway"), (d, w) -> launchSunshine())
                    .setNegativeButton(t("Cancel"), null)
                    .show();
                return;
            }
            launchSunshine();
        } else {
            mDisc.noDisc();
        }
    }


    private boolean mAllFilesForPlayOnly;

    private void requestAllFilesAccessOnly() {
        mAllFilesForPlayOnly = true;
        requestAllFilesAccess();
    }

    // with a sync file set (Settings → OTHER → SYNC): synced first, so the
    // game starts with the newest saves of all devices
    private boolean mSyncBeforeStart;

    private void launchSunshine() {
        // the game still running in the background: back into it, without a
        // sync (it would change the saves under the running game)
        if (gameRunning()) {
            if (GameMenuActivity.restartPending(this))
                Toast.makeText(this, t("Some changes take effect after RESTART."), Toast.LENGTH_LONG).show();
            startSunshineNow();
            return;
        }
        if (Sync.configured(this) && !mSyncBeforeStart) {
            mSyncBeforeStart = true;
            Toast.makeText(this, t("Syncing…"), Toast.LENGTH_SHORT).show();
            Sync.run(this, (msg, changed) -> {
                if (changed && msg != null) Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                launchSunshine();
                mSyncBeforeStart = false;
            });
            return;
        }
        startSunshineNow();
    }

    // The game kept in the background (quick menu → MAIN MENU): PLAY says
    // RESUME, and RESTART starts it afresh.
    private void gameButtons() {
        boolean bg = gameRunning();
        btnGame.setText(t(bg ? "RESUME" : "PLAY"));
        btnRestart.setVisibility(bg && btnGame.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
    }

    // the game's process ends; unsaved progress is lost, saved games are written already
    private void endGame(String why) {
        android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        java.util.List<android.app.ActivityManager.RunningAppProcessInfo> ps = am == null ? null : am.getRunningAppProcesses();
        if (ps == null) return;
        // its task too: else Android brings it back, and the game with it
        for (android.app.ActivityManager.AppTask task : am.getAppTasks()) {
            android.content.ComponentName c = task.getTaskInfo().baseActivity;
            if (c != null && c.getClassName().endsWith(".SunshineActivity")) task.finishAndRemoveTask();
        }
        for (android.app.ActivityManager.RunningAppProcessInfo p : ps) {
            if (p.processName == null || !p.processName.endsWith(":game")) continue;
            try (java.io.FileWriter w = new java.io.FileWriter(new java.io.File(CrashLog.dir(this), "game.log"), true)) {
                w.write("[log] " + why + "\n");
            } catch (java.io.IOException ignored) {}
            CrashLog.clearGameStarted(this);
            android.os.Process.killProcess(p.pid);
        }
    }

    private void restartGame() {
        endGame("game restarted from the main menu");
        btnRestart.setVisibility(View.GONE);
        btnGame.setText(t("PLAY"));
        later(this::play, 600);  // the old process needs a moment to go away
    }

    // QUIT: the game too, if it still runs; what it saved goes to the sync file first
    private void quit() {
        ShaderService.stop(this);
        boolean wasRunning = gameRunning();
        endGame("game quit from the main menu");
        if (wasRunning && Sync.configured(this)) {
            Toast.makeText(this, t("Syncing…"), Toast.LENGTH_SHORT).show();
            later(() -> Sync.run(this, (msg, changed) -> finishAffinity()), 600);
            return;
        }
        finishAffinity();
    }

    private boolean gameRunning() {
        android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        java.util.List<android.app.ActivityManager.RunningAppProcessInfo> ps = am == null ? null : am.getRunningAppProcesses();
        if (ps != null) for (android.app.ActivityManager.RunningAppProcessInfo p : ps)
            if (p.processName != null && p.processName.endsWith(":game")) return true;
        return false;
    }

    // back from the game: what it saved goes to the sync file
    private void syncAfterGame() {
        if (!Sync.configured(this)) return;
        later(() -> { if (!gameRunning()) Sync.run(this, (msg, changed) -> {
            if (changed && msg != null) Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        }); }, 1500); // the game's process needs a moment to go away
    }

    private boolean mModLanguageReady, mModConverting, mModPluginTried;

    private void startSunshineNow() {
        final File disc = mDisc.file();
        // a mod's own game in a pack's language: which pack files fit, worked
        // out once (ModLanguage), and a word that not all of it is translated
        Mods.Mod mod = disc != null && !gameRunning() ? Mods.activeGame(this) : null;
        // a mod installed as a whole image that the app keeps as files now (ModGame): once, before it plays
        if (!mModConverting && ModGame.toConvert(mod)) {
            final File us = disc;
            final Mods.Mod m = mod;
            android.app.Dialog dlg = choice(t("Making %s smaller", m.name), t("Only the files it changes are kept, "
                + "and its disc image goes: about 1 GB less. Once, a minute or two."), new String[0], new Runnable[0]);
            dlg.setCancelable(false);
            new Thread(() -> {
                long[] last = {0};
                boolean ok = ModGame.convert(this, m, us, (done, total) -> {
                    long now = System.currentTimeMillis();
                    if (now - last[0] > 300) {
                        last[0] = now;
                        runOnUiThread(() -> choiceProgress(dlg, t("Keeping the files %s changes…", m.name)
                            + String.format(Locale.ROOT, " %d%%", done * 100 / Math.max(1, total)), (float) done / total));
                    }
                    return true;
                });
                runOnUiThread(() -> {
                    if (dlg.isShowing()) dlg.dismiss();
                    // not done (no room, say): it plays from its image as before
                    if (!ok) mModConverting = true;
                    startSunshineNow();
                    mModConverting = false;
                });
            }, "ModGame").start();
            return;
        }
        // its code, when it is a plugin the app knows and the one in its folder is
        // missing or another (ModPlugin): fetched first, quietly; without it
        // (offline, say) the mod plays without its code, and the next start tries again
        // (once for each PLAY: play() clears it)
        if (!mModPluginTried && ModPlugin.needsFetch(this, mod)) {
            mModPluginTried = true;
            final Mods.Mod m = mod;
            new Thread(() -> {
                ModPlugin.fetch(this, m.id, m.dir);
                runOnUiThread(this::startSunshineNow);
            }, "ModPlugin").start();
            return;
        }
        // still not there (offline, say): its game needs its code, so not without it
        if (mModPluginTried && ModPlugin.needsFetch(this, mod)) {
            new DlDialog(this)
                .setTitle(t("%s needs one more file", mod.name))
                .setMessage(t("%s needs a small file that is downloaded once (under 1 MB). Connect to the internet, "
                    + "then press PLAY again.", mod.name))
                .setPositiveButton(t("OK"), null)
                .show();
            return;
        }
        String code = ModLanguage.code(this, mod);
        if (code != null && !mModLanguageReady) {
            final File us = disc;
            if (!ModLanguage.ready(this, mod, code, us))
                Toast.makeText(this, t("Preparing the language for %s…", mod.name), Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                File skip = ModLanguage.prepare(this, mod, code, us);
                runOnUiThread(() -> {
                    int pct = skip != null ? ModLanguage.percent(skip) : -1;
                    if (pct >= 0 && pct < 100)
                        Toast.makeText(this, t("%1$s: %2$d%% translated. Texts the mod changed stay in English.",
                            mod.name, pct), Toast.LENGTH_LONG).show();
                    mModLanguageReady = true;
                    startSunshineNow();
                    mModLanguageReady = false;
                });
            }, "ModLanguage").start();
            return;
        }
        if (disc != null && disc.exists()) {
            DataDir.ensureLayout(this);
            CrashLog.markGameStarted(this);
            // the shader compile goes on during the game (SunshineActivity shows it)
            findViewById(R.id.panelShaders).setVisibility(View.GONE);
            Winter.gameStarting();
            startActivity(new Intent(this, SunshineActivity.class)
                .putExtra(SunshineActivity.EXTRA_DISC, disc.getAbsolutePath()));
        } else {
            mDisc.noDisc();
        }
    }

    // --- the winter event (Winter.java) ------------------------------------

    // The winter logo and the switches under it while the event is on;
    // the normal logo and no switches otherwise.
    private void showWinter() {
        java.util.Map<String, String> s = io.github.them3dium.mareshine.Settings.read(this);
        boolean on = Winter.on(s);
        ((WinterLogoView) findViewById(R.id.ivLogo)).setWinter(on, Winter.lights(s));
        findViewById(R.id.winterSwitches).setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) { autoFoldLater(false); return; }
        // some flakes stay on the winter logo's snow for a while
        if (snow() != null) {
            if (sWinterLogo == null)
                sWinterLogo = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.mareshine_logo_winter);
            snow().setLanding(findViewById(R.id.ivLogo), sWinterLogo);
        }
        android.widget.ImageView music = findViewById(R.id.winterMusic), snow = findViewById(R.id.winterSnow);
        int level = Winter.musicLevel(s);
        boolean snowOn = Winter.snow(s);
        music.setImageResource(level == 0 ? R.drawable.winter_sound_off
            : level <= 33 ? R.drawable.winter_sound_1 : level <= 66 ? R.drawable.winter_sound_2 : R.drawable.winter_sound_3);
        snow.setImageResource(snowOn ? R.drawable.winter_snow : R.drawable.winter_snow_off);
        music.setContentDescription(t("Christmas music") + ": " + (level == 0 ? t("Off") : level + "%"));
        snow.setContentDescription(t("Snow") + ": " + t(snowOn ? "On" : "Off"));
        // full, muted, then up again in three steps (Winter.MUSIC_STEPS)
        music.setOnClickListener(v -> {
            if (level == 0) Winter.unmute(this);  // like play: on again, not still paused
            else Winter.setMusicLevel(this, Winter.nextMusicLevel(level));
            updateWinter();
            showWinter();
        });
        snow.setOnClickListener(v -> switchWinter(Winter.SNOW, !snowOn));
        android.widget.ImageView lights = findViewById(R.id.winterLights);
        boolean lightsOn = Winter.lights(s);
        lights.setImageResource(lightsOn ? R.drawable.winter_lights : R.drawable.winter_lights_off);
        lights.setContentDescription(t("Lights") + ": " + t(lightsOn ? "On" : "Off"));
        lights.setOnClickListener(v -> switchWinter(Winter.LIGHTS, !lightsOn));
        // the player: previous / play-pause / next and the timeline. Muted counts
        // as paused: play then turns the music up again, to the first step.
        View prev = findViewById(R.id.winterPrev), next = findViewById(R.id.winterNext);
        android.widget.ImageView play = findViewById(R.id.winterPlay);
        View timeline = findViewById(R.id.winterTimeline);
        boolean paused = Winter.userPaused() || level == 0;
        play.setImageResource(paused ? R.drawable.winter_play : R.drawable.winter_pause);
        prev.setContentDescription(t("Previous song"));
        next.setContentDescription(t("Next song"));
        play.setContentDescription(t(paused ? "Play" : "Pause"));
        timeline.setContentDescription(t("Song position"));
        prev.setOnClickListener(v -> { Winter.previousTrack(this); showWinter(); });
        next.setOnClickListener(v -> { Winter.nextTrack(this); showWinter(); });
        play.setOnClickListener(v -> {
            if (level == 0) Winter.unmute(this);
            else Winter.togglePause(this);
            showWinter();
        });
        timeline.invalidate();
        // the arrow under the timeline folds the switches and the timeline away (up), and out again
        android.widget.ImageView fold = findViewById(R.id.winterFold);
        boolean folded = "1".equals(s.get(Winter.FOLDED));
        android.view.ViewGroup row = findViewById(R.id.winterRow);
        // folding in or out glides (the logo and the buttons under it move along)
        if ((row.getVisibility() == View.GONE) != folded) {
            android.transition.AutoTransition glide = new android.transition.AutoTransition();
            glide.setDuration(450);
            glide.setInterpolator(new android.view.animation.DecelerateInterpolator());
            android.transition.TransitionManager.beginDelayedTransition(
                (android.view.ViewGroup) findViewById(android.R.id.content), glide);
        }
        row.setVisibility(folded ? View.GONE : View.VISIBLE);
        timeline.setVisibility(folded ? View.GONE : View.VISIBLE);
        fold.setImageResource(folded ? R.drawable.winter_expand : R.drawable.winter_collapse);
        fold.setContentDescription(t(folded ? "Show the winter switches" : "Hide the winter switches"));
        fold.setOnClickListener(v -> {
            Winter.set(this, Winter.FOLDED, !folded);
            showWinter();
            fold.requestFocus();
        });
        // folded, the arrow pulses softly so it is found again
        if (folded && mFoldPulse == null) {
            mFoldPulse = android.animation.ObjectAnimator.ofFloat(fold, View.ALPHA, 1f, 0.35f);
            mFoldPulse.setDuration(1400);
            mFoldPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            mFoldPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            mFoldPulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            mFoldPulse.start();
        } else if (!folded && mFoldPulse != null) {
            mFoldPulse.cancel();
            mFoldPulse = null;
            fold.setAlpha(1f);
        }
        autoFoldLater(!folded);
    }

    private android.animation.ObjectAnimator mFoldPulse;

    /** How long the winter switches stay out while nothing is touched or pressed (ms). */
    private static final long AUTO_FOLD_MS = 10000;
    private final android.os.Handler mAutoFoldHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean mAutoFoldArmed;
    // the switches fold away by themselves, gently, once they are left alone
    private final Runnable mAutoFold = () -> {
        mAutoFoldArmed = false;
        if (isFinishing() || !Winter.on(io.github.them3dium.mareshine.Settings.read(this))) return;
        Winter.set(this, Winter.FOLDED, true);
        showWinter();
    };

    /** (Re)starts the wait before the switches fold away, or stops it. */
    private void autoFoldLater(boolean out) {
        mAutoFoldHandler.removeCallbacks(mAutoFold);
        mAutoFoldArmed = out;
        if (out) mAutoFoldHandler.postDelayed(mAutoFold, AUTO_FOLD_MS);
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        // any touch or key press: the switches stay out a while longer
        if (mAutoFoldArmed) autoFoldLater(true);
    }

    private static android.graphics.Bitmap sWinterLogo;

    private void switchWinter(String key, boolean on) {
        Winter.set(this, key, on);
        updateWinter();
        showWinter();
    }

    private void askWinter() {
        new DlDialog(this)
            .setTitle(t("❄️ Winter in Mareshine"))
            .setMessage(t("Until 6 January it can snow in the menus, with Christmas music and a winter logo. "
                + "Turn it on?\n\nMusic and snow each have a switch under the logo, and all of it can be "
                + "turned off in Settings → OTHER."))
            .setPositiveButton(t("Turn on"), (d, w) -> {
                Winter.answer(this, true);
                updateWinter();
                fetchWinterMusic(this::showWinter);
            })
            .setNegativeButton(t("No, thanks"), (d, w) -> Winter.answer(this, false))
            .setCancelable(false)
            .show();
    }

    // Once a day (Settings → MODS → Look for updates automatically): mods with
    // updates are offered; nothing is said when there are none or it is offline.
    private void modUpdates() {
        java.util.Map<String, String> st = io.github.them3dium.mareshine.Settings.read(this);
        if (!Mods.MENU || "0".equals(st.getOrDefault(ModsActivity.AUTO_UPDATES_KEY, "1"))) return;
        java.io.File stamp = new java.io.File(getFilesDir(), "mod_updates_checked");
        if (System.currentTimeMillis() - stamp.lastModified() < 24L * 3600_000) return;
        if (Mods.list(this).isEmpty()) return;
        new Thread(() -> {
            java.util.List<ModUpdates.Update> found;
            try {
                found = ModUpdates.check(this, null);
                stamp.createNewFile();
                stamp.setLastModified(System.currentTimeMillis());
            } catch (Exception e) {
                return;
            }
            if (found.isEmpty()) return;
            int n = found.size();
            runOnUiThread(() -> {
                if (isFinishing()) return;
                new DlDialog(this)
                    .setTitle(t("Mod updates"))
                    .setMessage(t(n == 1 ? "There is an update for your mods." : "There are %d updates for your mods.", n))
                    .setPositiveButton(t("Show"), (d, w) -> startActivity(new Intent(this, ModsActivity.class)
                        .putExtra(ModsActivity.EXTRA_UPDATES, true)))
                    .setNegativeButton(t("Later"), null)
                    .show();
            });
        }, "mod-updates-daily").start();
    }
}
