package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.ReducedMotion;
import com.termux.app.window.FrameBeat;

/**
 * Keeps one {@link DockAssistantSign} going while it can be seen, and only then. All signs take their steps on one beat, so that
 * two in sight are drawn in the same frames. Whether anything may move is read as it comes in sight and at each of its
 * stops, so a switch the user turns while it works holds here too. Main thread.
 */
public final class SignTurn {

    @NonNull private final Context context;
    @NonNull private final Runnable redraw;
    @NonNull private final FrameBeat beat = new FrameBeat(this::onBeat);
    private boolean seen, still;

    /** {@code redraw} draws the sign again, and tells {@link #drawn}. */
    public SignTurn(@NonNull Context context, @NonNull Runnable redraw) {
        this.context = context;
        this.redraw = redraw;
    }

    /** Whether it may not move, for {@link DockAssistantSign#show}. */
    public boolean isStill() {
        return still;
    }

    /** Reads whether it may move. */
    public void read() {
        still = !ReducedMotion.mayMove(context);
    }

    /** It came on screen, and is then to be drawn, or left it. */
    public void setSeen(boolean now) {
        seen = now;
        if (seen) read();
        else beat.cancel();
    }

    /** {@code sign} was drawn as it is at {@code now}, a frame's time; null: none is shown. */
    public void drawn(@Nullable DockAssistantSign sign, long now) {
        long wait = seen && sign != null ? sign.waitAt(now) : DockAssistantSign.STILL;
        if (wait == DockAssistantSign.STILL) {
            beat.cancel();
            return;
        }
        if (wait > FrameBeat.SHARED_MS) {
            read();
            // Once more, as it stands for good.
            if (still) wait = 0L;
        }
        beat.bookShared(now, wait);
    }

    private void onBeat(long now) {
        if (seen) redraw.run();
    }

    @VisibleForTesting
    boolean booked() {
        return beat.isBooked();
    }
}
