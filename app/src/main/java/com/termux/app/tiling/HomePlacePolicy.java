package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Which place is home under Trmx (spec dock-layouts "Start in and the Home button", ADR 0051 §6):
 * where a cold start lands and where the Home button goes, from Start in and whether there is a
 * Home page at all (Use as).
 *
 * <p>Start in = Home is the launcher's own way: a cold start opens where the desktop was left (Home
 * on a first start), the Home button brings the Home page forward from inside the launcher and a
 * press from another app returns to the place left. Start in = Workspace makes Workspace 1 home,
 * like any other launcher's home screen: a cold start lands there and the Home button goes there
 * from anywhere, another app, an open overlay and the Home page included; the Home page is one
 * more page to visit. Without a Home page (Use as Terminal only) Start in is not offered and
 * Workspace 1 is home as it always was there: the Home button inside the launcher goes to
 * Workspace 1, and a press from another app returns to the place left, whatever Start in holds.
 *
 * <p>Pure; {@code TilingDesktop} asks it, the activity feeds it Start in.
 */
public final class HomePlacePolicy {

    /**
     * Stored once Trmx's Start in is its own: after the Start in of the old launcher was carried
     * over, or the first time the user chose one under Trmx. From then nothing carries over it.
     */
    public static final String KEY_START_IN_SETTLED = "terl_start_in_carried";

    private HomePlacePolicy() {}

    /** Start in as Trmx reads it: Home (the default) or Workspace. */
    public enum StartIn {
        HOME,
        WORKSPACE;

        /** The stored word ({@code workspace}); anything else, a stored Display or Assistant
         * included, is Home. */
        @NonNull
        public static StartIn read(@Nullable String stored) {
            return "workspace".equals(stored) ? WORKSPACE : HOME;
        }
    }

    /** Whether Workspace 1, not the Home page, is home. */
    public static boolean workspaceIsHome(@Nullable StartIn startIn, boolean hasHome) {
        return !hasHome || startIn == StartIn.WORKSPACE;
    }

    /**
     * Where a cold start lands, or null to open where the desktop was left (a first start opens
     * on Home).
     */
    @Nullable
    public static Place coldStart(@Nullable StartIn startIn, boolean hasHome) {
        return hasHome && startIn == StartIn.WORKSPACE ? Place.workspace(1) : null;
    }

    /** Where the Home button lands: Workspace 1 when that is home, else Home page {@code homePage}. */
    @NonNull
    public static Place homePress(@Nullable StartIn startIn, boolean hasHome, int homePage) {
        return workspaceIsHome(startIn, hasHome) ? Place.workspace(1) : Place.home(Math.max(0, homePage));
    }

    /**
     * Whether a Home press coming back from another app goes home rather than to the place left:
     * only when Start in is Workspace.
     */
    public static boolean homeOnReturn(@Nullable StartIn startIn, boolean hasHome) {
        return hasHome && startIn == StartIn.WORKSPACE;
    }

    /**
     * Whether a Home press that closed an overlay (the app drawer, a sheet; after "leave" when it
     * held unsaved changes) goes on home in the same press: only when Start in is Workspace. Under
     * Start in = Home, and under Terminal only, the overlay closes and the place underneath stays.
     */
    public static boolean homeAfterClose(@Nullable StartIn startIn, boolean hasHome) {
        return hasHome && startIn == StartIn.WORKSPACE;
    }

    /** Whether a Home press with {@code current} in front changes anything: false when it is already home. */
    public static boolean moves(@Nullable StartIn startIn, boolean hasHome, int homePage,
                                @NonNull Place current) {
        return !homePress(startIn, hasHome, homePage).equals(current);
    }

    /** Whether {@code place} is home now: the place the Home button lands on ({@link #homePress}). */
    public static boolean isHome(@NonNull Place place, @Nullable StartIn startIn, boolean hasHome, int homePage) {
        return homePress(startIn, hasHome, homePage).equals(place);
    }

    /**
     * What "Set as home" on {@code place}'s card in Overview writes to Start in: Home for a Home
     * page (which also becomes the page set as home), Workspace for Workspace 1. Null where no card
     * offers it: another Workspace, and every place without a Home page (Workspace 1 is home there).
     */
    @Nullable
    public static StartIn choose(@NonNull Place place, boolean hasHome) {
        if (!hasHome) return null;
        if (place.isHome()) return StartIn.HOME;
        return place.workspaceNumber() == 1 ? StartIn.WORKSPACE : null;
    }

    /** Whether {@code place}'s card offers "Set as home": it could be home and is not yet. */
    public static boolean offersHome(@NonNull Place place, @Nullable StartIn startIn, boolean hasHome,
                                     int homePage) {
        return choose(place, hasHome) != null && !isHome(place, startIn, hasHome, homePage);
    }

    /** The stored word for {@code startIn}, as the preference holds it. */
    @NonNull
    public static String stored(@NonNull StartIn startIn) {
        return startIn == StartIn.WORKSPACE ? "workspace" : "home";
    }
}
