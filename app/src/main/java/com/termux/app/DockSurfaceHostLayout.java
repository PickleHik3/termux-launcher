package com.termux.app;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


/**
 * The dock's glass host ({@code accessory_surface_host}): the frost, its tint and the dock's
 * glass light stand in it. A plain {@link FrameLayout} that lets live blur record the children
 * beneath the dock's backdrop.
 */
public final class DockSurfaceHostLayout extends FrameLayout
    implements com.termux.app.chrome.LiveBackdrop.Container {

    public DockSurfaceHostLayout(@NonNull Context context) {
        super(context);
    }

    public DockSurfaceHostLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public DockSurfaceHostLayout(@NonNull Context context, @Nullable AttributeSet attrs,
                                 int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** Live blur records the children beneath the dock's backdrop from here. */
    @Override
    public void drawChildForBackdrop(@NonNull Canvas canvas, @NonNull View child) {
        drawChild(canvas, child, getDrawingTime());
    }

    // DIAG(host-ty): every change of the host's translationY with its caller; revert before merge.
    @Override
    public void setTranslationY(float translationY) {
        if (com.termux.app.chrome.MotionLog.enabled && translationY != getTranslationY()) {
            StackTraceElement[] st = new Throwable().getStackTrace();
            StringBuilder by = new StringBuilder();
            for (int k = 1; k < Math.min(st.length, 4); k++)
                by.append(st[k].getClassName().replaceAll(".*\\.", "")).append('.')
                    .append(st[k].getMethodName()).append(':').append(st[k].getLineNumber()).append(' ');
            com.termux.app.chrome.MotionLog.log("host-ty", "was=" + getTranslationY() + " now="
                + translationY + " by=" + by);
        }
        super.setTranslationY(translationY);
    }
}
