package fr.vinyle.app;

import android.content.Context;
import android.graphics.*;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/**
 * Quatre vues (vinyle, particules, fil, spectre) + commandes tactiles :
 * glisser de côté = changer de vue, toucher = afficher les commandes, tirer sur la barre = avancer/reculer,
 * "scratcher" le disque = avancer/reculer en tournant, doigt sur les particules/le fil = les repousser/pincer.
 */
public class VisView extends View {
    public Runnable onNeedAccess;

    private static final String[] NAMES = {"Vinyle", "Particules", "Fil", "Spectre"};
    private static final int NM = 4;

    private final NowPlaying np;
    private final AudioAnalyzer an;
    private final Vibrator vib;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Random rnd = new Random();
    private final float[] hsv = new float[3];
    private final float dp;

    private int mode = 0;
    private float va = 1f, nameT = 0f, ctlT = 0f, ctlA = 0f;
    private boolean vibOn = false;

    private long last = System.nanoTime();
    private float ang, speed, armA, bassS, beatFlash, wph, pitchS = .5f;
    private float h1 = 265, h2 = 315, th1 = 265, th2 = 315;
    private String key = "";
    private Bitmap artRef, bgTiny;
    private final float[] bs = new float[32], pk = new float[32];
    private int seenBeat, beatIdx;
    private boolean beatNow;

    // toucher
    private float dx0, dy0, tx, ty, lastA, scratchAcc, seekPrev = -1;
    private boolean touching, moved;
    private int drag; // 0 rien, 1 scratch du disque, 2 barre de progression
    private float discX, discY, discR, barX, barY, barW;
    private float pluck, pluckV;

    // particules
    private static final int NP = 260;
    private final float[] px = new float[NP], py = new float[NP], pvx = new float[NP], pvy = new float[NP], pr = new float[NP],
            boom = new float[NP], dead = new float[NP], fade = new float[NP];
    private final int[] pc = new int[NP];
    private static final int NR = 8;
    private final float[] rx = new float[NR], ry = new float[NR], rr = new float[NR], rmax = new float[NR], rsp = new float[NR], rs = new float[NR];
    private final int[] rh = new int[NR];
    private int nr = 0;
    private boolean inited;

    public VisView(Context c, NowPlaying np, AudioAnalyzer an) {
        super(c);
        this.np = np; this.an = an;
        dp = c.getResources().getDisplayMetrics().density;
        vib = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        setBackgroundColor(0xFF0A0A0D);
    }

    private int hsv(float h, float s, float v, int a) {
        hsv[0] = ((h % 360) + 360) % 360; hsv[1] = Math.max(0, Math.min(1, s)); hsv[2] = Math.max(0, Math.min(1, v));
        return Color.HSVToColor(Math.max(0, Math.min(255, a)), hsv);
    }

    // ---------- couleurs tirées de la pochette ----------
    private static float hueDiff(float a, float b) { float d = Math.abs(a - b) % 360; return d > 180 ? 360 - d : d; }

    private void palette(Bitmap b) {
        try {
            Bitmap s = Bitmap.createScaledBitmap(b, 12, 12, true);
            float[] hh = new float[3];
            double cx = 0, sx = 0, w = 0;
            for (int y = 0; y < 12; y++) for (int x = 0; x < 12; x++) {
                Color.colorToHSV(s.getPixel(x, y), hh);
                float wg = hh[1] * hh[2];
                if (wg < .05f) continue;
                cx += Math.cos(Math.toRadians(hh[0])) * wg; sx += Math.sin(Math.toRadians(hh[0])) * wg; w += wg;
            }
            if (w < .5) return;
            float a = (float) Math.toDegrees(Math.atan2(sx, cx));
            th1 = a < 0 ? a + 360 : a;
            float best = .1f, bh = th1 + 45;
            for (int y = 0; y < 12; y++) for (int x = 0; x < 12; x++) {
                Color.colorToHSV(s.getPixel(x, y), hh);
                float wg = hh[1] * hh[2];
                if (hueDiff(hh[0], th1) >= 35 && wg > best) { best = wg; bh = hh[0]; }
            }
            th2 = bh;
            if (s != b) s.recycle();
        } catch (Throwable ignored) { }
    }

    private void newKey() {
        String k = np.title + "|" + np.artist;
        Bitmap art = np.art;
        if (k.equals(key) && art == artRef) return;
        if (!k.equals(key)) {
            key = k;
            int h = k.hashCode() & 0x7fffffff;
            th1 = h % 360; th2 = (th1 + 40 + ((h >>> 9) % 110)) % 360;
        }
        artRef = art;
        bgTiny = null;
        if (art != null && !art.isRecycled()) {
            try { bgTiny = Bitmap.createScaledBitmap(art, 16, 16, true); } catch (Throwable ignored) { }
            palette(art);
        }
    }

    private float ease(float cur, float tgt, float k) {
        float d = ((tgt - cur + 540) % 360) - 180;
        return (cur + d * k + 360) % 360;
    }

    // ---------- tactile ----------
    private void setMode(int m) {
        mode = ((m % NM) + NM) % NM;
        va = 0f; nameT = 1.6f; ctlT = Math.max(ctlT, 2f);
    }

    private int hitControl(float x, float y, int w, int h) {
        float cy = h - 62 * dp, cx = w / 2f;
        if (Math.abs(y - cy) > 34 * dp) return 0;
        if (Math.abs(x - (cx - 96 * dp)) < 34 * dp) return 1;
        if (Math.abs(x - cx) < 34 * dp) return 2;
        if (Math.abs(x - (cx + 96 * dp)) < 34 * dp) return 3;
        if (Math.abs(x - (w - 44 * dp)) < 30 * dp) return 4;
        return 0;
    }

    private float seekAt(float x) {
        float f = Math.max(0f, Math.min(1f, (x - barX) / Math.max(1f, barW)));
        return f * np.duration();
    }

    private void tap(float x, float y) {
        if (y < 90 * dp && !np.hasAccess && onNeedAccess != null) { onNeedAccess.run(); return; }
        if (ctlA > .3f) {
            int hit = hitControl(x, y, getWidth(), getHeight());
            if (hit == 1) { np.prev(); ctlT = 4f; return; }
            if (hit == 2) { np.playPause(); ctlT = 4f; return; }
            if (hit == 3) { np.next(); ctlT = 4f; return; }
            if (hit == 4) { vibOn = !vibOn; ctlT = 4f; return; }
            ctlT = 0f;
        } else ctlT = 4f;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dx0 = x; dy0 = y; moved = false; drag = 0; touching = true; tx = x; ty = y;
                if (barW > 0 && np.duration() > 0 && ctlA > .3f && Math.abs(y - barY) < 26 * dp && x >= barX - 12 * dp && x <= barX + barW + 12 * dp) {
                    drag = 2; seekPrev = seekAt(x);
                } else if (mode == 0 && discR > 0 && Math.hypot(x - discX, y - discY) < discR) {
                    drag = 1; lastA = (float) Math.atan2(y - discY, x - discX); scratchAcc = 0;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                tx = x; ty = y;
                if (Math.abs(x - dx0) > 12 * dp || Math.abs(y - dy0) > 12 * dp) moved = true;
                if (drag == 2) { seekPrev = seekAt(x); ctlT = 4f; }
                else if (drag == 1) {
                    float a = (float) Math.atan2(y - discY, x - discX);
                    float d = (float) Math.toDegrees(a - lastA);
                    while (d > 180) d -= 360;
                    while (d < -180) d += 360;
                    ang = (ang + d + 360) % 360; scratchAcc += d; lastA = a;
                }
                break;
            case MotionEvent.ACTION_UP:
                touching = false;
                if (drag == 2) { np.seekTo((long) seekPrev); seekPrev = -1; }
                else if (drag == 1 && Math.abs(scratchAcc) > 10) {
                    long t = np.position() + (long) (scratchAcc / 360f * 12000);
                    if (np.duration() > 0) t = Math.min(t, np.duration());
                    np.seekTo(t);
                } else if (moved && Math.abs(x - dx0) > 70 * dp && Math.abs(x - dx0) > Math.abs(y - dy0)) setMode(mode + (x < dx0 ? 1 : -1));
                else if (!moved || drag == 1) tap(x, y);
                drag = 0; scratchAcc = 0;
                if (mode == 2) pluckV += (ty - getHeight() * .44f) * .0f;
                break;
            case MotionEvent.ACTION_CANCEL:
                touching = false; drag = 0; seekPrev = -1; scratchAcc = 0;
                break;
        }
        return true;
    }

    // ---------- boucle de dessin ----------
    @Override protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float dt = Math.min(.05f, (now - last) / 1e9f);
        last = now;
        int w = getWidth(), h = getHeight();
        if (!inited && w > 0) { for (int i = 0; i < NP; i++) respawn(i, w, h, true); inited = true; }
        an.playingHint = np.playing;
        newKey();
        h1 = ease(h1, th1, Math.min(1, dt * 3)); h2 = ease(h2, th2, Math.min(1, dt * 3));
        bassS += (an.bass - bassS) * Math.min(1, dt * 12);
        for (int i = 0; i < 32; i++) { bs[i] += (an.bands[i] - bs[i]) * Math.min(1, dt * 18); pk[i] = Math.max(pk[i] - dt * .5f, bs[i]); }

        beatNow = an.beatCount != seenBeat;
        if (beatNow) {
            seenBeat = an.beatCount; beatIdx++; beatFlash = 1f;
            if (vibOn && vib != null && an.bass > .55f && beatIdx % 2 == 1) {
                try { vib.vibrate(VibrationEffect.createOneShot(20, 110)); } catch (Throwable ignored) { }
            }
        }
        beatFlash = Math.max(0f, beatFlash - dt * 3.2f);
        va = Math.min(1f, va + dt * 3f);
        nameT = Math.max(0f, nameT - dt);
        ctlT = Math.max(0f, ctlT - dt);
        ctlA += ((ctlT > 0 ? 1f : 0f) - ctlA) * Math.min(1, dt * 8);
        barW = 0; discR = 0;

        // fond : pochette floutée + halos de couleur
        c.drawColor(0xFF0A0A0D);
        if (bgTiny != null) {
            bp.setAlpha(110);
            c.drawBitmap(bgTiny, null, new Rect(0, 0, w, h), bp);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xB00A0A0D);
        c.drawRect(0, 0, w, h, p);
        float rad = Math.max(w, h) * .75f;
        p.setShader(new RadialGradient(w * .25f, h * .3f, rad, hsv(h1, .7f, .35f + beatFlash * .12f, 190), 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * .8f, h * .85f, rad, hsv(h2, .7f, .3f + beatFlash * .1f, 170), 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        if (mode == 0) drawVinyl(c, w, h, dt);
        else if (mode == 1) drawParticles(c, w, h, dt);
        else if (mode == 2) drawWire(c, w, h, dt);
        else drawSpectrum(c, w, h, dt);

        if (va < 1f) { p.setStyle(Paint.Style.FILL); p.setColor(Color.argb((int) ((1 - va) * 255), 10, 10, 13)); c.drawRect(0, 0, w, h, p); }
        drawControls(c, w, h);
        drawStatus(c, w);
        postInvalidateOnAnimation();
    }

    // ---------- textes ----------
    private void fit(Canvas c, String s, float x, float y, float maxW, float size, int color, boolean serif, boolean center) {
        if (s == null || s.isEmpty()) return;
        tp.setColor(color);
        tp.setTypeface(serif ? Typeface.create(Typeface.SERIF, Typeface.BOLD) : Typeface.DEFAULT);
        tp.setTextSize(size);
        tp.setTextAlign(center ? Paint.Align.CENTER : Paint.Align.LEFT);
        while (tp.measureText(s) > maxW && tp.getTextSize() > size * .6f) tp.setTextSize(tp.getTextSize() - 1);
        CharSequence t = TextUtils.ellipsize(s, new TextPaint(tp), maxW, TextUtils.TruncateAt.END);
        c.drawText(t, 0, t.length(), x, y, tp);
    }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    private void drawInfo(Canvas c, float x, float y, float maxW, boolean big, boolean center) {
        String t = np.title.isEmpty() ? "Rien en lecture" : np.title;
        fit(c, t, x, y, maxW, (big ? 30 : 22) * dp, 0xFFF4EFE8, true, center);
        fit(c, np.artist, x, y + (big ? 30 : 26) * dp, maxW, (big ? 17 : 15) * dp, 0xE6F4EFE8, false, center);
        if (big) fit(c, np.album, x, y + 54 * dp, maxW, 13 * dp, 0x8CF4EFE8, false, center);
        long d = np.duration(), pos = seekPrev >= 0 ? (long) seekPrev : np.position();
        float by = y + (big ? 76 : 52) * dp, bx = center ? x - maxW / 2 : x;
        boolean on = ctlA > .3f;
        float th = (on ? 7 : 4) * dp;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x24FFFFFF);
        c.drawRoundRect(bx, by, bx + maxW, by + th, 3 * dp, 3 * dp, p);
        if (d > 0) {
            float fw = maxW * Math.min(1f, pos / (float) d);
            p.setShader(new LinearGradient(bx, 0, bx + maxW, 0, hsv(h1, .85f, 1f, 255), hsv(h2, .85f, 1f, 255), Shader.TileMode.CLAMP));
            c.drawRoundRect(bx, by, bx + fw, by + th, 3 * dp, 3 * dp, p);
            p.setShader(null);
            if (on) { p.setColor(0xFFFFFFFF); c.drawCircle(bx + fw, by + th / 2, 8 * dp, p); }
            tp.setTypeface(Typeface.DEFAULT); tp.setTextSize(11 * dp); tp.setColor(0x8CF4EFE8);
            tp.setTextAlign(Paint.Align.LEFT); c.drawText(fmt(pos), bx, by + 20 * dp, tp);
            tp.setTextAlign(Paint.Align.RIGHT); c.drawText(fmt(d), bx + maxW, by + 20 * dp, tp);
        }
        barX = bx; barY = by + th / 2; barW = maxW;
    }

    private void drawStatus(Canvas c, int w) {
        String s = null;
        if (!np.hasAccess) s = "Touche ici pour autoriser l'accès aux notifications (titre du morceau)";
        else if (an.source.equals("micro refusé") || an.source.equals("aucune")) s = "Autorise le micro pour réagir au son";
        if (s != null) fit(c, s, w / 2f, 52 * dp, w - 32 * dp, 12 * dp, 0xAAF4EFE8, false, true);
        if (nameT > 0f) fit(c, NAMES[mode], w / 2f, 80 * dp, w - 32 * dp, 14 * dp, Color.argb((int) (Math.min(1f, nameT) * 200), 244, 239, 232), false, true);
    }

    private void drawControls(Canvas c, int w, int h) {
        float a = ctlA;
        if (a < .02f) return;
        int al = (int) (a * 255);
        float cy = h - 62 * dp, cx = w / 2f;
        // points de vue
        for (int i = 0; i < NM; i++) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb((int) (a * (i == mode ? 230 : 70)), 244, 239, 232));
            c.drawCircle(w / 2f + (i - (NM - 1) / 2f) * 18 * dp, 28 * dp, (i == mode ? 4 : 3) * dp, p);
        }
        float[] xs = {cx - 96 * dp, cx, cx + 96 * dp};
        for (int i = 0; i < 3; i++) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb((int) (a * (i == 1 ? 60 : 34)), 255, 255, 255));
            c.drawCircle(xs[i], cy, (i == 1 ? 32 : 26) * dp, p);
            p.setColor(Color.argb(al, 244, 239, 232));
            float s = (i == 1 ? 13 : 10) * dp;
            path.reset();
            if (i == 0) {
                c.drawRect(xs[i] - s, cy - s, xs[i] - s + 3 * dp, cy + s, p);
                path.moveTo(xs[i] + s, cy - s); path.lineTo(xs[i] - s + 5 * dp, cy); path.lineTo(xs[i] + s, cy + s); path.close(); c.drawPath(path, p);
            } else if (i == 2) {
                c.drawRect(xs[i] + s - 3 * dp, cy - s, xs[i] + s, cy + s, p);
                path.moveTo(xs[i] - s, cy - s); path.lineTo(xs[i] + s - 5 * dp, cy); path.lineTo(xs[i] - s, cy + s); path.close(); c.drawPath(path, p);
            } else if (np.playing) {
                c.drawRect(xs[i] - s * .7f, cy - s, xs[i] - s * .15f, cy + s, p);
                c.drawRect(xs[i] + s * .15f, cy - s, xs[i] + s * .7f, cy + s, p);
            } else {
                path.moveTo(xs[i] - s * .6f, cy - s); path.lineTo(xs[i] + s, cy); path.lineTo(xs[i] - s * .6f, cy + s); path.close(); c.drawPath(path, p);
            }
        }
        // bouton vibration
        float vx = w - 44 * dp;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb((int) (a * (vibOn ? 120 : 34)), 255, 255, 255));
        c.drawCircle(vx, cy, 24 * dp, p);
        fit(c, "VIB", vx, cy + 4 * dp, 40 * dp, 11 * dp, Color.argb(al, 244, 239, 232), false, true);
    }

    // ---------- vue 1 : vinyle ----------
    private void drawVinyl(Canvas c, int w, int h, float dt) {
        boolean land = w > h;
        float R = land ? Math.min(h * .40f, w * .26f) : Math.min(w * .40f, h * .27f);
        float cx = land ? w * .28f : w / 2f, cy = land ? h / 2f : 96 * dp + R;
        discX = cx; discY = cy; discR = R;
        float tgt = np.playing ? 198f : 0f;
        speed += (tgt - speed) * Math.min(1, dt * (np.playing ? 1.6f : 2.2f));
        if (Math.abs(speed) < .3f && !np.playing) speed = 0;
        if (drag != 1) ang = (ang + speed * dt) % 360;
        armA += ((np.playing ? 1f : 0f) - armA) * Math.min(1, dt * 2.2f);

        c.save();
        c.translate(cx, cy);
        float sc = 1f + bassS * .012f + beatFlash * .008f;
        c.scale(sc, sc);

        // anneau de spectre et onde de battement
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(3 * dp);
        for (int i = 0; i < 64; i++) {
            float v = bs[i < 32 ? i : 63 - i];
            double a = Math.toRadians(i * 360.0 / 64 - 90);
            float r0 = R * 1.04f, r1 = r0 + (4 * dp + R * .22f * v);
            p.setColor(hsv(h1 + (h2 - h1) * (i < 32 ? i : 63 - i) / 31f, .8f, 1f, (int) (90 + 150 * v)));
            c.drawLine((float) Math.cos(a) * r0, (float) Math.sin(a) * r0, (float) Math.cos(a) * r1, (float) Math.sin(a) * r1, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        if (beatFlash > 0) { p.setStrokeWidth((2 + 5 * beatFlash) * dp); p.setColor(hsv(h2, .6f, 1f, (int) (beatFlash * 150))); c.drawCircle(0, 0, R * (1.02f + .16f * (1 - beatFlash)), p); }

        p.setStyle(Paint.Style.FILL);
        p.setColor(0x66000000);
        c.drawCircle(0, 14 * dp, R, p);
        c.save();
        c.rotate(ang);
        p.setColor(0xFF101013);
        c.drawCircle(0, 0, R, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1f);
        p.setColor(0x16FFFFFF);
        for (float r = R * .36f; r < R * .97f; r += R * .03f) c.drawCircle(0, 0, r, p);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new SweepGradient(0, 0, new int[]{0, 0x30FFFFFF, 0, 0, 0x22FFFFFF, 0}, new float[]{0f, .06f, .14f, .5f, .56f, .64f}));
        c.drawCircle(0, 0, R * .97f, p);
        p.setShader(null);
        float lr = R * .34f;
        Bitmap art = np.art;
        if (art != null && !art.isRecycled()) {
            Path clip = new Path();
            clip.addCircle(0, 0, lr, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            int s = Math.min(art.getWidth(), art.getHeight());
            Rect src = new Rect((art.getWidth() - s) / 2, (art.getHeight() - s) / 2, (art.getWidth() + s) / 2, (art.getHeight() + s) / 2);
            bp.setAlpha(255);
            c.drawBitmap(art, src, new RectF(-lr, -lr, lr, lr), bp);
            c.restore();
        } else {
            p.setShader(new SweepGradient(0, 0, new int[]{hsv(h1, .75f, .9f, 255), hsv(h2, .8f, .85f, 255), hsv(h1, .7f, .6f, 255), hsv(h2, .75f, .95f, 255), hsv(h1, .75f, .9f, 255)}, null));
            c.drawCircle(0, 0, lr, p);
            p.setShader(null);
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * dp); p.setColor(0x59000000);
        c.drawCircle(0, 0, lr, p);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF0A0A0D);
        c.drawCircle(0, 0, R * .04f, p);
        c.restore();
        c.restore();

        // bras
        float pxv = cx + R * .95f, pyv = cy - R * .85f;
        double th = Math.toRadians(-12 + 38 * armA);
        float len = R * 1.25f;
        float ex = pxv - (float) Math.sin(th) * len, ey = pyv + (float) Math.cos(th) * len;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(4 * dp); p.setColor(0xFFC9C6BF);
        c.drawLine(pxv, pyv, ex, ey, p);
        p.setStrokeWidth(10 * dp); p.setColor(0xFF1B1B1F);
        c.drawLine(ex, ey, ex - (float) Math.sin(th) * 12 * dp, ey + (float) Math.cos(th) * 12 * dp, p);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF2A2A30);
        c.drawCircle(pxv, pyv, 11 * dp, p);
        p.setColor(0xFF888888);
        c.drawCircle(pxv, pyv, 4 * dp, p);
        p.setStrokeCap(Paint.Cap.BUTT);

        // indication du scratch
        if (drag == 1 && Math.abs(scratchAcc) > 6) {
            long t = np.position() + (long) (scratchAcc / 360f * 12000);
            fit(c, (scratchAcc > 0 ? "+" : "−") + Math.abs((int) (scratchAcc / 360f * 12)) + " s", cx, cy + 6 * dp, R, 22 * dp, 0xFFFFFFFF, true, true);
        }

        if (land) drawInfo(c, w * .56f, h * .40f, w * .38f, true, false);
        else drawInfo(c, w / 2f, cy + R + 60 * dp, w - 40 * dp, true, true);
    }

    // ---------- vue 2 : particules ----------
    private void respawn(int i, int w, int h, boolean rand) {
        float a = rnd.nextFloat() * 6.2832f, sp = (8 + rnd.nextFloat() * 26) * dp;
        px[i] = rnd.nextFloat() * w; py[i] = rnd.nextFloat() * h;
        pvx[i] = (float) Math.cos(a) * sp; pvy[i] = (float) Math.sin(a) * sp;
        pr[i] = (1f + rnd.nextFloat() * 2.4f) * dp; pc[i] = rnd.nextBoolean() ? 1 : 0;
        boom[i] = 0; dead[i] = 0; fade[i] = rand ? 1 : 0;
    }

    private void addRing(float x, float y, boolean strong, int w, int h) {
        if (nr >= NR) return;
        float big = Math.max(w, h);
        rx[nr] = x; ry[nr] = y; rr[nr] = 0;
        float k = .6f + Math.min(1f, an.bass) * .5f;
        rmax[nr] = (strong ? big * .9f : big * .45f) * (strong ? 1f : k);
        rsp[nr] = strong ? big * 1.5f : big * .95f;
        rs[nr] = strong ? 1f : .55f;
        rh[nr] = (beatIdx % 2 == 0) ? 1 : 0;
        nr++;
    }

    private void drawParticles(Canvas c, int w, int h, float dt) {
        if (beatNow) {
            boolean strong = beatIdx % 4 == 1;
            addRing(strong ? w / 2f : rnd.nextFloat() * w, strong ? h / 2f : rnd.nextFloat() * h, strong, w, h);
        }
        float treb = Math.min(1f, an.treble);
        p.setStyle(Paint.Style.STROKE);
        for (int k = nr - 1; k >= 0; k--) {
            rr[k] += rsp[k] * dt;
            float al = Math.max(0, 1 - rr[k] / rmax[k]) * rs[k];
            if (al <= 0) {
                for (int j = k; j < nr - 1; j++) { rx[j] = rx[j + 1]; ry[j] = ry[j + 1]; rr[j] = rr[j + 1]; rmax[j] = rmax[j + 1]; rsp[j] = rsp[j + 1]; rs[j] = rs[j + 1]; rh[j] = rh[j + 1]; }
                nr--; continue;
            }
            p.setStrokeWidth((2 + 10 * al) * dp);
            p.setColor(hsv(rh[k] == 1 ? h1 : h2, .8f, 1f, (int) (al * 180)));
            c.drawCircle(rx[k], ry[k], rr[k], p);
        }
        // le doigt repousse les particules
        float fr = 150 * dp;
        if (touching) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setColor(hsv(h2, .5f, 1f, 110));
            c.drawCircle(tx, ty, fr * (.55f + .1f * (float) Math.sin(wph * 3)), p);
        }
        wph += dt;
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < NP; i++) {
            if (dead[i] > 0) { dead[i] -= dt; if (dead[i] <= 0) respawn(i, w, h, false); continue; }
            if (touching) {
                float dx = px[i] - tx, dy = py[i] - ty, d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d < fr && d > 1) { float f = (1 - d / fr) * 1400 * dp * dt; pvx[i] += dx / d * f; pvy[i] += dy / d * f; }
            }
            if (boom[i] <= 0) {
                for (int j = 0; j < nr; j++) {
                    float dx = px[i] - rx[j], dy = py[i] - ry[j], d = (float) Math.sqrt(dx * dx + dy * dy);
                    if (Math.abs(d - rr[j]) < 14 * dp + rsp[j] * dt) {
                        float f = (180 + rnd.nextFloat() * 320) * dp * rs[j], dd = d == 0 ? 1 : d;
                        pvx[i] += dx / dd * f; pvy[i] += dy / dd * f; boom[i] = .5f; break;
                    }
                }
            }
            if (boom[i] > 0) { boom[i] -= dt; if (boom[i] <= 0) { dead[i] = .4f + rnd.nextFloat() * 1.2f; continue; } }
            px[i] += pvx[i] * dt; py[i] += pvy[i] * dt;
            float fk = boom[i] > 0 ? .985f : .992f;
            pvx[i] *= fk; pvy[i] *= fk;
            float spd = (float) Math.hypot(pvx[i], pvy[i]);
            if (spd < 10 * dp && boom[i] <= 0) { float a = rnd.nextFloat() * 6.28f; pvx[i] += (float) Math.cos(a) * 6 * dp; pvy[i] += (float) Math.sin(a) * 6 * dp; }
            if (px[i] < -20) px[i] = w + 20; else if (px[i] > w + 20) px[i] = -20;
            if (py[i] < -20) py[i] = h + 20; else if (py[i] > h + 20) py[i] = -20;
            fade[i] = Math.min(1f, fade[i] + dt * 1.5f);
            float bk = boom[i] > 0 ? boom[i] / .5f : 0;
            float r = pr[i] * (1 + treb * .5f + bk * 2.2f);
            float hue = pc[i] == 1 ? h2 : h1;
            if (bk > 0) p.setColor(hsv(hue, 1f - bk * .4f, 1f, (int) (255 * fade[i] * (.4f + bk * .6f))));
            else p.setColor(hsv(hue, .85f, .95f, (int) (255 * fade[i] * (.4f + treb * .4f))));
            c.drawCircle(px[i], py[i], r, p);
        }
        drawInfo(c, w / 2f, h - 190 * dp, w - 40 * dp, false, true);
    }

    // ---------- vue 3 : fil ----------
    private void drawWire(Canvas c, int w, int h, float dt) {
        float target = np.playing || an.level > .003f ? an.pitch : .5f;
        pitchS += (target - pitchS) * Math.min(1, dt * 5);
        float lvl = Math.min(1f, an.level * 6f);
        float amp = (np.playing ? .04f + .16f * lvl + .05f * bassS : .006f) * h;
        float k = (float) ((2 + pitchS * 16) * Math.PI * 2 / w);
        wph += (1.4f + pitchS * 7f) * dt * (np.playing ? 1 : .2f);
        float y0 = h * .44f;
        float hue = h1 + (h2 - h1) * pitchS;
        // pincer la corde : ressort amorti
        float tgt = touching ? (ty - y0) * .8f : 0f;
        pluckV += (-140f * (pluck - tgt) - 9f * pluckV) * dt;
        pluck += pluckV * dt;
        float sig = 90 * dp;
        float[] ws = {16 * dp, 7 * dp, 2.4f * dp};
        int[] al = {26, 56, 240};
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int pass = 0; pass < 3; pass++) {
            path.reset();
            for (int x = -10; x <= w + 10; x += 6) {
                float env = (float) Math.sin(Math.PI * Math.min(1f, Math.max(0f, x / (float) w)));
                float y = y0 + env * amp * ((float) Math.sin(x * k + wph) + .45f * pitchS * (float) Math.sin(x * k * 2.3f - wph * 1.7f)
                        + .3f * (1 - pitchS) * (float) Math.sin(x * k * .5f + wph * .6f));
                float dxp = (x - tx) / sig;
                y += pluck * (float) Math.exp(-dxp * dxp);
                if (x == -10) path.moveTo(x, y); else path.lineTo(x, y);
            }
            p.setStrokeWidth(ws[pass]);
            p.setColor(hsv(hue, pass == 2 ? .25f : .85f, 1f, al[pass]));
            c.drawPath(path, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 26; i++) {
            float x = (i * 97.3f + wph * 20f * dp) % w;
            float env = (float) Math.sin(Math.PI * x / w);
            float y = y0 + env * amp * (float) Math.sin(x * k + wph) + (float) Math.sin(i * 3 + wph) * 10 * dp;
            p.setColor(hsv(hue, .3f, 1f, 90));
            c.drawCircle(x, y, (1 + i % 3) * dp, p);
        }
        drawInfo(c, w / 2f, h - 190 * dp, w - 40 * dp, false, true);
    }

    // ---------- vue 4 : spectre ----------
    private void drawSpectrum(Canvas c, int w, int h, float dt) {
        int n = 32;
        float pad = 24 * dp, bw = (w - 2 * pad) / n, base = h * .56f, maxH = h * .34f;
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < n; i++) {
            float v = Math.max(.02f, bs[i]), x = pad + i * bw, hh = maxH * v;
            float hue = h1 + (h2 - h1) * i / (n - 1f);
            p.setShader(new LinearGradient(0, base - hh, 0, base, hsv(hue, .5f, 1f, 255), hsv(hue, .9f, .85f, 230), Shader.TileMode.CLAMP));
            c.drawRoundRect(x + bw * .15f, base - hh, x + bw * .85f, base, bw * .3f, bw * .3f, p);
            p.setShader(new LinearGradient(0, base, 0, base + hh * .45f, hsv(hue, .9f, .85f, 90), 0, Shader.TileMode.CLAMP));
            c.drawRect(x + bw * .15f, base + 3 * dp, x + bw * .85f, base + hh * .45f, p);
            p.setShader(null);
            p.setColor(hsv(hue, .3f, 1f, 220));
            float py2 = base - maxH * pk[i] - 6 * dp;
            c.drawRoundRect(x + bw * .15f, py2, x + bw * .85f, py2 + 3 * dp, 2 * dp, 2 * dp, p);
        }
        drawInfo(c, w / 2f, h - 190 * dp, w - 40 * dp, false, true);
    }
}
