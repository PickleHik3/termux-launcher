package com.termux.app.controlbar;

import android.graphics.Canvas;

import androidx.annotation.NonNull;

/** The face the Dock's Assistant widget draws; the Assistant makes it ({@link ControlBar.AssistantDoor#face}). */
public interface DockAssistantFace {

    enum Mood {REST, WORK, ASK, DONE, SORRY}

    /**
     * It shows {@code mood} in {@code lit} from {@code time} on, its eyes {@code lookX}, {@code lookY} cells off
     * what the mood looks at; {@code still}: at once, with no motion.
     */
    void show(@NonNull Mood mood, float lookX, float lookY, int lit, long time, boolean still);

    /** Glad for a moment, over what it shows; {@code still}: not at all. */
    void cheer(long time, boolean still);

    boolean movingAt(long time);

    /** Draws it as large as {@code width} by {@code height} px holds around ({@code cx}, {@code cy}); {@code bare}: without its head, for a low place. */
    void draw(@NonNull Canvas canvas, float cx, float cy, float width, float height, boolean bare, int plain, long time);
}
