package com.termux.app.surfaces;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


import java.util.Locale;
import com.termux.app.page.PageKind;

/**
 * Every door into the Appearance editor, and the card each one opens (editor-redesign §5, the
 * Door · Today · After table). The rule: a screen's door opens that screen's card, and Global (the
 * palette's card, {@link EditorCard#APPEARANCE}) is always one tap further; the exception is the
 * Home sheet's Appearance, which names Global itself.
 *
 * <p>Every door logs one line under {@link #LOG_TAG} naming itself and the card, so a stray open
 * on a phone names its door:</p>
 *
 * <pre>
 *   EditorCard card = EditorDoor.HOME_SHEET_APPEARANCE.route(null, null);
 *   // logs "home-sheet-appearance -> APPEARANCE"
 * </pre>
 *
 * <p>Doors that cross from Settings carry their name in the editor's intent
 * ({@link AppearanceEditorEntry#EXTRA_DOOR}), so the line is logged once, where the editor opens.
 * No views and no {@code Context}: the table is held by JVM tests.</p>
 */
public enum EditorDoor {
    /** Long-press Home, then the Home sheet's Appearance: the Global card. */
    HOME_SHEET_APPEARANCE("home-sheet-appearance"),
    /** Long-press Home, then the Home sheet's Wallpaper: the picker. */
    HOME_SHEET_WALLPAPER("home-sheet-wallpaper"),
    /**
     * The terminal's action sheet, then Appearance: what a long-press on the terminal raises and
     * what the menu key (the terminal's More) raises, one sheet and one handler.
     */
    TERMINAL_SHEET_APPEARANCE("terminal-sheet-appearance"),
    /**
     * The terminal's action sheet (the Terminal's More), then Wallpaper: the picker, for those
     * who use the launcher as a terminal only and have no Home sheet.
     */
    TERMINAL_SHEET_WALLPAPER("terminal-sheet-wallpaper"),
    /** The legacy terminal context-menu item for the editor, which no sheet lists today. */
    TERMINAL_CONTEXT_MENU("terminal-context-menu"),
    /** A pane's or window's controls, then Appearance: the Terminal card. */
    PANE_CONTROLS("pane-controls-appearance"),
    /** {@code launcherctl appearance.surface_editor}: the page's own card. */
    LAUNCHERCTL("launcherctl-surface-editor"),
    /** {@code launcherctl appearance.set_wallpaper} and the palette's Wallpaper: the picker. */
    LAUNCHERCTL_WALLPAPER("launcherctl-wallpaper"),
    /** In the editor: the palette pill. */
    EDITOR_PALETTE("editor-palette"),
    /**
     * In the editor: a tap on a surface's outline, or on its element in the other orientation's
     * canvas; the card is the surface's.
     */
    EDITOR_OUTLINE("editor-outline"),
    /** In the editor: a tap on the page label under the frame, Home or Terminal. */
    EDITOR_PAGE_LABEL("editor-page-label"),
    /**
     * In the editor: the preview swiped to the other page while a screen's card is open; the card
     * becomes the card of the page the swipe settled on.
     */
    EDITOR_PAGE_SWIPE("editor-page-swipe"),
    /** In the editor: the Global row on a screen's card. */
    EDITOR_GLOBAL_CHIP("editor-global-chip"),
    /** Settings › Home › Edit on screen. */
    SETTINGS_HOME("settings-home"),
    /** Settings › Terminal › Edit on screen. */
    SETTINGS_TERMINAL("settings-terminal"),
    /** Settings › Keyboard › Edit on screen. */
    SETTINGS_KEYBOARD("settings-keyboard"),
    /** Settings › Status bar › Edit on screen. */
    SETTINGS_STATUS("settings-status"),
    /** Settings › Look (the root's Appearance row, and the row at the top of its page). */
    SETTINGS_LOOK("settings-look"),
    /** A Settings search hit on a row the editor holds; the card is the row's. */
    SETTINGS_SEARCH("settings-search"),
    /** The editor's intent naming a card by its key (or none), from anywhere else. */
    SECTION_INTENT("section-intent"),
    /** Long-press the dock, then the popup's Edit: the Dock card, on the bar pressed. */
    POPUP_DOCK("popup-dock"),
    /** Long-press the status bar, then the popup's Edit. */
    POPUP_STATUS("popup-status"),
    /** Long-press the keyboard's frame, then the popup's Edit. */
    POPUP_KEYBOARD("popup-keyboard"),
    /** Long-press an app icon on the dock, then the App menu's Edit dock. */
    APP_MENU_EDIT_DOCK("app-menu-edit-dock");

    /** The tag every door's line is logged under. */
    public static final String LOG_TAG = "EditorDoor";

    /** The name the door's line and its intent extra carry. */
    @NonNull public final String doorName;

    EditorDoor(@NonNull String doorName) {
        this.doorName = doorName;
    }

    /**
     * The card this door opens, or null for the editor at rest.
     *
     * @param onScreen the page the door was used from (for {@link #EDITOR_PAGE_LABEL}, the page
     *     whose label was tapped); only the page-led doors read it
     * @param named the card the door names itself (an outline's surface, a search hit's row, an
     *     intent's section); only those doors read it
     */
    @Nullable
    public EditorCard cardFor(@Nullable PageKind onScreen, @Nullable EditorCard named) {
        switch (this) {
            case SETTINGS_HOME:
                return EditorCard.HOME;
            case HOME_SHEET_APPEARANCE:
            case HOME_SHEET_WALLPAPER:
            case TERMINAL_SHEET_WALLPAPER:
            case LAUNCHERCTL_WALLPAPER:
            case EDITOR_PALETTE:
            case EDITOR_GLOBAL_CHIP:
            case SETTINGS_LOOK:
                return EditorCard.APPEARANCE;
            case TERMINAL_SHEET_APPEARANCE:
            case SETTINGS_TERMINAL:
                return EditorCard.TERMINAL;
            case SETTINGS_KEYBOARD:
            case POPUP_KEYBOARD:
                return EditorCard.KEYBOARD;
            case POPUP_DOCK:
            case APP_MENU_EDIT_DOCK:
                return EditorCard.DOCK;
            case POPUP_STATUS:
            case SETTINGS_STATUS:
                return EditorCard.STATUS;
            case EDITOR_PAGE_LABEL:
            case EDITOR_PAGE_SWIPE:
                if (onScreen == PageKind.ASSISTANT) return EditorCard.APPEARANCE;
                return EditorCard.forScreen(onScreen == null ? PageKind.TERMINAL : onScreen);
            case PANE_CONTROLS:
                // The Terminal or Display pane corner opens the Terminal card.
                return EditorCard.TERMINAL;
            case TERMINAL_CONTEXT_MENU:
            case LAUNCHERCTL:
                return pageCard(onScreen);
            case EDITOR_OUTLINE:
            case SETTINGS_SEARCH:
            case SECTION_INTENT:
            default:
                return named;
        }
    }

    /**
     * Whether this door opens the wallpaper picker, over the Global card ({@link #cardFor}), rather
     * than a card. No editor card holds a Change wallpaper row (cards overhaul §1), so every door
     * named Wallpaper goes straight to the picker; its Done closes the editor.
     */
    public boolean opensWallpaperPicker() {
        switch (this) {
            case HOME_SHEET_WALLPAPER:
            case TERMINAL_SHEET_WALLPAPER:
            case LAUNCHERCTL_WALLPAPER:
                return true;
            default:
                return false;
        }
    }

    /** The card of the screen {@code page} is on: Home's on Home, the Terminal's elsewhere. */
    @NonNull
    static EditorCard screenCard(@NonNull PageKind page) {
        return EditorCard.forScreen(page);
    }

    /**
     * The page the editor opens on. A card that stands on one screen only (Home's, the
     * Terminal's, the terminal's) opens on that screen when the page on screen is the other; else
     * {@code place}, null for the page on screen.
     */
    @Nullable
    public static PageKind placeFor(@Nullable EditorCard card, @Nullable PageKind place,
                                        @Nullable PageKind onScreen) {
        if (place != null || card == null)
            return place;
        if (onScreen != null && card.standsOn(onScreen))
            return null;
        if (card == EditorCard.HOME) return PageKind.HOME;
        if (card == EditorCard.TERMINAL) return PageKind.TERMINAL;
        return null;
    }

    /**
     * The page's own object, as the page-led doors have always opened it: Home's card on Home,
     * the terminal's over a terminal, the editor at rest over the display. Over the AI page the
     * caller passes {@code SeamDress.editorLookScreenOf}: Home while Home is shown (Home's card),
     * else the page itself, whose look is the Global one.
     */
    @Nullable
    static EditorCard pageCard(@Nullable PageKind page) {
        if (page == PageKind.HOME) return EditorCard.HOME;
        if (page == PageKind.ASSISTANT) return EditorCard.APPEARANCE;
        if (page == PageKind.TERMINAL) return EditorCard.TERMINAL;
        return null;
    }

    /** {@link #cardFor}, with the door's line logged. */
    @Nullable
    public EditorCard route(@Nullable PageKind onScreen, @Nullable EditorCard named) {
        EditorCard card = cardFor(onScreen, named);
        log(card);
        return card;
    }

    /** Logs this door's line for {@code card}. */
    public void log(@Nullable EditorCard card) {
        Log.i(LOG_TAG, line(card));
    }

    /** The line a door logs: {@code "<door> -> <CARD>"}, {@code REST} for no card. */
    @NonNull
    public String line(@Nullable EditorCard card) {
        return doorName + " -> " + (card == null ? "REST" : card.name());
    }

    /** The door an intent extra names, or {@code fallback} for none or a name not known. */
    @NonNull
    public static EditorDoor forName(@Nullable String name, @NonNull EditorDoor fallback) {
        if (name == null)
            return fallback;
        String wanted = name.trim().toLowerCase(Locale.ROOT);
        for (EditorDoor door : values()) {
            if (door.doorName.equals(wanted))
                return door;
        }
        return fallback;
    }
}
