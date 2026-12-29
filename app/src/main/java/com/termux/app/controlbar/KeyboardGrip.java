package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/**
 * The keyboard's grab handle inside its own glass ({@link KeyboardHandle}): drawn in the keyboard
 * host's overlay, centred in the band the host keeps above its keys
 * ({@link KeyboardHandle#keyboardTopPaddingPx}), so it sits on the keyboard's background glass
 * and costs the keys nothing more. Only a touch that goes down on the handle
 * ({@link KeyboardHandle#onHandle}) is the handle's: it lands on the host only where no key is, so
 * the keys' popups and corner swipes keep a touch that starts on a key, until it has gone so far down
 * that the keys hand it over ({@link #take}). Shown on a Workspace
 * where the peek card stands for the keyboard down, and on Home
 * ({@link ControlBar#keyboardGripShown}); elsewhere it draws nothing and hears nothing.
 */
public final class KeyboardGrip implements View.OnTouchListener {

    @NonNull private final KeyboardHandleDrawable mHandle;
    @NonNull private final KeyboardHandleTouch mTouch;
    @NonNull private final KeyboardHandle.Listener mListener;
    private final float mDensity;
    @Nullable private View mHost;
    private boolean mShown;
    /** The host's clip while its top is cut ({@link #cutGlassTop}); reused, setClipBounds copies it. */
    @NonNull private final Rect mCut = new Rect();
    private int mCutPx;
    /**
     * Re-places the handle when the host's size changes, or its sides: turned round, the phone has the
     * camera's room at the other one. One instance, so detaching can remove it.
     */
    private final View.OnLayoutChangeListener mLayoutListener = (v, l, t, r, b, ol, ot, or, ob) -> {
        if (l != ol || r != or || b - t != ob - ot) place();
    };

    public KeyboardGrip(@NonNull Context context, @NonNull KeyboardHandle.Listener listener) {
        mListener = listener;
        mHandle = new KeyboardHandleDrawable(context);
        mTouch = new KeyboardHandleTouch(context, listener, mHandle, false);
        mDensity = context.getResources().getDisplayMetrics().density;
    }

    /** The band above the keys that holds the handle, in px. */
    public int bandPx() {
        return Math.round(KeyboardHandle.BAND_DP * mDensity);
    }

    /** Puts the handle on {@code host}, the keyboard's glass; once. */
    public void attach(@NonNull View host) {
        if (mHost == host) return;
        detach();
        mHost = host;
        host.getOverlay().add(mHandle);
        host.setOnTouchListener(this);
        host.addOnLayoutChangeListener(mLayoutListener);
        host.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View view, @NonNull AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                if (!mShown) return;
                // One control, "Keyboard": the handle hides it as a tap does.
                info.setContentDescription(view.getContext().getString(R.string.control_bar_keyboard_pill));
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                    R.id.keyboard_pill_action_hide,
                    view.getContext().getString(R.string.control_bar_keyboard_pill_hide)));
            }

            @Override
            public boolean performAccessibilityAction(@NonNull View view, int action, @Nullable android.os.Bundle args) {
                if (mShown && performAction(action, mListener)) return true;
                return super.performAccessibilityAction(view, action, args);
            }
        });
        place();
    }

    /** Takes the handle off the host it stands on: overlay, listeners, delegate and clip. */
    private void detach() {
        View host = mHost;
        if (host == null) return;
        host.getOverlay().remove(mHandle);
        host.setOnTouchListener(null);
        host.removeOnLayoutChangeListener(mLayoutListener);
        host.setAccessibilityDelegate(null);
        if (mCutPx != 0) host.setClipBounds(null);
        mCutPx = 0;
        mHost = null;
    }

    /** Shows the handle ({@code shown}) or takes it away; redraws only on a change. */
    public void setShown(boolean shown) {
        if (mShown == shown) return;
        mShown = shown;
        // A drag the grip began goes on to its end though the card takes the strip over.
        if (!shown && !mTouch.tracking()) mTouch.release();
        place();
    }

    public boolean shown() {
        return mShown;
    }

    /** The colours the keyboard wears, or for null the scheme's ink and the accent the press glows in. */
    public void wear(@Nullable com.termux.app.terminal.inappkeyboard.ScreenColours screen, int ink, int accent) {
        mHandle.wear(screen, ink, accent);
    }

    /** The handle drawn in the keyboard's glass. */
    @NonNull
    KeyboardHandleDrawable handle() {
        return mHandle;
    }

    /** A press on the handle lights {@code other} too (the peek card's). */
    void pressTogether(@NonNull KeyboardHandleDrawable other) {
        mTouch.pressTogether(other);
    }

    /**
     * Leaves the keyboard's glass undrawn in its top {@code px} ({@link KeyboardHandle#glassCutPx}),
     * 0 for none: the peek card draws that strip. A clip on the host only, compared first; it
     * clears where the handle goes away ({@link ControlBar} sends 0), so it cannot outlast the card.
     */
    public void cutGlassTop(int px) {
        View host = mHost;
        if (host == null) return;
        int cut = Math.max(0, px);
        int w = host.getWidth();
        int h = host.getHeight();
        if (cut == mCutPx && (cut == 0 || (mCut.right == w && mCut.bottom == h))) return;
        mCutPx = cut;
        if (cut == 0) {
            host.setClipBounds(null);
            return;
        }
        mCut.set(0, cut, w, h);
        host.setClipBounds(mCut);
    }

    /** The handle's bounds: the band across the top of the host's keys while shown, else none. */
    private void place() {
        View host = mHost;
        if (host == null) return;
        // Over the keys: the glass may run on past them, under a camera at one side.
        if (mShown && host.getWidth() > 0)
            mHandle.setBounds(host.getPaddingLeft(), 0, host.getWidth() - host.getPaddingRight(), bandPx());
        else mHandle.setBounds(0, 0, 0, 0);
        host.invalidate();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(@NonNull View view, @NonNull MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (!mShown || !KeyboardHandle.onHandle(ev.getX() - view.getPaddingLeft(), ev.getY(),
                    view.getWidth() - view.getPaddingLeft() - view.getPaddingRight(), bandPx(), mDensity)) return false;
        } else if (!mTouch.tracking()) {
            return false;
        }
        return mTouch.onTouchEvent(view, ev);
    }

    /**
     * Takes over a long swipe down that began on a key, at {@code ev}: the rest of the touch is a drag
     * on the handle ({@link KeyboardHandleTouch#take}), and comes to {@link #drag}. False while another
     * finger has the handle.
     */
    public boolean take(@NonNull MotionEvent ev) {
        View host = mHost;
        if (host == null || mTouch.tracking()) return false;
        mTouch.take(host, ev);
        return true;
    }

    /** The next event of a touch {@link #take} took over. */
    public void drag(@NonNull MotionEvent ev) {
        View host = mHost;
        if (host != null) mTouch.onTouchEvent(host, ev);
    }

    /** A screen reader's show or hide on the handle or the card: as a tap or a swipe. */
    static boolean performAction(int action, @NonNull KeyboardHandle.Listener listener) {
        if (action == R.id.keyboard_pill_action_show) {
            listener.onSwiped(KeyboardHandle.Swipe.UP);
            return true;
        }
        if (action == R.id.keyboard_pill_action_hide) {
            listener.onSwiped(KeyboardHandle.Swipe.DOWN);
            return true;
        }
        return false;
    }
}
