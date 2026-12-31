package com.termux.app.launcher.popup;

import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.ArrayList;

/**
 * The popups standing in one window's layer ({@link LayerPopupWindow}), newest last: the seam the
 * activity asks, ahead of its own window-level routers, what a popup window used to be told by the
 * system.
 *
 * <ul>
 *   <li><b>Touch</b>: {@link Stream#claims} on each window touch: a press on a card, or anywhere
 *   while a focusable (modal) popup is up, is the popups' whole stream, and goes straight to the
 *   views. A press elsewhere is told to the popups as an outside touch first.</li>
 *   <li><b>Keys and Back</b>: {@link #anyFocusableOpen} is an open layer over the page (so the
 *   key routers leave keys to the focused view), and {@link #onBack} closes the newest showing
 *   popup, focusable or not: a menu card that leaves the keys to the page still goes on Back.</li>
 *   <li><b>The system keyboard</b>: {@link #onImeMoved} passes the keyboard's height on to each
 *   popup's own re-placement ({@link LayerPopupWindow#setOnImeMoved}); {@link #imeTopInWindow}
 *   is the line a card stands above.</li>
 * </ul>
 */
public final class LayerPopups {

    @NonNull private final ArrayList<LayerPopupWindow> mShowing = new ArrayList<>();
    private int mImeBottomPx;
    private int mWindowHeightPx;

    /** The registry of {@code anyInWindow}'s window, made on first ask; null with no root view. */
    @Nullable
    public static LayerPopups of(@Nullable View anyInWindow) {
        View root = anyInWindow == null ? null : anyInWindow.getRootView();
        if (root == null) return null;
        Object tag = root.getTag(R.id.layer_popups);
        if (tag instanceof LayerPopups) return (LayerPopups) tag;
        LayerPopups popups = new LayerPopups();
        root.setTag(R.id.layer_popups, popups);
        return popups;
    }

    void add(@NonNull LayerPopupWindow popup) {
        if (!mShowing.contains(popup)) mShowing.add(popup);
    }

    void remove(@NonNull LayerPopupWindow popup) {
        mShowing.remove(popup);
    }

    int showingCountForTest() {
        return mShowing.size();
    }

    /** Whether a focusable popup is up: a layer over the page that keeps Back and the keys. */
    public boolean anyFocusableOpen() {
        for (int i = mShowing.size() - 1; i >= 0; i--) {
            LayerPopupWindow popup = mShowing.get(i);
            if (popup.isShowing() && popup.isFocusable()) return true;
        }
        return false;
    }

    /**
     * Back: the newest showing popup closes, focusable or not. A menu card that is not focusable
     * leaves the keys to the page ({@link #anyFocusableOpen}), but Back is the card's first. False
     * when none is up.
     */
    public boolean onBack() {
        for (int i = mShowing.size() - 1; i >= 0; i--) {
            LayerPopupWindow popup = mShowing.get(i);
            if (popup.isShowing()) {
                popup.dismiss();
                return true;
            }
        }
        return false;
    }

    /** Every popup goes at once (the activity stopping, the theme moving). */
    public void dismissAll() {
        for (int i = mShowing.size() - 1; i >= 0; i--) {
            if (i < mShowing.size()) mShowing.get(i).dismissNow();
        }
    }

    /**
     * Whether a press at {@code (x, y)} of the window is the popups': on a card, or anywhere while
     * a focusable popup is up that does not leave it to what is beneath. A press that is not is told to every popup it is outside of, as an
     * outside touch, newest first.
     */
    boolean claimsDown(@NonNull MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        for (int i = mShowing.size() - 1; i >= 0; i--) {
            LayerPopupWindow popup = mShowing.get(i);
            if (!popup.isShowing() || !popup.isTouchable()) continue;
            if (popup.onCardInWindow(x, y)) return true;
            // The layer's own dispatch lets it through to what is beneath.
            if (popup.isFocusable()) return !popup.leaves(event.getRawX(), event.getRawY());
        }
        for (int i = mShowing.size() - 1; i >= 0; i--) {
            // An outside touch may dismiss a popup, which leaves the list.
            if (i >= mShowing.size()) continue;
            LayerPopupWindow popup = mShowing.get(i);
            if (popup.isShowing() && popup.isTouchable()) popup.outsideWindowDown(event);
        }
        return false;
    }

    /** Whether the screen point {@code (rawX, rawY)} is under a card, or a modal popup is up. */
    public boolean blocksPress(float rawX, float rawY) {
        for (int i = mShowing.size() - 1; i >= 0; i--) {
            LayerPopupWindow popup = mShowing.get(i);
            if (!popup.isShowing()) continue;
            if (popup.onCardOnScreen(rawX, rawY)) return true;
            if (popup.isFocusable()) return !popup.leaves(rawX, rawY);
        }
        return false;
    }

    /**
     * The system keyboard's height over the window's bottom changed to {@code imeBottomPx} (0: it
     * went): each showing popup places itself again.
     */
    public void onImeMoved(int imeBottomPx, int windowHeightPx) {
        mImeBottomPx = Math.max(0, imeBottomPx);
        mWindowHeightPx = windowHeightPx;
        for (int i = mShowing.size() - 1; i >= 0; i--) {
            if (i < mShowing.size()) mShowing.get(i).imeMoved();
        }
    }

    /** The system keyboard's top, in the window's coordinates; {@code Integer.MAX_VALUE} with none. */
    public int imeTopInWindow() {
        if (mImeBottomPx <= 0 || mWindowHeightPx <= 0) return Integer.MAX_VALUE;
        return mWindowHeightPx - mImeBottomPx;
    }

    /** The window's {@link LayerPopups#imeTopInWindow}, or {@code Integer.MAX_VALUE} with no registry. */
    public static int imeTopInWindow(@Nullable View anyInWindow) {
        Object tag = anyInWindow == null || anyInWindow.getRootView() == null ? null
            : anyInWindow.getRootView().getTag(R.id.layer_popups);
        return tag instanceof LayerPopups ? ((LayerPopups) tag).imeTopInWindow() : Integer.MAX_VALUE;
    }

    /**
     * The top a card {@code height} tall takes so it stands above the keyboard's top
     * {@code imeTop}: where it is when it clears it, else just above it, never above {@code minTop}.
     */
    public static int topAboveIme(int top, int height, int imeTop, int minTop) {
        if (imeTop == Integer.MAX_VALUE || top + height <= imeTop) return top;
        return Math.max(minTop, imeTop - height);
    }

    /**
     * One window's touch stream as the popups see it: a down they claim makes the whole stream
     * theirs, to its lift. The activity holds one and asks it first.
     */
    public static final class Stream {
        private boolean mClaimed;

        /** Whether {@code event} (window coordinates) goes straight to the views, for the popups. */
        public boolean claims(@Nullable View window, @NonNull MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                Object tag = window == null || window.getRootView() == null ? null
                    : window.getRootView().getTag(R.id.layer_popups);
                mClaimed = tag instanceof LayerPopups && ((LayerPopups) tag).claimsDown(event);
            }
            boolean claimed = mClaimed;
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mClaimed = false;
            return claimed;
        }
    }
}
