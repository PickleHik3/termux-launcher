package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockCatalogue;

import java.util.function.Consumer;

/**
 * The Dock button card's controls for another card that edits what a Dock button carries (the
 * keyboard's key card): the same rows, chips and stepper, so both read alike.
 */
public final class DockEditorKit {

    private DockEditorKit() {}

    /** A card's run of capsule rows; rows go into what this returns. */
    @NonNull
    public static LinearLayout capsuleRows(@NonNull Context context, @NonNull LinearLayout column) {
        return DockEditorLook.capsuleRows(context, column);
    }

    /** An inline row: {@code label} at the start, the returned controls at the end. */
    @NonNull
    public static LinearLayout row(@NonNull Context context, @NonNull LinearLayout column,
                                   @NonNull CharSequence label) {
        return DockEditorLook.row(context, column, label, false);
    }

    /** A card chip, the accent while {@code chosen}. */
    @NonNull
    public static TextView chip(@NonNull Context context, @NonNull LinearLayout controls,
                                @NonNull CharSequence label, boolean chosen, @NonNull View.OnClickListener click) {
        return DockEditorLook.chip(context, controls, label, chosen, click);
    }

    /** A number button's stepper, its sides dimmed where it cannot step. */
    public static void stepper(@NonNull Context context, @NonNull LinearLayout column, int label,
                               @NonNull String value, boolean canLess, boolean canMore,
                               @NonNull Runnable less, @NonNull Runnable more) {
        DockEditorCards.stepper(context, column, label, value, canLess, canMore, less, more);
    }

    /** A valued button's choices, {@code chosen} among them; a tap hands {@code pick} another. */
    public static void valueChoices(@NonNull Context context, @NonNull LinearLayout column,
                                    @NonNull DockCatalogue.Button valued, @Nullable String chosen,
                                    @NonNull Consumer<String> pick) {
        DockEditorCards.valueChoices(context, column, valued, chosen, pick);
    }
}
