package com.termux.app.assistant;

import android.content.Context;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;

/** Levels to choose one of, in a row. Where they are too many for it the row scrolls, each at its full size. */
final class AssistantLevels extends HorizontalScrollView {
    private static final float HIGH_DP = 48f, TRACK_DP = 40f, AROUND_DP = 14f, FADE_DP = 28f;

    @NonNull private final LinearLayout row;
    @NonNull private final AssistantUi.Palette palette;
    @NonNull private final IntConsumer choose;
    @NonNull private List<String> names = Collections.emptyList();
    private int chosen = -1;

    AssistantLevels(@NonNull Context c, @NonNull AssistantUi.Palette p, @NonNull IntConsumer choose) {
        super(c);
        palette = p;
        this.choose = choose;
        setHorizontalScrollBarEnabled(false);
        setHorizontalFadingEdgeEnabled(true);
        setFadingEdgeLength(AssistantUi.dp(c, FADE_DP));
        setFillViewport(true);
        setOverScrollMode(OVER_SCROLL_NEVER);
        row = new LinearLayout(c);
        row.setBackground(slab(ColorUtils.setAlphaComponent(p.onSurface, 20), TRACK_DP));
        row.setPadding(0, 0, 0, 0);
        addView(row, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, AssistantUi.dp(c, HIGH_DP)));
    }

    /** As high as {@code highDp} in the middle of what takes the finger. */
    @NonNull
    private Drawable slab(int color, float highDp) {
        int over = AssistantUi.dp(this, (HIGH_DP - highDp) / 2f), side = highDp == TRACK_DP ? 0 : over - AssistantUi.dp(this, (HIGH_DP - TRACK_DP) / 2f);
        return new InsetDrawable(AssistantUi.fill(color, AssistantUi.dp(this, highDp / 2f)), side, over, side, over);
    }

    void show(@NonNull List<String> names, int chosen) {
        if (this.names.equals(names) && this.chosen == chosen) return;
        boolean same = this.names.equals(names);
        this.names = names;
        this.chosen = chosen;
        if (!same) {
            row.removeAllViews();
            for (int i = 0; i < names.size(); i++) row.addView(level(names.get(i), i), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        for (int i = 0; i < row.getChildCount(); i++) dress((TextView) row.getChildAt(i), i == chosen);
        // One at the edge stands half in its fade.
        if (same) smoothScrollTo(middle(), 0);
        else addOnLayoutChangeListener(new OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom, int wasLeft, int wasTop, int wasRight, int wasBottom) {
                removeOnLayoutChangeListener(this);
                scrollTo(middle(), 0);
            }
        });
    }

    /** Where the chosen one stands in the middle, as far as the row goes. */
    private int middle() {
        View at = row.getChildAt(chosen);
        return at == null ? getScrollX() : Math.max(0, Math.min(row.getWidth() - getWidth(), at.getLeft() - (getWidth() - at.getWidth()) / 2));
    }

    @NonNull
    private TextView level(@NonNull String name, int at) {
        TextView level = AssistantUi.text(getContext());
        level.setText(name);
        level.setSingleLine(true);
        level.setGravity(Gravity.CENTER);
        level.setOnClickListener(v -> choose.accept(at));
        ViewCompat.setAccessibilityDelegate(level, new androidx.core.view.AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View host, @NonNull AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.RadioButton.class.getName());
                info.setCheckable(true);
                info.setChecked(at == chosen);
            }
        });
        return level;
    }

    private void dress(@NonNull TextView level, boolean chosen) {
        AssistantUi.type(level, 14f, 20f, true, chosen ? palette.onSecondaryContainer : palette.onSurfaceVariant);
        level.setSelected(chosen);
        Drawable ripple = AssistantUi.ripple(getContext(), slab(0xFFFFFFFF, TRACK_DP - 6f));
        Drawable ground = ripple;
        if (chosen) {
            LayerDrawable both = new LayerDrawable(new Drawable[] {slab(palette.secondaryContainer, TRACK_DP - 6f), ripple});
            // One over the other: nested, the touch would stand inside the insets of both.
            both.setPaddingMode(LayerDrawable.PADDING_MODE_STACK);
            ground = both;
        }
        level.setBackground(ground);
        // After its ground, whose insets it would take for its own.
        int around = AssistantUi.dp(this, AROUND_DP);
        level.setPadding(around, 0, around, 0);
    }
}
