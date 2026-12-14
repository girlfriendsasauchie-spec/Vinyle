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

    private static final String[] NAMES = {"Vinyle", "Particules", "Fil", "Spectre", "Ascension", "Tunnel", "Orbe", "Auto"};
    private static final int NM = 8;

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
    private int cm, autoMode, autoCycle, theme = -1, trackBeatStart;
    private float clock, trackT, autoT = 99f;
    private boolean themeChecked, starsInit;
    private static final String[] THEMES = {"Montagne", "Cavernes", "Néon"};

    // toucher
    private float dx0, dy0, tx, ty, lastA, scratchAcc, seekPrev = -1;
    private boolean touching, moved;
    private int drag; // 0 rien, 1 scratch du disque, 2 barre de progression
    private float discX, discY, discR, barX, barY, barW;
    private float pluck, pluckV;

    // particules
    private static final int NP = 300;
    private final float[] px = new float[NP], py = new float[NP], pvx = new float[NP], pvy = new float[NP], pr = new float[NP],
            boom = new float[NP], dead = new float[NP], fade = new float[NP];
    private final int[] pc = new int[NP];
    private static final int NR = 8;
    private final float[] rx = new float[NR], ry = new float[NR], rr = new float[NR], rmax = new float[NR], rsp = new float[NR], rs = new float[NR];
    private final int[] rh = new int[NR];
    private int nr = 0;
    private boolean inited;
    private float shake;

    // inclinaison du téléphone
    public float tiltX, tiltY;
    private float gx, gy;

    // cube (type Geometry Dash)
    private static final int MAXO = 14;
    private final float[] ox = new float[MAXO], ow = new float[MAXO], oh = new float[MAXO];
    private final int[] ot = new int[MAXO];
    private int no = 0, passed = 0, crashes = 0;
    private float cubeY, cubeVy, cubeRotBase, airT, tNow, lastArrival = -9, lastBeatT = -1, beatInterval = .5f, manualUntil, cflash, histAcc, vNow, scrollX;
    private boolean onGround = true;

    // ascension pixel art (plateformeur qui se joue tout seul)
    private static final int MAXP = 400, TS = 8;
    private final float[] plx = new float[MAXP], ply = new float[MAXP], plw = new float[MAXP], plhue = new float[MAXP], plflash = new float[MAXP];
    private final byte[] pls = new byte[MAXP];
    private final boolean[] plb = new boolean[MAXP];
    private int pn = 0, ci = 0, berries = 0, jumps = 0, hopTarget, shx, shy, BW, BH, PS;
    private float heroX, heroY, hopU, hopDur = .35f, hx0, hy0, hx1, hy1, hArc, camX, camY, squash, shakeP, faceDir = 1, blinkT;
    private boolean hopping, hopDash, hopReq, pinit;
    private final float[] scx = new float[7], scy = new float[7];
    private final float[] ghx = new float[6], ghy = new float[6], ghl = new float[6];
    private Bitmap pbmp;
    private Canvas pbc;
    private final Paint pxp = new Paint();
    private final float[] stx = new float[70], sty = new float[70], snx = new float[70], sny = new float[70];
    private static final int NSP = 36;
    private final float[] spx = new float[NSP], spy = new float[NSP], svx = new float[NSP], svy = new float[NSP], sl = new float[NSP];
    private final int[] spc = new int[NSP];
    private final float[] hA = new float[48], hB = new float[48];
    private static final int ND = 30;
    private final float[] dsx = new float[ND], dsy = new float[ND], dvx = new float[ND], dvy = new float[ND], dl = new float[ND];
    private static final int NTR = 26;
    private final float[] trx = new float[NTR], try_ = new float[NTR], trl = new float[NTR];

    // tunnel
    private float tz, tcx = -1, tcy;
    private static final int NS = 70;
    private final float[] sa = new float[NS], sz = new float[NS];

    // orbe
    private static final int NO = 170;
    private final float[] opx = new float[NO], opy = new float[NO], opz = new float[NO];
    private final int[] oband = new int[NO];
    private final float[] sxs = new float[NO], sys = new float[NO], sds = new float[NO];
    private int[] pairA, pairB;
    private int npairs;
    private float orbRx = .35f, orbRy, orbVy, orbCx, orbCy, orbR, lx, ly;
    private boolean orbInit;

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
            beatInterval = 60f / (78 + h % 62);
            trackT = 0; themeChecked = false; trackBeatStart = an.beatCount; lastBeatT = -1; clock = 0;
            theme = (h >>> 3) % 3; pinit = false; autoT = 99f;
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
            if (y < 52 * dp) {
                for (int i = 0; i < NM; i++) {
                    float dxp = getWidth() / 2f + (i - (NM - 1) / 2f) * 18 * dp;
                    if (Math.abs(x - dxp) < 12 * dp) { setMode(i); return; }
                }
            }
            int hit = hitControl(x, y, getWidth(), getHeight());
            if (hit == 1) { np.prev(); ctlT = 4f; return; }
            if (hit == 2) { np.playPause(); ctlT = 4f; return; }
            if (hit == 3) { np.next(); ctlT = 4f; return; }
            if (hit == 4) { vibOn = !vibOn; ctlT = 4f; return; }
            ctlT = 0f;
        } else ctlT = 4f;
    }

    private void manualJump() { hopReq = true; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dx0 = x; dy0 = y; moved = false; drag = 0; touching = true; tx = x; ty = y;
                if (barW > 0 && np.duration() > 0 && ctlA > .3f && Math.abs(y - barY) < 26 * dp && x >= barX - 12 * dp && x <= barX + barW + 12 * dp) {
                    drag = 2; seekPrev = seekAt(x);
                } else if (cm == 0 && discR > 0 && Math.hypot(x - discX, y - discY) < discR) {
                    drag = 1; lastA = (float) Math.atan2(y - discY, x - discX); scratchAcc = 0;
                } else if (cm == 6 && orbR > 0 && Math.hypot(x - orbCx, y - orbCy) < orbR * 1.35f) {
                    drag = 3; lx = x; ly = y;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                tx = x; ty = y;
                if (Math.abs(x - dx0) > 12 * dp || Math.abs(y - dy0) > 12 * dp) moved = true;
                if (drag == 2) { seekPrev = seekAt(x); ctlT = 4f; }
                else if (drag == 3) { orbRy += (x - lx) * .012f; orbRx += (y - ly) * .012f; orbVy = (x - lx) * .012f * 30f; lx = x; ly = y; }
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
                else if (drag == 3) { /* rotation de l'orbe : rien d'autre */ }
                else if (drag == 1 && Math.abs(scratchAcc) > 10) {
                    long t = np.position() + (long) (scratchAcc / 360f * 12000);
                    if (np.duration() > 0) t = Math.min(t, np.duration());
                    np.seekTo(t);
                } else if (moved && Math.abs(x - dx0) > 70 * dp && Math.abs(x - dx0) > Math.abs(y - dy0)) setMode(mode + (x < dx0 ? 1 : -1));
                else if (!moved || drag == 1) {
                    if (cm == 4 && y < getHeight() - 140 * dp && y > 60 * dp && !(ctlA > .3f && hitControl(x, y, getWidth(), getHeight()) > 0)) manualJump();
                    else tap(x, y);
                }
                drag = 0; scratchAcc = 0;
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

        tNow += dt; trackT += dt; autoT += dt;
        boolean detected = an.beatCount != seenBeat;
        seenBeat = an.beatCount;
        beatNow = false;
        if (np.playing) {
            clock += dt;
            if (detected) {
                if (lastBeatT > 0) {
                    float gap = tNow - lastBeatT;
                    if (gap > .25f && gap < 1.4f && (Math.abs(gap - beatInterval) < beatInterval * .4f || an.beatCount - trackBeatStart < 5)) beatInterval += (gap - beatInterval) * .3f;
                }
                lastBeatT = tNow;
                if (clock > beatInterval * .55f) { beatNow = true; clock = 0; }
            } else if (clock >= beatInterval * 1.15f) { beatNow = true; clock -= beatInterval; }
        } else clock = 0;
        if (beatNow) {
            beatIdx++; beatFlash = 1f;
            if (vibOn && vib != null && an.bass > .55f && beatIdx % 2 == 1) {
                try { vib.vibrate(VibrationEffect.createOneShot(20, 110)); } catch (Throwable ignored) { }
            }
        }
        // après quelques secondes, le vrai tempo mesuré choisit le thème de l'Ascension
        if (!themeChecked && trackT > 12f) {
            themeChecked = true;
            if (an.beatCount - trackBeatStart >= 10) {
                float bpm = 60f / beatInterval;
                int nt = bpm < 95 ? 1 : (bpm < 122 ? 0 : 2);
                if (nt != theme) { theme = nt; pinit = false; }
            }
        }
        if (mode == 7 && autoT > 40f) {
            float bpm = 60f / beatInterval;
            int[] opts = bpm < 92 ? new int[]{0, 2, 6, 3} : (bpm < 125 ? new int[]{3, 1, 4, 0, 6} : new int[]{5, 1, 4, 3});
            int idx = ((key.hashCode() & 0x7fffffff) + autoCycle++) % opts.length;
            if (opts[idx] == autoMode) idx = (idx + 1) % opts.length;
            autoMode = opts[idx]; autoT = 0; va = 0f; nameT = 1.6f;
        }
        cm = mode == 7 ? autoMode : mode;
        beatFlash = Math.max(0f, beatFlash - dt * 3.2f);
        va = Math.min(1f, va + dt * 3f);
        nameT = Math.max(0f, nameT - dt);
        ctlT = Math.max(0f, ctlT - dt);
        ctlA += ((ctlT > 0 ? 1f : 0f) - ctlA) * Math.min(1, dt * 8);
        barW = 0; discR = 0; orbR = 0;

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

        if (cm == 0) drawVinyl(c, w, h, dt);
        else if (cm == 1) drawParticles(c, w, h, dt);
        else if (cm == 2) drawWire(c, w, h, dt);
        else if (cm == 3) drawSpectrum(c, w, h, dt);
        else if (cm == 4) drawCube(c, w, h, dt);
        else if (cm == 5) drawTunnel(c, w, h, dt);
        else drawOrb(c, w, h, dt);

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
        if (nameT > 0f) fit(c, mode == 7 ? "Auto · " + NAMES[cm] : NAMES[cm], w / 2f, 80 * dp, w - 32 * dp, 14 * dp, Color.argb((int) (Math.min(1f, nameT) * 200), 244, 239, 232), false, true);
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
        rsp[nr] = strong ? big * 1.1f : big * .8f;
        rs[nr] = strong ? 1f : .55f;
        rh[nr] = (beatIdx % 2 == 0) ? 1 : 0;
        nr++;
    }

    private void drawParticles(Canvas c, int w, int h, float dt) {
        gx += (tiltX - gx) * Math.min(1, dt * 4); gy += (tiltY - gy) * Math.min(1, dt * 4);
        if (beatNow) {
            boolean strong = beatIdx % 4 == 1;
            addRing(strong ? w / 2f : rnd.nextFloat() * w, strong ? h / 2f : rnd.nextFloat() * h, strong, w, h);
            float kick = (strong ? 170 : 90) * dp;
            for (int i = 0; i < NP; i++) {
                if (dead[i] > 0) continue;
                float dx = px[i] - w / 2f, dy = py[i] - h / 2f, d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d < 1) d = 1;
                pvx[i] += dx / d * kick; pvy[i] += dy / d * kick;
            }
            shake = strong ? 1f : .45f;
        }
        shake = Math.max(0, shake - dt * 4);
        c.save();
        if (shake > 0) c.translate((rnd.nextFloat() - .5f) * 16 * dp * shake, (rnd.nextFloat() - .5f) * 16 * dp * shake);
        float treb = Math.min(1f, an.treble);
        p.setStyle(Paint.Style.STROKE);
        for (int k = nr - 1; k >= 0; k--) {
            rr[k] += rsp[k] * dt;
            float al = Math.max(0, 1 - rr[k] / rmax[k]) * rs[k];
            if (al <= 0) {
                for (int j = k; j < nr - 1; j++) { rx[j] = rx[j + 1]; ry[j] = ry[j + 1]; rr[j] = rr[j + 1]; rmax[j] = rmax[j + 1]; rsp[j] = rsp[j + 1]; rs[j] = rs[j + 1]; rh[j] = rh[j + 1]; }
                nr--; continue;
            }
            p.setStrokeWidth((10 + 34 * al) * dp);
            p.setColor(hsv(rh[k] == 1 ? h1 : h2, .8f, 1f, (int) (al * 70)));
            c.drawCircle(rx[k], ry[k], rr[k], p);
            p.setStrokeWidth((2 + 8 * al) * dp);
            p.setColor(hsv(rh[k] == 1 ? h1 : h2, .35f, 1f, (int) (al * 230)));
            c.drawCircle(rx[k], ry[k], rr[k], p);
        }
        float fr = 150 * dp;
        if (touching) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setColor(hsv(h2, .5f, 1f, 130));
            c.drawCircle(tx, ty, fr * (.55f + .1f * (float) Math.sin(wph * 3)), p);
        }
        wph += dt;
        for (int i = 0; i < NP; i++) {
            if (dead[i] > 0) { dead[i] -= dt; if (dead[i] <= 0) respawn(i, w, h, false); continue; }
            pvx[i] += gx * 160 * dp * dt; pvy[i] += (gy - .6f) * 160 * dp * dt;
            if (touching) {
                float dx = px[i] - tx, dy = py[i] - ty, d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d < fr && d > 1) { float f = (1 - d / fr) * 1600 * dp * dt; pvx[i] += dx / d * f; pvy[i] += dy / d * f; }
            }
            if (boom[i] <= 0) {
                for (int j = 0; j < nr; j++) {
                    float dx = px[i] - rx[j], dy = py[i] - ry[j], d = (float) Math.sqrt(dx * dx + dy * dy);
                    if (Math.abs(d - rr[j]) < 24 * dp + rsp[j] * dt) {
                        float f = (420 + rnd.nextFloat() * 700) * dp * rs[j], dd = d == 0 ? 1 : d;
                        pvx[i] += dx / dd * f; pvy[i] += dy / dd * f; boom[i] = .9f; break;
                    }
                }
            }
            if (boom[i] > 0) { boom[i] -= dt; if (boom[i] <= 0) { dead[i] = .3f + rnd.nextFloat() * 1.0f; continue; } }
            px[i] += pvx[i] * dt; py[i] += pvy[i] * dt;
            float fk = boom[i] > 0 ? .975f : .992f;
            pvx[i] *= fk; pvy[i] *= fk;
            float spd = (float) Math.hypot(pvx[i], pvy[i]);
            if (spd < 10 * dp && boom[i] <= 0) { float a = rnd.nextFloat() * 6.28f; pvx[i] += (float) Math.cos(a) * 6 * dp; pvy[i] += (float) Math.sin(a) * 6 * dp; }
            if (px[i] < -20) px[i] = w + 20; else if (px[i] > w + 20) px[i] = -20;
            if (py[i] < -20) py[i] = h + 20; else if (py[i] > h + 20) py[i] = -20;
            fade[i] = Math.min(1f, fade[i] + dt * 1.5f);
            float bk = boom[i] > 0 ? boom[i] / .9f : 0;
            float r = pr[i] * (1 + treb * .6f + beatFlash * .9f + bk * 3.5f);
            float hue = pc[i] == 1 ? h2 : h1;
            if (spd > 30 * dp) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(Math.max(1.5f * dp, r * .8f));
                p.setColor(hsv(hue, .8f, 1f, (int) (fade[i] * (60 + 160 * bk))));
                c.drawLine(px[i], py[i], px[i] - pvx[i] * .06f, py[i] - pvy[i] * .06f, p);
                p.setStrokeCap(Paint.Cap.BUTT);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(hsv(hue, .9f, 1f, (int) (fade[i] * (35 + treb * 50 + beatFlash * 60 + bk * 130))));
            c.drawCircle(px[i], py[i], r * (2.3f + bk), p);
            p.setColor(hsv(hue, 1f - bk * .8f, 1f, (int) (255 * fade[i] * (.55f + beatFlash * .3f + bk * .45f))));
            c.drawCircle(px[i], py[i], r, p);
        }
        c.restore();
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

    // ---------- vue 5 : ascension en pixel art, générée par la musique ----------
    private int hs(float h, float sat, float v) { return hsv(h, sat, v, 255); }
    private void fr(int x0, int y0, int x1, int y1, int col) { pxp.setColor(col); pbc.drawRect(x0, y0, x1, y1, pxp); }
    private int sxp(float wx) { return Math.round(wx - camX + BW / 2f) + shx; }
    private int syp(float wy) { return Math.round(wy - camY + BH * .62f) + shy; }

    private float landX(int i) { return plx[i] + (pls[i] == 1 ? plw[i] * .25f : (pls[i] == 2 ? -plw[i] * .25f : 0f)); }

    /** La structure du niveau change avec le thème : montagne = on monte, cavernes = on descend, néon = on court vers la droite. */
    private void genPlat() {
        int last = pn - 1;
        float pit = an.pitch, bb = an.bass, dx, dy, wd;
        if (theme == 2) {
            dx = 22 + rnd.nextFloat() * 20 + bb * 14;
            dy = Math.max(-22f, Math.min(22f, (0 - ply[last]) * .5f)) + (rnd.nextFloat() - .5f) * 22 - (pit - .5f) * 12;
            wd = (4 + rnd.nextInt(3)) * TS;
        } else if (theme == 1) {
            float dirx = plx[last] > 60 ? -1 : (plx[last] < -60 ? 1 : (rnd.nextBoolean() ? 1 : -1));
            dx = dirx * (20 + rnd.nextFloat() * 22 + bb * 14);
            dy = 8 + (1 - pit) * 26 + rnd.nextFloat() * 8;
            wd = (3 + rnd.nextInt(2)) * TS;
        } else {
            float dirx = plx[last] > 70 ? -1 : (plx[last] < -70 ? 1 : (rnd.nextBoolean() ? 1 : -1));
            dx = dirx * (26 + rnd.nextFloat() * 26 + bb * 16);
            dy = rnd.nextFloat() < .1f ? 8 : -(8 + pit * 30 + rnd.nextFloat() * 8);
            wd = (3 + rnd.nextInt(3)) * TS;
        }
        plx[pn] = plx[last] + dx; ply[pn] = ply[last] + dy; plw[pn] = wd;
        byte sp = 0;
        if (pn > 2 && bb > .6f && rnd.nextFloat() < .4f && wd >= 4 * TS) sp = (byte) (rnd.nextBoolean() ? 1 : 2);
        pls[pn] = sp; plb[pn] = an.treble > .5f && rnd.nextFloat() < .55f; plhue[pn] = h1 + (h2 - h1) * pit; plflash[pn] = 0; pn++;
    }

    private void resetWorld() {
        plx[0] = 0; ply[0] = 0; plw[0] = 5 * TS; pls[0] = 0; plb[0] = false; plhue[0] = h1; plflash[0] = 0; pn = 1; ci = 0; hopping = false;
        for (int i = 0; i < 10; i++) genPlat();
        heroX = 0; heroY = 0; camX = 0; camY = 0;
        for (int i = 0; i < 7; i++) { scx[i] = 0; scy[i] = -4; }
    }

    private void compact() {
        int k = Math.max(0, ci - 6), n = pn - k;
        System.arraycopy(plx, k, plx, 0, n); System.arraycopy(ply, k, ply, 0, n); System.arraycopy(plw, k, plw, 0, n);
        System.arraycopy(plhue, k, plhue, 0, n); System.arraycopy(plflash, k, plflash, 0, n); System.arraycopy(pls, k, pls, 0, n); System.arraycopy(plb, k, plb, 0, n);
        pn = n; ci -= k;
    }

    private void spark(float wx, float wy, int n, int col, float spd) {
        int k = 0;
        for (int i = 0; i < NSP && k < n; i++) {
            if (sl[i] > 0) continue;
            float a = rnd.nextFloat() * 6.283f, sp = spd * (.4f + rnd.nextFloat());
            spx[i] = wx; spy[i] = wy; svx[i] = (float) Math.cos(a) * sp; svy[i] = (float) Math.sin(a) * sp - 12; sl[i] = 1f; spc[i] = col; k++;
        }
    }

    private void drawCube(Canvas c, int w, int h, float dt) {
        // facteur ENTIER : chaque gros pixel = PS pixels d'écran. On dessine des rectangles directement (aucun lissage possible).
        int ps = Math.max(4, Math.round(2.1f * dp));
        int nbw = Math.max(80, w / ps), nbh = Math.max(80, h / ps);
        if (nbw != BW || nbh != BH || ps != PS || !starsInit) {
            PS = ps; BW = nbw; BH = nbh; starsInit = true;
            for (int i = 0; i < 70; i++) { stx[i] = rnd.nextFloat(); sty[i] = rnd.nextFloat(); snx[i] = rnd.nextFloat() * BW; sny[i] = rnd.nextFloat() * BH; }
        }
        if (!pinit) { resetWorld(); pinit = true; }
        int th = Math.max(0, Math.min(2, theme));

        // le héros saute à chaque temps (détecté, ou métronome au tempo estimé si la détection se tait)
        if (!hopping && ((beatNow && np.playing) || hopReq)) {
            if (pn > MAXP - 20) compact();
            while (pn - ci < 8) genPlat();
            hopTarget = ci + 1;
            hx0 = heroX; hy0 = heroY; hx1 = landX(hopTarget); hy1 = ply[hopTarget];
            float rise = hy0 - hy1, dist = Math.abs(hx1 - hx0);
            hopDash = rise > 26 || dist > 44;
            hArc = hopDash ? 4 : Math.max(12, 10 + Math.max(0f, rise) * .35f + dist * .2f);
            hopDur = Math.max(.2f, Math.min(.5f, beatInterval * .8f)) * (hopDash ? .75f : 1f);
            hopU = 0; hopping = true; faceDir = hx1 >= hx0 ? 1 : -1;
            if (hopDash) { shakeP = 1f; spark(heroX, heroY - 4, 8, 0xFF7FE7FF, 60); } else spark(heroX, heroY, 3, 0xFFFFFFFF, 26);
        }
        hopReq = false;
        if (hopping) {
            hopU += dt / hopDur;
            float u = Math.min(1f, hopU), e = hopDash ? 1 - (1 - u) * (1 - u) : u;
            heroX = hx0 + (hx1 - hx0) * e;
            heroY = hy0 + (hy1 - hy0) * e - 4 * hArc * u * (1 - u);
            if (hopDash) { for (int i = 5; i > 0; i--) { ghx[i] = ghx[i - 1]; ghy[i] = ghy[i - 1]; ghl[i] = ghl[i - 1]; } ghx[0] = heroX; ghy[0] = heroY; ghl[0] = 1f; }
            if (plb[hopTarget] && Math.hypot(heroX - plx[hopTarget], heroY - 4 - (ply[hopTarget] - 18)) < 13) {
                plb[hopTarget] = false; berries++; spark(plx[hopTarget], ply[hopTarget] - 18, 12, 0xFFFF5D6C, 50);
            }
            if (hopU >= 1f) {
                ci = hopTarget; heroX = hx1; heroY = hy1; hopping = false; squash = 1f; jumps++; plflash[ci] = 1f;
                if (plb[ci]) { plb[ci] = false; berries++; spark(plx[ci], ply[ci] - 18, 12, 0xFFFF5D6C, 50); }
                spark(heroX, heroY, 7, 0xFFEAF4FF, 32); shakeP = Math.max(shakeP, hopDash ? .8f : .25f);
            }
        } else {
            // en attendant le prochain temps : le héros "respire" au tempo
            float ph = Math.min(1f, clock / beatInterval);
            heroY = ply[ci] + (float) Math.sin(ph * 6.2832f) * .5f;
            squash = Math.max(squash, .35f * (1 - ph) * (np.playing ? 1 : 0));
        }
        squash = Math.max(0, squash - dt * 7f);
        shakeP = Math.max(0, shakeP - dt * 4f);
        for (int i = 0; i < 6; i++) ghl[i] = Math.max(0, ghl[i] - dt * 4f);
        if (th == 2) { camX += (heroX + BW * .15f - camX) * Math.min(1, dt * 4); camY += (heroY * .6f - camY) * Math.min(1, dt * 3); }
        else { camX += (heroX * .5f - camX) * Math.min(1, dt * 3); camY += (heroY - camY) * Math.min(1, dt * 3.5f); }
        shx = shakeP > 0 ? Math.round((rnd.nextFloat() - .5f) * 5f * shakeP) : 0; shy = shakeP > 0 ? Math.round((rnd.nextFloat() - .5f) * 5f * shakeP) : 0;
        for (int i = Math.max(0, ci - 12); i < pn; i++) plflash[i] = Math.max(0, plflash[i] - dt * 1.6f);
        int meters = th == 0 ? Math.max(0, (int) (-ply[ci] / 4f)) : (th == 1 ? Math.max(0, (int) (ply[ci] / 4f)) : Math.max(0, (int) (plx[ci] / 4f)));
        float ch = th == 0 ? h1 + meters * .06f : (th == 1 ? h1 + meters * .05f : 280 + (h1 % 70));

        pbc = c;
        int ox = (w - BW * PS) / 2, oy = (h - BH * PS) / 2;
        c.save(); c.translate(ox, oy); c.scale(PS, PS); c.clipRect(0, 0, BW, BH);
        pxp.setAntiAlias(false); pxp.setFilterBitmap(false); pxp.setStyle(Paint.Style.FILL);

        // ---- décor ----
        if (th == 0) {
            for (int k = 0; k < 10; k++) fr(0, BH * k / 10, BW, BH * (k + 1) / 10, hs(ch, .55f, .07f + .028f * k + beatFlash * .02f));
        } else if (th == 1) {
            for (int k = 0; k < 10; k++) fr(0, BH * k / 10, BW, BH * (k + 1) / 10, hs(ch, .5f, .03f + .018f * k + beatFlash * .02f));
        } else {
            for (int k = 0; k < 10; k++) fr(0, BH * k / 10, BW, BH * (k + 1) / 10, hs(ch + k * 4, .65f, .07f + .045f * k + beatFlash * .02f));
        }
        if (th != 1) for (int i = 0; i < 70; i++) {
            int bx = (int) (((stx[i] * BW - camX * .05f) % BW + BW) % BW), by = (int) (((sty[i] * BH - camY * .08f) % (BH * .6f) + BH * .6f) % (BH * .6f));
            boolean tw = ((i * 7 + (int) (tNow * 3 + an.treble * 4)) % 9) == 0;
            fr(bx, by, bx + 1, by + 1, hsv(0, 0, 1, tw ? 70 : 190));
        }
        if (th == 0) {
            for (int x = 0; x < BW; x += 3) {
                float v = bs[Math.min(31, x * 32 / BW)];
                int len = (int) (6 + v * BH * .26f);
                fr(x, 0, x + 2, len, hsv(ch + x * .25f, .7f, 1f, 38));
                fr(x, Math.max(0, len - 3), x + 2, len, hsv(ch + x * .25f + 20, .5f, 1f, 70));
            }
            for (int layer = 0; layer < 2; layer++) {
                int base = (int) (BH * (.80f - layer * .08f) + (-camY) * (.16f - layer * .05f));
                if (base < BH + 60) {
                    for (int x = 0; x < BW; x++) {
                        float hv = 22 * (float) Math.sin(x * .045f + 1 + layer * 2) + 14 * (float) Math.sin(x * .11f + 2) + bs[Math.min(31, x * 32 / BW)] * 30 + 40 - layer * 14;
                        int top = base - (int) hv;
                        fr(x, top, x + 1, BH, hs(ch + 20, .45f, .16f + layer * .06f));
                        if (hv > 38) fr(x, top, x + 1, top + 2, hs(ch, .1f, .85f));
                    }
                }
            }
            for (int i = 0; i < 7; i++) {
                int cy2 = (int) ((((i * 83 - camY * .5f) % (BH + 40)) + BH + 40) % (BH + 40)) - 20, cx2 = (int) (((i * 61 + tNow * 3 * (i % 3 + 1)) % (BW + 60))) - 30;
                fr(cx2, cy2, cx2 + 34, cy2 + 4, hsv(0, 0, 1, 34)); fr(cx2 + 6, cy2 - 3, cx2 + 26, cy2, hsv(0, 0, 1, 34)); fr(cx2 + 12, cy2 + 4, cx2 + 40, cy2 + 7, hsv(0, 0, 1, 24));
            }
        } else if (th == 1) {
            // stalactites qui pendent du plafond, longueur = spectre
            for (int x = 0; x < BW; x += 4) {
                int len = (int) (8 + 10 * (float) Math.abs(Math.sin(x * .13f + 1)) + bs[Math.min(31, x * 32 / BW)] * BH * .12f);
                for (int r = 0; r < len; r += 2) { int ww = Math.max(1, 4 - r * 4 / len); fr(x + (4 - ww) / 2, r, x + (4 - ww) / 2 + ww, r + 2, hs(ch, .3f, .12f + (r == len - 2 ? .12f : 0))); }
            }
            // lave au fond, qui ondule avec les graves
            for (int x = 0; x < BW; x++) {
                int top = BH - 8 - (int) (bs[Math.min(31, x * 32 / BW)] * 16 + 3 * Math.sin(x * .2f + tNow * 3));
                fr(x, top, x + 1, BH, hs(18, .9f, .55f)); fr(x, top, x + 1, top + 1, hs(40, .6f, 1f));
            }
        } else {
            // soleil rétro, puis deux rangées de gratte-ciel qui défilent
            int sxn = (int) (BW * .7f - camX * .03f), syn = (int) (BH * .42f);
            for (int dy = -22; dy <= 22; dy++) {
                if (dy > 0 && dy % 6 < 2) continue;
                int half = (int) Math.sqrt(484 - dy * dy);
                fr(sxn - half, syn + dy, sxn + half, syn + dy + 1, hs(335 + dy * .9f, .8f, 1f));
            }
            for (int layer = 0; layer < 2; layer++) {
                float par = .12f + layer * .18f;
                int baseY = (int) (BH * .86f);
                for (int x = 0; x < BW; x += 6) {
                    int col = (int) Math.floor((x + camX * par) / 6f);
                    int hh = (col * 2654435) & 0x7fffffff;
                    int bh = 18 + (hh % 5) * 9 + layer * 6;
                    fr(x, baseY - bh, x + 6, BH, hs(ch, .5f, .10f + layer * .06f));
                    for (int wy = baseY - bh + 3; wy < baseY - 3; wy += 5) {
                        int w2 = ((col * 31 + wy * 17) & 0x7fffffff) % 100;
                        if (w2 < 12 + bs[Math.min(31, (col & 31))] * 40) fr(x + 1, wy, x + 3, wy + 2, hsv(ch + 60, .5f, 1f, 200));
                    }
                }
            }
        }
        // neige / braises / pluie
        for (int i = 0; i < 70; i++) {
            if (th == 0) { sny[i] += dt * (10 + (i % 5) * 5 + an.treble * 30); snx[i] += (float) Math.sin(tNow * 1.3f + i) * dt * 6; }
            else if (th == 1) { sny[i] -= dt * (8 + (i % 5) * 5); snx[i] += (float) Math.sin(tNow * 1.7f + i) * dt * 8; }
            else { sny[i] += dt * (110 + (i % 4) * 30); snx[i] -= dt * 25; }
            if (sny[i] > BH) { sny[i] = 0; snx[i] = rnd.nextFloat() * BW; }
            if (sny[i] < 0) { sny[i] = BH; snx[i] = rnd.nextFloat() * BW; }
            int fx = ((int) snx[i] % BW + BW) % BW;
            if (th == 0) fr(fx, (int) sny[i], fx + 1, (int) sny[i] + 1, hsv(0, 0, 1, 150));
            else if (th == 1) fr(fx, (int) sny[i], fx + 1, (int) sny[i] + 1, hsv(30, .8f, 1f, 170));
            else fr(fx, (int) sny[i], fx + 1, (int) sny[i] + 4, hsv(ch + 40, .3f, 1f, 90));
        }

        // plates-formes
        for (int i = Math.max(0, ci - 14); i < Math.min(pn, ci + 12); i++) {
            int x0 = sxp(plx[i] - plw[i] / 2), x1 = sxp(plx[i] + plw[i] / 2), sy = syp(ply[i]);
            if (x1 < -4 || x0 > BW + 4 || sy < -24 || sy > BH + 4) continue;
            float hue = plhue[i], fl = plflash[i] + (Math.abs(i - ci) < 3 ? beatFlash * .12f : 0f);
            if (th == 0) {
                fr(x0, sy, x1, sy + 16, hs(hue, .35f, .30f + fl * .25f));
                fr(x0, sy + 10, x1, sy + 16, hs(hue, .4f, .22f + fl * .2f));
                for (int d = 0; d < 9; d++) {
                    int hh = (i * 7919 + d * 104729) & 0x7fffffff;
                    int dx = x0 + 1 + hh % Math.max(1, x1 - x0 - 3), dy = sy + 4 + (hh / 13) % 10;
                    fr(dx, dy, dx + 2, dy + 1, hs(hue, .35f, .42f + fl * .2f));
                }
                fr(x0, sy, x0 + 1, sy + 16, hs(hue, .3f, .46f + fl * .2f));
                fr(x1 - 1, sy, x1, sy + 16, hs(hue, .5f, .18f));
                fr(x0 - 1, sy - 2, x1 + 1, sy + 2, hs(hue, .15f, .95f));
                fr(x0, sy + 2, x1, sy + 3, hs(hue, .3f, .72f));
                fr(x0 + 3, sy + 16, x0 + 4, sy + 19, hs(hue, .2f, .75f)); fr(x1 - 6, sy + 16, x1 - 5, sy + 20, hs(hue, .2f, .75f));
            } else if (th == 1) {
                fr(x0, sy, x1, sy + 14, hs(hue, .25f, .20f + fl * .2f));
                for (int d = 0; d < 8; d++) {
                    int hh = (i * 7919 + d * 104729) & 0x7fffffff;
                    int dx = x0 + 1 + hh % Math.max(1, x1 - x0 - 3), dy = sy + 3 + (hh / 13) % 9;
                    fr(dx, dy, dx + 2, dy + 1, hs(hue, .3f, (hh & 1) == 0 ? .12f : .30f));
                }
                fr(x0 - 1, sy - 1, x1 + 1, sy + 2, hs(hue, .3f, .42f + fl * .25f));
                fr(x0, sy + 12, x1, sy + 14, hs(hue, .3f, .10f));
                int cx1 = x0 + 4, cx2 = x1 - 6;
                for (int q = 0; q < 2; q++) {
                    int cxq = q == 0 ? cx1 : cx2;
                    int cc = hsv(hue + 150, .8f, 1f, 255);
                    fr(cxq, sy - 6, cxq + 2, sy - 1, cc); fr(cxq - 1, sy - 4, cxq + 3, sy - 1, cc); fr(cxq, sy - 6, cxq + 1, sy - 5, 0xFFFFFFFF);
                }
                fr(x0 + 5, sy + 14, x0 + 6, sy + 17, hs(hue, .3f, .3f));
            } else {
                fr(x0, sy, x1, BH + 2, hs(hue, .4f, .13f + fl * .1f));
                for (int yy = sy + 5, row = 0; yy < sy + 5 + 14 * 6 && yy < BH; yy += 6, row++) {
                    for (int xx = x0 + 3; xx < x1 - 3; xx += 5) {
                        int hh = ((i * 31 + xx * 7 + row * 131) & 0x7fffffff) % 100;
                        if (hh < 28 + bs[Math.min(31, (xx / 3 + row) & 31)] * 60) fr(xx, yy, xx + 3, yy + 3, hsv(hue + (hh % 3) * 25, .6f, 1f, 230));
                    }
                }
                fr(x0 - 1, sy - 1, x1 + 1, sy + 1, hsv(hue, .7f, 1f, 255));
                fr(x0 - 1, sy + 1, x1 + 1, sy + 4, hsv(hue, .7f, 1f, (int) (40 + fl * 90)));
                if (i % 3 == 0) { int ax = x0 + 4; fr(ax, sy - 9, ax + 1, sy - 1, hs(hue, .3f, .6f)); fr(ax, sy - 10, ax + 1, sy - 9, hsv(0, .9f, 1f, ((int) (tNow * 3) % 2 == 0) ? 255 : 90)); }
            }
            if (fl > .02f && th != 2) fr(x0, sy - 3, x1, sy - 2, hsv(hue, .2f, 1f, (int) (Math.min(1f, fl) * 220)));
            if (pls[i] != 0) {
                int half = (x1 - x0) / 2, sx0 = pls[i] == 1 ? x0 + 1 : x1 - half;
                for (int k = 0; k + 4 <= half; k += 4) {
                    for (int r = 0; r < 6; r++) {
                        int ww = Math.min(4, 1 + r);
                        fr(sx0 + k + 2 - ww / 2, sy - 6 + r, sx0 + k + 2 + (ww + 1) / 2, sy - 5 + r, r > 3 ? hs(210, .3f, .85f) : hs(210, .15f, 1f));
                    }
                }
            }
            if (plb[i]) {
                int bx = sxp(plx[i]), by = syp(ply[i] - 18 + (float) Math.sin(tNow * 4 + i) * 1.5f);
                fr(bx - 2, by - 3, bx + 3, by + 3, 0xFFFF4B5C); fr(bx - 1, by + 3, bx + 2, by + 4, 0xFFFF4B5C);
                fr(bx - 1, by - 5, bx + 2, by - 3, 0xFF5BDA6A); fr(bx - 1, by - 2, bx, by - 1, 0xFFFFD0D5); fr(bx + 1, by, bx + 2, by + 1, 0xFFFFD0D5);
            }
        }

        // héros : un cube avec une écharpe (bleue après une glissade)
        for (int i = 5; i >= 0; i--) {
            if (ghl[i] <= 0) continue;
            int gx2 = sxp(ghx[i]), gy2 = syp(ghy[i]);
            fr(gx2 - 4, gy2 - 8, gx2 + 4, gy2, hsv(190, .6f, 1f, (int) (ghl[i] * 110)));
        }
        float ax = heroX - faceDir * 3.5f, ay = heroY - 4f;
        scx[0] = ax; scy[0] = ay;
        for (int i = 1; i < 7; i++) {
            scx[i] += (scx[i - 1] - faceDir * 2.6f - scx[i]) * Math.min(1, dt * 16);
            scy[i] += (scy[i - 1] + .8f + (float) Math.sin(tNow * 9 + i) * .6f - scy[i]) * Math.min(1, dt * 16);
        }
        int scarf = hopDash && hopping ? 0xFF59C8FF : 0xFFFF5C6E;
        for (int i = 0; i < 7; i++) { int qx = sxp(scx[i]), qy = syp(scy[i]); int sz = i < 3 ? 2 : 1; fr(qx - 1, qy - 1, qx - 1 + sz + 1, qy - 1 + sz, scarf); }
        int hx = sxp(heroX), hy = syp(heroY);
        fr(hx - 4, hy, hx + 5, hy + 2, 0x66000000);
        int sq = Math.round(squash * 2f), bw2 = 8 + sq, bh2 = 8 - sq, bx0 = hx - bw2 / 2, by0 = hy - bh2;
        fr(bx0, by0, bx0 + bw2, by0 + bh2, hs(h1, .7f, 1f));
        fr(bx0, by0, bx0 + bw2, by0 + 1, hs(h1, .2f, 1f));
        fr(bx0, by0 + bh2 - 1, bx0 + bw2, by0 + bh2, hs(h1, .85f, .6f));
        fr(bx0 + 2, by0 + 3, bx0 + bw2 - 2, by0 + bh2 - 2, hs(h2, .85f, .95f));
        blinkT -= dt; if (blinkT < -.12f) blinkT = 1.5f + rnd.nextFloat() * 2f;
        int eh = blinkT < 0 ? 1 : 2, ex = faceDir > 0 ? 1 : 0;
        fr(bx0 + 1 + ex, by0 + 2, bx0 + 2 + ex, by0 + 2 + eh, 0xFF0A0A0D); fr(bx0 + bw2 - 3 + ex, by0 + 2, bx0 + bw2 - 2 + ex, by0 + 2 + eh, 0xFF0A0A0D);

        for (int i = 0; i < NSP; i++) {
            if (sl[i] <= 0) continue;
            sl[i] -= dt * 2.4f; spx[i] += svx[i] * dt; spy[i] += svy[i] * dt; svy[i] += 90 * dt;
            int ex2 = sxp(spx[i]), ey2 = syp(spy[i]);
            fr(ex2, ey2, ex2 + 1, ey2 + 1, (spc[i] & 0x00FFFFFF) | ((int) (Math.max(0, sl[i]) * 255) << 24));
        }
        if (beatFlash > 0) fr(0, 0, BW, BH, hsv(0, 0, 1, (int) (beatFlash * 22)));
        c.restore();

        p.setStyle(Paint.Style.FILL); p.setColor(0x77000000);
        c.drawRoundRect(16 * dp, h - 222 * dp, w - 16 * dp, h - 104 * dp, 14 * dp, 14 * dp, p);
        String lab = th == 0 ? "Altitude " : (th == 1 ? "Profondeur " : "Distance ");
        fit(c, lab + meters + " m   Fraises " + berries + "   " + Math.round(60f / beatInterval) + " BPM", 24 * dp, 118 * dp, w * .85f, 15 * dp, 0xE6F4EFE8, false, false);
        if (nameT > 0f) fit(c, THEMES[th] + " — il joue seul, au tempo. Touche pour sauter", w / 2f, 140 * dp, w - 32 * dp, 12 * dp, Color.argb((int) (Math.min(1f, nameT) * 180), 244, 239, 232), false, true);
        drawInfo(c, w / 2f, h - 190 * dp, w - 40 * dp, false, true);
    }

    // ---------- vue 6 : tunnel ----------
    private void drawTunnel(Canvas c, int w, int h, float dt) {
        gx += (tiltX - gx) * Math.min(1, dt * 4); gy += (tiltY - gy) * Math.min(1, dt * 4);
        if (tcx < 0) { tcx = w / 2f; tcy = h * .42f; for (int i = 0; i < NS; i++) { sa[i] = rnd.nextFloat() * 6.283f; sz[i] = rnd.nextFloat(); } }
        float fx = touching ? (tx - w / 2f) / w : 0f, fy = touching ? (ty - h / 2f) / h : 0f;
        float gtx = w / 2f + (gx * .6f + fx) * w * .22f, gty = h * .42f + ((gy - .6f) * .8f + fy) * h * .16f;
        tcx += (gtx - tcx) * Math.min(1, dt * 5); tcy += (gty - tcy) * Math.min(1, dt * 5);
        float lv = Math.min(1f, an.level * 6f);
        tz += dt * (np.playing ? .10f + lv * .55f + bassS * .22f : .03f);
        float maxR = (float) Math.hypot(w, h) * .62f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(tcx, tcy, maxR * .35f, hsv(h2, .8f, 1f, (int) (50 + 130 * bassS + 60 * beatFlash)), 0, Shader.TileMode.CLAMP));
        c.drawCircle(tcx, tcy, maxR * .35f, p);
        p.setShader(null);
        // étoiles qui filent
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < NS; i++) {
            sz[i] += dt * (.25f + lv * 1.6f + bassS * .5f);
            if (sz[i] > 1f) { sz[i] = 0; sa[i] = rnd.nextFloat() * 6.283f; }
            float z0 = Math.max(0, sz[i] - .05f - lv * .08f), z1 = sz[i];
            float r0 = maxR * z0 * z0, r1 = maxR * z1 * z1;
            p.setStrokeWidth((1 + 2.5f * z1) * dp);
            p.setColor(hsv(h1 + (h2 - h1) * z1, .3f, 1f, (int) (255 * Math.min(1f, z1 * 1.5f))));
            c.drawLine(tcx + (float) Math.cos(sa[i]) * r0, tcy + (float) Math.sin(sa[i]) * r0, tcx + (float) Math.cos(sa[i]) * r1, tcy + (float) Math.sin(sa[i]) * r1, p);
        }
        // anneaux hexagonaux qui viennent vers toi
        int NRG = 16, sides = 6;
        for (int i = 0; i < NRG; i++) {
            float z = ((i / (float) NRG) + tz) % 1f, zz = z * z;
            float r = maxR * zz;
            float cxi = w / 2f * zz + tcx * (1 - zz), cyi = h / 2f * zz + tcy * (1 - zz);
            float rot = tz * 2.2f + gx * .6f + i * .05f;
            path.reset();
            for (int j = 0; j <= sides; j++) {
                float rv = r * (1f + .30f * bs[(j * 5 + i) % 32] + beatFlash * .16f * (1 - z));
                double a = rot + j * 6.2832 / sides;
                float x = cxi + (float) Math.cos(a) * rv, y = cyi + (float) Math.sin(a) * rv;
                if (j == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            int a0 = (int) (255 * Math.min(1f, z / .15f));
            float hue = h1 + (h2 - h1) * z;
            p.setStrokeWidth((4 + 14 * z) * dp); p.setColor(hsv(hue, .85f, 1f, a0 / 6));
            c.drawPath(path, p);
            p.setStrokeWidth((1 + 5 * z) * dp); p.setColor(hsv(hue, .6f, 1f, a0));
            c.drawPath(path, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        drawInfo(c, w / 2f, h - 190 * dp, w - 40 * dp, false, true);
    }

    // ---------- vue 7 : orbe 3D filaire ----------
    private void initOrb() {
        for (int i = 0; i < NO; i++) {
            float y = 1f - 2f * (i + .5f) / NO, r = (float) Math.sqrt(1 - y * y), th = i * 2.3999632f;
            opx[i] = (float) Math.cos(th) * r; opy[i] = y; opz[i] = (float) Math.sin(th) * r;
            oband[i] = Math.min(31, (int) ((y * .5f + .5f) * 32));
        }
        boolean[][] seen = new boolean[NO][NO];
        int[] pa = new int[NO * 3], pb = new int[NO * 3];
        int n = 0;
        for (int i = 0; i < NO; i++) {
            int[] best = {-1, -1, -1}; float[] bd = {1e9f, 1e9f, 1e9f};
            for (int j = 0; j < NO; j++) {
                if (j == i) continue;
                float dx = opx[i] - opx[j], dy = opy[i] - opy[j], dz = opz[i] - opz[j], d = dx * dx + dy * dy + dz * dz;
                for (int k = 0; k < 3; k++) {
                    if (d < bd[k]) { for (int m = 2; m > k; m--) { bd[m] = bd[m - 1]; best[m] = best[m - 1]; } bd[k] = d; best[k] = j; break; }
                }
            }
            for (int k = 0; k < 3; k++) {
                int j = best[k]; if (j < 0) continue;
                int a = Math.min(i, j), b = Math.max(i, j);
                if (seen[a][b]) continue;
                seen[a][b] = true; pa[n] = a; pb[n] = b; n++;
            }
        }
        pairA = pa; pairB = pb; npairs = n; orbInit = true;
    }

    private void drawOrb(Canvas c, int w, int h, float dt) {
        if (!orbInit) initOrb();
        gx += (tiltX - gx) * Math.min(1, dt * 4); gy += (tiltY - gy) * Math.min(1, dt * 4);
        boolean land = w > h;
        orbCx = land ? w * .32f : w / 2f; orbCy = land ? h / 2f : h * .38f; orbR = Math.min(w, h) * .30f;
        if (drag != 3) { orbRy += (orbVy + .35f + gx * .5f) * dt; orbVy *= Math.max(0, 1 - dt * 1.5f); }
        float tgtX = .35f + (gy - .6f) * .5f;
        if (drag != 3) orbRx += (tgtX - orbRx) * Math.min(1, dt * 2);
        float cy = (float) Math.cos(orbRy), sy = (float) Math.sin(orbRy), cx = (float) Math.cos(orbRx), sx = (float) Math.sin(orbRx);
        float pulse = 1f + beatFlash * .08f + bassS * .06f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(orbCx, orbCy, orbR * 1.1f, hsv(h1, .8f, 1f, (int) (40 + 120 * bassS + 50 * beatFlash)), 0, Shader.TileMode.CLAMP));
        c.drawCircle(orbCx, orbCy, orbR * 1.1f, p);
        p.setShader(null);
        for (int i = 0; i < NO; i++) {
            float r = 1f + .42f * bs[oband[i]];
            float x1 = opx[i] * cy + opz[i] * sy, z1 = -opx[i] * sy + opz[i] * cy;
            float y2 = opy[i] * cx - z1 * sx, z2 = opy[i] * sx + z1 * cx;
            float persp = 1f / (1f - z2 * .28f);
            sxs[i] = orbCx + x1 * r * orbR * pulse * persp; sys[i] = orbCy + y2 * r * orbR * pulse * persp; sds[i] = (z2 + 1f) / 2f;
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp);
        for (int k = 0; k < npairs; k++) {
            int a = pairA[k], b = pairB[k];
            float d = (sds[a] + sds[b]) / 2f;
            float act = Math.max(bs[oband[a]], bs[oband[b]]);
            p.setColor(hsv(h1 + (h2 - h1) * oband[a] / 31f, .75f, 1f, (int) (25 + 95 * d + 110 * act)));
            c.drawLine(sxs[a], sys[a], sxs[b], sys[b], p);
        }
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < NO; i++) {
            float act = bs[oband[i]];
            p.setColor(hsv(h1 + (h2 - h1) * oband[i] / 31f, .55f, 1f, (int) (60 + 195 * sds[i])));
            c.drawCircle(sxs[i], sys[i], (1.2f + 2.6f * sds[i] + 3f * act) * dp, p);
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((1.5f + 3 * beatFlash) * dp); p.setColor(hsv(h2, .6f, 1f, (int) (50 + 140 * beatFlash)));
        c.drawCircle(orbCx, orbCy, orbR * (1.45f + beatFlash * .12f), p);
        if (land) drawInfo(c, w * .56f, h * .40f, w * .38f, true, false);
        else drawInfo(c, w / 2f, h - 190 * dp, w - 40 * dp, false, true);
    }
}
