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

// The moving pictures of the intros' pages (IntroActivity): each is drawn every
// frame from the time since its page came.
final class IntroPictures {
    final IntroActivity a;
    android.graphics.Bitmap mEclipseDisc, mSunburnDisc, mTfDisc;  // the mods' discs, loaded by the pages that show them

    IntroPictures(IntroActivity a) { this.a = a; }

    // --- pictures -------------------------------------------------------------

    float dp(float v) { return v * a.getResources().getDisplayMetrics().density; }

    // The GameCube buttons (and the top row) as the game places them, faded in by fade; bright:
    // all but that one dimmed (the caller draws it). With the slider (the
    // default) there is no R+ button; chosen without it, R+ is in R's place
    // and R above it (touch.cpp)
    void drawLayout(Canvas c, Paint p, List<Elem> elems, float w, float h, float fade, String bright) {
        TouchDraw.background(c, p, w, h);
        boolean separate = "0".equals(a.mSlider);
        Elem r = null, rp = null;
        for (Elem e : elems) {
            if (e.name.equals("R")) r = e;
            if (e.name.equals("RPLUS")) rp = e;
        }
        for (Elem e : elems) {
            if (e.name.equals("RPLUS") && !separate) continue;
            if (bright != null && e.name.equals(bright)) continue;
            Elem at = separate && e == r ? rp : separate && e == rp ? r : e;
            int a = Math.round(225 * fade * (bright != null ? 0.35f : 1f));
            // the top row (START, MENU, ...) as discs, as in the game
            if (!TouchDraw.drawGc(c, p, e, at.x * w, at.y * h, e.r * h, a, dp(6)))
                TouchDraw.drawClassic(c, p, e, at.x * w, at.y * h, e.r * h, a, dp(6), dp(1));
        }
    }

    // The buttons as they are (their style, places, sizes; hidden ones left out)
    void drawOwn(Canvas c, Paint p, List<Elem> own, boolean gc, boolean slider, float w, float h, float fade) {
        TouchDraw.background(c, p, w, h);
        int a = Math.round(225 * fade);
        for (Elem e : own) {
            if (!e.shown || (slider && e.name.equals("RPLUS"))) continue;
            if (!gc || !TouchDraw.drawGc(c, p, e, e.x * w, e.y * h, e.r * h, a, dp(6)))
                TouchDraw.drawClassic(c, p, e, e.x * w, e.y * h, e.r * h, a, dp(6), dp(1));
        }
    }

    // The editor's toolbar folding up to its label and opening again, a finger
    // tapping its arrow
    void drawFold(Canvas c, Paint p, List<Elem> elems, boolean gc, float w, float h, long ms) {
        TouchDraw.background(c, p, w, h);
        for (Elem e : elems) {
            if (e.name.equals("RPLUS") || (!gc && !e.shown)) continue;
            if (!gc || !TouchDraw.drawGc(c, p, e, e.x * w, e.y * h, e.r * h, 120, dp(6)))
                TouchDraw.drawClassic(c, p, e, e.x * w, e.y * h, e.r * h, 120, dp(6), dp(1));
        }
        float cycle = 4400, t = ms % (long) cycle / cycle;
        // 0 open; tap at .2; folds .25 to .35; tap at .62; opens .67 to .77
        float k = t < 0.25f ? 0 : t < 0.35f ? (t - 0.25f) / 0.1f : t < 0.67f ? 1 : t < 0.77f ? 1 - (t - 0.67f) / 0.1f : 0;
        k = k * k * (3 - 2 * k);  // eased
        boolean folded = t >= 0.3f && t < 0.72f;
        float x0 = w * 0.17f, y0 = h * 0.40f, fullW = w * 0.66f, smallW = dp(150);
        float pw = fullW + (smallW - fullW) * k, ph = dp(108) + (dp(70) - dp(108)) * k;
        android.graphics.RectF panel = new android.graphics.RectF(x0, y0, x0 + pw, y0 + ph);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF00E2440);
        c.drawRoundRect(panel, dp(12), dp(12), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2));
        p.setColor(0xFF2FB8C9);
        c.drawRoundRect(panel, dp(12), dp(12), p);
        c.save();
        c.clipRect(panel);
        // the label and its arrow
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(dp(16));
        p.setColor(0xFFFFC531);
        c.drawText("✥ A  100%", x0 + dp(16), y0 + dp(28), p);
        android.graphics.RectF arrow = new android.graphics.RectF(x0 + dp(14), y0 + dp(38), x0 + dp(56), y0 + dp(60));
        p.setColor(0xFF143456);
        c.drawRoundRect(arrow, dp(8), dp(8), p);
        p.setColor(0xFFF4F8FF);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(dp(13));
        c.drawText(folded ? "▶" : "◀", arrow.centerX(), arrow.centerY() + dp(5), p);
        // the buttons and the opacity bar, folded away
        String[] tools = {"GCUBE", "SIZE −", "SIZE +", "HIDE", "R+ SLIDER", "RESET ALL", "CANCEL", "SAVE"};
        float bx = x0 + dp(170), bw = (fullW - dp(180)) / tools.length;
        for (int i = 0; i < tools.length; i++) {
            android.graphics.RectF b = new android.graphics.RectF(bx + i * bw + dp(3), y0 + dp(14), bx + (i + 1) * bw - dp(3), y0 + dp(46));
            p.setColor(i == tools.length - 1 ? 0xFFFFB020 : 0xFF143456);
            c.drawRoundRect(b, dp(8), dp(8), p);
            p.setColor(i == tools.length - 1 ? 0xFF0A1B30 : 0xFFF4F8FF);
            p.setTextSize(dp(11));
            c.drawText(tools[i], b.centerX(), b.centerY() + dp(4), p);
        }
        p.setColor(0xFFFFC531);
        c.drawRoundRect(new android.graphics.RectF(x0 + fullW * 0.35f, y0 + dp(70), x0 + fullW * 0.75f, y0 + dp(84)), dp(7), dp(7), p);
        c.restore();
        // the finger on the arrow
        float tap = t >= 0.12f && t < 0.3f ? (t - 0.12f) / 0.18f : t >= 0.54f && t < 0.72f ? (t - 0.54f) / 0.18f : -1;
        if (tap >= 0) {
            float a = (float) Math.sin(Math.PI * tap);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFF | (Math.round(110 * a) << 24));
            c.drawCircle(arrow.centerX(), arrow.centerY(), dp(20), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(0xFFFFFF | (Math.round(230 * a) << 24));
            c.drawCircle(arrow.centerX(), arrow.centerY(), dp(20), p);
        }
    }

    // R marked by a ring; a finger presses it and swipes down, and past the
    // slider's circle R is drawn pressed in, as R+
    void drawRSlide(Canvas c, Paint p, List<Elem> elems, float w, float h, long ms) {
        drawLayout(c, p, elems, w, h, 1f, "R");
        Elem r = null;
        for (Elem e : elems) if (e.name.equals("R")) r = e;
        if (r == null) return;
        float cx = r.x * w, cy = r.y * h, rPx = r.r * h, slide = 0.06f * h;
        float cycle = 2800, t = ms % (long) cycle / cycle;
        // the finger: comes (0 to .15), presses (.15 to .3), swipes (.3 to .55), holds, goes (.85 to 1)
        float fy = cy + (t < 0.3f ? 0 : Math.min(1f, (t - 0.3f) / 0.25f)) * slide * 1.7f;
        boolean down = t >= 0.15f && t < 0.85f, plus = down && fy - cy > slide;
        float fingerA = t < 0.15f ? t / 0.15f : t > 0.85f ? (1 - t) / 0.15f : 1;
        // the slider's circle
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2));
        p.setColor(0xCCFFFFFF);
        p.setPathEffect(new DashPathEffect(new float[] {dp(6), dp(5)}, 0));
        c.drawCircle(cx, cy, slide, p);
        p.setPathEffect(null);
        // R, pressed: lighter; past the circle pressed in, as R+
        int idx = TouchDraw.gcIndex(plus ? "TRIGGER_RPLUS" : "TRIGGER_R");
        int rgb = down ? 0xF0F2F5 : TouchDraw.gcColor("R");
        TouchDraw.drawGcShape(c, p, idx, plus ? "R+" : "R", cx, cy, 0.94f * rPx, TouchDraw.gcTilt("R"), rgb, 235,
            TouchDraw.gcLetterScale("R"));
        // the ring marking R, breathing
        float pulse = (float) (0.5 + 0.5 * Math.sin(ms / 260.0));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(3));
        p.setColor(0xFFFFC531 & 0x00FFFFFF | (Math.round(150 + 105 * pulse) << 24));
        c.drawCircle(cx, cy, rPx * 1.25f + dp(4) * pulse, p);
        // the finger
        if (fingerA > 0) {
            float fr = dp(down ? 20 : 24);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFF | (Math.round(110 * fingerA) << 24));
            c.drawCircle(cx, fy, fr, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(0xFFFFFF | (Math.round(230 * fingerA) << 24));
            c.drawCircle(cx, fy, fr, p);
        }
    }

    // --- the mod manager's first page ----------------------------------------

    static final int TEXT = 0xFFF4F8FF;

    // the room for a picture: between the text panel and the buttons
    float areaTop(float h) {
        return Math.max(h * 0.42f, (a.mPanel != null ? a.mPanel.getBottom() : 0) + dp(14));
    }

    float areaBottom(float h) {
        return (a.mButtons != null && a.mButtons.getTop() > 0 ? a.mButtons.getTop() : h * 0.88f) - dp(12);
    }

    void text(Canvas c, Paint p, String s, float x, float y, float size, int color, Paint.Align align) {
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        p.setTextAlign(align);
        p.setTextSize(size);
        p.setColor(color);
        c.drawText(s, x, y, p);
    }

    // a mod's disc picture, turned by `deg`
    void disc(Canvas c, Paint p, android.graphics.Bitmap b, float cx, float cy, float r, float deg) {
        disc(c, p, b, cx, cy, r, deg, 255);
    }

    void disc(Canvas c, Paint p, android.graphics.Bitmap b, float cx, float cy, float r, float deg, int alpha) {
        if (b == null) return;
        c.save();
        c.rotate(deg, cx, cy);
        p.setFilterBitmap(true);
        p.setAlpha(alpha);
        c.drawBitmap(b, null, new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), p);
        c.restore();
    }

    // Page 1: the two games' discs fly in from the sides, turning, and land with
    // a flash and confetti (mods are something to celebrate); then they turn
    // side by side
    static final long START = 800;          // after the page has faded in (onCreate)
    static final long LAND = START + 1100;  // when the discs are in place

    void drawDiscs(Canvas c, Paint p, float w, float h, long ms) {
        TouchDraw.background(c, p, w, h);
        float top = areaTop(h), bot = areaBottom(h) - dp(26);  // the names below the discs
        float r = Math.min((bot - top) / 2, w * 0.13f), y = (top + bot) / 2, deg = ms * 0.045f;
        float in = Math.max(0f, Math.min(1f, (ms - START) / (float) (LAND - START))), k = in <= 0 ? 0 : backOut(in);
        float spin = (1 - k) * 540;  // the extra turns while flying
        float ex = w * 0.36f - (1 - k) * w * 0.6f, sx = w * 0.64f + (1 - k) * w * 0.6f;
        // the flash: a golden ring growing from between them, and rays
        float t = (ms - LAND) / 900f;
        if (t > 0 && t < 1) {
            float cx = w / 2, rr = r * (0.6f + 2.4f * t);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(10) * (1 - t));
            p.setColor(0xFFFFC531 & 0x00FFFFFF | (Math.round(220 * (1 - t)) << 24));
            c.drawCircle(cx, y, rr, p);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(cx, y, r * 2.6f,
                0xFFFFE9A0 & 0x00FFFFFF | (Math.round(150 * (1 - t)) << 24), 0x00FFE9A0,
                android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(cx, y, r * 2.6f, p);
            p.setShader(null);
        }
        disc(c, p, mEclipseDisc, ex, y + (float) Math.sin(ms / 700.0) * dp(4), r, deg + spin, 255);
        disc(c, p, mSunburnDisc, sx, y + (float) Math.sin(ms / 700.0 + 1.6) * dp(4), r, -deg - spin, 255);
        int name = Math.round(255 * Math.max(0, Math.min(1, (ms - LAND) / 500f)));
        text(c, p, "Super Mario Eclipse", w * 0.36f, y + r + dp(22), dp(15), TEXT & 0x00FFFFFF | (name << 24), Paint.Align.CENTER);
        text(c, p, "Super Mario Sunburn", w * 0.64f, y + r + dp(22), dp(15), TEXT & 0x00FFFFFF | (name << 24), Paint.Align.CENTER);
        confetti(c, p, w / 2, y, (ms - LAND) / 1000f, h);
    }

    // overshooting a little, then settling (0 to 1)
    static float backOut(float x) {
        float s = 0.3f, u = x - 1;  // small: the discs must not meet in the middle
        return 1 + u * u * ((s + 1) * u + s);
    }

    static final int[] CONFETTI = {0xFFFFC531, 0xFFFFA41C, 0xFFFF3D8B, 0xFF2FB8C9, 0xFF46E06A, 0xFFF4F8FF};

    // pieces shot up from (x, y) `t` seconds ago, falling and turning, gone after a while
    void confetti(Canvas c, Paint p, float x, float y, float t, float h) {
        if (t < 0 || t > 3f) return;
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 130; i++) {
            double a = Math.toRadians(-90 + ((i * 137.5) % 160) - 80);  // upwards, fanned out
            float v = dp(380 + (i * 53) % 420), g = dp(900);
            float px = x + (float) Math.cos(a) * v * t * (1 + (i % 5) * 0.25f);
            float py = y + (float) Math.sin(a) * v * t + g * t * t / 2;
            if (py > h + dp(20)) continue;
            float fade = Math.max(0, Math.min(1, (3f - t) / 0.8f));
            p.setColor(CONFETTI[i % CONFETTI.length] & 0x00FFFFFF | (Math.round(255 * fade) << 24));
            c.save();
            c.rotate(t * (200 + i * 37 % 400) * (i % 2 == 0 ? 1 : -1), px, py);
            float cw = dp(5 + i % 5), chh = dp(9 + i % 6) * Math.abs((float) Math.cos(t * 6 + i));
            c.drawRect(px - cw / 2, py - chh / 2, px + cw / 2, py + chh / 2, p);
            c.restore();
        }
    }

    // Page 2: each game's disc on a card of its colours: a glow, slow rays
    // turning behind it, the disc turning and zooming a little (only the app's
    // own pictures: the games' logos are not ours to show)
    void drawPreviews(Canvas c, Paint p, float w, float h, long ms) {
        TouchDraw.background(c, p, w, h);
        float top = areaTop(h), bot = areaBottom(h) - dp(52);  // the names and "and more" below
        float ch = Math.min(bot - top, w * 0.38f * 9 / 16), cw = ch * 16 / 9, y = (top + bot) / 2;
        float gap = dp(24), fade = Math.min(1f, ms / 900f);
        int alpha = Math.round(255 * fade);
        float[] cx = {w / 2 - gap / 2 - cw / 2, w / 2 + gap / 2 + cw / 2};
        android.graphics.Bitmap[] discs = {mEclipseDisc, mSunburnDisc};
        int[][] colours = {{0xFF2A0B4A, 0xFF7A1450, 0xFFFF3D8B}, {0xFF5A1206, 0xFFC2410C, 0xFFFFB02E}};
        String[] names = {"Super Mario Eclipse", "Super Mario Sunburn"};
        for (int k = 0; k < 2; k++) {
            android.graphics.RectF r = new android.graphics.RectF(cx[k] - cw / 2, y - ch / 2, cx[k] + cw / 2, y + ch / 2);
            int[] col = colours[k];
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(r, dp(12), dp(12), android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            // the card: dark at the edge, its colour towards the middle
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom, col[0], col[1],
                android.graphics.Shader.TileMode.CLAMP));
            p.setAlpha(alpha);
            c.drawRect(r, p);
            // rays, turning slowly the other way to the disc
            float rays = (k == 0 ? -1 : 1) * ms * 0.006f, len = cw;
            p.setShader(null);
            p.setColor(col[2] & 0x00FFFFFF | (Math.round(38 * fade) << 24));
            android.graphics.Path ray = new android.graphics.Path();
            for (int i = 0; i < 12; i++) {
                double a0 = Math.toRadians(rays + i * 30), a1 = Math.toRadians(rays + i * 30 + 12);
                ray.moveTo(r.centerX(), r.centerY());
                ray.lineTo(r.centerX() + (float) Math.cos(a0) * len, r.centerY() + (float) Math.sin(a0) * len);
                ray.lineTo(r.centerX() + (float) Math.cos(a1) * len, r.centerY() + (float) Math.sin(a1) * len);
                ray.close();
            }
            c.drawPath(ray, p);
            // a glow behind the disc, breathing
            float glow = ch * (0.55f + 0.04f * (float) Math.sin(ms / 900.0 + k));
            p.setShader(new android.graphics.RadialGradient(r.centerX(), r.centerY(), glow,
                col[2] & 0x00FFFFFF | (Math.round(150 * fade) << 24), col[2] & 0x00FFFFFF,
                android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(r.centerX(), r.centerY(), glow, p);
            p.setShader(null);
            // small sparks drifting up
            for (int i = 0; i < 10; i++) {
                float sx = r.left + r.width() * ((i * 0.137f + k * 0.31f) % 1f);
                float sp = ((ms / 5200f) + i * 0.173f) % 1f;
                float sy = r.bottom - sp * r.height();
                p.setColor(0xFFFFFF | (Math.round(150 * fade * (float) Math.sin(sp * Math.PI)) << 24));
                c.drawCircle(sx, sy, dp(1.6f + (i % 3)), p);
            }
            p.setAlpha(255);
            // the disc, turning, zooming a little
            float zoom = 1f + 0.06f * (float) Math.sin(ms / 2600.0 + k * 1.7);
            disc(c, p, discs[k], r.centerX(), r.centerY(), ch * 0.36f * zoom, ms * (k == 0 ? 0.03f : -0.03f), alpha);
            c.restore();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(0xFF2FB8C9 & 0x00FFFFFF | (alpha << 24));
            c.drawRoundRect(r, dp(12), dp(12), p);
            p.setStyle(Paint.Style.FILL);
            text(c, p, names[k], cx[k], r.bottom + dp(22), dp(15), TEXT, Paint.Align.CENTER);
        }
        text(c, p, t("and more (soon)"), w / 2, y + ch / 2 + dp(48), dp(15), 0xFFFFC531, Paint.Align.CENTER);
    }

    // two triangles and a bar: the sign for skipping ahead
    void drawSkip(Canvas c, Paint p, float w, float h, long ms) {
        float s = Math.min(w, h) * 0.22f, x = w / 2f - s * 1.1f, y = h * 0.62f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFF4C430);
        for (int i = 0; i < 2; i++) {
            android.graphics.Path t = new android.graphics.Path();
            t.moveTo(x + i * s, y - s * 0.6f);
            t.lineTo(x + i * s + s, y);
            t.lineTo(x + i * s, y + s * 0.6f);
            t.close();
            c.drawPath(t, p);
        }
        c.drawRect(x + 2 * s + s * 0.1f, y - s * 0.6f, x + 2 * s + s * 0.3f, y + s * 0.6f, p);
    }

    static final int GIFT_RED = 0xFFD42A2A, GIFT_RED_LIT = 0xFFE64545, GOLD = 0xFFFFC531, GOLD_DARK = 0xFFDD9A12;

    // A red present with a golden ribbon and bow. Closed, it shakes now and
    // then; opening, the lid flies off, a golden beam rises and the mod's disc
    // comes up in it.
    void drawGift(Canvas c, Paint p, float w, float h, long ms, boolean open) {
        float top = areaTop(h), bottom = areaBottom(h), room = bottom - top;
        float bh = room * 0.56f, bw = bh * 1.2f, cx = w / 2f, by = bottom - dp(4);
        float bodyTop = by - bh * 0.74f;
        // closed: a shake every now and then; opening: a stronger one first
        float shake;
        if (open) {
            shake = ms < 450 ? (float) Math.sin(ms / 450.0 * 8 * Math.PI) * 6f * (1 - ms / 450f) : 0f;
        } else {
            float t = (ms % 2400) / 2400f;
            shake = t < 0.25f ? (float) Math.sin(t / 0.25 * 6 * Math.PI) * 5f * (1 - t / 0.25f) : 0f;
        }
        float lid = open ? Math.max(0f, Math.min(1f, (ms - 450) / 650f)) : 0f;  // the lid's way off
        float beam = open ? Math.max(0f, Math.min(1f, (ms - 500) / 700f)) : 0f;
        float rise = open ? Math.max(0f, Math.min(1f, (ms - 850) / 1100f)) : 0f;

        if (beam > 0) {
            // the beam: narrow at the box, wide at the top, breathing a little
            float spread = bw * (1.5f + 0.06f * (float) Math.sin(ms / 700.0));
            android.graphics.Path b = new android.graphics.Path();
            b.moveTo(cx - bw * 0.42f, bodyTop);
            b.lineTo(cx - spread, 0);
            b.lineTo(cx + spread, 0);
            b.lineTo(cx + bw * 0.42f, bodyTop);
            b.close();
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(0, bodyTop, 0, 0,
                0xFFD95A | (Math.round(235 * beam) << 24), 0x00FFD95A, android.graphics.Shader.TileMode.CLAMP));
            c.drawPath(b, p);
            // its bright core
            android.graphics.Path core = new android.graphics.Path();
            core.moveTo(cx - bw * 0.2f, bodyTop);
            core.lineTo(cx - spread * 0.45f, 0);
            core.lineTo(cx + spread * 0.45f, 0);
            core.lineTo(cx + bw * 0.2f, bodyTop);
            core.close();
            p.setShader(new android.graphics.LinearGradient(0, bodyTop, 0, 0,
                0xFFF6C8 | (Math.round(170 * beam) << 24), 0x00FFF6C8, android.graphics.Shader.TileMode.CLAMP));
            c.drawPath(core, p);
            p.setShader(null);
        }
        if (rise > 0 && mTfDisc != null) {
            // the disc, up out of the box, then floating and turning
            float r = Math.min(room * 0.25f, dp(64));
            float restY = top + r + dp(2), fromY = bodyTop + r * 0.2f;
            float e = backOut(rise), y = fromY + (restY - fromY) * e;
            if (rise >= 1f) y += (float) Math.sin((ms - 1950) / 800.0) * dp(4);
            float size = r * (0.35f + 0.65f * Math.min(1f, e));
            // rays behind it
            p.setColor(0xFFD34A | (Math.round(110 * rise) << 24));
            android.graphics.Path ray = new android.graphics.Path();
            for (int i = 0; i < 12; i++) {
                double a0 = Math.toRadians(ms * 0.02 + i * 30), a1 = Math.toRadians(ms * 0.02 + i * 30 + 12);
                ray.moveTo(cx, y);
                ray.lineTo(cx + (float) Math.cos(a0) * size * 2.1f, y + (float) Math.sin(a0) * size * 2.1f);
                ray.lineTo(cx + (float) Math.cos(a1) * size * 2.1f, y + (float) Math.sin(a1) * size * 2.1f);
                ray.close();
            }
            c.drawPath(ray, p);
            p.setShader(new android.graphics.RadialGradient(cx, y, size * 1.7f,
                0xFFE27A | (Math.round(220 * rise) << 24), 0x00FFE27A, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(cx, y, size * 1.7f, p);
            p.setShader(null);
            disc(c, p, mTfDisc, cx, y, size, ms * 0.03f, 255);
            // sparks going up the beam
            for (int i = 0; i < 14; i++) {
                float sp = ((ms / 2600f) + i * 0.173f) % 1f;
                float sx = cx + bw * (((i * 0.37f) % 1f) - 0.5f) * (0.8f + sp * 1.6f);
                float sy = bodyTop - sp * (bodyTop - top + dp(30));
                p.setColor(0xFFFFFF | (Math.round(200 * rise * (float) Math.sin(sp * Math.PI)) << 24));
                c.drawCircle(sx, sy, dp(1.4f + (i % 3) * 0.7f), p);
            }
        }

        c.save();
        c.rotate(shake, cx, by);
        // the box
        p.setStyle(Paint.Style.FILL);
        p.setColor(GIFT_RED);
        android.graphics.RectF body = new android.graphics.RectF(cx - bw / 2, bodyTop, cx + bw / 2, by);
        c.drawRoundRect(body, dp(5), dp(5), p);
        p.setColor(0x26000000);  // its right side in a little shade
        c.drawRect(cx + bw * 0.22f, bodyTop, cx + bw / 2, by, p);
        p.setColor(0x33000000);  // and under the lid
        c.drawRect(cx - bw / 2, bodyTop, cx + bw / 2, bodyTop + bh * 0.07f, p);
        ribbon(c, p, cx - bw * 0.085f, bodyTop, cx + bw * 0.085f, by);
        // the lid, with the bow: flying off to the upper right when it opens
        float lx = lid * lid * bw * 0.9f, ly = -(float) Math.sin(lid * Math.PI * 0.75) * bh * 1.5f;
        int alpha = Math.round(255 * (1 - Math.max(0f, (lid - 0.55f) / 0.45f)));
        if (alpha > 0) {
            int layer = alpha < 255 ? c.saveLayerAlpha(0, 0, w, h, alpha) : c.save();
            c.translate(lx, ly);
            c.rotate(lid * 70f, cx, bodyTop);
            float lt = bodyTop - bh * 0.2f, lb = bodyTop + bh * 0.05f;
            p.setColor(GIFT_RED_LIT);
            c.drawRoundRect(new android.graphics.RectF(cx - bw * 0.56f, lt, cx + bw * 0.56f, lb), dp(5), dp(5), p);
            ribbon(c, p, cx - bw * 0.085f, lt, cx + bw * 0.085f, lb);
            bow(c, p, cx, lt, bw, bh);
            c.restoreToCount(layer);
        }
        c.restore();

        if (!open) {
            // a few glints around it
            for (int i = 0; i < 6; i++) {
                float t = ((ms / 1800f) + i * 0.31f) % 1f;
                double a = 0.15 + i * (Math.PI - 0.3) / 5;
                float gx = cx + (float) Math.cos(a) * bw * 0.85f, gy = bodyTop + bh * 0.2f - (float) Math.sin(a) * bh * 0.75f;
                star(c, p, gx, gy, dp(7) * (float) Math.sin(t * Math.PI), GOLD);
            }
        }
    }

    // a golden band between two edges, lighter along its middle
    void ribbon(Canvas c, Paint p, float l, float t, float r, float b) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(GOLD);
        c.drawRect(l, t, r, b, p);
        p.setColor(0x66FFFFFF);
        c.drawRect(l + (r - l) * 0.38f, t, l + (r - l) * 0.56f, b, p);
    }

    // the bow on the lid: two loops, two ends and the knot
    void bow(Canvas c, Paint p, float cx, float y, float bw, float bh) {
        float lw = bw * 0.26f, lh = bh * 0.2f;
        for (int side = -1; side <= 1; side += 2) {
            c.save();
            c.rotate(side * -22f, cx, y);
            android.graphics.RectF loop = new android.graphics.RectF(side > 0 ? cx : cx - lw, y - lh, side > 0 ? cx + lw : cx, y);
            p.setStyle(Paint.Style.FILL);
            p.setColor(GOLD_DARK);
            c.drawOval(loop, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(bw * 0.05f);
            p.setColor(GOLD);
            c.drawOval(loop, p);
            c.restore();
            // an end, hanging down over the lid
            p.setStyle(Paint.Style.FILL);
            p.setColor(GOLD);
            android.graphics.Path end = new android.graphics.Path();
            end.moveTo(cx, y - lh * 0.2f);
            end.lineTo(cx + side * bw * 0.2f, y + bh * 0.1f);
            end.lineTo(cx + side * bw * 0.11f, y + bh * 0.13f);
            end.close();
            c.drawPath(end, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(GOLD);
        c.drawCircle(cx, y - lh * 0.3f, bw * 0.06f, p);
    }

    // a four-pointed glint
    void star(Canvas c, Paint p, float x, float y, float r, int color) {
        if (r <= 0.5f) return;
        android.graphics.Path s = new android.graphics.Path();
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            float d = i % 2 == 0 ? r : r * 0.3f;
            float px = x + (float) Math.cos(a) * d, py = y + (float) Math.sin(a) * d;
            if (i == 0) s.moveTo(px, py);
            else s.lineTo(px, py);
        }
        s.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawPath(s, p);
    }

    // a golden cup, the three mods' discs going round it
    void drawTrophy(Canvas c, Paint p, float w, float h, long ms) {
        float top = areaTop(h), bottom = areaBottom(h), room = bottom - top, cx = w / 2f;
        float ch = room * 0.72f, cw = ch * 0.62f, y0 = top + (room - ch) / 2 + (float) Math.sin(ms / 900.0) * dp(3);
        float r = Math.min(room * 0.2f, dp(50));
        android.graphics.Bitmap[] discs = {mSunburnDisc, mTfDisc, mEclipseDisc};
        // those at the back of their round first, behind the cup
        for (int i = 0; i < 3; i++) orbit(c, p, discs[i], i, cx, top + room * 0.52f, cw + r * 1.5f, room * 0.13f, r, ms, false);
        drawCup(c, p, cx, y0, cw, ch, ms);
        for (int i = 0; i < 3; i++) orbit(c, p, discs[i], i, cx, top + room * 0.52f, cw + r * 1.5f, room * 0.13f, r, ms, true);
    }

    void orbit(Canvas c, Paint p, android.graphics.Bitmap b, int i, float cx, float cy, float a, float b2,
            float r, long ms, boolean front) {
        double ang = ms * 0.0007 + i * 2 * Math.PI / 3;
        if ((Math.sin(ang) >= 0) != front) return;
        float depth = 0.85f + 0.15f * (float) Math.sin(ang);  // a little smaller at the back
        disc(c, p, b, cx + (float) Math.cos(ang) * a, cy + (float) Math.sin(ang) * b2, r * depth, ms * 0.03f, 255);
    }

    void drawCup(Canvas c, Paint p, float cx, float y0, float cw, float ch, long ms) {
        // the handles
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(cw * 0.1f);
        p.setColor(GOLD_DARK);
        c.drawOval(new android.graphics.RectF(cx - cw * 0.78f, y0 + ch * 0.06f, cx - cw * 0.2f, y0 + ch * 0.42f), p);
        c.drawOval(new android.graphics.RectF(cx + cw * 0.2f, y0 + ch * 0.06f, cx + cw * 0.78f, y0 + ch * 0.42f), p);
        // the bowl, the stem and the foot
        p.setStyle(Paint.Style.FILL);
        p.setColor(GOLD);
        android.graphics.Path bowl = new android.graphics.Path();
        bowl.moveTo(cx - cw * 0.5f, y0);
        bowl.lineTo(cx + cw * 0.5f, y0);
        bowl.cubicTo(cx + cw * 0.5f, y0 + ch * 0.5f, cx + cw * 0.18f, y0 + ch * 0.6f, cx, y0 + ch * 0.6f);
        bowl.cubicTo(cx - cw * 0.18f, y0 + ch * 0.6f, cx - cw * 0.5f, y0 + ch * 0.5f, cx - cw * 0.5f, y0);
        bowl.close();
        c.drawPath(bowl, p);
        c.drawRect(cx - cw * 0.07f, y0 + ch * 0.58f, cx + cw * 0.07f, y0 + ch * 0.82f, p);
        p.setColor(GOLD_DARK);
        c.drawRoundRect(new android.graphics.RectF(cx - cw * 0.36f, y0 + ch * 0.82f, cx + cw * 0.36f, y0 + ch), dp(4), dp(4), p);
        p.setColor(0x55FFFFFF);
        c.drawRect(cx - cw * 0.34f, y0 + ch * 0.06f, cx - cw * 0.22f, y0 + ch * 0.36f, p);
        // a glint on its rim, now and then
        float t = (ms % 2600) / 2600f;
        star(c, p, cx + cw * 0.34f, y0 + ch * 0.08f, dp(11) * (t < 0.4f ? (float) Math.sin(t / 0.4 * Math.PI) : 0f), 0xFFFFFFFF);
    }

    // a touch stick, held: its knob going from a small push to the rim and round
    void drawStick(Canvas c, Paint p, float w, float h, long ms) {
        float top = areaTop(h), bottom = areaBottom(h), cx = w / 2f, cy = (top + bottom) / 2;
        float r = Math.min((bottom - top) * 0.42f, dp(92));
        float loop = (ms % 5200) / 5200f;
        // how far out: a little, then more and more, then back
        float out = loop < 0.25f ? 0.18f : loop < 0.7f ? 0.18f + 0.82f * ((loop - 0.25f) / 0.45f) : 1f - 0.82f * ((loop - 0.7f) / 0.3f);
        double a = ms / 620.0;
        float kx = cx + (float) Math.cos(a) * r * 0.62f * out, ky = cy + (float) Math.sin(a) * r * 0.62f * out;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xCC0A1420);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(4));
        p.setColor(0xFFD6DCE4);
        c.drawCircle(cx, cy, r, p);
        // the speed it gives, as an arc round it: from a walk to a run
        p.setStrokeWidth(dp(5));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(out > 0.85f ? 0xFF46E06A : 0xFFFFC531);
        c.drawArc(new android.graphics.RectF(cx - r - dp(12), cy - r - dp(12), cx + r + dp(12), cy + r + dp(12)),
            -90, 360 * out, false, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFC9CFD6);
        c.drawCircle(kx, ky, r * 0.42f, p);
    }

    // a speed gauge, its needle going up and staying there, trembling a little
    void drawGauge(Canvas c, Paint p, float w, float h, long ms) {
        float top = areaTop(h), bottom = areaBottom(h), cx = w / 2f;
        float r = Math.min((bottom - top) * 0.62f, dp(120)), cy = bottom - dp(6);
        android.graphics.RectF arc = new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.12f);
        p.setColor(0xFF1E3A5C);
        c.drawArc(arc, 180, 180, false, p);
        float up = Math.max(0f, Math.min(1f, (ms - 300) / 1400f));
        up = up * up * (3 - 2 * up);
        float at = 0.38f + 0.5f * up + (up >= 1f ? 0.012f * (float) Math.sin(ms / 90.0) : 0f);  // 0 left, 1 right
        // the part reached: from orange to green as it goes up
        p.setShader(new android.graphics.SweepGradient(cx, cy, new int[] {0xFFFFA41C, 0xFFFFA41C, 0xFFFFC531, 0xFF46E06A},
            new float[] {0f, 0.5f, 0.72f, 1f}));
        c.drawArc(arc, 180, 180 * at, false, p);
        p.setShader(null);
        // the needle
        double a = Math.PI * (1 - at);
        p.setStrokeWidth(r * 0.05f);
        p.setColor(TEXT);
        c.drawLine(cx, cy, cx + (float) Math.cos(a) * r * 0.78f, cy - (float) Math.sin(a) * r * 0.78f, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, r * 0.09f, p);
    }

    // a check mark in a ring, drawn in
    void drawCheck(Canvas c, Paint p, float w, float h, long ms) {
        float top = areaTop(h), bottom = areaBottom(h), cx = w / 2f, cy = (top + bottom) / 2;
        float r = Math.min((bottom - top) * 0.36f, dp(80));
        float ring = Math.max(0f, Math.min(1f, ms / 600f)), mark = Math.max(0f, Math.min(1f, (ms - 500) / 450f));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(r * 0.14f);
        p.setColor(0xFF46E06A);
        c.drawArc(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), -90, 360 * ring, false, p);
        if (mark > 0) {
            float[] x = {cx - r * 0.45f, cx - r * 0.1f, cx + r * 0.5f}, y = {cy + r * 0.02f, cy + r * 0.38f, cy - r * 0.36f};
            float a = Math.min(1f, mark / 0.4f), b = Math.max(0f, (mark - 0.4f) / 0.6f);
            android.graphics.Path m = new android.graphics.Path();
            m.moveTo(x[0], y[0]);
            m.lineTo(x[0] + (x[1] - x[0]) * a, y[0] + (y[1] - y[0]) * a);
            if (b > 0) m.lineTo(x[1] + (x[2] - x[1]) * b, y[1] + (y[2] - y[1]) * b);
            c.drawPath(m, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeJoin(Paint.Join.MITER);
        p.setStyle(Paint.Style.FILL);
    }

    android.graphics.Bitmap mLogo;

    void drawLogo(Canvas c, Paint p, float w, float h, long ms) {
        if (mLogo == null) mLogo = android.graphics.BitmapFactory.decodeResource(a.getResources(), R.drawable.mareshine_logo);
        if (mLogo == null) return;
        float bw = dp(230), bh = bw * mLogo.getHeight() / mLogo.getWidth(), cy = h * 0.67f;
        cy += (float) Math.sin(ms / 900.0) * dp(4);
        c.drawBitmap(mLogo, null, new android.graphics.RectF(w / 2 - bw / 2, cy - bh / 2, w / 2 + bw / 2, cy + bh / 2), p);
    }

    // a phone seen from the front, turning from side to side, its aim going along
    void drawGyroPhone(Canvas c, Paint p, float w, float h, long ms) {
        float cx = w / 2f, cy = h * 0.7f, pw = dp(190), ph = dp(88);
        float swing = (float) Math.sin(ms / 900.0);
        c.save();
        c.translate(cx, cy);
        c.scale(1f - 0.16f * Math.abs(swing), 1f);
        c.rotate(swing * 4f);
        android.graphics.RectF r = new android.graphics.RectF(-pw / 2, -ph / 2, pw / 2, ph / 2);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFD6E0EA);
        c.drawRoundRect(r, dp(14), dp(14), p);
        r.inset(dp(7), dp(7));
        p.setColor(0xFF10304C);
        c.drawRoundRect(r, dp(8), dp(8), p);
        float ax = swing * pw * 0.3f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(3));
        p.setColor(0xFFFFC531);
        c.drawCircle(ax, 0, dp(13), p);
        c.drawLine(ax - dp(20), 0, ax - dp(8), 0, p);
        c.drawLine(ax + dp(8), 0, ax + dp(20), 0, p);
        c.drawLine(ax, -dp(20), ax, -dp(8), p);
        c.drawLine(ax, dp(8), ax, dp(20), p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    // A and B changing places
    void drawSwapAb(Canvas c, Paint p, float w, float h, long ms) {
        float loop = (ms % 3600) / 3600f;
        float t = loop < 0.3f ? 0f : loop < 0.5f ? (loop - 0.3f) / 0.2f : loop < 0.8f ? 1f : 1f - (loop - 0.8f) / 0.2f;
        t = t * t * (3 - 2 * t);
        float cy = h * 0.72f, gap = dp(70), rad = dp(34);
        float lift = (float) Math.sin(t * Math.PI) * dp(26);
        float ax = w / 2f + gap * (2 * t - 1), bx = w / 2f - gap * (2 * t - 1);
        button(c, p, ax, cy - lift, rad, 0xFF2FB56A, "A");
        button(c, p, bx, cy + lift, rad, 0xFFE5534B, "B");
    }

    void button(Canvas c, Paint p, float x, float y, float rad, int color, String label) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawCircle(x, y, rad, p);
        text(c, p, label, x, y + rad * 0.42f, rad * 1.2f, 0xFFFFFFFF, Paint.Align.CENTER);
    }
}
