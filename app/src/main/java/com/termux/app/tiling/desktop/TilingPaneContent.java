package com.termux.app.tiling.desktop;

import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a pane of a kind other than a shell shows (#419): a Linux app, the X11 Display or the
 * Assistant. The desktop asks each kind's content through this one interface, so it learns nothing
 * of a kind's own views; each kind has its own small adapter behind it.
 *
 * <p>{@code contentId} names what the pane shows within its kind: the Linux windows host's id
 * for a Linux app's window, 0 for the Display and the Assistant (there is one of each).
 *
 * <p>A pane's frame is a live pane's ({@code TilingLivePolicy}): a parked pane's view goes
 * and what it shows keeps running, and it comes back when the pane is live again. The frame
 * gives every touch on the pane's body to the content.
 */
public interface TilingPaneContent {

    /**
     * Draws pane {@code paneId}'s content in {@code frame}, filling it; content already there
     * stays. Asked on every pass that lays the pane out, so it compares before it moves
     * anything. False when there is nothing to draw now.
     */
    boolean attach(long paneId, long contentId, @NonNull ViewGroup frame);

    /** The pane parks or closes: its view leaves its frame; what it shows keeps running. */
    void park(long paneId, long contentId);

    /** The pane takes the keyboard ({@code focused}) or gives it up. Only an attached pane is focused. */
    void focus(long paneId, long contentId, boolean focused);

    /**
     * The user closes the pane. True when it closes now; false when it closes once its content
     * is gone (a Linux app is asked to close, and its pane goes when the app's does).
     */
    boolean close(long paneId, long contentId);

    /**
     * The control bar's Mouse mode for this pane (#424): touchpad or direct touch. True when the
     * pane's kind has a mouse mode and it switched; false, with nothing changed, when it has none.
     */
    default boolean toggleMouseMode(long paneId, long contentId) {
        return false;
    }

    /**
     * The pill's Settings ({@link TilingTabStrip#hasSettings}): opens the settings of what pane
     * {@code paneId} shows. False, with nothing opened, for a kind that has none.
     */
    default boolean openSettings(long paneId, long contentId) {
        return false;
    }

    /**
     * The control bar's Keyboard for this pane (#424): the keyboard comes up typing into it, or
     * goes. True when the pane took it.
     */
    default boolean toggleKeyboard(long paneId, long contentId) {
        return false;
    }

    /**
     * The smallest pane {@code paneId} can be used at, as {width, height} in px, where its
     * content reports one (an app's own minimum size); null when it reports none.
     */
    @Nullable
    default int[] minimumSizePx(long paneId, long contentId) {
        return null;
    }

    /**
     * Whether pane {@code paneId} takes a scale of its own (#425: its held mark offers Scale);
     * false for a kind that has none.
     */
    default boolean takesScale(long paneId, long contentId) {
        return false;
    }

    /** Puts out pane {@code paneId}'s Scale control on its frame; false when it has none. */
    default boolean showScale(long paneId, long contentId) {
        return false;
    }

    /** The name of the app pane {@code paneId} shows; null for none, or a kind that shows no app. */
    @Nullable
    default String appName(long paneId, long contentId) {
        return null;
    }

    /** Pane {@code paneId}'s own icon (an app's), white on clear for tinting; null for its kind's. */
    @Nullable
    default Bitmap icon(long paneId, long contentId) {
        return null;
    }

    /**
     * Puts {@code view} in {@code frame}, filling it, out of any parent it had; nothing when it is
     * already there. For the adapters.
     */
    static void place(@NonNull View view, @NonNull ViewGroup frame) {
        if (view.getParent() == frame) return;
        unplace(view);
        frame.addView(view, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Takes {@code view} out of its parent, if it has one. For the adapters. */
    static void unplace(@Nullable View view) {
        if (view != null && view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
    }
}
