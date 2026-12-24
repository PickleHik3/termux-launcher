package com.termux.app.statusbar;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Process-wide broker between the notification listener service and what shows the playing track.
 *
 * <p>The service owns the data (it is the only component with listener access) and its readers the
 * rendering, so neither holds a reference to the other. State lives here so it also survives an
 * Activity recreation.
 */
public final class TopPaneFeed {

    /** Transport and dismiss actions, implemented by the listener service while it is connected. */
    public interface Controls {
        boolean skipPrevious();

        boolean togglePlayPause(boolean play);

        boolean skipNext();

        /**
         * Moves what is playing to {@code positionMs}, but only if it is still the session and track
         * {@code on} (what the request was drawn for); false when nothing was sent.
         */
        default boolean seekTo(@NonNull TopPaneMediaState on, long positionMs) {
            return false;
        }

        /**
         * Read the active media sessions afresh and follow the right one: a backstop for a
         * playback change whose callback never arrived, asked for whenever the bar comes on
         * screen.
         */
        void resyncMedia();
    }

    public interface Observer {
        @MainThread
        void onTopPaneFeedChanged();
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<Observer> OBSERVERS = new CopyOnWriteArrayList<>();

    private static volatile TopPaneMediaState media;
    private static volatile Controls controls;
    private static volatile boolean listenerConnected;

    private TopPaneFeed() {
    }

    public static void addObserver(@NonNull Observer observer) {
        if (!OBSERVERS.contains(observer)) OBSERVERS.add(observer);
    }

    public static void removeObserver(@NonNull Observer observer) {
        OBSERVERS.remove(observer);
    }

    @Nullable
    public static TopPaneMediaState getMedia() {
        return listenerConnected ? media : null;
    }

    public static boolean isListenerConnected() {
        return listenerConnected;
    }

    public static void setControls(@Nullable Controls value) {
        controls = value;
    }

    public static void setListenerConnected(boolean connected) {
        if (listenerConnected == connected) return;
        listenerConnected = connected;
        if (!connected) {
            media = null;
        }
        notifyChanged();
    }

    /**
     * A state equal to the one already held is dropped, so the listener can republish freely (it
     * does on every notification) without the widgets rebinding for nothing.
     */
    public static void setMedia(@Nullable TopPaneMediaState value) {
        TopPaneMediaState previous = media;
        if (Objects.equals(previous, value)) return;
        media = value;
        notifyChanged();
    }

    public static boolean skipPrevious() {
        Controls current = controls;
        return current != null && current.skipPrevious();
    }

    public static boolean togglePlayPause(boolean play) {
        Controls current = controls;
        return current != null && current.togglePlayPause(play);
    }

    public static boolean skipNext() {
        Controls current = controls;
        return current != null && current.skipNext();
    }

    public static boolean seekTo(@NonNull TopPaneMediaState on, long positionMs) {
        Controls current = controls;
        return current != null && current.seekTo(on, Math.max(0L, positionMs));
    }

    /** Has the listener, when connected, re-read which media session the row should follow. */
    public static void requestMediaResync() {
        Controls current = controls;
        if (current != null) current.resyncMedia();
    }

    /**
     * Optimistic play/pause flip so the glyph responds to the tap; the real playback callback
     * reconciles it a frame or two later.
     */
    public static void applyOptimisticPlayState(boolean play) {
        TopPaneMediaState current = media;
        if (current == null || current.playing == play) return;
        media = current.withPlaying(play);
        notifyChanged();
    }

    private static void notifyChanged() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dispatch();
        } else {
            MAIN.post(TopPaneFeed::dispatch);
        }
    }

    private static void dispatch() {
        for (Observer observer : OBSERVERS) observer.onTopPaneFeedChanged();
    }
}
