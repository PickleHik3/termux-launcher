package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Use as (editor-redesign §1): the launcher is the phone's Home screen, the Home screen opening on
 * a Workspace (Terminal Home screen), or the terminal only. The
 * one place every surface asks what Terminal only takes away: the Home page from the wall, Home's
 * settings, Home from Start in, the Home card and both Match rows. Everything else (the
 * Terminal, its card, the dock, the keyboard, Global) is the same either way, and so is whether
 * the app is the system's home app: Terminal only still works as a home app showing the terminal.
 *
 * <p>A door that leads to something Terminal only took away opens nothing of it: the editor's
 * Home doors open the editor at rest, and each such door logs one line ({@link #doorLine}) so a
 * stray one on a phone names itself.
 *
 * <p>Pure: the stored value goes in through {@link #read}, and the answers come out.
 */
public enum UseAs {
    /** Home pages, widgets and the Terminal: the launcher as it always was. */
    HOME("home"),
    /**
     * Terminal Home screen: Home screen opening on Workspace 1 (Start in Workspace), with its own
     * Workspace Dock; every Home page and setting stays.
     */
    TERMINAL_HOME("terminal_home"),
    /** The Terminal alone: no Home page, no Home settings, no Home in Start in. */
    TERMINAL("terminal");

    /** The tag a hidden door's line is logged under. */
    public static final String LOG_TAG = "UseAs";

    /** The value the preference stores. */
    @NonNull public final String value;

    UseAs(@NonNull String value) {
        this.value = value;
    }

    /** A stored value as this version reads it: anything unknown is Home screen. */
    @NonNull
    public static UseAs read(@Nullable String stored) {
        if (TERMINAL.value.equals(stored)) return TERMINAL;
        if (TERMINAL_HOME.value.equals(stored)) return TERMINAL_HOME;
        return HOME;
    }

    /** Whether choosing this mode makes Workspace 1 home (Start in Workspace). */
    public boolean opensOnWorkspace() {
        return this == TERMINAL_HOME;
    }

    /** Whether the wall has the Home page. */
    public boolean showsHomePage() {
        return this != TERMINAL;
    }

    /** Whether Settings shows Home's section (its root row, its page and its search hits). */
    public boolean showsHomeSettings() {
        return this != TERMINAL;
    }

    /** Whether Start in offers Home. */
    public boolean offersHomeStartIn() {
        return this != TERMINAL;
    }

    /**
     * The page kinds the wall shows before it has the page list ({@link PaneWallPolicy#rowPages}
     * with a window): under Terminal only the Terminal alone, so the wall never falls back to a
     * Home page it does not have.
     */
    @NonNull
    public List<PageKind> rowPages() {
        if (this != TERMINAL) return PaneWallPolicy.rowPages(true);
        return Collections.singletonList(PageKind.TERMINAL);
    }

    /** Where the home press lands, and where a page taken away hands the wall. */
    @NonNull
    public PageKind homePage() {
        return this != TERMINAL ? PaneWallPolicy.homePage() : PageKind.TERMINAL;
    }

    /**
     * Start in as this mode reads it ({@code startIn} already {@link StartInPolicy#effective}):
     * Home is the Terminal under Terminal only. The stored value is left alone, so going back to
     * Home screen finds it again.
     */
    @NonNull
    public String startIn(@Nullable String startIn) {
        String value = StartInPolicy.read(startIn);
        if (this == TERMINAL && WallRow.START_IN_HOME.equals(value))
            return WallRow.START_IN_TERMINAL;
        return value;
    }

    /**
     * The Start in choices offered, in order, from {@code values} (each paired with the entry at
     * the same index of the caller's list): every one, less Home under Terminal only. Returns the
     * indexes kept.
     */
    @NonNull
    public List<Integer> startInChoices(@NonNull List<String> values) {
        List<Integer> kept = new ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            if (this == TERMINAL && WallRow.START_IN_HOME.equals(values.get(i))) continue;
            kept.add(i);
        }
        return Collections.unmodifiableList(kept);
    }

    /**
     * The page the editor is asked to stand on: under Terminal only a Home page is never one, and
     * the editor stands on the page on screen (null) instead.
     */
    @Nullable
    public PageKind editorPlace(@Nullable PageKind place) {
        return this == TERMINAL && place == PageKind.HOME ? null : place;
    }

    /**
     * Whether a switch to this mode with {@code onScreen} in front moves the wall: choosing
     * Terminal only while on the Home page goes to the Terminal.
     */
    public boolean leaves(@Nullable PageKind onScreen) {
        return this == TERMINAL && onScreen == PageKind.HOME;
    }

    /** The line a door to something this mode took away logs: {@code "<door> hidden by terminal -> REST"}. */
    @NonNull
    public String doorLine(@NonNull String door) {
        return door + " hidden by " + value + " -> REST";
    }
}
