package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.KeyboardRoom;
import com.termux.app.tiling.PushedEdge;
import com.termux.app.tiling.ScrollingLayoutPolicy;
import com.termux.app.tiling.ShownLayout;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.Windows;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What one page draws, worked out whole by the desktop at a render: where each pane stands, which windows the
 * row has and where it rests, who has the screen to itself. The page is handed it at once
 * ({@link TilingDesktopView.Page#show}) and reads it; it keeps no part of it beside it, so nothing it draws or
 * answers can be of another render than the rest. Pure.
 */
final class PagePicture {

    /** A page nothing was laid out on yet. */
    static final PagePicture NONE = new PagePicture(null, null, Float.NaN, TilingStack.NO_PANE, TilingStack.NO_PANE,
        false, Collections.<Long>emptySet(), false, false);

    /** The page's panes as the model shows them; null for {@link #NONE}. */
    @Nullable final ShownLayout.Shown shown;
    /** Where each pane the page places stands, in the viewport's coordinates, a Float that lands there too; null for {@link #NONE}. */
    @Nullable final ScrollingLayoutPolicy.Layout layout;
    /** The row's offset at rest, px; NaN for {@link #NONE}. */
    final float scroll;
    /** The pane that has the focus' rim. */
    final long focused;
    /** The Float drawn as a pane of the page: in full screen, on its way there or back; {@link TilingStack#NO_PANE} for none. */
    final long floatPane;
    /** It is pinned, as the mark on its title bar says. */
    final boolean floatPinned;
    /** The page's Floats that stand beneath it, for a page made while it is in full screen. */
    @NonNull final Set<Long> beneath;
    /** The page has nothing but the button for a new terminal. */
    final boolean newTerminal;
    /** The page is the Display place with no Display on it. */
    final boolean emptyDisplay;

    @NonNull private final float[] mStops;

    PagePicture(@Nullable ShownLayout.Shown shown, @Nullable ScrollingLayoutPolicy.Layout layout, float scroll,
                long focused, long floatPane, boolean floatPinned, @NonNull Set<Long> beneath,
                boolean newTerminal, boolean emptyDisplay) {
        this.shown = shown;
        this.layout = layout;
        this.scroll = scroll;
        this.focused = focused;
        this.floatPane = floatPane;
        this.floatPinned = floatPinned;
        this.beneath = beneath;
        this.newTerminal = newTerminal;
        this.emptyDisplay = emptyDisplay;
        List<Windows.Box> windows = windows();
        mStops = new float[windows.size()];
        for (int i = 0; i < mStops.length; i++) mStops[i] = windows.get(i).stop;
    }

    /** How the row shows its panes ({@link ShownLayout#ROW} and the others). */
    int mode() {
        return shown == null ? ShownLayout.ROW : shown.mode;
    }

    /** One pane stands for all: folded, maximised or full screen. The row has no neighbour to drag into. */
    boolean onePane() {
        return mode() != ShownLayout.ROW;
    }

    /** A pane of the page has the whole screen: the page stands in the full room. */
    boolean fullScreen() {
        return mode() == ShownLayout.FULL_SCREEN;
    }

    /** The page stands in the room of a bare window, the screen's sides included. */
    boolean bareRoom() {
        return shown != null && shown.anyBare && !fullScreen();
    }

    @NonNull
    List<Windows.Box> windows() {
        return shown == null ? Collections.<Windows.Box>emptyList() : shown.windows;
    }

    /** Where each pane may show, a pushed one tucked under its part's edge; none for a pane that shows whole. */
    @NonNull
    Map<Long, Windows.Box> clips() {
        return shown == null ? Collections.<Long, Windows.Box>emptyMap() : shown.clips;
    }

    /** The gaps that can be dragged, as laid out with the keyboard down. */
    @NonNull
    List<Windows.Edge> edges() {
        return shown == null ? Collections.<Windows.Edge>emptyList() : shown.edges;
    }

    /** What {@link #edges} are shortened by over the keyboard: a finger's travel up or down is this much of the laid-out travel. */
    float edgeScaleY() {
        return shown == null ? 1f : shown.edgeScaleY;
    }

    /** Each pane the keyboard covers or folds away: its move and its clip. */
    @NonNull
    Map<Long, KeyboardRoom.Shown> covers() {
        return shown == null ? Collections.<Long, KeyboardRoom.Shown>emptyMap() : shown.covers();
    }

    /** The row's offset at rest on each window: a bare window's box reaches past it, so its own left is not where a swipe stops. */
    @NonNull
    float[] stops() {
        return mStops;
    }

    /** Whether {@code x} in the strip is an end of the row, where no window stands beside. */
    boolean endsRow(float x) {
        List<Windows.Box> windows = windows();
        float left = windows.isEmpty() ? 0f : windows.get(0).left;
        float right = windows.isEmpty() ? 0f : windows.get(windows.size() - 1).right;
        return x <= left + PushedEdge.EPS || x >= right - PushedEdge.EPS;
    }
}
