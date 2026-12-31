package com.termux.app.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.termux.app.page.PageDock;

/** One of the user's own Dock buttons, as a pill of the page's foot: a tap, a swipe up where it has one, and a hold that says what it is. */
@SuppressLint("ViewConstructor")
final class AssistantOwnPill extends androidx.appcompat.widget.AppCompatTextView {
    private final PageDock.Own button;
    private final int slop;
    private float downX, downY;

    AssistantOwnPill(@NonNull Context context, @NonNull PageDock.Own button) {
        super(context);
        this.button = button;
        slop = 2 * ViewConfiguration.get(context).getScaledTouchSlop();
        setSingleLine(true);
        setGravity(Gravity.CENTER);
        setIncludeFontPadding(false);
        setContentDescription(button.name());
        setTooltipText(button.name());
        setOnClickListener(v -> button.tap());
        if (button.hasUp()) ViewCompat.replaceAccessibilityAction(this, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SCROLL_UP, null, (view, args) -> {
            button.up();
            return true;
        });
    }

    /** What holds the field would take a swipe up for the Dock's own. */
    @Override
    public boolean canScrollVertically(int direction) {
        return direction > 0 && button.hasUp() || super.canScrollVertically(direction);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
        }
        float up = downY - event.getY();
        if (event.getActionMasked() == MotionEvent.ACTION_UP && button.hasUp() && up > slop && up > Math.abs(event.getX() - downX)) {
            event.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(event);
            button.up();
            return true;
        }
        return super.onTouchEvent(event);
    }
}
