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
import com.termux.app.notice.TerminalDress;

/** {@link AssistantAway}'s card, dressed like the notes that stand over a terminal: the face and Stop, and a line when it has one. */
final class AssistantAwayCard extends LinearLayout {

    enum Says { WORKS, ASKS, DONE, STOPPED }

    private static final float HEIGHT_DP = 52f, BUTTON_DP = 44f;
    private static final long FADE_MS = 120L;

    private final SmallFaceView face;
    private final TextView line;
    private final ImageButton stop;
    private final TerminalDress dress;
    @Nullable private Says says;

    AssistantAwayCard(@NonNull Context context, @Nullable TerminalDress.Source wears, @NonNull Runnable onStop, @NonNull Runnable onOpen) {
        super(context);
        dress = TerminalDress.resolve(context, wears);
        AssistantUi.Palette palette = AssistantUi.Palette.read(this);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(AssistantUi.dp(context, HEIGHT_DP));
        setPadding(AssistantUi.dp(context, 8), 0, AssistantUi.dp(context, 4), 0);
        face = new SmallFaceView(context, palette.onSurfaceVariant, palette.primary);
        addView(face, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        line = AssistantUi.text(context);
        line.setTextSize(14f);
        line.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        line.setTextColor(palette.primary);
        line.setSingleLine(true);
        line.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(AssistantUi.dp(context, 8));
        lp.setMarginEnd(AssistantUi.dp(context, 8));
        addView(line, lp);

        stop = AssistantUi.iconButton(context, R.drawable.ic_assistant_stop, R.string.assistant_stop, dress.textColor, 24f, BUTTON_DP);
        stop.setOnClickListener(v -> onStop.run());
        addView(stop, new LayoutParams(AssistantUi.dp(context, BUTTON_DP), AssistantUi.dp(context, BUTTON_DP)));
        setOnClickListener(v -> onOpen.run());
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        wear(Says.WORKS);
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

    /** It takes another width with other words, so it fades over to them. */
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
        // The face says that it works.
        AssistantUi.setVisible(line, what != Says.WORKS);
        AssistantUi.setVisible(stop, what == Says.WORKS || what == Says.ASKS);
        setContentDescription(getContext().getString(R.string.assistant_title) + ". " + getContext().getString(words));
    }

    /** Its upper right corner, in its layer. */
    void standAt(int right, int top) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        int side = ((View) getParent()).getWidth() - right;
        if (lp.gravity == (Gravity.TOP | Gravity.RIGHT) && lp.rightMargin == side && lp.topMargin == top) return;
        lp.gravity = Gravity.TOP | Gravity.RIGHT;
        lp.leftMargin = lp.rightMargin = side;
        lp.topMargin = top;
        setLayoutParams(lp);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (h != oldh) setBackground(dress.background(h));
    }
}
