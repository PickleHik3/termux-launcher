package com.termux.app.assistant;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.ReducedMotion;
import com.termux.app.assistant.face.SmallFaceView;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;

/**
 * {@link AssistantAway}'s card, raised over the terminals as a menu is: the face, how it goes and with what, and Stop.
 * Its bounds are larger than its surface by the shadow.
 */
final class AssistantAwayCard extends FrameLayout {

    enum Says { WORKS, ASKS, DONE, STOPPED }

    /** The words keep their width, so the card stands still while one command follows another. */
    private static final float HEIGHT_DP = 56f, BUTTON_DP = 44f, WORDS_DP = 148f;
    private static final long FADE_MS = 120L, SLIDE_MS = 220L;

    private final LinearLayout surface;
    private final SmallFaceView face;
    private final TextView line, command;
    private final ImageButton stop;
    /** What the shadow takes on each side: left, top, right, bottom. */
    private final int[] shadow;
    @Nullable private Says says;
    /** Beside {@link #animate}, which has the fade. */
    @Nullable private android.animation.ObjectAnimator slide;
    @NonNull private String runs = "";

    AssistantAwayCard(@NonNull Context context, @NonNull Runnable onStop, @NonNull Runnable onOpen) {
        super(context);
        PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        AssistantUi.Palette palette = AssistantUi.Palette.read(this);
        shadow = PhysicalSurfaceViews.dress(this, spec, AssistantUi.dp(context, HEIGHT_DP / 2f), 0);
        surface = new LinearLayout(context);
        surface.setGravity(Gravity.CENTER_VERTICAL);
        surface.setMinimumHeight(AssistantUi.dp(context, HEIGHT_DP));
        surface.setPaddingRelative(AssistantUi.dp(context, 8), 0, AssistantUi.dp(context, 6), 0);
        addView(surface, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        face = new SmallFaceView(context, palette.onSurfaceVariant, palette.primary);
        surface.addView(face, own());

        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        line = AssistantUi.text(context);
        line.setTextSize(14f);
        line.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        line.setTextColor(palette.onSurface);
        line.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(line);
        command = AssistantUi.text(context);
        command.setTextSize(12f);
        command.setTypeface(android.graphics.Typeface.MONOSPACE);
        command.setTextColor(palette.onSurfaceVariant);
        command.setSingleLine(true);
        command.setEllipsize(android.text.TextUtils.TruncateAt.END);
        command.setTextDirection(TEXT_DIRECTION_LTR);
        words.addView(command);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(AssistantUi.dp(context, WORDS_DP), ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.setMarginStart(AssistantUi.dp(context, 8));
        wp.setMarginEnd(AssistantUi.dp(context, 8));
        surface.addView(words, wp);

        stop = AssistantUi.iconButton(context, R.drawable.ic_assistant_stop, R.string.assistant_stop, palette.onSurface, 24f, BUTTON_DP);
        stop.setOnClickListener(v -> onStop.run());
        surface.addView(stop, new LinearLayout.LayoutParams(AssistantUi.dp(context, BUTTON_DP), AssistantUi.dp(context, BUTTON_DP)));
        surface.setOnClickListener(v -> onOpen.run());
        surface.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        wear(Says.WORKS);
    }

    private static LinearLayout.LayoutParams own() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    @NonNull
    SmallFaceView face() {
        return face;
    }

    /** The middle of the face on screen. */
    float faceX() {
        return at(0) + face.getWidth() / 2f;
    }

    float faceY() {
        return at(1) + face.getHeight() / 2f;
    }

    private int at(int axis) {
        int[] at = new int[2];
        face.getLocationOnScreen(at);
        return at[axis];
    }

    /** What it does now, a line of it; seen while it works or asks. */
    void runs(@NonNull String what) {
        if (runs.equals(what)) return;
        runs = what;
        if (says != null) wear(says);
    }

    /** Other words fade in. */
    void say(@NonNull Says what) {
        if (what == says) return;
        if (getAlpha() < 1f || ReducedMotion.isEnabled(getContext())) {
            wear(what);
            return;
        }
        says = what;
        animate().alpha(0f).setDuration(FADE_MS).withEndAction(() -> {
            wear(what);
            animate().alpha(1f).setDuration(FADE_MS).start();
        }).start();
    }

    private void wear(@NonNull Says what) {
        says = what;
        int words = what == Says.WORKS ? R.string.assistant_away_working : what == Says.ASKS ? R.string.assistant_status_asking
            : what == Says.STOPPED ? R.string.assistant_stopped : R.string.assistant_away_done;
        line.setText(words);
        boolean works = what == Says.WORKS || what == Says.ASKS, named = works && !runs.isEmpty();
        line.setMaxLines(named ? 1 : 2);
        command.setText(runs);
        AssistantUi.setVisible(command, named);
        AssistantUi.setVisible(stop, works);
        surface.setContentDescription(getContext().getString(R.string.assistant_title) + ". " + getContext().getString(words));
    }

    /** The upper right corner of its surface, in its layer. */
    void standAt(int right, int top) {
        LayoutParams lp = (LayoutParams) getLayoutParams();
        int side = ((View) getParent()).getWidth() - right, end = side - shadow[2], over = top - shadow[1];
        boolean stood = lp.gravity == (Gravity.TOP | Gravity.RIGHT);
        if (stood && lp.rightMargin == end && lp.topMargin == over) return;
        // The panes under it moved: it goes along.
        if (stood && getAlpha() > 0f && !ReducedMotion.isEnabled(getContext())) {
            setTranslationX(getTranslationX() + end - lp.rightMargin);
            setTranslationY(getTranslationY() + lp.topMargin - over);
            if (slide != null) slide.cancel();
            slide = android.animation.ObjectAnimator.ofPropertyValuesHolder(this,
                android.animation.PropertyValuesHolder.ofFloat(TRANSLATION_X, 0f), android.animation.PropertyValuesHolder.ofFloat(TRANSLATION_Y, 0f));
            slide.setDuration(SLIDE_MS).setInterpolator(new android.view.animation.DecelerateInterpolator());
            slide.start();
        }
        lp.gravity = Gravity.TOP | Gravity.RIGHT;
        lp.leftMargin = side - shadow[0];
        lp.rightMargin = end;
        lp.topMargin = over;
        setLayoutParams(lp);
    }
}
