package com.termux.app.assistant.screen;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneRetroStyle;

/**
 * What a terminal effect puts on the Assistant's page: a night of stars under everything, or a CRT's lines and the TFT's
 * cells over its glass and under every word. Nothing without an effect.
 */
public final class ScreenSkin extends FrameLayout {
    @Nullable private PageSkyView sky;
    @Nullable private PageLinesView lines;
    private float slid;

    public ScreenSkin(@NonNull Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    /** {@code amount} of {@code style} ({@link com.termux.app.terminal.RetroTuning#amount}). */
    public void wear(@NonNull PaneRetroStyle style, float amount) {
        boolean stars = style == PaneRetroStyle.STARFIELD, lined = style.wearsVeil();
        if (stars && sky == null) {
            sky = new PageSkyView(getContext());
            addView(sky, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            sky.slide(slid);
        } else if (!stars && sky != null) {
            removeView(sky);
            sky = null;
        }
        if (sky != null) sky.setAmount(amount);
        if (lined && lines == null) {
            lines = new PageLinesView(getContext());
            addView(lines, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (!lined && lines != null) {
            removeView(lines);
            lines = null;
        }
        if (lines != null) lines.setLook(style, amount);
    }

    /** The page stands {@code x} px from its place on the wall: the stars stay behind by their depth. */
    public void slide(float x) {
        slid = x;
        if (sky != null) sky.slide(x);
    }
}
