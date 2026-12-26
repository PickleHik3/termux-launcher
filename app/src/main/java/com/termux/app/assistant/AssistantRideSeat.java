package com.termux.app.assistant;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.PageKeyboardRide;
import com.termux.app.page.PageKind;
import com.termux.app.wall.PaneWallLayout;

/** {@link AssistantRideAdapter.Seat} on the pane wall's AI page; the page is looked up on each call. */
public final class AssistantRideSeat implements AssistantRideAdapter.Seat {

    /** The wall, null before it is built. */
    public interface Wall { @Nullable PaneWallLayout get(); }

    /** What cuts the wall at its own bounds, null before it is built. */
    public interface Band { @Nullable ViewGroup get(); }

    private final Wall source;
    private final Band band;
    @Nullable private View watched;
    @Nullable private Runnable relaid;
    private final View.OnLayoutChangeListener listener =
        (v, l, t, r, b, ol, ot, or, ob) -> { if (relaid != null) relaid.run(); };

    public AssistantRideSeat(@NonNull Wall source, @NonNull Band band) {
        this.source = source;
        this.band = band;
    }

    @Nullable
    private AssistantPageView page() {
        PaneWallLayout wall = source.get();
        View view = wall == null ? null : wall.pageView(PageKind.ASSISTANT);
        return view instanceof AssistantPageView ? (AssistantPageView) view : null;
    }

    @Override public boolean present() { return page() != null; }

    @Override public int laidOutInsetPx() {
        PaneWallLayout wall = source.get();
        return wall == null ? PageKeyboardRide.NOT_LAID_OUT
            : wall.laidOutPageBottomInsetPx(PageKind.ASSISTANT);
    }

    @Override public void setRoomPx(int px) {
        PaneWallLayout wall = source.get();
        if (wall != null) wall.setPageBottomInsetPx(PageKind.ASSISTANT, px);
    }

    @Override public boolean inLayout() {
        PaneWallLayout wall = source.get();
        return wall != null && wall.isInLayout();
    }

    @Override public void post(@NonNull Runnable work) {
        PaneWallLayout wall = source.get();
        if (wall != null) wall.post(work);
    }

    @Override public void setCutPx(int px) {
        AssistantPageView view = page();
        if (view != null) view.setKeyboardRidePx(px);
        // Laid out past the wall's bottom, the page shows there too; one off screen keeps its layout.
        ViewGroup cuts = band.get();
        if (cuts == null) return;
        int inset = laidOutInsetPx();
        cuts.setClipChildren(inset >= 0 || inset == PageKeyboardRide.NOT_LAID_OUT
            || view == null || view.getVisibility() != View.VISIBLE);
    }

    @Override public void watchLayout(@NonNull Runnable onRelaid) {
        View view = page();
        if (view == watched) return;
        if (watched != null) watched.removeOnLayoutChangeListener(listener);
        relaid = onRelaid;
        view.addOnLayoutChangeListener(listener);
        watched = view;
    }
}
