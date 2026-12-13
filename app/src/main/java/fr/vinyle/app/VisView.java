package fr.vinyle.app;

import android.content.Context;
import android.graphics.*;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/** Dessine les trois vues : vinyle, particules, fil. Un toucher change de vue. */
public class VisView extends View {
    public Runnable onNeedAccess;

    private final NowPlaying np;
    private final AudioAnalyzer an;
    private int mode = 0;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Random rnd = new Random();
    private final float[] hsv = new float[3];
    private final float dp;

    private long last = System.nanoTime();
    private float ang, speed, armA, h1 = 265, h2 = 315, pitchS = .5f, wph, bassS;
    private String key = "";
    private int seenBeat;

    // particules
    private static final int NP = 240;
    private final float[] px = new float[NP], py = new float[NP], pvx = new float[NP], pvy = new float[NP], pr = new float[NP],
            boom = new float[NP], dead = new float[NP], fade = new float[NP];
    private final int[] pc = new int[NP];
    private static final int NR = 8;
    private final float[] rx = new float[NR], ry = new float[NR], rr = new float[NR], rmax = new float[NR], rsp = new float[NR], rs = new float[NR];
    private final int[] rh = new int[NR];
    private int nr = 0, beatIdx = 0;
    private boolean inited;

    public VisView(Context c, NowPlaying np, AudioAnalyzer an) {
        super(c);
        this.np = np; this.an = an;
        dp = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(0xFF0A0A0D);
    }

    private int hsv(float h, float s, float v, int a) {
        hsv[0] = ((h % 360) + 360) % 360; hsv[1] = s; hsv[2] = v;
        return Color.HSVToColor(a, hsv);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP) {
            if (e.getY() < 90 * dp && !np.hasAccess && onNeedAccess != null) onNeedAccess.run();
            else mode = (mode + 1) % 3;
            invalidate();
        }
        return true;
    }

    private void newKey() {
        String k = np.title + "|" + np.artist;
        if (k.equals(key)) return;
        key = k;
        int h = k.hashCode() & 0x7fffffff;
        h1 = h % 360;
        h2 = (h1 + 40 + ((h >>> 9) % 110)) % 360;
    }

    @Override protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float dt = Math.min(.05f, (now - last) / 1e9f);
        last = now;
        int w = getWidth(), h = getHeight();
        if (!inited && w > 0) { for (int i = 0; i < NP; i++) respawn(i, w, h, true); inited = true; }
        an.playingHint = np.playing;
        newKey();
        bassS += (an.bass - bassS) * Math.min(1, dt * 12);

        // fond
        p.setStyle(Paint.Style.FILL);
        c.drawColor(0xFF0A0A0D);
        float rad = Math.max(w, h) * .75f;
        p.setShader(new RadialGradient(w * .25f, h * .3f, rad, hsv(h1, .7f, .35f, 190), 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * .8f, h * .85f, rad, hsv(h2, .7f, .3f, 170), 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        if (mode == 0) drawVinyl(c, w, h, dt);
        else if (mode == 1) drawParticles(c, w, h, dt);
        else drawWire(c, w, h, dt);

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
        CharSequence t = TextUtils.ellipsize(s, new android.text.TextPaint(tp), maxW, TextUtils.TruncateAt.END);
        c.drawText(t, 0, t.length(), x, y, tp);
    }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    private void drawInfo(Canvas c, float x, float y, float maxW, boolean big, boolean center) {
        String t = np.title.isEmpty() ? "Rien en lecture" : np.title;
        fit(c, t, x, y, maxW, (big ? 30 : 20) * dp, 0xFFF4EFE8, true, center);
        fit(c, np.artist, x, y + (big ? 30 : 24) * dp, maxW, (big ? 17 : 14) * dp, 0xE6F4EFE8, false, center);
        if (big) fit(c, np.album, x, y + 54 * dp, maxW, 13 * dp, 0x8CF4EFE8, false, center);
        long d = np.duration(), pos = np.position();
        float by = y + (big ? 76 : 50) * dp, bx = center ? x - maxW / 2 : x;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x24FFFFFF);
        c.drawRoundRect(bx, by, bx + maxW, by + 4 * dp, 3 * dp, 3 * dp, p);
        if (d > 0) {
            p.setShader(new LinearGradient(bx, 0, bx + maxW, 0, hsv(h1, .85f, 1f, 255), hsv(h2, .85f, 1f, 255), Shader.TileMode.CLAMP));
            c.drawRoundRect(bx, by, bx + maxW * Math.min(1f, pos / (float) d), by + 4 * dp, 3 * dp, 3 * dp, p);
            p.setShader(null);
            tp.setTypeface(Typeface.DEFAULT); tp.setTextSize(11 * dp); tp.setColor(0x8CF4EFE8);
            tp.setTextAlign(Paint.Align.LEFT); c.drawText(fmt(pos), bx, by + 18 * dp, tp);
            tp.setTextAlign(Paint.Align.RIGHT); c.drawText(fmt(d), bx + maxW, by + 18 * dp, tp);
        }
    }

    private void drawStatus(Canvas c, int w) {
        String s = null;
        if (!np.hasAccess) s = "Touche ici pour autoriser l'accès aux notifications (titre du morceau)";
        else if (an.source.equals("micro refusé") || an.source.equals("aucune")) s = "Autorise le micro pour réagir au son";
        if (s == null) return;
        fit(c, s, w / 2f, 52 * dp, w - 32 * dp, 12 * dp, 0xAAF4EFE8, false, true);
    }

    // ---------- vue 1 : vinyle ----------
    private void drawVinyl(Canvas c, int w, int h, float dt) {
        boolean land = w > h;
        float R = land ? Math.min(h * .42f, w * .27f) : Math.min(w * .43f, h * .29f);
        float cx = land ? w * .28f : w / 2f, cy = land ? h / 2f : 70 * dp + R;
        float tgt = np.playing ? 198f : 0f;
        speed += (tgt - speed) * Math.min(1, dt * (np.playing ? 1.6f : 2.2f));
        if (Math.abs(speed) < .3f && !np.playing) speed = 0;
        ang = (ang + speed * dt) % 360;
        armA += ((np.playing ? 1f : 0f) - armA) * Math.min(1, dt * 2.2f);

        c.save();
        c.translate(cx, cy);
        float sc = 1f + bassS * .012f;
        c.scale(sc, sc);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x66000000);
        c.drawCircle(0, 14 * dp, R, p);
        p.setShader(null);
        c.save();
        c.rotate(ang);
        p.setColor(0xFF101013);
        c.drawCircle(0, 0, R, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1f);
        p.setColor(0x16FFFFFF);
        for (float r = R * .36f; r < R * .97f; r += R * .03f) c.drawCircle(0, 0, r, p);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new SweepGradient(0, 0, new int[]{0, 0x30FFFFFF, 0, 0, 0x22FFFFFF, 0},
                new float[]{0f, .06f, .14f, .5f, .56f, .64f}));
        c.drawCircle(0, 0, R * .97f, p);
        p.setShader(null);
        // étiquette
        float lr = R * .34f;
        Bitmap art = np.art;
        if (art != null && !art.isRecycled()) {
            Path clip = new Path();
            clip.addCircle(0, 0, lr, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            int s = Math.min(art.getWidth(), art.getHeight());
            Rect src = new Rect((art.getWidth() - s) / 2, (art.getHeight() - s) / 2, (art.getWidth() + s) / 2, (art.getHeight() + s) / 2);
            c.drawBitmap(art, src, new RectF(-lr, -lr, lr, lr), p);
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
        c.save();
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
        c.restore();

        if (land) drawInfo(c, w * .56f, h * .42f, w * .38f, true, false);
        else drawInfo(c, w / 2f, cy + R + 56 * dp, w - 40 * dp, true, true);
    }

    // ---------- vue 2 : particules ----------
    private void respawn(int i, int w, int h, boolean rand) {
        float a = rnd.nextFloat() * 6.2832f, sp = (8 + rnd.nextFloat() * 26) * dp;
        px[i] = rnd.nextFloat() * w; py[i] = rnd.nextFloat() * h;
        pvx[i] = (float) Math.cos(a) * sp; pvy[i] = (float) Math.sin(a) * sp;
        pr[i] = (1f + rnd.nextFloat() * 2.4f) * dp; pc[i] = rnd.nextBoolean() ? 1 : 0;
        boom[i] = 0; dead[i] = 0; fade[i] = rand ? 1 : 0;
    }

    private void addRing(int w, int h, boolean strong) {
        if (nr >= NR) return;
        float big = Math.max(w, h);
        rx[nr] = strong ? w / 2f : rnd.nextFloat() * w;
        ry[nr] = strong ? h / 2f : rnd.nextFloat() * h;
        rr[nr] = 0;
        float k = .6f + Math.min(1f, an.bass) * .5f;
        rmax[nr] = (strong ? big * .9f : big * .45f) * (strong ? 1f : k);
        rsp[nr] = (strong ? big * 1.5f : big * .95f);
        rs[nr] = strong ? 1f : .55f;
        rh[nr] = (beatIdx % 2 == 0) ? 1 : 0;
        nr++;
    }

    private void drawParticles(Canvas c, int w, int h, float dt) {
        if (an.beatCount != seenBeat) {
            seenBeat = an.beatCount;
            beatIdx++;
            addRing(w, h, beatIdx % 4 == 1);
        }
        float treb = Math.min(1f, an.treble);
        p.setStyle(Paint.Style.STROKE);
        for (int k = nr - 1; k >= 0; k--) {
            rr[k] += rsp[k] * dt;
            float al = Math.max(0, 1 - rr[k] / rmax[k]) * rs[k];
            if (al <= 0) { // supprime en décalant
                for (int j = k; j < nr - 1; j++) { rx[j] = rx[j + 1]; ry[j] = ry[j + 1]; rr[j] = rr[j + 1]; rmax[j] = rmax[j + 1]; rsp[j] = rsp[j + 1]; rs[j] = rs[j + 1]; rh[j] = rh[j + 1]; }
                nr--; continue;
            }
            p.setStrokeWidth((2 + 10 * al) * dp);
            p.setColor(hsv(rh[k] == 1 ? h1 : h2, .8f, 1f, (int) (al * 180)));
            c.drawCircle(rx[k], ry[k], rr[k], p);
        }
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < NP; i++) {
            if (dead[i] > 0) { dead[i] -= dt; if (dead[i] <= 0) respawn(i, w, h, false); continue; }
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
            float fr = boom[i] > 0 ? .985f : .999f;
            pvx[i] *= fr; pvy[i] *= fr;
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
        drawInfo(c, w / 2f, h - 118 * dp, w - 40 * dp, false, true);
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
        float[] ws = {16 * dp, 7 * dp, 2.4f * dp};
        int[] al = {26, 56, 240};
        int[] lt = {60, 70, 100};
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int pass = 0; pass < 3; pass++) {
            path.reset();
            for (int x = -10; x <= w + 10; x += 6) {
                float env = (float) Math.sin(Math.PI * Math.min(1f, Math.max(0f, x / (float) w)));
                float y = y0 + env * amp * ((float) Math.sin(x * k + wph) + .45f * pitchS * (float) Math.sin(x * k * 2.3f - wph * 1.7f)
                        + .3f * (1 - pitchS) * (float) Math.sin(x * k * .5f + wph * .6f));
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
        drawInfo(c, w / 2f, h - 118 * dp, w - 40 * dp, false, true);
    }
}
