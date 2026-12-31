package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * What was on the screen as the Assistant was called over it: the terminals, which it reads as they are, and a picture of
 * the rest, which comes a moment later. Main thread.
 */
public final class AssistantSeen {

    /** The terminals in sight. */
    @NonNull final List<OpenTerminal> terminals;
    /** How many panes are in sight, those included; 0 on Home. */
    final int panes;
    /** Something in sight is no terminal: a picture is being taken. */
    final boolean pictured;
    @Nullable private File picture;
    @Nullable private Consumer<File> waits;
    private boolean forgotten;

    public AssistantSeen(@NonNull List<OpenTerminal> terminals, int panes, boolean pictured) {
        this.terminals = new ArrayList<>(terminals);
        this.panes = Math.max(panes, terminals.size());
        this.pictured = pictured;
    }

    /** The picture is there; null when none could be taken. */
    public void picture(@Nullable File file) {
        picture = file;
        if (forgotten) forget();
        else if (file != null && waits != null) waits.accept(file);
    }

    void whenPictured(@NonNull Consumer<File> then) {
        waits = then;
        if (picture != null) then.accept(picture);
    }

    /** Nobody asks about it: its picture goes. */
    void forget() {
        forgotten = true;
        waits = null;
        AssistantSight.drop(picture);
        picture = null;
    }
}
