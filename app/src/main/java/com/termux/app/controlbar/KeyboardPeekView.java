package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/**
 * The keyboard's peek card (spec "The tiling wall", The keyboard): with the keyboard down on a
 * Workspace, its top border peeks from the screen's bottom, {@link KeyboardHandle#BAND_DP} tall,
 * above Android's home gesture: the keyboard's glass with the same handle in the middle. A tap
 * shows the keyboard, a pull up brings it out under the finger ({@link KeyboardHandleTouch}).
 * While the keyboard's top passes through the card's band the card is the keyboard's top border
 * and the keyboard's glass is drawn only below it ({@link KeyboardHandle#glassCutPx}); past the
 * card's top the keyboard draws its band itself, where the card stood. One layer of glass, one
 * handle, at every frame. Translation only per frame; nothing repaints at rest.
 */
final class KeyboardPeekView extends View {

    @NonNull private final KeyboardHandle.Listener mListener;
    @NonNull private final KeyboardHandleDrawable mHandle;
    @NonNull private final KeyboardHandleTouch mTouch;

    KeyboardPeekView(@NonNull Context context, @NonNull KeyboardHandle.Listener listener) {
        super(context);
        mListener = listener;
        mHandle = new KeyboardHandleDrawable(context);
        mHandle.setCallback(this);
        mTouch = new KeyboardHandleTouch(context, listener, mHandle, true);
        setContentDescription(context.getString(R.string.control_bar_keyboard_pill));
        setVisibility(GONE);
    }

    /** The scheme's ink and the accent the press glows in. */
    void setInks(int ink, int accent) {
        mHandle.setInks(ink, accent);
    }

    /** The card's handle. */
    @NonNull
    KeyboardHandleDrawable handle() {
        return mHandle;
    }

    /** A press on the card lights {@code other} too (the handle in the keyboard's glass). */
    void pressTogether(@NonNull KeyboardHandleDrawable other) {
        mTouch.pressTogether(other);
    }

    /** The keyboard's glass, as the glass service wears it for this card; null for none. */
    void setGlass(@Nullable Drawable glass) {
        if (getBackground() == glass) return;
        setBackground(glass);
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return who == mHandle || super.verifyDrawable(who);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mHandle.setBounds(0, 0, w, h);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        mHandle.draw(canvas);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent ev) {
        return mTouch.onTouchEvent(this, ev);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        // One control, "Keyboard": a screen reader shows or hides it as a tap or a swipe does.
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.keyboard_pill_action_show, getContext().getString(R.string.control_bar_keyboard_pill_show)));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.keyboard_pill_action_hide, getContext().getString(R.string.control_bar_keyboard_pill_hide)));
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable android.os.Bundle arguments) {
        if (KeyboardGrip.performAction(action, mListener)) return true;
        return super.performAccessibilityAction(action, arguments);
    }

    @Override
    protected void onDetachedFromWindow() {
        mTouch.release();
        super.onDetachedFromWindow();
    }
}
