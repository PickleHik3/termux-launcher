package com.termux.app.controlbar;

import android.view.DragEvent;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.launcher.widget.HomeAppDrop;

/**
 * The bar's ear for an app carried out of the drawer. Home takes that drag over (a platform drag
 * whose local state is a {@link HomeAppDrop}), but the platform delivers its points only to views
 * that said they want it; over the bar those points would never reach Home, the picture would stop
 * at the bar's edge and the release would be lost. The bar says it wants every such drag and hands
 * each point and the release to Home's follower, which drives the deck through
 * {@code ControlBar.dockDrop()} as it does for an icon carried from Home. Nothing is decided here.
 */
final class DeckDragRelay implements View.OnDragListener {

    private final int[] mAt = new int[2];

    @Override
    public boolean onDrag(@NonNull View view, @NonNull DragEvent event) {
        Object local = event.getLocalState();
        if (!(local instanceof HomeAppDrop)) return false;
        int action = event.getAction();
        if (action != DragEvent.ACTION_DRAG_LOCATION && action != DragEvent.ACTION_DROP) return true;
        view.getLocationOnScreen(mAt);
        return relay((HomeAppDrop) local, action, mAt[0] + event.getX(), mAt[1] + event.getY());
    }

    /**
     * Passes one point of {@code drop}'s drag on to Home: a move for a location, the release for a
     * drop. Whether the event was taken; a drop Home no longer follows is not.
     */
    static boolean relay(@NonNull HomeAppDrop drop, int action, float rawX, float rawY) {
        HomeAppDrop.Follower follower = drop.follower();
        if (follower == null) return action != DragEvent.ACTION_DROP;
        if (action == DragEvent.ACTION_DROP) return follower.releaseAt(rawX, rawY);
        if (action == DragEvent.ACTION_DRAG_LOCATION) follower.moveTo(rawX, rawY);
        return true;
    }
}
