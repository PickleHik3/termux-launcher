package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.UseAs;

/**
 * What the wall reads from the activity and never changes anything with: settings and session
 * facts, each asked fresh when it matters. {@link #NONE} answers what a host with nothing to say
 * would. Main thread only.
 */
public interface WallFacts {

    /** Honour the system's reduce-motion setting for the page slide. */
    default boolean reducedMotion() { return false; }

    /**
     * Use as, read fresh on every ask: under Terminal only the wall has no Home page to show.
     */
    @NonNull default UseAs useAs() { return UseAs.HOME; }

    /**
     * A swipe past the wall's last page ({@code steps} +1: to the right) wants to go on: true when
     * the host takes it (Trmx's Workspaces beside Home go on to Workspace 1); the wall springs back.
     */
    default boolean passPastEnd(@NonNull com.termux.app.page.PageKind page, int steps) { return false; }

    /**
     * Whether a swipe past the wall's last page ({@code steps} +1: to the right) has somewhere to
     * go on to ({@link #passPastEnd}), so Home's swipe is handed to the wall instead of stopping
     * at its own last page. Asked on every touch; it changes nothing.
     */
    default boolean canPassPastEnd(@NonNull com.termux.app.page.PageKind page, int steps) { return false; }

    /**
     * What a sideways drag on the Assistant's page moves while it stands beside a Workspace: the screen, whose stack
     * goes there. Null beside Home, where the wall's own row moves.
     */
    @Nullable default com.termux.app.touch.ScreenDrag assistantDrag() { return null; }

    /**
     * Whether the AI page is on: the wall then lays it out left of Home 1 (ADR 0043).
     */
    default boolean aiPage() { return false; }

    /**
     * The stored pages (ADR 0015), read fresh on every ask, or null while they are not known. The
     * wall lays the Home pages out in their order.
     */
    @Nullable default WallPages wallPages() { return null; }

    /**
     * What builds the Assistant page's view (ADR 0043), asked when the wall first holds an
     * Assistant page. The wall owns the view; the host only says how it is made.
     */
    @NonNull default com.termux.app.assistant.AssistantPageHost assistantPageHost() {
        return com.termux.app.assistant.AssistantPageHost.DEFAULT;
    }

    /**
     * Whether the pages a border drag pulls tip like planks ({@link PlankTilt}): Fancier
     * Glass on, with the phone animating. Asked as the drag claims the finger.
     */
    default boolean isPlankTiltEnabled() { return false; }

    /** Facts of a host with none. */
    WallFacts NONE = new WallFacts() { };
}
