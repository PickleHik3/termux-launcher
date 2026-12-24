package com.termux.app.tiling.desktop;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.termux.R;

/**
 * What a terminal pane shows while no shell can come to it because the terminal's setup failed
 * ({@link TilingDesktop#setFailedSetup}): one line and the way on, in place of an empty
 * pane that takes keys and answers nothing. On a ground of its own, so it reads over any wallpaper.
 */
final class TerminalNotReady extends LinearLayout {

    private static final float MARGIN_DP = 24f;
    private static final float CORNER_DP = 20f;

    TerminalNotReady(@NonNull Context context, @NonNull Runnable explain) {
        super(context);
        float density = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(16f * density);
        setPadding(pad, pad, pad, pad / 2);
        GradientDrawable ground = new GradientDrawable();
        ground.setColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHigh));
        ground.setCornerRadius(CORNER_DP * density);
        setBackground(ground);

        TextView line = new TextView(context);
        line.setText(R.string.bootstrap_error_title);
        line.setTextSize(16f);
        line.setGravity(Gravity.CENTER);
        line.setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface));
        addView(line, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        MaterialButton finish = new MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        finish.setText(R.string.bootstrap_error_finish);
        finish.setOnClickListener(v -> explain.run());
        addView(finish, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** In the middle of the pane, clear of its edges. */
    @NonNull
    static android.widget.FrameLayout.LayoutParams place(@NonNull Context context) {
        android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        int margin = Math.round(MARGIN_DP * context.getResources().getDisplayMetrics().density);
        params.setMargins(margin, margin, margin, margin);
        return params;
    }
}
