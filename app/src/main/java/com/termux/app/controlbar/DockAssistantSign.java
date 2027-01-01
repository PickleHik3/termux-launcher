package com.termux.app.controlbar;

import android.graphics.Canvas;

import androidx.annotation.NonNull;

/** The sign the Dock's Assistant widget draws; the Assistant makes it ({@link ControlBar.AssistantDoor#sign}). */
public interface DockAssistantSign {

    /** {@link #waitAt} of a sign that does not move. */
    long STILL = Long.MAX_VALUE;

    /** It shows {@code state} in {@code lit} from {@code time} on; {@code still}: at once, and with no motion after. */
    void show(@NonNull DockAssistant.State state, int lit, long time, boolean still);

    /** In how many ms it looks another way than at {@code time}: 0 for the next frame, {@link #STILL} for never. */
    long waitAt(long time);

    /** Draws it in a square of {@code size} px around ({@code cx}, {@code cy}). */
    void draw(@NonNull Canvas canvas, float cx, float cy, float size, long time);
}
