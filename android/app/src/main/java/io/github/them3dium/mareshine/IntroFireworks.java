package io.github.them3dium.mareshine;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.them3dium.mareshine.TouchDraw.Elem;

import static io.github.them3dium.mareshine.L.t;

// The new year's greeting in the intros (IntroActivity): the fireworks, their
// sounds and the speaker button that turns the sounds on or off.
final class IntroFireworks {
    final IntroActivity a;
    final IntroPictures pics;

    IntroFireworks(IntroActivity a, IntroPictures pics) {
        this.a = a;
        this.pics = pics;
    }

    // the sounds from the start, for those who have the event's music on
    void start(boolean on) {
        mFxOn = on;
        if (on) fireworkSounds();
    }

    View soundButton() {
        mSound = new SoundButton();
        return mSound;
    }

    void release() {
        if (mFx != null) { mFx.release(); mFx = null; }
    }

    // The speaker in the corner of the new year's greeting: the rockets' sounds
    // (and the event's music, for those who have it) on or off. Nobody who
    // turned the music down is made to hear the fireworks.
    View mSound;
    boolean mFxOn, mQuiet;

    void toggleSound() {
        mFxOn = !mFxOn;
        if (mFxOn && mFx == null) fireworkSounds();
        if (a.mMusic && mQuiet == mFxOn) {  // the music with it
            mQuiet = !mFxOn;
            if (mQuiet) Winter.screenHidden();
            else Winter.screenShown(a);
        }
        mSound.setContentDescription(t("Fireworks sound") + ": " + t(mFxOn ? "On" : "Off"));
        mSound.invalidate();
    }

    final class SoundButton extends View {
        final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path mCone = new android.graphics.Path();

        SoundButton() {
            super(a);
            setFocusable(true);
            setClickable(true);
            setContentDescription(t("Fireworks sound") + ": " + t(mFxOn ? "On" : "Off"));
            setOnClickListener(v -> toggleSound());
        }

        @Override
        protected void onFocusChanged(boolean gain, int direction, android.graphics.Rect previous) {
            super.onFocusChanged(gain, direction, previous);
            invalidate();
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f, cx = w / 2f, cy = h / 2f;
            mP.setStyle(Paint.Style.FILL);
            mP.setColor(isPressed() ? 0xCC1D4673 : 0xAA102A44);
            c.drawCircle(cx, cy, r - pics.dp(2), mP);
            mP.setStyle(Paint.Style.STROKE);
            mP.setStrokeWidth(pics.dp(2));
            mP.setColor(isFocused() ? 0xFFFFF3C4 : 0x66F4F8FF);
            c.drawCircle(cx, cy, r - pics.dp(2), mP);
            // the speaker: its box and cone, left of the middle
            int ink = mFxOn ? 0xFFF4F8FF : 0xFF9AAAC0;
            float u = r * 0.2f, x = cx - u * 1.9f;
            mCone.rewind();
            mCone.moveTo(x, cy - u * 0.75f);
            mCone.lineTo(x + u, cy - u * 0.75f);
            mCone.lineTo(x + u * 2.1f, cy - u * 1.8f);
            mCone.lineTo(x + u * 2.1f, cy + u * 1.8f);
            mCone.lineTo(x + u, cy + u * 0.75f);
            mCone.lineTo(x, cy + u * 0.75f);
            mCone.close();
            mP.setStyle(Paint.Style.FILL);
            mP.setColor(ink);
            c.drawPath(mCone, mP);
            mP.setStyle(Paint.Style.STROKE);
            mP.setStrokeCap(Paint.Cap.ROUND);
            mP.setStrokeWidth(pics.dp(2.2f));
            float sx = x + u * 2.7f;
            if (mFxOn) {  // two waves
                for (int i = 1; i <= 2; i++) {
                    float a = u * (0.75f + i * 0.75f);
                    c.drawArc(sx - a - u * 0.4f, cy - a, sx + a - u * 0.4f, cy + a, -42, 84, false, mP);
                }
            } else {      // a cross
                float a = u * 0.75f, mx = sx + u * 0.75f;
                c.drawLine(mx - a, cy - a, mx + a, cy + a, mP);
                c.drawLine(mx - a, cy + a, mx + a, cy - a, mP);
            }
            mP.setStrokeCap(Paint.Cap.BUTT);
        }
    }

    // The rockets' two sounds: a whoosh for the start (res/raw/firework_start,
    // "Cartoon Rocket Whoosh" by Universfield, from Pixabay, shortened and
    // softened) and a soft pop with a crackle for the burst, made here.
    android.media.SoundPool mFx;
    int mFxStart, mFxPop;
    volatile boolean mFxReady;
    final int[] mFxCycle = new int[ROCKETS];
    final boolean[] mFxPopped = new boolean[ROCKETS];
    boolean mFxSeen;

    void fireworkSounds() {
        mFx = new android.media.SoundPool.Builder().setMaxStreams(6)
            .setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_GAME)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .build();
        final android.media.SoundPool pool = mFx;
        final int[] loaded = {0};
        pool.setOnLoadCompleteListener((sp, id, status) -> { if (status == 0 && ++loaded[0] == 2) mFxReady = true; });
        new Thread(() -> {
            try {
                java.io.File pop = new java.io.File(a.getCacheDir(), "firework-pop.wav");
                wav(pop, pop());
                mFxStart = pool.load(a, R.raw.firework_start, 1);
                mFxPop = pool.load(pop.getAbsolutePath(), 1);
            } catch (Exception ignored) {}  // then the fireworks are silent
        }, "FireworkSounds").start();
    }

    static final int FX_RATE = 22050;

    static short[] pop() {
        int n = FX_RATE * 90 / 100;
        short[] out = new short[n];
        java.util.Random r = new java.util.Random(11);
        double low = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) FX_RATE;
            // the burst: a dull thump under noise that dies away fast
            low += (r.nextDouble() * 2 - 1 - low) * (0.05 + 0.5 * Math.exp(-t * 18));
            double v = low * Math.exp(-t * 9) * 0.9 + Math.sin(2 * Math.PI * 85 * t) * Math.exp(-t * 16) * 0.5;
            // then the crackle: single ticks, fewer and softer
            if (t > 0.12 && r.nextDouble() < 0.012 * Math.exp(-(t - 0.12) * 3)) v += (r.nextDouble() * 2 - 1) * 0.35 * Math.exp(-(t - 0.12) * 4);
            out[i] = (short) (32767 * Math.max(-1, Math.min(1, v)));
        }
        return out;
    }

    static void wav(java.io.File f, short[] pcm) throws java.io.IOException {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + pcm.length * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes("US-ASCII")).putInt(36 + pcm.length * 2).put("WAVEfmt ".getBytes("US-ASCII"))
            .putInt(16).putShort((short) 1).putShort((short) 1).putInt(FX_RATE).putInt(FX_RATE * 2)
            .putShort((short) 2).putShort((short) 16).put("data".getBytes("US-ASCII")).putInt(pcm.length * 2);
        for (short v : pcm) b.putShort(v);
        try (java.io.OutputStream o = new java.io.FileOutputStream(f)) {
            o.write(b.array());
        }
    }

    // a rocket's sound: softer and at a slightly different pitch each time (the
    // whoosh only ever lower), left or right as it is on the screen
    void fx(int id, float x, int seed, float volume, float lowest, float highest) {
        if (!mFxOn || !mFxReady || mFx == null) return;
        float pan = Math.max(0f, Math.min(1f, x)), v = volume * (0.7f + 0.3f * ((seed >>> 5 & 255) / 255f));
        mFx.play(id, v * (1 - pan * 0.6f), v * (0.4f + pan * 0.6f), 1, 0, lowest + (highest - lowest) * ((seed >>> 9 & 255) / 255f));
    }

    static final int ROCKETS = 7;
    static final int[] FIREWORKS = {0xFFFFC531, 0xFFFF3D8B, 0xFF2FB8C9, 0xFF46E06A, 0xFFFF7A1C, 0xFFB98CFF, 0xFFF4F8FF};

    // rockets going up and bursting all over the night sky, the year below
    void drawFireworks(Canvas c, Paint p, float w, float h, long ms, String year) {
        c.drawColor(0xFF050D1C);
        final int rockets = ROCKETS;
        final float period = 2800f;
        for (int k = 0; k < rockets; k++) {
            float at = ms + k * period / rockets + (k % 2) * 310;
            int n = (int) (at / period);
            float t = (at % period) / period;
            int seed = (k * 73856093) ^ (n * 19349663);
            float x = w * (0.1f + 0.8f * (((seed >>> 3) & 1023) / 1023f));
            float y = h * (0.1f + 0.36f * (((seed >>> 13) & 1023) / 1023f));  // the upper half, above the text
            int color = FIREWORKS[((seed >>> 23) & 0x7FFFFFFF) % FIREWORKS.length];
            float size = pics.dp(70) + pics.dp(60) * (((seed >>> 7) & 255) / 255f);
            // its sounds: when it starts and when it bursts (not for those already up on the first frame)
            if (mFxSeen && n != mFxCycle[k]) {
                mFxPopped[k] = false;
                fx(mFxStart, x / w, seed, 0.176f, 0.7f, 1f);
            }
            if (mFxSeen && t >= 0.22f && !mFxPopped[k] && n == mFxCycle[k]) fx(mFxPop, x / w, seed, 0.119f, 0.85f, 1.15f);
            if (t >= 0.22f || !mFxSeen) mFxPopped[k] = t >= 0.22f;
            mFxCycle[k] = n;
            p.setStyle(Paint.Style.FILL);
            if (t < 0.22f) {
                // the rocket, on its way up
                float u = t / 0.22f, e = 1 - (1 - u) * (1 - u), ry = h + (y - h) * e;
                p.setColor(0xFFF3B0 | (200 << 24));
                c.drawCircle(x, ry, pics.dp(2.2f), p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(pics.dp(1.6f));
                p.setColor(0xFFF3B0 | (90 << 24));
                c.drawLine(x, ry, x, ry + pics.dp(26) * (1 - u * 0.6f), p);
                p.setStyle(Paint.Style.FILL);
                continue;
            }
            float u = (t - 0.22f) / 0.78f;
            float out = 1 - (1 - u) * (1 - u) * (1 - u), fall = pics.dp(46) * u * u;
            int alpha = Math.round(255 * (float) Math.pow(1 - u, 0.7));
            if (alpha <= 2) continue;
            // the flash of the burst
            if (u < 0.12f) {
                p.setColor(0xFFFFFF | (Math.round(150 * (1 - u / 0.12f)) << 24));
                c.drawCircle(x, y, size * 0.35f * (u / 0.12f + 0.3f), p);
            }
            for (int i = 0; i < 40; i++) {
                double a = i * (2 * Math.PI / 40) + (seed & 63) * 0.05;
                float d = size * out * (i % 2 == 0 ? 1f : 0.62f);
                float px = x + (float) Math.cos(a) * d, py = y + (float) Math.sin(a) * d + fall;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(pics.dp(1.3f));
                p.setColor(color & 0x00FFFFFF | ((alpha / 2) << 24));
                c.drawLine(x + (float) Math.cos(a) * d * 0.8f, y + (float) Math.sin(a) * d * 0.8f + fall, px, py, p);
                p.setStyle(Paint.Style.FILL);
                // twinkling towards the end
                int tw = u > 0.55f && ((i + ms / 90) % 3 == 0) ? alpha / 3 : alpha;
                p.setColor(color & 0x00FFFFFF | ((tw / 5) << 24));
                c.drawCircle(px, py, pics.dp(7), p);  // its glow
                p.setColor(color & 0x00FFFFFF | (tw << 24));
                c.drawCircle(px, py, pics.dp(3), p);
            }
        }
        mFxSeen = true;
        // the year, golden, glowing a little
        float ty = pics.areaBottom(h) - pics.dp(10), size = Math.min(pics.dp(84), (pics.areaBottom(h) - pics.areaTop(h)) * 0.5f);
        float glow = 0.75f + 0.25f * (float) Math.sin(ms / 600.0);
        p.setShadowLayer(pics.dp(18) * glow, 0, 0, 0xFFFFA41C);
        pics.text(c, p, year, w / 2f, ty, size, IntroPictures.GOLD, Paint.Align.CENTER);
        p.clearShadowLayer();
    }
}
