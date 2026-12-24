package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.SavedWorkspace;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWorkspace;

/**
 * One card of the Saved row (#359; under Trmx a saved Workspace, #431): its name, the layout it is
 * drawn from (CardFacts, never a bitmap) and whether it opens at start; null facts draw a plain
 * face, for a file that would not read.
 */
public final class SavedCard {
    @NonNull public final String name;
    @Nullable public final CardFacts.Workspace facts;
    /** A saved Workspace marked Open at start. */
    public final boolean openAtStart;
    /** How many panes it holds, as its card says (round 3); -1 for a file that would not read. */
    public final int paneCount;

    public SavedCard(@NonNull String name, @Nullable CardFacts.Workspace facts) {
        this(name, facts, false);
    }

    public SavedCard(@NonNull String name, @Nullable CardFacts.Workspace facts, boolean openAtStart) {
        this(name, facts, openAtStart, -1);
    }

    public SavedCard(@NonNull String name, @Nullable CardFacts.Workspace facts, boolean openAtStart, int paneCount) {
        this.name = name;
        this.facts = facts;
        this.openAtStart = openAtStart;
        this.paneCount = paneCount;
    }

    /** Whether two reads of the saved Workspaces draw the same row of cards. */
    static boolean alike(@NonNull java.util.List<SavedCard> a, @NonNull java.util.List<SavedCard> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            SavedCard one = a.get(i);
            SavedCard two = b.get(i);
            if (!one.name.equals(two.name) || one.openAtStart != two.openAtStart || one.paneCount != two.paneCount
                || !CardFacts.alike(one.facts, two.facts)) return false;
        }
        return true;
    }

    /**
     * Saved Workspace {@code name}'s card, drawn as its Workspace's schematic; {@code saved} null
     * for a file that would not read. Pure: built on the files' thread, off the main one.
     */
    @NonNull
    public static SavedCard of(@NonNull String name, @Nullable SavedWorkspace saved) {
        TilingWorkspace workspace = saved == null ? null : saved.preview();
        CardFacts.Workspace facts = workspace == null ? null : StackOverviewModel.schematic(workspace, TilingStack.NO_PANE);
        return new SavedCard(name, facts, saved != null && saved.openAtStart(),
            workspace == null ? -1 : workspace.panes().size());
    }
}
