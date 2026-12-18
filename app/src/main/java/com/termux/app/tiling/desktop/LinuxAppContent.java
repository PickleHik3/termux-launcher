package com.termux.app.tiling.desktop;

import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A Linux app's window content (#419): the app's frame from the Linux windows controller, drawn
 * while its window is live. Parked, the frame goes back to the controller and the app keeps
 * running in the Linux windows host, undrawn; the app takes the keys while its window is focused.
 */
public final class LinuxAppContent implements TilingPaneContent {

    /** What it asks of the Linux windows controller, by the host's window id. */
    public interface Host {
        /** Window {@code linuxId}'s frame, drawn while it is on screen; null when the window is gone. */
        @Nullable View take(long linuxId);

        /** Window {@code linuxId}'s frame is not shown any more: the app keeps running, undrawn. */
        void release(long linuxId);

        /** The app of window {@code linuxId} takes the keys ({@code focused}) or gives them up. */
        void focus(long linuxId, boolean focused);

        /** Asks the app to close window {@code linuxId}; the window goes when the app's does. */
        void askClose(long linuxId);

        /** The keyboard comes up typing into window {@code linuxId}, or goes; true when taken. */
        boolean toggleKeyboard(long linuxId);

        /** Window {@code linuxId}'s icon (the app's own, else its desktop entry's), as a silhouette; null while unknown. */
        @Nullable
        default Bitmap icon(long linuxId) {
            return null;
        }

        /** The name of window {@code linuxId}'s app (its desktop entry's, else its app id); null while unknown. */
        @Nullable
        default String appName(long linuxId) {
            return null;
        }

        /** Whether window {@code linuxId} takes a scale of its own (an X window shares the server's). */
        default boolean takesScale(long linuxId) {
            return false;
        }

        /** Puts out window {@code linuxId}'s Scale rail on its frame; false when it has none. */
        default boolean showScale(long linuxId) {
            return false;
        }

        /** Opens the settings of window {@code linuxId}'s app: its own page, else the list of apps. */
        default void openSettings(long linuxId) {}

        /** Window {@code linuxId}'s own minimum size {width, height} in px; null when it set none. */
        @Nullable
        default int[] minimumSize(long linuxId) {
            return null;
        }
    }

    /** The host's id of the focused window, which takes the keys; {@link #NO_FOCUS} for none. */
    public static final long NO_FOCUS = 0L;

    @NonNull private final Host mHost;
    private long mFocusedLinuxId = NO_FOCUS;

    public LinuxAppContent(@NonNull Host host) {
        mHost = host;
    }

    /**
     * The host's id of the Linux window focused on the desktop now, the one the launcher's
     * keyboard and a hardware keyboard type into; {@link #NO_FOCUS} while none is. Set before the
     * host hears of the focus, so the typing claim it settles reads the new owner.
     */
    public long focusedLinuxId() {
        return mFocusedLinuxId;
    }

    @Override
    public boolean attach(long paneId, long contentId, @NonNull ViewGroup frame) {
        View view = mHost.take(contentId);
        if (view == null) return false;
        TilingPaneContent.place(view, frame);
        return true;
    }

    @Override
    public void park(long paneId, long contentId) {
        if (mFocusedLinuxId == contentId) mFocusedLinuxId = NO_FOCUS;
        mHost.release(contentId);
    }

    @Override
    public void focus(long paneId, long contentId, boolean focused) {
        if (focused) mFocusedLinuxId = contentId;
        // A late unfocus of the window focus has already left keeps the new one's.
        else if (mFocusedLinuxId == contentId) mFocusedLinuxId = NO_FOCUS;
        mHost.focus(contentId, focused);
    }

    /**
     * A Linux app's window takes direct touch only: there is no touchpad for it yet, so Mouse mode
     * changes nothing here (the default's false).
     */
    @Override
    public boolean toggleKeyboard(long paneId, long contentId) {
        return mHost.toggleKeyboard(contentId);
    }

    @Override
    public boolean openSettings(long paneId, long contentId) {
        mHost.openSettings(contentId);
        return true;
    }

    @Override
    public boolean takesScale(long paneId, long contentId) {
        return mHost.takesScale(contentId);
    }

    @Override
    public boolean showScale(long paneId, long contentId) {
        return mHost.showScale(contentId);
    }

    @Nullable
    @Override
    public int[] minimumSizePx(long paneId, long contentId) {
        return mHost.minimumSize(contentId);
    }

    @Nullable
    @Override
    public Bitmap icon(long paneId, long contentId) {
        return mHost.icon(contentId);
    }

    @Nullable
    @Override
    public String appName(long paneId, long contentId) {
        return mHost.appName(contentId);
    }

    @Override
    public boolean close(long paneId, long contentId) {
        mHost.askClose(contentId);
        return false;
    }
}
