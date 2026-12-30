package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.app.terminal.PaneContentFrame;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

/**
 * The Assistant's terminal as a card in the chat, under the command that runs in it: a slot the terminal pane controller
 * draws the shell in, as it does in a Terminal widget. Its header is a line of the command's card: the folder, where that
 * says something, and the two things that can be done with it. What is under that is for watching: a finger there scrolls the chat.
 */
final class AssistantTerminalWindow extends FrameLayout implements HostedFloatSlot {

    /** The header's height; and the card's, as this share of the screen's, within these, dp. */
    private static final float HEADER_DP = 40f, SHARE = .27f, LEAST_DP = 148f, MOST_DP = 248f;
    private static final float CORNER_DP = 20f;
    /** About the room the terminal leaves round its text, dp. */
    private static final float TEXT_INSET_DP = 8f;

    private final FrameLayout frame;
    private final LinearLayout head;
    private final TextView folder;
    private final ImageButton open, hide;
    private final float density;
    @Nullable private TerminalSession shell;
    private final android.graphics.Path outline = new android.graphics.Path();
    private float[] corners = new float[8];

    AssistantTerminalWindow(@NonNull Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        frame = new FrameLayout(context) {
            @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                // Its rows run up to the header.
                for (int i = 0; i < getChildCount(); i++) PaneContentFrame.squareEdgesOf(getChildAt(i), true, false);
            }
        };
        // Its words are in the thread as the commands and their output; here is only that it is a terminal.
        frame.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LayoutParams under = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        int high = AssistantUi.dp(context, HEADER_DP);
        under.topMargin = high;
        addView(frame, under);
        head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(AssistantUi.dp(context, 14), 0, AssistantUi.dp(context, 1), 0);
        folder = AssistantUi.text(context);
        folder.setTypeface(Typeface.MONOSPACE);
        folder.setTextSize(13f);
        folder.setSingleLine(true);
        folder.setEllipsize(TextUtils.TruncateAt.START);
        folder.setTextDirection(TEXT_DIRECTION_LTR);
        head.addView(folder, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        open = AssistantUi.iconButton(context, R.drawable.ic_ms_splitscreen, R.string.assistant_job_open, 0, 20f, HEADER_DP);
        head.addView(open);
        hide = AssistantUi.iconButton(context, R.drawable.ic_assistant_terminal_hide, R.string.assistant_job_hide_terminal, 0, 20f, HEADER_DP);
        head.addView(hide);
        addView(head, new LayoutParams(LayoutParams.MATCH_PARENT, high));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(context.getString(R.string.assistant_terminal));
    }

    void setActions(@NonNull Runnable opens, @NonNull Runnable hides) {
        open.setOnClickListener(v -> opens.run());
        hide.setOnClickListener(v -> hides.run());
    }

    /** Where the work goes on; null for nowhere worth a word. */
    void setFolder(@Nullable String where) {
        AssistantUi.setText(folder, where == null ? "" : where);
    }

    /** The ground of the card it is a part of. */
    void setGround(int fill) {
        head.setBackgroundColor(fill);
    }

    void setInk(int ink) {
        folder.setTextColor(ink);
        AssistantUi.tint(open, ink);
        AssistantUi.tint(hide, ink);
    }

    void setShell(@Nullable TerminalSession shell) {
        this.shell = shell;
    }

    @Nullable
    TerminalSession shell() {
        return shell;
    }

    /** Where column {@code col} of row {@code row} is, own px. */
    float textX(@NonNull TerminalEmulator emulator, float col) {
        return TEXT_INSET_DP * density + col * emulator.getCellWidthPixels();
    }

    float textY(@NonNull TerminalEmulator emulator, float row) {
        return (HEADER_DP + TEXT_INSET_DP) * density + (row + .5f) * emulator.getCellHeightPixels();
    }

    /** How tall it stands in the chat, px; it stays that with the keyboard up, so the shell keeps its lines. */
    int highPx() {
        float screen = getResources().getConfiguration().screenHeightDp;
        return Math.round(Math.max(LEAST_DP, Math.min(MOST_DP, SHARE * screen)) * density);
    }

    /** Its corners, as a path takes them. */
    void setCorners(@NonNull float[] radii) {
        corners = radii;
        shape();
    }

    private void shape() {
        outline.rewind();
        outline.addRoundRect(0f, 0f, getWidth(), getHeight(), corners, android.graphics.Path.Direction.CW);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        shape();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        int save = canvas.save();
        canvas.clipPath(outline);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
    }

    @Override
    public boolean onInterceptTouchEvent(@NonNull android.view.MotionEvent ev) {
        return ev.getY() >= head.getBottom();
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull android.view.MotionEvent event) {
        return false;
    }

    @Override @NonNull public FrameLayout paneFrame() {
        return frame;
    }

    @Override @NonNull public View liftTarget() {
        return this;
    }

    @Override public float cornerRadiusPx() {
        return CORNER_DP * density;
    }

    @Override public int groundAlpha() {
        return 255;
    }

    /** Its header is the card's. */
    @Override public void woreGround(int argb) { }
}
