package com.termux.app.launcher.widget;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * What the one Add sheet takes from Home's widget pane to list and carry widgets: the catalogue
 * as the picker has always shown it, whether a provider fits, and the hold-and-carry onto the
 * page. Placing a pick is the pane's {@code AddTarget}.
 */
public interface WidgetAddSource {

    /** Where the catalogue arrives: the app rows first, then every widget inside them. */
    interface Catalog {
        void onSections(@NonNull List<WidgetAppGroup> sections);

        void onGroups(@NonNull List<WidgetAppGroup> groups);
    }

    /**
     * Loads the catalogue sized to Home's grid, narrowed to what fits the place of
     * {@code replacing} (a widget thing id) when given.
     */
    void loadCatalog(@Nullable String replacing, @NonNull Catalog out);

    /** Stops a catalogue load under way. */
    void cancelCatalog();

    /** Whether the row is live in the sheet: it fits the grid, and in replace mode the place. */
    boolean fits(@NonNull WidgetProviderItem item, @Nullable String replacing);

    /** Loads a row's artwork under the catalogue's budget. */
    @NonNull
    WidgetPickerAdapter.PreviewLoader previews();

    /**
     * Whether a widget can be carried to a page from here now: Home is in front with its pane
     * showing. Off it, a hold does what a tap does.
     */
    boolean canCarry();

    /** Lifts the held row out of the sheet onto the page under the finger; false when it did not start. */
    boolean beginCarry(@NonNull WidgetProviderItem item, @NonNull View card, float rawX, float rawY);

    /** The view that takes the carrying finger's stream (the pane). */
    @NonNull
    View carryTarget();

    /**
     * Where a pick's refusal is said while edit mode is open (the Add sheet, or edit mode's notice
     * once it has closed), so it shows where the user is rather than on a Home pane out of view.
     * Null says it on the pane.
     */
    default void noticesTo(@Nullable java.util.function.Consumer<String> sink) {
    }
}
