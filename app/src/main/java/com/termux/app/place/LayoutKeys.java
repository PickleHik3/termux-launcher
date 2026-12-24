package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;

import java.util.Locale;

/**
 * How the launcher's layout values are named in its preferences. The {@code layout.*} names are
 * also the ones {@link LayoutDocumentPrefs} finds in the {@code layouts} documents.
 */
final class LayoutKeys {

    static final String PLACE = "place.";
    static final String LAYOUT = "layout.";

    private LayoutKeys() {}

    /** {@code layout.<scope><orientation>.<key>}: one value of one layout in one orientation. */
    @NonNull
    static String layoutKey(@NonNull LayoutVariant variant, @NonNull PlaceOrientation orientation,
                            @NonNull String key) {
        return LAYOUT + variant.keyScope() + orientation.storageValue() + "." + key;
    }

    /** {@code layout.<scope><key>}: one value of one layout, for both orientations. */
    @NonNull
    static String layoutWideKey(@NonNull LayoutVariant variant, @NonNull String key) {
        return LAYOUT + variant.keyScope() + key;
    }

    /**
     * {@code place.dress.<kind>.<orientation>.<element>}: whether pages of one kind showed one
     * element in one orientation (#171).
     */
    @NonNull
    static String kindKey(@NonNull PageKind kind, @NonNull PlaceOrientation orientation,
                          @NonNull Element element) {
        return PLACE + "dress." + placeKey(kind) + "." + orientation.storageValue() + "."
            + element.storageKey();
    }

    /** {@code place.<kind>.<key>}: what one kind of page remembers of its own. */
    @NonNull
    static String memoryKey(@NonNull PageKind place, @NonNull String key) {
        return PLACE + placeKey(place) + "." + key;
    }

    /** {@code place.page_layout.<id>}: whether page {@code id} held a layout of its own (ADR 0015). */
    @NonNull
    static String pageLayoutKey(int pageId) {
        return PLACE + "page_layout." + pageId;
    }

    @NonNull
    static String placeKey(@NonNull PageKind place) {
        return place.name().toLowerCase(Locale.ROOT);
    }
}
