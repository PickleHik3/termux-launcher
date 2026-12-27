package com.termux.app.assistant;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.assistant.face.SheetWindow;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

/**
 * The window in the AI page's sheet through which the user watches the Assistant's terminal: a slot
 * the terminal pane controller draws the shell in, as it does in a Terminal widget.
 */
final class AssistantTerminalWindow extends SheetWindow implements HostedFloatSlot {

    private static final float CORNER_DP = 20f;
    /** About the room the terminal leaves round its text, dp. */
    private static final float TEXT_INSET_DP = 8f;

    private final FrameLayout frame;
    private final float density;
    @Nullable private TerminalSession shell;

    AssistantTerminalWindow(@NonNull Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        frame = new FrameLayout(context);
        // Its words are in the thread as the commands and their output; here is only that it is a terminal.
        frame.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        addView(frame, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(context.getString(R.string.assistant_terminal));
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
        return TEXT_INSET_DP * density + (row + .5f) * emulator.getCellHeightPixels();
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
        setGround(argb);
    }
}
