package com.termux.app.statusbar;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/** Snapshot of the active {@code MediaSession} the media widget renders. */
public final class TopPaneMediaState {

    public final String packageName;
    public final String title;
    public final String artist;
    public final String appLabel;
    @Nullable public final Bitmap art;
    public final long positionMs;
    public final long durationMs;
    public final boolean playing;
    /**
     * When {@link #positionMs} was true, on the {@code SystemClock.elapsedRealtime()} clock, or
     * 0 when unknown — so a reader that comes along later can count forward from it.
     */
    public final long positionUpdatedAtElapsedMs;
    /** Which session this is, as the listener tells sessions apart (its token's hash); 0 when unknown. */
    public final int sessionKey;
    /** The track's media id as the session reports it; empty when it gives none. */
    @NonNull public final String mediaId;
    /** Whether the session takes a seek ({@code ACTION_SEEK_TO}); without it the position is shown only. */
    public final boolean canSeek;
    /** How fast playback advances now (the reported speed; 0 while paused or buffering). */
    public final float speed;
    /** Whether {@link #positionMs} is a real report; false when the session says the position is unknown. */
    public final boolean positionKnown;
    /** Playing but waiting (buffering, connecting, skipping): the position holds still and the glyph shows it. */
    public final boolean waiting;

    public TopPaneMediaState(@NonNull String packageName, @Nullable String title,
                             @Nullable String artist, @Nullable String appLabel,
                             @Nullable Bitmap art, long positionMs, long durationMs,
                             boolean playing) {
        this(packageName, title, artist, appLabel, art, positionMs, durationMs, playing, 0L);
    }

    public TopPaneMediaState(@NonNull String packageName, @Nullable String title,
                             @Nullable String artist, @Nullable String appLabel,
                             @Nullable Bitmap art, long positionMs, long durationMs,
                             boolean playing, long positionUpdatedAtElapsedMs) {
        this(packageName, title, artist, appLabel, art, positionMs, durationMs, playing,
            positionUpdatedAtElapsedMs, 0, null, false);
    }

    public TopPaneMediaState(@NonNull String packageName, @Nullable String title,
                             @Nullable String artist, @Nullable String appLabel,
                             @Nullable Bitmap art, long positionMs, long durationMs,
                             boolean playing, long positionUpdatedAtElapsedMs, int sessionKey,
                             @Nullable String mediaId, boolean canSeek) {
        this(packageName, title, artist, appLabel, art, positionMs, durationMs, playing,
            positionUpdatedAtElapsedMs, sessionKey, mediaId, canSeek, playing ? 1f : 0f, true);
    }

    public TopPaneMediaState(@NonNull String packageName, @Nullable String title,
                             @Nullable String artist, @Nullable String appLabel,
                             @Nullable Bitmap art, long positionMs, long durationMs,
                             boolean playing, long positionUpdatedAtElapsedMs, int sessionKey,
                             @Nullable String mediaId, boolean canSeek, float speed,
                             boolean positionKnown) {
        this(packageName, title, artist, appLabel, art, positionMs, durationMs, playing,
            positionUpdatedAtElapsedMs, sessionKey, mediaId, canSeek, speed, positionKnown, false);
    }

    public TopPaneMediaState(@NonNull String packageName, @Nullable String title,
                             @Nullable String artist, @Nullable String appLabel,
                             @Nullable Bitmap art, long positionMs, long durationMs,
                             boolean playing, long positionUpdatedAtElapsedMs, int sessionKey,
                             @Nullable String mediaId, boolean canSeek, float speed,
                             boolean positionKnown, boolean waiting) {
        this.waiting = playing && waiting;
        this.speed = Math.max(0f, speed);
        this.positionKnown = positionKnown;
        this.sessionKey = sessionKey;
        this.mediaId = mediaId == null ? "" : mediaId;
        this.canSeek = canSeek;
        this.positionUpdatedAtElapsedMs = Math.max(0L, positionUpdatedAtElapsedMs);
        this.packageName = packageName;
        this.title = title == null ? "" : title;
        this.artist = artist == null ? "" : artist;
        this.appLabel = appLabel == null ? "" : appLabel;
        this.art = art;
        this.positionMs = Math.max(0L, positionMs);
        this.durationMs = Math.max(0L, durationMs);
        this.playing = playing;
    }

    /** {@code artist · app name}, collapsing to whichever half is known. */
    @NonNull
    public String subtitle() {
        if (artist.isEmpty()) return appLabel;
        if (appLabel.isEmpty()) return artist;
        return artist + " · " + appLabel;
    }

    /** Single-line label for the contention strip. */
    @NonNull
    public String stripLabel() {
        if (title.isEmpty()) return artist.isEmpty() ? appLabel : artist;
        if (artist.isEmpty()) return title;
        return title + " — " + artist;
    }

    public float progress() {
        if (durationMs <= 0L) return 0f;
        return Math.max(0f, Math.min(1f, positionMs / (float) durationMs));
    }

    @NonNull
    public TopPaneMediaState withPlaying(boolean nowPlaying) {
        return new TopPaneMediaState(packageName, title, artist, appLabel, art, positionMs,
            durationMs, nowPlaying, positionUpdatedAtElapsedMs, sessionKey, mediaId, canSeek,
            nowPlaying ? (speed > 0f ? speed : 1f) : 0f, positionKnown, false);
    }

    /** The same state without the artwork, for a reader that must not keep the bitmap alive. */
    @NonNull
    public TopPaneMediaState withoutArt() {
        if (art == null) return this;
        return new TopPaneMediaState(packageName, title, artist, appLabel, null, positionMs,
            durationMs, playing, positionUpdatedAtElapsedMs, sessionKey, mediaId, canSeek, speed,
            positionKnown, waiting);
    }

    /**
     * Whether a session now showing {@code title}, {@code artist}, {@code durationMs} and
     * {@code mediaId} (read just before a seek is sent) is still the track {@code expected} was
     * drawn for. A stale request must send nothing.
     */
    public static boolean stillOn(@Nullable TopPaneMediaState expected, @NonNull String packageName,
                                  int sessionKey, @Nullable String title, @Nullable String artist,
                                  long durationMs, @Nullable String mediaId) {
        if (expected == null) return false;
        return expected.sameTrackAs(new TopPaneMediaState(packageName, title, artist, null, null, 0L,
            durationMs, false, 0L, sessionKey, mediaId, false));
    }

    /**
     * Whether {@code other} is the same track of the same session: a gesture begun on one must not
     * land on the other. By media id where either has one, else by title, artist and length.
     */
    public boolean sameTrackAs(@Nullable TopPaneMediaState other) {
        if (other == null) return false;
        if (sessionKey != other.sessionKey || !Objects.equals(packageName, other.packageName)) return false;
        // One bridge session carries every Linux player: if either side names the track, both must name the same one.
        if (!mediaId.isEmpty() || !other.mediaId.isEmpty()) return mediaId.equals(other.mediaId);
        return title.equals(other.title) && artist.equals(other.artist) && durationMs == other.durationMs;
    }

    /**
     * Same session, same text, same playback position and the very same artwork bitmap. The
     * artwork is compared by identity: the listener keeps the metadata a session last sent, so an
     * unchanged track hands over the same bitmap, and comparing pixels is not worth a frame.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof TopPaneMediaState)) return false;
        TopPaneMediaState that = (TopPaneMediaState) other;
        return positionMs == that.positionMs
            && durationMs == that.durationMs
            && playing == that.playing
            && positionUpdatedAtElapsedMs == that.positionUpdatedAtElapsedMs
            && art == that.art
            && sessionKey == that.sessionKey
            && canSeek == that.canSeek
            && speed == that.speed
            && positionKnown == that.positionKnown
            && waiting == that.waiting
            && mediaId.equals(that.mediaId)
            && Objects.equals(packageName, that.packageName)
            && title.equals(that.title)
            && artist.equals(that.artist)
            && appLabel.equals(that.appLabel);
    }

    @Override
    public int hashCode() {
        return Objects.hash(packageName, title, artist, appLabel, System.identityHashCode(art),
            positionMs, durationMs, playing, positionUpdatedAtElapsedMs, sessionKey, mediaId, canSeek,
            speed, positionKnown, waiting);
    }
}
