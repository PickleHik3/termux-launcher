package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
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
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.assistant.face.DotSheetView;
import com.termux.app.assistant.face.SheetWindow;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.app.terminal.PaneContentFrame;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

/**
 * The window in the AI page's sheet through which the user watches the Assistant's terminal: a slot
 * the terminal pane controller draws the shell in, as it does in a Terminal widget. Its header has
 * the small face, the folder and the two things that can be done with the window.
 */
final class AssistantTerminalWindow extends SheetWindow implements HostedFloatSlot {

    private static final float CORNER_DP = 20f;
    /** About the room the terminal leaves round its text, dp. */
    private static final float TEXT_INSET_DP = 8f;

    private final FrameLayout frame;
    private final LinearLayout head;
    private final TextView folder;
    private final ImageButton open, hide;
    private final float density;
    private int ground;
    @Nullable private TerminalSession shell;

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
        int high = AssistantUi.dp(context, DotSheetView.WINDOW_HEADER_DP);
        under.topMargin = high;
        addView(frame, under);
        head = new LinearLayout(context) {
            @Override protected void dispatchDraw(@NonNull Canvas canvas) {
                super.dispatchDraw(canvas);
                line.setColor(ink(.14f));
                canvas.drawRect(0f, getHeight() - Math.max(1f, density), getWidth(), getHeight(), line);
            }
        };
        head.setGravity(Gravity.CENTER_VERTICAL);
        // Down from the face, which is drawn over it.
        head.setPaddingRelative(AssistantUi.dp(context, DotSheetView.FACE_ROOM_DP), 0, AssistantUi.dp(context, 4), 0);
        folder = AssistantUi.text(context);
        folder.setTypeface(Typeface.MONOSPACE);
        folder.setTextSize(13f);
        folder.setSingleLine(true);
        folder.setEllipsize(TextUtils.TruncateAt.START);
        folder.setTextDirection(TEXT_DIRECTION_LTR);
        head.addView(folder, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        open = AssistantUi.iconButton(context, R.drawable.ic_ms_splitscreen, R.string.assistant_job_open, 0, 20f, 44f);
        head.addView(open);
        hide = AssistantUi.iconButton(context, R.drawable.ic_assistant_terminal_hide, R.string.assistant_job_hide_terminal, 0, 20f, 44f);
        head.addView(hide);
        setHead(head, high);
        wear(0xFF101514);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(context.getString(R.string.assistant_terminal));
    }

    void setActions(@NonNull Runnable opens, @NonNull Runnable hides) {
        open.setOnClickListener(v -> opens.run());
        hide.setOnClickListener(v -> hides.run());
    }

    /** Where the work goes on, or a word for the terminal where that says nothing. */
    void setFolder(@Nullable String where) {
        AssistantUi.setText(folder, where == null ? getContext().getString(R.string.assistant_terminal) : where);
    }

    private final Paint line = new Paint();

    /** What is read on the terminal's ground, {@code strong} of it. */
    private int ink(float strong) {
        int full = ColorUtils.calculateLuminance(ground) < .4 ? 0xFFFFFFFF : 0xFF000000;
        return ColorUtils.blendARGB(ground, full, strong);
    }

    /** The header is of the terminal's colours, a little lighter or darker: it is one thing with it. */
    private void wear(int argb) {
        ground = argb | 0xFF000000;
        head.setBackgroundColor(ink(.05f));
        folder.setTextColor(ink(.8f));
        AssistantUi.tint(open, ink(.8f));
        AssistantUi.tint(hide, ink(.8f));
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
        return (DotSheetView.WINDOW_HEADER_DP + TEXT_INSET_DP) * density + (row + .5f) * emulator.getCellHeightPixels();
    }

    @Override
    protected float contentBottom() {
        TerminalEmulator emulator = shell == null ? null : shell.getEmulator();
        return emulator == null ? getHeight() : textY(emulator, emulator.getCursorRow() + 1.5f);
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

    @Override public void woreGround(int argb) {
        wear(argb);
    }
}
