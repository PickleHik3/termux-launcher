package com.termux.app.launcher.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.StepStack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What one stretch of editing Home has changed: from edit mode opening to its closing, or, outside it, while a widget has its
 * handles. Undo, Revert and the cross work from this alone.
 *
 * <p>{@code WidgetPaneController.edits} is the one place it is kept. It ends as a whole ({@link #next}), and a window that is
 * rebuilt during edit mode hands it on as a whole ({@link #copy}), so something new that a visit has to remember is a field
 * here and a line in {@link #copy}, and nothing to clear.
 */
final class HomeEdits {
    /** Home before the first change; null while nothing was touched. Revert goes back to it. */
    @Nullable EditSnapshot opening;
    /** Home as the edit mode visit opened on it, for its pages: the visit can change those first. */
    @Nullable EditSnapshot pagesOpened;
    /** The layout before each change, oldest first: Undo takes the last. */
    final StepStack<EditSnapshot> steps = new StepStack<>();
    /** What the Add sheet put on Home during the visit: Undo and Revert take exactly these off. */
    final Set<Integer> adds = new HashSet<>();
    /**
     * Built-ins a replacement took off during the visit, by id: they hold no host ID, so Undo and
     * Revert can put them back where they stood.
     */
    final Map<Integer, LauncherWidgetRecord> replaced = new HashMap<>();
    /** What the bin or a Revert took off, by id, held for its Undo until edit mode closes. */
    final Set<Integer> held = new HashSet<>();

    /** One change is done: {@code before} is the layout it started from. Returns the step's token. */
    long changed(@NonNull EditSnapshot before) {
        if (opening == null) opening = before;
        return steps.push(before);
    }

    boolean untouched() {
        return opening == null && steps.isEmpty();
    }

    /** The edits that begin after these ended: nothing in them, and no token of these is given again. */
    @NonNull HomeEdits next() {
        HomeEdits next = new HomeEdits();
        next.steps.copyFrom(steps);
        next.steps.clear();
        return next;
    }

    /** These as they are now, for the window that is rebuilt; what is done to either later does not show in the other. */
    @NonNull HomeEdits copy() {
        HomeEdits copy = new HomeEdits();
        copy.opening = opening;
        copy.pagesOpened = pagesOpened;
        copy.steps.copyFrom(steps);
        copy.adds.addAll(adds);
        copy.replaced.putAll(replaced);
        copy.held.addAll(held);
        return copy;
    }
}
