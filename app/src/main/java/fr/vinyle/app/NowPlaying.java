package fr.vinyle.app;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;

import java.util.List;

/** Lit le morceau en cours (Spotify ou autre) via les sessions média d'Android : titre, artiste, pochette, position. */
public class NowPlaying {
    public volatile String title = "", artist = "", album = "";
    public volatile Bitmap art;
    public volatile boolean playing, hasAccess;
    private long pos, posAt, dur;
    private float speed = 1f;

    private final Context ctx;
    private MediaSessionManager msm;
    private ComponentName cn;
    private MediaController ctl;

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { readMeta(m); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { readState(s); }
        @Override public void onSessionDestroyed() { refresh(); }
    };

    public NowPlaying(Context c) { ctx = c; }

    public void start() {
        msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
        cn = new ComponentName(ctx, NLService.class);
        refresh();
        try {
            msm.addOnActiveSessionsChangedListener(new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override public void onActiveSessionsChanged(List<MediaController> l) { pick(l); }
            }, cn);
        } catch (SecurityException ignored) { }
    }

    public void refresh() {
        try {
            pick(msm.getActiveSessions(cn));
            hasAccess = true;
        } catch (SecurityException e) {
            hasAccess = false;
        }
    }

    private void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) {
            for (MediaController c : list) {
                if ("com.spotify.music".equals(c.getPackageName())) { best = c; break; }
            }
            if (best == null) {
                for (MediaController c : list) {
                    PlaybackState s = c.getPlaybackState();
                    if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { best = c; break; }
                }
            }
            if (best == null && !list.isEmpty()) best = list.get(0);
        }
        if (best == null) {
            if (ctl != null) { try { ctl.unregisterCallback(cb); } catch (Throwable ignored) { } }
            ctl = null; title = ""; artist = ""; album = ""; art = null; playing = false;
            return;
        }
        if (ctl == null || !ctl.getSessionToken().equals(best.getSessionToken())) {
            if (ctl != null) { try { ctl.unregisterCallback(cb); } catch (Throwable ignored) { } }
            ctl = best;
            ctl.registerCallback(cb);
        }
        readMeta(ctl.getMetadata());
        readState(ctl.getPlaybackState());
    }

    private void readMeta(MediaMetadata m) {
        if (m == null) return;
        String t = m.getString(MediaMetadata.METADATA_KEY_TITLE);
        String a = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (a == null) a = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        String al = m.getString(MediaMetadata.METADATA_KEY_ALBUM);
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        title = t == null ? "" : t;
        artist = a == null ? "" : a;
        album = al == null ? "" : al;
        art = b;
        dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
    }

    private void readState(PlaybackState s) {
        if (s == null) { playing = false; return; }
        playing = s.getState() == PlaybackState.STATE_PLAYING;
        pos = s.getPosition();
        posAt = s.getLastPositionUpdateTime();
        speed = s.getPlaybackSpeed();
    }

    public void playPause() {
        if (ctl == null) return;
        if (playing) ctl.getTransportControls().pause(); else ctl.getTransportControls().play();
    }
    public void next() { if (ctl != null) ctl.getTransportControls().skipToNext(); }
    public void prev() { if (ctl != null) ctl.getTransportControls().skipToPrevious(); }
    public void seekTo(long ms) {
        if (ctl == null) return;
        ctl.getTransportControls().seekTo(Math.max(0, ms));
        pos = Math.max(0, ms); posAt = SystemClock.elapsedRealtime();
    }

    public long duration() { return dur; }

    public long position() {
        long p = playing ? pos + (long) ((SystemClock.elapsedRealtime() - posAt) * speed) : pos;
        if (dur > 0) p = Math.min(p, dur);
        return Math.max(0, p);
    }
}
