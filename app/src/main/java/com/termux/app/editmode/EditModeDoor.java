package com.termux.app.editmode;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.things.ThingIds;


/**
 * The doors into edit mode from outside the launcher's screen: Settings search
 * ({@code EditModeSearch}), whose hit on a look opens edit mode on that look's card (spec "Edit
 * mode and Settings"), through the Intent {@code SettingsEditorDoors.editModeIntent} builds.
 * Offered only while the Trmx desktop is switched on.
 */
public final class EditModeDoor {

    private EditModeDoor() { }

    /** The Intent extra naming the card to open: a {@link EditModeController.Card} or {@link #AT_REST}. */
    public static final String EXTRA_CARD = "com.termux.app.extra.EDIT_MODE_CARD";
    /** Opens edit mode with no card raised. */
    public static final String AT_REST = "rest";
    /**
     * The Workspace card's door (#451, the Windows card until #482): the pane menu's Appearance.
     * It names
     * {@link EditModeController.Card#WINDOWS}, so edit mode opens on that card.
     */
    public static final String WINDOWS = "WINDOWS";
    /** Search hits that open edit mode carry this in place of a Settings page's class. */
    static final String SCREEN_PREFIX = "editmode:";

    /** Whether edit mode's doors are offered: always, on the Trmx desktop. */
    public static boolean offered(@NonNull Context context) {
        return true;
    }

    /** The page a search hit carries to open edit mode on {@code extra}'s card (or at rest). */
    @NonNull
    public static String screenOf(@NonNull String extra) {
        return SCREEN_PREFIX + extra;
    }

    /** Parts the card a door names from the control whose row it opens at. */
    private static final char AT_ROW = '/';

    /** The {@link #EXTRA_CARD} that opens {@code control}'s card on the tab and at the row that hold it. */
    @NonNull
    public static String extraOf(@NonNull EditModeControls.Control control) {
        return control.card.name() + AT_ROW + control.setting.encode();
    }

    /** The control whose row an {@link #EXTRA_CARD} names, or null when it names a card alone. */
    @Nullable
    static EditModeControls.Control controlOf(@Nullable String extra) {
        int cut = extra == null ? -1 : extra.indexOf(AT_ROW);
        return cut < 0 ? null : EditModeControls.named(extra.substring(cut + 1));
    }

    /** {@code extra} without the row it names. */
    @NonNull
    private static String cardPart(@NonNull String extra) {
        int cut = extra.indexOf(AT_ROW);
        return cut < 0 ? extra : extra.substring(0, cut);
    }

    /** Whether a search hit's page is edit mode's. */
    public static boolean isDoor(@NonNull String screenClass) {
        return screenClass.startsWith(SCREEN_PREFIX);
    }

    /** The {@link #EXTRA_CARD} a search hit on {@code screenClass} hands the launcher. */
    @NonNull
    public static String extraOf(@NonNull String screenClass) {
        return screenClass.substring(SCREEN_PREFIX.length());
    }

    /**
     * What an Intent's {@link #EXTRA_CARD} names: a card, or null for {@link #AT_REST} and for a
     * name this build does not know (edit mode then opens at rest).
     */
    @Nullable
    public static EditModeController.Card cardOf(@NonNull String extra) {
        String name = cardPart(extra);
        for (EditModeController.Card card : EditModeController.Card.values()) {
            if (card.name().equals(name)) return card;
        }
        return cardOfThing(name);
    }

    /**
     * The thing a door's {@link #EXTRA_CARD} (or a carried visit) names: a thing id as it is, a card
     * name of the earlier build as its thing ({@code WINDOWS} is the Workspace), and null for
     * {@link #AT_REST} or nothing (edit mode then opens with nothing selected).
     */
    @Nullable
    public static String thingOf(@Nullable String extra) {
        if (extra == null || extra.isEmpty() || AT_REST.equals(extra)) return null;
        for (EditModeController.Card card : EditModeController.Card.values()) {
            if (card.name().equals(extra)) return thingOf(card);
        }
        return extra;
    }

    /**
     * The thing a door that names none ({@link #AT_REST}: Home's hold menu, Overview's Edit, the
     * palette, Settings) opens on: Global from Home, so the first card is the look of everything,
     * and the Workspace's own card from a Workspace (decided 2026-12-11).
     */
    @NonNull
    public static String thingAtRest(boolean onHome) {
        return onHome ? ThingIds.GLOBAL : ThingIds.WORKSPACE;
    }

    /** The thing edit mode's own {@code card} shows. */
    @NonNull
    public static String thingOf(@NonNull EditModeController.Card card) {
        switch (card) {
            case KEYBOARD: return ThingIds.KEYBOARD;
            case GLOBAL: return ThingIds.GLOBAL;
            case WALLPAPER: return ThingIds.WALLPAPER;
            case HOME: return ThingIds.HOME;
            case BAR: return ThingIds.DOCK;
            default: return ThingIds.WORKSPACE;
        }
    }

    /** Edit mode's own card for thing {@code id}, or null when the thing has none of edit mode's. */
    @Nullable
    public static EditModeController.Card cardOfThing(@Nullable String id) {
        if (id == null) return null;
        for (EditModeController.Card card : EditModeController.Card.values()) {
            if (thingOf(card).equals(id)) return card;
        }
        return null;
    }
}
