package fr.vinyle.app;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.Visualizer;
import android.os.Handler;
import android.os.Looper;

/**
 * Écoute le son et sort : graves / médiums / aigus (0..1), hauteur moyenne (0 grave .. 1 aigu), temps forts.
 * 1) essaie le son interne du téléphone (Visualizer, sans micro) ; 2) sinon bascule sur le micro.
 */
public class AudioAnalyzer {
    static final int N = 1024;

    public volatile float bass, mid, treble, level, pitch = .5f;
    public volatile long beatTime;
    public volatile int beatCount;
    public volatile String source = "aucune";
    public volatile boolean playingHint;
    public final float[] bands = new float[32];
    private final float[] mag = new float[N / 2];
    private float ref2 = 1e-5f;

    private Visualizer vis;
    private Thread micThread;
    private volatile boolean micRun;
    private volatile float sr = 44100f;
    private final float[] re = new float[N], im = new float[N], win = new float[N];
    private float ref = 1e-4f, avgBass;
    private long lastBeat;
    private volatile float maxSeen;
    private final Handler h = new Handler(Looper.getMainLooper());

    public AudioAnalyzer() {
        for (int i = 0; i < N; i++) win[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (N - 1)));
    }

    public void start() {
        stop();
        maxSeen = 0;
        if (startVisualizer()) h.postDelayed(watch, 6000);
        else startMic();
    }

    public void stop() {
        h.removeCallbacks(watch);
        stopVisualizer();
        micRun = false;
        source = "aucune";
    }

    /** Si le son interne reste muet alors que de la musique joue (appli qui bloque la capture), on passe au micro. */
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (vis == null) return;
            if (maxSeen < 0.004f && playingHint) { stopVisualizer(); startMic(); return; }
            h.postDelayed(this, 5000);
        }
    };

    private boolean startVisualizer() {
        try {
            vis = new Visualizer(0);
            vis.setEnabled(false);
            vis.setCaptureSize(N);
            float s = vis.getSamplingRate() / 1000f;
            sr = s < 8000 ? 44100f : s;
            final float[] buf = new float[N];
            vis.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer v, byte[] wf, int rate) {
                    int n = Math.min(N, wf.length);
                    for (int i = 0; i < n; i++) buf[i] = ((wf[i] & 0xff) - 128) / 128f;
                    process(buf);
                }
                @Override public void onFftDataCapture(Visualizer v, byte[] fft, int rate) { }
            }, Visualizer.getMaxCaptureRate(), true, false);
            vis.setEnabled(true);
            source = "son interne";
            return true;
        } catch (Throwable t) {
            stopVisualizer();
            return false;
        }
    }

    private void stopVisualizer() {
        if (vis != null) {
            try { vis.setEnabled(false); vis.release(); } catch (Throwable ignored) { }
            vis = null;
        }
    }

    private void startMic() {
        try {
            int min = AudioRecord.getMinBufferSize(44100, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            final AudioRecord ar = new AudioRecord(MediaRecorder.AudioSource.MIC, 44100,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, N * 4));
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) { ar.release(); source = "micro refusé"; return; }
            sr = 44100f;
            micRun = true;
            ar.startRecording();
            source = "micro";
            micThread = new Thread(new Runnable() {
                @Override public void run() {
                    short[] s = new short[N];
                    float[] f = new float[N];
                    while (micRun) {
                        int got = ar.read(s, 0, N);
                        if (got < N) continue;
                        for (int i = 0; i < N; i++) f[i] = s[i] / 32768f;
                        process(f);
                    }
                    try { ar.stop(); } catch (Throwable ignored) { }
                    ar.release();
                }
            }, "vinyle-mic");
            micThread.start();
        } catch (Throwable t) {
            source = "micro refusé";
        }
    }

    private void process(float[] x) {
        float e = 0;
        for (int i = 0; i < N; i++) { re[i] = x[i] * win[i]; im[i] = 0; e += x[i] * x[i]; }
        float lv = (float) Math.sqrt(e / N);
        level = lv;
        if (lv > maxSeen) maxSeen = lv;
        fft(re, im);
        float b = 0, m = 0, t = 0, ws = 0, fs = 0, binHz = sr / N;
        for (int k = 1; k < N / 2; k++) {
            float f = k * binHz, mg = (float) Math.sqrt(re[k] * re[k] + im[k] * im[k]) / N;
            mag[k] = mg;
            float p = mg * mg;
            if (f >= 30 && f < 200) b += p;
            else if (f >= 200 && f < 2000) m += p;
            else if (f >= 2000 && f < 9000) t += p;
            if (f >= 80 && f < 6000) { ws += mg; fs += mg * (float) Math.log(f); }
        }
        float[] raw = new float[32];
        float top = 0;
        for (int i = 0; i < 32; i++) {
            double f0 = 40 * Math.pow(300, i / 32.0), f1 = 40 * Math.pow(300, (i + 1) / 32.0);
            int k0 = Math.max(1, (int) Math.ceil(f0 / binHz)), k1 = Math.min(N / 2 - 1, Math.max(k0, (int) Math.floor(f1 / binHz)));
            float sum = 0;
            for (int k = k0; k <= k1; k++) sum += mag[k];
            raw[i] = sum / (k1 - k0 + 1) * (1f + i * 0.12f);
            if (raw[i] > top) top = raw[i];
        }
        ref2 = Math.max(ref2 * 0.997f, Math.max(top, 1e-5f));
        boolean quiet = lv < 0.003f;
        for (int i = 0; i < 32; i++) bands[i] = quiet ? 0f : (float) Math.sqrt(Math.min(1f, raw[i] / ref2));
        b = (float) Math.sqrt(b); m = (float) Math.sqrt(m); t = (float) Math.sqrt(t);
        ref = Math.max(Math.max(ref * 0.998f, 1e-5f), Math.max(b, Math.max(m, t)));
        if (lv < 0.003f) { bass = mid = treble = 0; avgBass *= .9f; return; }
        float nb = b / ref, nm = m / ref, nt = t / ref;
        bass = nb; mid = nm; treble = nt;
        if (ws > 0) {
            float c = fs / ws;
            float p = (c - (float) Math.log(80)) / ((float) Math.log(4000) - (float) Math.log(80));
            p = Math.max(0f, Math.min(1f, p));
            pitch += (p - pitch) * 0.25f;
        }
        avgBass = avgBass * 0.92f + nb * 0.08f;
        long now = System.currentTimeMillis();
        if (nb > avgBass * 1.35f + 0.08f && nb > 0.3f && now - lastBeat > 230) {
            lastBeat = now; beatTime = now; beatCount++;
        }
    }

    private static void fft(float[] re, float[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { float tr = re[i]; re[i] = re[j]; re[j] = tr; float ti = im[i]; im[i] = im[j]; im[j] = ti; }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            float wr = (float) Math.cos(ang), wi = (float) Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                float cr = 1, ci = 0;
                for (int k = 0; k < len / 2; k++) {
                    int a = i + k, b = i + k + len / 2;
                    float xr = re[b] * cr - im[b] * ci, xi = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - xr; im[b] = im[a] - xi;
                    re[a] += xr; im[a] += xi;
                    float ncr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = ncr;
                }
            }
        }
    }
}
