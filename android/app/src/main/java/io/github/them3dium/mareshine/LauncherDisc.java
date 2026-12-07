package io.github.them3dium.mareshine;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

import static io.github.them3dium.mareshine.L.t;

// The disc on the main menu (LauncherActivity): which image is played and
// what the menu says about it, taking in an image the player picks, and the
// checks an image passes before the game may load it.
//
//   look()   finds the disc (DiscFinder) and writes its state: the line at the
//            bottom right, the details in the message panel, the game button
//   pick()   the player picks an image in another app; its start is read
//            first (DiscCheck), then it is copied to iso/GMSE01.iso in the
//            data folder (UriCopy) and replaces the disc used before
//   play()   the header must fit; a plain 1:1 image is hashed once, and for a
//            hash that differs each game file is compared with the good dump.
//            Once the player may go on, the host is told (Host.discAccepted)
//
// Copying and checking take a while: the message panel shows a line and a bar
// meanwhile (the "wait line"), and the menu's buttons wait.
final class LauncherDisc {
    interface Host {
        /** The data folder cannot be used: the message panel stays in sight. */
        boolean dataFolderProblem();
        /** Something long started (true) or ended (false): the rest of the menu waits. */
        void discBusy(boolean busy);
        /** The disc passed what play() asks of it, or the player goes on anyway. */
        void discAccepted();
    }

    /** The request code of the image picker (see onActivityResult). */
    static final int REQUEST_IMAGE = 1001;

    private static final int COLOR_GOOD = 0xFFBFD98A, COLOR_WARN = 0xFFFFC531, COLOR_BAD = 0xFFF08A7A;

    private final Activity mActivity;
    private final Host mHost;
    private final TextView mState, mEdition, mDetails, mWaitText;
    private final ProgressBar mWaitBar;
    private final View mPanel;
    private final Button mGameButton;

    private File mDisc;                     // the image that plays, null without one
    private boolean mCopyRunning;           // a picked image is being copied over it
    private volatile boolean mStopCheck;    // the player tapped the wait line

    LauncherDisc(Activity activity, Host host) {
        mActivity = activity;
        mHost = host;
        mState = activity.findViewById(R.id.discState);
        mEdition = activity.findViewById(R.id.discEdition);
        mDetails = activity.findViewById(R.id.discDetails);
        mWaitText = activity.findViewById(R.id.waitText);
        mWaitBar = activity.findViewById(R.id.waitBar);
        mPanel = activity.findViewById(R.id.messagePanel);
        mGameButton = activity.findViewById(R.id.btnGame);
    }

    /** The image that plays; null when none was found. */
    File file() {
        return mDisc;
    }

    /** An image is there and its header fits the game. */
    boolean usable() {
        return mDisc != null && DiscCheck.checkHeader(mDisc).ok;
    }

    // ------------------------------------------------------------ its state

    /** Looks for the disc again and writes what the menu says about it. */
    void look() {
        if (mCopyRunning) return;  // the copy has its own texts, and the image is about to change
        mDisc = DiscFinder.find(mActivity);
        if (mDisc == null) {
            state(t("⚠  No disc."), COLOR_WARN);
            mEdition.setText(t("Super Mario Sunshine • USA (GMSE01)"));
            mDetails.setText(t("No disc image of Super Mario Sunshine (USA, GMSE01) was found.\n\nOpen SETTINGS → GAME → Disc image to pick it on this device; it is copied into iso/ in your data folder."));
            showPanel(true);
            mGameButton.setVisibility(View.GONE);
            return;
        }
        DiscCheck.Result header = DiscCheck.checkHeader(mDisc);
        String hash = DiscCheck.cachedSha1(mActivity, mDisc);
        String hashLine = "";
        boolean nothingToTell = false;  // then the message panel stays out of the picture
        long[] cut = header.ok ? DiscCheck.cutOff(mDisc) : null;
        if (!header.ok) {
            state(t("✕  Disc will not work."), COLOR_BAD);
        } else if (cut != null) {
            state(t("⚠  Disc image is cut off."), COLOR_WARN);
            hashLine = "\n\n" + t("The disc's files reach to %.2f GB, but this file ends at %.2f GB. It was probably not copied "
                + "or downloaded completely, and the game hangs or crashes where the rest is missing. Copy or dump it again.",
                cut[0] / 1e9, cut[1] / 1e9);
        } else if (hash == null) {
            state(t("✓  Disc ready."), COLOR_GOOD);
            hashLine = "\n" + (header.plainIso ? t("Hash: not checked yet (checked once when you press PLAY)")
                                               : t("Hash: cannot be compared for this format (only plain 1:1 ISO dumps)"));
            nothingToTell = !header.plainIso;
        } else if (hash.equals(DiscCheck.REDUMP_SHA1)) {
            state(t("✓  Disc ready (verified)."), COLOR_GOOD);
            hashLine = "\n" + t("Hash: ✓ matches the Redump dump (SHA-1 %s…)", hash.substring(0, 12));
            nothingToTell = true;
        } else {
            state(t("⚠  Disc hash does not match."), COLOR_WARN);
            hashLine = "\n" + t("Hash: ⚠ %s… differs from the Redump dump (modified or bad dump)", hash.substring(0, 12));
        }
        mEdition.setText(header.ok ? "GameCube • USA (GMSE01)" : "");
        showPanel(!nothingToTell || mHost.dataFolderProblem());
        mDetails.setText(t("File: %s (%.2f GB)\nPath: %s\n%s%s",
            mDisc.getName(), mDisc.length() / (double) (1L << 30), mDisc.getAbsolutePath(), header.summary, hashLine));
        mGameButton.setVisibility(View.VISIBLE);
        mGameButton.setEnabled(header.ok);
    }

    private void state(String text, int color) {
        mState.setText(text);
        mState.setTextColor(color);
    }

    /** The message panel shows when asked to, and always while the wait line does. */
    void showPanel(boolean wanted) {
        mPanel.setVisibility(wanted || mWaitText.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
    }

    // -------------------------------------------------------- the wait line

    // The line and the bar under the messages. A tap on the line runs onTap.
    private void waitStart(String text, Runnable onTap) {
        mPanel.setVisibility(View.VISIBLE);
        mWaitText.setText(text);
        mWaitText.setOnClickListener(onTap == null ? null : v -> onTap.run());
        mWaitText.setVisibility(View.VISIBLE);
        mWaitBar.setIndeterminate(false);
        mWaitBar.setProgress(0);
        mWaitBar.setVisibility(View.VISIBLE);
        mGameButton.setEnabled(false);
        mHost.discBusy(true);
    }

    // percent below 0: how far it is cannot be told
    private void waitShow(int percent, String text) {
        mWaitBar.setIndeterminate(percent < 0);
        if (percent >= 0) mWaitBar.setProgress(percent);
        mWaitText.setText(text);
    }

    // the game button comes back with look(), and only for a disc that works
    private void waitEnd() {
        mWaitText.setOnClickListener(null);
        mWaitText.setVisibility(View.GONE);
        mWaitBar.setVisibility(View.GONE);
        mHost.discBusy(false);
    }

    // Progress comes far more often than the screen needs it: due() lets one
    // report through per interval. Used from the working thread only.
    private static final class Pace {
        private final long mEveryMs;
        private long mLast;

        Pace(long everyMs) { mEveryMs = everyMs; }

        boolean due() {
            long now = SystemClock.uptimeMillis();
            if (mLast != 0 && now - mLast < mEveryMs) return false;
            mLast = now;
            return true;
        }
    }

    private void onUi(Runnable r) {
        mActivity.runOnUiThread(r);
    }

    private void message(String title, String text) {
        new DlDialog(mActivity).setTitle(title).setMessage(text).setPositiveButton(t("OK"), null).show();
    }

    // ----------------------------------------------------- picking an image

    /** Opens the picker for a disc image. */
    void pick() {
        Pickers.openFile(mActivity, REQUEST_IMAGE);
    }

    /** The picker's answer; false when the result is not the picker's. */
    boolean onActivityResult(int request, int result, Intent data) {
        if (request != REQUEST_IMAGE) return false;
        Uri image = result == Activity.RESULT_OK && data != null ? data.getData() : null;
        if (image != null) examine(image);
        return true;
    }

    // iso/ in the data folder is the first place DiscFinder looks, so the copy
    // is the disc that plays even when another image already lies there.
    private File copyTarget() {
        return new File(DataDir.romDir(mActivity), "GMSE01.iso");
    }

    // The picked file's start is read before anything is copied: an image the
    // game cannot use (RVZ/WIA/GCZ, another game or region) is refused here,
    // and so is one there is no room for.
    private void examine(Uri image) {
        mWaitText.setText(t("Checking the selected file..."));
        mWaitText.setVisibility(View.VISIBLE);
        mPanel.setVisibility(View.VISIBLE);
        new Thread(() -> {
            long bytes = UriCopy.size(mActivity.getContentResolver(), image);
            DiscCheck.Result header = null;
            try (InputStream in = mActivity.getContentResolver().openInputStream(image)) {
                if (in != null) header = DiscCheck.checkStream(in, bytes);
            } catch (Exception e) {
                header = null;
            }
            File folder = copyTarget().getParentFile();
            folder.mkdirs();
            // the image used so far goes only after the copy, so both need room
            long room = folder.getUsableSpace();
            DiscCheck.Result found = header;
            onUi(() -> {
                mWaitText.setVisibility(View.GONE);
                if (found == null) {
                    Notice.show(mActivity, t("Could not open the selected file."), true);
                } else if (!found.ok) {
                    message(t("❌ This file will not work"), found.summary + "\n\n" + t("Nothing was copied."));
                } else if (bytes > 0 && room < bytes + (64L << 20)) {
                    message(t("❌ Not enough storage"),
                        t("Copying the ISO needs %.2f GB, but only %.2f GB are free in\n%s\n\n"
                            + "Free up space or choose a data folder on another drive. Nothing was copied.",
                            bytes / 1e9, room / 1e9, folder.getAbsolutePath()));
                } else {
                    copy(image);
                }
            });
        }, "disc-examine").start();
    }

    // The picked image becomes iso/GMSE01.iso; the menu waits meanwhile.
    private void copy(Uri image) {
        mCopyRunning = true;
        File usedBefore = mDisc;
        state(t("⏳  Copying disc…"), COLOR_WARN);
        showPanel(true);
        mDetails.setText(t("The selected file passed the header check and is being copied."));
        waitStart(t("Copying ISO... %.1f MB copied", 0.0), null);
        new Thread(() -> {
            long all = UriCopy.size(mActivity.getContentResolver(), image);
            double mb = 1 << 20;
            Pace pace = new Pace(100);
            String failure = null;
            try {
                File target = copyTarget();
                target.getParentFile().mkdirs();
                UriCopy.copy(mActivity.getContentResolver(), image, target, copied -> {
                    if (!pace.due()) return;
                    onUi(() -> {
                        if (all <= 0) {
                            waitShow(-1, t("Copying ISO... %.1f MB copied", copied / mb));
                            return;
                        }
                        int percent = (int) (copied * 100 / all);
                        waitShow(percent, t("Copying ISO... %d%% (%.1f MB / %.1f MB)", percent, copied / mb, all / mb));
                    });
                });
                dropReplaced(usedBefore, target, DataDir.get(mActivity));
            } catch (Exception e) {
                failure = e.getMessage();
            }
            String problem = failure;
            onUi(() -> {
                mCopyRunning = false;
                waitEnd();
                if (problem == null) Notice.show(mActivity, t("ISO copied successfully."), false);
                look();
                if (problem != null)
                    message(t("Error copying the ISO"), t("An error occurred while copying the file: %s", problem));
            });
        }, "disc-copy").start();
    }

    // After a copy: the image used before is the one the player replaced when
    // it lies in the data folder (iso/ or the folder itself) and is not the
    // copy. A European disc stays (it may be there for language packs), and
    // so does anything outside the data folder.
    private static void dropReplaced(File usedBefore, File copy, File dataFolder) {
        if (usedBefore == null || !usedBefore.isFile() || usedBefore.equals(copy)) return;
        File where = usedBefore.getParentFile();
        if (where == null) return;
        boolean ours = where.equals(copy.getParentFile()) || where.equals(dataFolder);
        if (ours && !DiscFinder.isEuropean(usedBefore)) usedBefore.delete();
    }

    // ------------------------------------------------------------- playing

    /** PLAY: the checks first, then Host.discAccepted. */
    void play() {
        if (mDisc == null || !mDisc.exists()) {
            noDisc();
            return;
        }
        DiscCheck.Result header = DiscCheck.checkHeader(mDisc);
        if (!header.ok) {
            message(t("❌ This ISO will not work"), header.summary);
            return;
        }
        String hash = DiscCheck.cachedSha1(mActivity, mDisc);
        // only a plain image has a hash to compare; one that matched before plays at once
        if (!header.plainIso || DiscCheck.REDUMP_SHA1.equals(hash)) mHost.discAccepted();
        else if (hash == null) hashDisc(true);
        else differs(hash);
    }

    /** "Please select a valid ISO first." */
    void noDisc() {
        Notice.show(mActivity, t("Please select a valid ISO first."), false);
    }

    private interface Work<T> {
        T run(DiscCheck.Progress progress) throws IOException;  // null: stopped by the player
    }

    private interface Text {
        String at(int percent);
    }

    private interface Then<T> {
        void with(T result);
    }

    // A long check of the image on a thread of its own, with the wait line; a
    // tap on the line stops it. `then` runs with the result on the main
    // thread, unless the check failed or was stopped.
    private <T> void longCheck(String thread, Text text, Work<T> work, Then<T> then) {
        mStopCheck = false;
        waitStart(text.at(0), () -> mStopCheck = true);
        new Thread(() -> {
            Pace pace = new Pace(150);
            T result = null;
            String failure = null;
            try {
                result = work.run(new DiscCheck.Progress() {
                    @Override public void onProgress(long done, long total) {
                        if (!pace.due()) return;
                        int percent = (int) (done * 100 / Math.max(1, total));
                        onUi(() -> waitShow(percent, text.at(percent)));
                    }
                    @Override public boolean cancelled() { return mStopCheck; }
                });
            } catch (IOException e) {
                failure = e.getMessage();
            }
            T found = result;
            String problem = failure;
            onUi(() -> {
                waitEnd();
                if (problem != null || found == null) {
                    look();
                    if (problem != null) message(t("Error reading the ISO"), problem);
                    return;
                }
                then.with(found);
            });
        }, thread).start();
    }

    /** Hashes the image (Settings → GAME → Verify, and once before the first game). */
    void hashDisc(boolean thenPlay) {
        File disc = mDisc;
        if (disc == null) return;
        longCheck("disc-hash", percent -> t("Checking ISO hash... %d%% (tap to cancel)", percent),
            progress -> DiscCheck.sha1(disc, progress),
            hash -> {
                DiscCheck.cacheSha1(mActivity, disc, hash);
                look();
                if (!hash.equals(DiscCheck.REDUMP_SHA1)) {
                    differs(hash);
                    return;
                }
                Notice.show(mActivity, t("✅ ISO verified: matches the Redump dump."), true);
                if (thenPlay) mHost.discAccepted();
            });
    }

    // A hash that differs: each game file is compared with the good dump
    // first (once; the result is kept). Broken files (a bad dump or a damaged
    // copy) get the strong warning, since the game would most likely crash;
    // files changed on purpose (a mod) get the mild one.
    private void differs(String hash) {
        String kept = mDisc == null ? "" : DiscCheck.cachedBroken(mActivity, mDisc);
        if (kept == null) {
            compareFiles(hash);
        } else if (!kept.isEmpty()) {
            damaged(Arrays.asList(kept.split("\n")));
        } else {
            new DlDialog(mActivity)
                .setTitle(t("⚠️ ISO hash does not match"))
                .setMessage(t("The header says GMSE01 revision 0, but the file differs from the known good dump.\n\n"
                    + "Yours:    %s\nExpected: %s"
                    + "\n\nIt may be modified (a mod or patch) or a bad dump. The game may crash or misbehave.",
                    hash, DiscCheck.REDUMP_SHA1))
                .setPositiveButton(t("Play anyway"), (d, w) -> mHost.discAccepted())
                .setNegativeButton(t("Cancel"), null)
                .show();
        }
    }

    private void compareFiles(String hash) {
        File disc = mDisc;
        if (disc == null) return;
        longCheck("disc-files", percent -> t("Checking the game files... %d%% (tap to cancel)", percent),
            progress -> DiscCheck.brokenFiles(mActivity, disc, progress),
            broken -> {
                look();
                DiscCheck.cacheBroken(mActivity, disc, broken);
                differs(hash);
            });
    }

    // Broken files: a clear warning, the list one tap away; whether to play
    // anyway stays with the player.
    private void damaged(List<String> files) {
        new DlDialog(mActivity)
            .setTitle(t("❌ This ISO is damaged"))
            .setMessage(t("Some of the game's files in this disc image are broken (%d). The game will most likely crash or not start.\n\n"
                + "This happens when a disc was dumped badly, the file was damaged while copying, or an unknown or modified ISO file is used. "
                + "Dump your disc again or copy the file again, then pick the new one under Settings → GAME → Disc image.",
                files.size()))
            .setNegativeButton(t("Cancel"), null)
            .setNeutralButton(t("Show broken files"), (d, w) -> damagedList(files))
            .setPositiveButton(t("Play anyway"), (d, w) -> mHost.discAccepted())
            .show();
    }

    private void damagedList(List<String> files) {
        final int most = 20;
        StringBuilder text = new StringBuilder();
        for (String name : files.subList(0, Math.min(most, files.size()))) text.append("• ").append(name).append('\n');
        if (files.size() > most) text.append(t("…and %d more", files.size() - most)).append('\n');
        new DlDialog(mActivity)
            .setTitle(t("Broken files"))
            .setMessage(text.toString().trim())
            .setNegativeButton(t("Back"), (d, w) -> damaged(files))
            .setPositiveButton(t("Play anyway"), (d, w) -> mHost.discAccepted())
            .show();
    }
}
