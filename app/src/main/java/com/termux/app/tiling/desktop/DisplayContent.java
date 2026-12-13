package com.termux.app.tiling.desktop;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The X11 Display's window content (#419): the display's one frame, lent to its pane while the
 * pane is live. It takes the keys while its pane is focused. Parked or closed, the frame
 * leaves the pane and its surface goes; the display keeps running, and its frame comes back
 * when the pane is live again or opened again.
 */
public final class DisplayContent implements TilingPaneContent {

    /** What it asks of the activity's display. */
    public interface Host {
        /** The display's frame, built if there is none yet; null when this launcher runs no display. */
        @Nullable View frame();

        /** The display's frame takes the keys ({@code focused}) or gives them up. */
        void focus(boolean focused);

        /** The display's frame left its pane: the view lets go of the display. */
        void parked();

        /** The display's touchpad or direct touch; true when it switched. */
        boolean toggleMouseMode();

        /** The keyboard over the display comes up or goes; true when it was taken. */
        boolean toggleKeyboard();

        /** Opens the display's settings. */
        default void openSettings() {}
    }

    @NonNull private final Host mHost;
    /** The pane the frame is lent to, or none. */
    private long mPaneId = -1L;
    /** The frame as lent, for the park to take back without building one. */
    @Nullable private View mView;

    public DisplayContent(@NonNull Host host) {
        mHost = host;
    }

    @Override
    public boolean attach(long paneId, long contentId, @NonNull ViewGroup frame) {
        View view = mHost.frame();
        if (view == null) return false;
        TilingPaneContent.place(view, frame);
        mPaneId = paneId;
        mView = view;
        return true;
    }

    @Override
    public void park(long paneId, long contentId) {
        // The frame is one: only the pane holding it lets it go.
        if (mPaneId != paneId) return;
        mPaneId = -1L;
        TilingPaneContent.unplace(mView);
        mView = null;
        mHost.parked();
    }

    @Override
    public void focus(long paneId, long contentId, boolean focused) {
        if (mPaneId == paneId) mHost.focus(focused);
    }

    /** Only the pane holding the frame has the display's mouse mode and keyboard. */
    @Override
    public boolean toggleMouseMode(long paneId, long contentId) {
        return mPaneId == paneId && mHost.toggleMouseMode();
    }

    @Override
    public boolean toggleKeyboard(long paneId, long contentId) {
        return mPaneId == paneId && mHost.toggleKeyboard();
    }

    @Override
    public boolean openSettings(long paneId, long contentId) {
        mHost.openSettings();
        return true;
    }

    /** The pane closes at once; the display keeps running until it is stopped. */
    @Override
    public boolean close(long paneId, long contentId) {
        return true;
    }
}
