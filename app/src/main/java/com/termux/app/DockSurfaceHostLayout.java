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
}
