package com.termux.app.editmode.add;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.things.AddItem;
import com.termux.app.things.ThingIds;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the one Add sheet shows and where it opens. Pure: the sections it offers, the one it opens
 * on for a selection, what a search keeps, and whether a widget fits the place of the one it
 * replaces.
 */
public final class AddSheetPolicy {

    private AddSheetPolicy() { }

    /** The sheet's sections, in the order its chips are shown. */
    public enum Section {
        WIDGETS(AddItem.KIND_WIDGET), APPS(AddItem.KIND_APP), PAGES(AddItem.KIND_PAGE);

        /** The {@link AddItem} kind its entries carry. */
        @NonNull public final String kind;

        Section(@NonNull String kind) {
            this.kind = kind;
        }
    }

    /** The search field's hint for {@code section}: what that section's search looks through. */
    @androidx.annotation.StringRes
    public static int searchHint(@NonNull Section section) {
        switch (section) {
            case APPS: return com.termux.R.string.add_search_apps;
            default: return com.termux.R.string.add_search_widgets;
        }
    }

    /** Whether {@code section} has a search: the two page entries are all there is to Pages. */
    public static boolean searchable(@NonNull Section section) {
        return section != Section.PAGES;
    }

    /** The key of the page entry that adds a Home page. */
    public static final String PAGE_HOME = "home";
    /** The key of the page entry that adds a Workspace. */
    public static final String PAGE_WORKSPACE = "workspace";

    /**
     * The section the sheet opens on: widgets for Home or a widget, pages for a page or a
     * Workspace; with nothing selected, or the Dock (whose items are added from its Layout table),
     * the first section. In replace mode it is the section of what is replaced.
     */
    @NonNull
    public static Section opening(@Nullable String thingId, @Nullable String thingKind) {
        if (thingId != null) {
            if (ThingIds.isWidget(thingId) || ThingIds.HOME.equals(thingId)) return Section.WIDGETS;
            if (ThingIds.WORKSPACE.equals(thingId)) return Section.PAGES;
        }
        if (ThingIds.PAGE.equals(thingKind)) return Section.PAGES;
        return Section.WIDGETS;
    }

    /**
     * The sections the sheet offers. In replace mode only the replaced thing's own section;
     * otherwise all of them. The Dock's items are added and replaced from its Layout table. Widgets stays
     * listed where no Home pane is there to take them: the sheet shows an unavailable note in it.
     */
    @NonNull
    public static List<Section> sections(@Nullable String replacing) {
        List<Section> out = new ArrayList<>(4);
        if (replacing == null) {
            out.add(Section.WIDGETS);
            out.add(Section.APPS);
            out.add(Section.PAGES);
            return out;
        }
        Section own = opening(replacing, null);
        out.add(own);
        return out;
    }

    /**
     * Whether a widget whose smallest size is {@code minColumns × minRows} can stand in the place
     * of one that is {@code oldColumns × oldRows}: it takes the place's size, so its smallest must fit.
     */
    public static boolean widgetFitsPlace(int minColumns, int minRows, int oldColumns, int oldRows) {
        return Math.max(1, minColumns) <= oldColumns && Math.max(1, minRows) <= oldRows;
    }

    /** Whether {@code label} survives {@code query}: every word of the query is in it, any case. */
    public static boolean matches(@Nullable String query, @Nullable CharSequence label) {
        if (query == null) return true;
        String trimmed = query.trim();
        if (trimmed.isEmpty()) return true;
        if (label == null) return false;
        String text = label.toString().toLowerCase(Locale.ROOT);
        for (String word : trimmed.toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!text.contains(word)) return false;
        }
        return true;
    }

    /** The entries of {@code items} whose label survives {@code query}. */
    @NonNull
    public static List<AddItem> filter(@NonNull List<AddItem> items, @Nullable String query) {
        List<AddItem> out = new ArrayList<>(items.size());
        for (AddItem item : items) if (matches(query, item.label)) out.add(item);
        return out;
    }
}
