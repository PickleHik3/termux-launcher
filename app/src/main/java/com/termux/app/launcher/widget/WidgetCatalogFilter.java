package com.termux.app.launcher.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Narrows the widget picker's catalogue to one app, for the App menu's Widgets row. */
public final class WidgetCatalogFilter {

    private WidgetCatalogFilter() {
    }

    /**
     * The groups of {@code packageName} (one per profile), or {@code groups} itself when no
     * package is asked for.
     */
    @NonNull
    public static List<WidgetAppGroup> onlyPackage(@NonNull List<WidgetAppGroup> groups,
                                                   @Nullable String packageName) {
        if (packageName == null || packageName.isEmpty()) return groups;
        List<WidgetAppGroup> kept = new ArrayList<>(2);
        for (WidgetAppGroup group : groups) {
            if (packageName.equals(group.packageName)) kept.add(group);
        }
        return kept;
    }
}
