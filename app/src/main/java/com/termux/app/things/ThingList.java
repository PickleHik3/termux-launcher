package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What the list of things shows (the sheet a tap on the bar's selection opens): the things on
 * this screen first, then everything else ("everywhere": Global look, Workspace, Home, Keyboard…),
 * each kept in the order it came, narrowed by a search. Pure.
 */
public final class ThingList {

    @NonNull public final List<Thing> onScreen;
    @NonNull public final List<Thing> everywhere;

    private ThingList(@NonNull List<Thing> onScreen, @NonNull List<Thing> everywhere) {
        this.onScreen = Collections.unmodifiableList(onScreen);
        this.everywhere = Collections.unmodifiableList(everywhere);
    }

    public boolean isEmpty() {
        return onScreen.isEmpty() && everywhere.isEmpty();
    }

    /**
     * {@code all} split into the two sections; a thing named twice is listed once. With a
     * {@code query}, only things whose name, or whose parent's name, holds it (any case).
     */
    @NonNull
    public static ThingList of(@NonNull List<Thing> all, @Nullable String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        ArrayList<Thing> here = new ArrayList<>();
        ArrayList<Thing> elsewhere = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Thing thing : all) {
            if (!seen.add(thing.id)) continue;
            if (!needle.isEmpty() && !matches(thing, all, needle)) continue;
            (thing.onScreen() != null ? here : elsewhere).add(thing);
        }
        return new ThingList(here, elsewhere);
    }

    private static boolean matches(@NonNull Thing thing, @NonNull List<Thing> all, @NonNull String needle) {
        if (thing.label.toLowerCase(Locale.ROOT).contains(needle)) return true;
        if (thing.parentId == null) return false;
        for (Thing parent : all) {
            if (parent.id.equals(thing.parentId)) {
                return parent.label.toLowerCase(Locale.ROOT).contains(needle);
            }
        }
        return false;
    }
}
