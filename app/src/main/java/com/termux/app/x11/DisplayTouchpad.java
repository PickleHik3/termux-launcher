package com.termux.app.x11;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard;

/**
 * The Display place's mouse-mode frame: the touchpad that stands in the keyboard's frame, the
 * keyboard parked behind it, and the content policy's decisions applied to both. Main thread only.
 */
public final class DisplayTouchpad {

    /** What the frame asks of its window. */
    public interface Host {
        @Nullable X11PaneFrame displayFrame();
        @NonNull DisplayFrameContentPolicy frameContent();
        @Nullable TermuxInAppKeyboard inAppKeyboard();
        /** The keyboard view the pad borrows its frame from; null while none is attached. */
        @Nullable View attachedKeyboardView();
        boolean isDisplayWindowInFront();
        @Nullable <T extends View> T findView(int id);
        /** A new pad over the pointer sink, dressed in the overlay's colours. */
        @NonNull DisplayTouchpadView newTouchpad(@NonNull DisplayTouchpadView.PointerSink sink);
        void setMouseMode(boolean enabled);
        void claimDrawerRaisedKeyboard();
        void hideClipboardPanel();
        boolean isReducedMotionEnabled();
        float dpToPx(float dp);
    }

    @NonNull private final Context mContext;
    @NonNull private final Host mHost;
    @NonNull private final DisplayServer mDisplayServer;
    @NonNull private final DisplayKeys mDisplayKeys;
    @NonNull private final DisplayTouchpadSeat mSeat;
    /** The keyboard layout the pad follows, held so a second attach does not stack another. */
    @Nullable private View.OnLayoutChangeListener mDisplayTouchpadFollower;
    /** Set while the pad is waiting out a keyboard layout before it is attached. */
    @Nullable private com.termux.app.window.FirstLayout.Handle mDisplayTouchpadWait;
    /** The pad waited out one layout already: it is attached at the next ask, whatever it finds. */
    private boolean mDisplayTouchpadWaited;
    /** The keys stand in front of the pad for a layer of the launcher's to be typed into. */
    private boolean mKeysForTyping;
    /** The pad comes back after that typing, unless a field of the display's took the focus since. */
    private boolean mPadAfterTyping;
    /** Whether the pad's frame was down when a layer asked for keys to type on. */
    private boolean mFrameDownBeforeTyping;
    /** Set while the frame the touchpad stands in is being raised or lowered for the pad's sake. */
    private boolean mRaisingDisplayFrameKeyboard;

    public DisplayTouchpad(@NonNull android.content.Context context, @NonNull Host host,
                           @NonNull DisplayServer displayServer, @NonNull DisplayKeys displayKeys,
                           @NonNull DisplayTouchpadSeat seat) {
        mContext = context;
        mHost = host;
        mDisplayServer = displayServer;
        mDisplayKeys = displayKeys;
        mSeat = seat;
    }

    public boolean isRaisingDisplayFrameKeyboard() {
        return mRaisingDisplayFrameKeyboard;
    }

    /**
     * True while mouse mode's touchpad owns the keyboard frame: the frame then holds the pad or a
     * keyboard parked in front of it, and every request for the keyboard swaps the two instead of
     * putting the frame away. Off the Display place, and with no display running, the keyboard is
     * nobody's but the user's.
     */
    public boolean isDisplayTouchpadFrame() {
        return mHost.frameContent().isMouseMode() && canStand();
    }

    /**
     * The Trackpad action: the pad comes or goes, or comes back from behind a keyboard that took
     * the frame for a text field (there it is not mouse mode the user is turning off). False where
     * no pad can stand, and the action is the Workspace's.
     */
    public boolean onMouseKey() {
        if (!canStand()) return false;
        // On but pulled down by its handle: it comes back up, rather than going off unseen.
        if (mHost.frameContent().content() == DisplayFrameContentPolicy.Content.PAD
            && !mHost.inAppKeyboard().isHeadingUp()) syncDisplayTouchpad();
        else applyDisplayFrameDecision(mHost.frameContent().onMouseKey());
        return true;
    }

    /** Whether the pad has a running display in front to point in and a keyboard frame to stand in. */
    private boolean canStand() {
        return mHost.isDisplayWindowInFront() && mDisplayServer.isRunning()
            && mHost.inAppKeyboard() != null && mHost.findView(R.id.inapp_keyboard_view_host) != null;
    }

    /** The same, for a request that names which way it wants the keyboard. */
    public boolean applyDisplayFrameKeyboard(boolean show) {
        if (mDisplayKeys.applyDisplaySystemKeyboard(show)) return true;
        if (!isDisplayTouchpadFrame()) return false;
        applyDisplayFrameDecision(mHost.frameContent().onKeyboardIntent(show));
        return true;
    }

    /**
     * The launcher's keys put down by hand, whichever keyboard the display itself is typed with:
     * the pad comes back where the frame is its own. False when they are the caller's to hide.
     */
    public boolean putKeysDownByHand() {
        TermuxInAppKeyboard keyboard = mHost.inAppKeyboard();
        boolean touchpadFrame = isDisplayTouchpadFrame();
        boolean keysUp = keyboard != null && keyboard.isVisible()
            && (!touchpadFrame || mHost.frameContent().isKeyboardContent());
        if (!keysUp) return applyDisplayFrameKeyboard(false);
        if (!touchpadFrame) return false;
        applyDisplayFrameDecision(mHost.frameContent().onKeyboardIntent(false));
        return true;
    }

    /** The text-focus policy's own show and hide, which swap the frame's content in mouse mode. */
    public boolean applyDisplayFrameTextFocus(boolean focused) {
        if (mDisplayKeys.applyDisplaySystemKeyboard(focused)) return true;
        if (!isDisplayTouchpadFrame()) return false;
        if (mKeysForTyping) {
            mPadAfterTyping = !focused;
            return true;
        }
        applyDisplayFrameDecision(mHost.frameContent().onTextFocus(focused));
        return true;
    }

    /**
     * A layer of the launcher's over the display (the search, a sheet, a rename, a quick reply)
     * wants keys to type on: a pad in their frame makes way until {@link #typingEnded}.
     *
     * @return whether it did; false where the keys are in front already, or a hardware keyboard
     *         types instead
     */
    public boolean showKeysForTyping() {
        if (!isDisplayTouchpadFrame() || mHost.frameContent().isKeyboardContent()
                || mHost.inAppKeyboard().yieldsToHardwareKeyboard()) return false;
        mKeysForTyping = true;
        mPadAfterTyping = true;
        mFrameDownBeforeTyping = !mHost.inAppKeyboard().isHeadingUp();
        applyDisplayFrameDecision(mHost.frameContent().onTextFocus(true));
        return true;
    }

    /** Whether the keys stand in front of the pad for a layer of the launcher's to be typed into. */
    public boolean areKeysForTyping() {
        return mKeysForTyping;
    }

    /** The keys belong to the display again: the pad that made way for typing comes back. */
    public void typingEnded() {
        if (!mKeysForTyping) return;
        mKeysForTyping = false;
        if (mPadAfterTyping && isDisplayTouchpadFrame())
            applyDisplayFrameDecision(mHost.frameContent().onTextFocus(false));
        // A pad you had pulled down is put away again with the keys the layer raised in its frame.
        if (mFrameDownBeforeTyping) lowerDisplayFrameKeyboard();
    }

    /**
     * Apply one of the content policy's decisions: the frame is re-synced to what
     * it now holds, and only then is the text-focus policy told what the user
     * meant — the sync itself raises and lowers keyboards, and none of that is the user's doing.
     */
    public void applyDisplayFrameDecision(
            @NonNull DisplayFrameContentPolicy.Decision decision) {
        if (!decision.taken) return;
        // Asked for by you, one way or the other: no longer the layer's to put back.
        if (decision.intent != DisplayFrameContentPolicy.Intent.NONE) mKeysForTyping = false;
        syncDisplayTouchpad();
        // Mouse mode ending is its raiser's end, whatever the frame held (the keys in front for a
        // text field included): what it raised goes down, a keyboard you had or claimed stays.
        // The owner decides, so the mouse key closes exactly what it opened.
        if (decision.content == DisplayFrameContentPolicy.Content.NONE) lowerDisplayFrameKeyboard();
        // You asking for the keys while mouse mode holds the frame (the keyboard key, a manual
        // keyboard.show) claims the keyboard up: yours from here on, so mouse mode's end leaves it.
        if (decision.mouseMode() && decision.intent == DisplayFrameContentPolicy.Intent.PIN)
            claimDisplayFrameKeyboard();
        if (mDisplayServer.controller() == null) return;
        if (decision.intent != DisplayFrameContentPolicy.Intent.NONE)
            mHost.claimDrawerRaisedKeyboard();
        switch (decision.intent) {
            case PIN:
                // A keyboard the user asked for is theirs — but only if one is actually up: the
                // pad's frame going away with it is nobody's keyboard.
                if (mHost.inAppKeyboard() != null && mHost.inAppKeyboard().isVisible())
                    mDisplayServer.controller().onUserKeyboardIntent(true);
                break;
            case UNPIN:
                mDisplayServer.controller().onUserKeyboardIntent(false);
                break;
            default:
                break;
        }
    }

    /**
     * The touchpad is there exactly while mouse mode is on, the wall rests on the Display place
     * and a display is running. It lies over the in-app keyboard inside the keyboard's host, so
     * it has the keyboard's size — whatever the user set — and the keyboard's place; the keys
     * fade under it and come back when it goes.
     *
     * <p>That host is also what a floating keyboard carries into its frame, so the pad takes the
     * floating card and is dragged around with it for free. It deliberately stops at the keyboard,
     * not at the card: the grab handle above it has to stay grabbable while mouse mode is on.
     */
    public void syncDisplayTouchpad() {
        FrameLayout host = mHost.findView(R.id.inapp_keyboard_view_host);
        boolean ours = isDisplayTouchpadFrame() && host != null;
        // The frame stops being mouse mode's when the wall leaves the place or the display goes:
        // mouse mode itself stays on, and comes back to the pad rather than to a parked keyboard.
        if (!ours) {
            mKeysForTyping = false;
            mHost.frameContent().onFrameLost();
        }
        boolean wanted = ours
            && mHost.frameContent().content() == DisplayFrameContentPolicy.Content.PAD;
        float density = mContext.getResources().getDisplayMetrics().density;
        // The pad stands in a split keyboard's parting, so while it is wanted the keyboard parts
        // wide enough to point in and both halves shrink toward the edges; mouse mode off gives
        // the user's own parting back. A parting that moved is a relayout the pad has to wait
        // for before it can be sized to it.
        boolean parting = mHost.inAppKeyboard() != null && mHost.inAppKeyboard().setMinimumSplitGapPx(
            wanted ? DisplayTouchpadPlacement.minimumGapPx(density) : 0);
        DisplayTouchpadView pad = mSeat.touchpad();
        long duration = com.termux.app.terminal.Motion.FLOAT_DEPTH_MS;
        android.view.animation.Interpolator settle = com.termux.app.terminal.Motion.settle();
        boolean reduced = mHost.isReducedMotionEnabled();
        // The pad and the clipboard panel stand in the same frame; the pad's arrival puts the
        // panel away first, so the two never stack.
        if (wanted) mHost.hideClipboardPanel();
        // The keyboard is the frame both contents stand in: it has to be up for either to have a
        // size, and it stays up across a swap so the X screen is never resized to make room. One
        // sliding away (the palette's, as the action runs) is turned round.
        if (ours && (!mHost.inAppKeyboard().isVisible() || mHost.inAppKeyboard().isGoingDown())) {
            raiseDisplayFrameKeyboard();
            mHost.frameContent().onFrameRaisedForPad();
        }
        if (!wanted) {
            releaseDisplayTouchpadWait();
            if (pad == null) return;
            final DisplayTouchpadView leaving = pad;
            mSeat.setTouchpad(null);
            View keys = mHost.attachedKeyboardView();
            if (keys != null) {
                keys.animate().cancel();
                if (reduced) keys.setAlpha(1f);
                else keys.animate().alpha(1f).setDuration(duration).setInterpolator(settle).start();
            }
            Runnable detach = () -> {
                if (leaving.getParent() instanceof ViewGroup) {
                    ((ViewGroup) leaving.getParent()).removeView(leaving);
                }
            };
            leaving.animate().cancel();
            if (reduced) detach.run();
            else leaving.animate().alpha(0f).translationY(mHost.dpToPx(12)).setDuration(duration)
                .setInterpolator(settle).withEndAction(detach).start();
            return;
        }
        if (pad != null && pad.getParent() == host) {
            // The keyboard's type may have moved under a pad that is already up.
            mSeat.applyDisplayTouchpadFrame(pad, mHost.attachedKeyboardView());
            return;
        }
        if (pad == null) {
            pad = mHost.newTouchpad(
                () -> {
                    X11PaneFrame frame = mHost.displayFrame();
                    return frame == null || !mDisplayServer.isRunning() ? null : frame.display();
                });
            pad.setListener(() -> mHost.setMouseMode(false));
            // A tap on the pad is the display's tap: it opens the window a cursor name answers
            // in, exactly as a tap on the picture does.
            pad.setTapListener(() -> {
                if (mDisplayServer.controller() != null) mDisplayServer.controller().onDisplayTap();
            });
            pad.setModeSwitchListener(mSeat::switchDisplayKeyboardMode);
            mSeat.setTouchpad(pad);
        }
        // The keyboard's frame is the pad's: the host wraps its content, so a match-parent pad
        // would take every pixel above the keyboard instead of the keyboard's own room. Over a
        // split keyboard it is a key's seat in the parting between the two key runs.
        View keyboardView = mHost.attachedKeyboardView();
        // A keyboard that has not been laid out has no parting to report, and one that has just
        // been asked to part wider has not reported the new one yet. Wait that layout out rather
        // than standing the pad over the whole frame, and putting the keys out, for a frame.
        if (keyboardView != null && (parting || !keyboardView.isLaidOut())
            && !mDisplayTouchpadWaited) {
            // One layout, once, with a 160 ms backstop: a layout that never comes must not
            // swallow the pad.
            if (mDisplayTouchpadWait == null) {
                mDisplayTouchpadWait = com.termux.app.window.FirstLayout.afterNextLayout(
                    keyboardView, 160L, () -> {
                        mDisplayTouchpadWait = null;
                        mDisplayTouchpadWaited = true;
                        syncDisplayTouchpad();
                    });
            }
            return;
        }
        releaseDisplayTouchpadWait();
        if (pad.getParent() instanceof ViewGroup) ((ViewGroup) pad.getParent()).removeView(pad);
        Rect gap = mSeat.splitKeyboardTouchpadGap(keyboardView);
        host.addView(pad, mSeat.seatDisplayTouchpad(pad, keyboardView, gap));
        if (keyboardView != null) {
            final DisplayTouchpadView following = pad;
            if (mDisplayTouchpadFollower != null)
                keyboardView.removeOnLayoutChangeListener(mDisplayTouchpadFollower);
            mDisplayTouchpadFollower = (v, l, t, r, b, ol, ot, or, ob) -> {
                if (following.getParent() != host) return;
                mSeat.applyDisplayTouchpadFrame(following, v);
            };
            keyboardView.addOnLayoutChangeListener(mDisplayTouchpadFollower);
        }
        View keys = mHost.attachedKeyboardView();
        // A pad standing in the parting leaves both halves typing, so the keys stay lit. Only a
        // measured keyboard that has no parting to stand in is put out under a whole-frame pad.
        if (keys != null && gap == null && keys.getHeight() > 0) {
            keys.animate().cancel();
            if (reduced) keys.setAlpha(0f);
            else keys.animate().alpha(0f).setDuration(duration).setInterpolator(settle).start();
        }
        pad.animate().cancel();
        if (reduced) {
            pad.setAlpha(1f);
            pad.setTranslationY(0f);
            return;
        }
        pad.setAlpha(0f);
        pad.setTranslationY(mHost.dpToPx(12));
        pad.animate().alpha(1f).translationY(0f).setDuration(duration).setInterpolator(settle)
            .start();
    }

    /**
     * Put up the keyboard the touchpad borrows its frame from, as mouse mode's own
     * ({@link com.termux.app.terminal.inappkeyboard.KeyboardOwner.Raiser#MOUSE_MODE}). Nobody asked
     * for a keyboard here, so the visibility listener is held off: this must not read as the user
     * pinning one.
     */
    public void raiseDisplayFrameKeyboard() {
        TermuxInAppKeyboard keyboard = mHost.inAppKeyboard();
        if (keyboard == null) return;
        mRaisingDisplayFrameKeyboard = true;
        try {
            keyboard.onOwnerEvent(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.MOUSE_MODE_RAISED,
                TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION, TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        } finally {
            mRaisingDisplayFrameKeyboard = false;
        }
    }

    /**
     * The touchpad let its frame go: what mouse mode raised for it goes down, and only that (a
     * keyboard you had up before mouse mode, or claimed since, stays; the owner decides, parked or
     * not). Nobody asked for a keyboard to go here either, so the visibility listener is held off.
     */
    public void lowerDisplayFrameKeyboard() {
        TermuxInAppKeyboard keyboard = mHost.inAppKeyboard();
        if (keyboard == null) return;
        mRaisingDisplayFrameKeyboard = true;
        try {
            keyboard.onOwnerEvent(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.MOUSE_MODE_ENDED,
                TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION, TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        } finally {
            mRaisingDisplayFrameKeyboard = false;
        }
    }

    /** You asked for the keys in front of the pad: an up keyboard is yours (a claim, as a pull-up is). */
    private void claimDisplayFrameKeyboard() {
        TermuxInAppKeyboard keyboard = mHost.inAppKeyboard();
        if (keyboard == null || !keyboard.isVisible()) return;
        keyboard.onOwnerEvent(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.PULL_UP,
            TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION, TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
    }

    /** Ends the pad's layout wait, if one is on, and lets the next attach wait once again. */
    public void releaseDisplayTouchpadWait() {
        if (mDisplayTouchpadWait != null) mDisplayTouchpadWait.cancel();
        mDisplayTouchpadWait = null;
        mDisplayTouchpadWaited = false;
    }
}
