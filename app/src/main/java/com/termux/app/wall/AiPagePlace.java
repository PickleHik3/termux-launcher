package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.AiPageReach;

/**
 * Where the AI (Assistant) page stands and every way to it, on either desktop.
 *
 * <p>Under Terl it is the page left of Home 1 while the Home setting <b>AI page</b>
 * ({@code home.ai_page}) is on (ADR 0043): a way in with the setting off offers to turn it on
 * first, and a one-time tip on Home invites it. With Terl off it is v1's stored Assistant page
 * (ADR 0022): a way in with none adds it after Home 1 (after the page in front when the wall has
 * no Home page), lands on it and offers Undo.
 *
 * <p>The chrome reads it as an {@link AiPageReach}; whether it shows is the wall's own answer
 * ({@link Host#laidOut}), so the pill, the Switcher and Overview never offer a page the wall did
 * not lay out. The activity's {@link Host} does the work; the decisions are here.
 */
public final class AiPagePlace implements AiPageReach {

    /** What {@link #open} did. */
    public enum Outcome { WENT, ADDED, OFFERED, FAILED }

    /** The wall, the setting and the two asks, as the AI page needs them. */
    public interface Host {
        /** Whether the Terl desktop runs: the page is the setting's, not a stored page. */
        boolean terl();

        /** The Home setting "AI page" (Terl). */
        boolean settingOn();

        /** Turns the setting on; the wall lays the page out by {@link #goToPage}. */
        void turnSettingOn();

        /** Whether the wall lays an Assistant page out now, by its own rule. */
        boolean laidOut();

        /** Whether the Assistant page is the page in front. */
        boolean inFront();

        /**
         * Goes to the Assistant page's cell: under Terl the wall lays it out first and Home's row
         * comes forward. False when the wall has none.
         */
        boolean goToPage(boolean animate);

        /** v1's wall pages; null before they are read. */
        @Nullable WallPages pages();

        /** The id of the page in front; -1 when not known. */
        int currentPageId();

        /** Adds an Assistant page after {@code afterId} (the end when there is none); its id, or -1. */
        int addPage(int afterId);

        /** Takes page {@code id} off the wall; the chats are kept. */
        void removePage(int id);

        /** Goes to page {@code id}. */
        void goToPageId(int id, boolean animate);

        /** Asks whether to turn the AI page on; {@code turnOn} runs when the user agrees. */
        void offerToTurnOn(@NonNull Runnable turnOn);

        /** "Assistant page added" with an Undo that runs {@code undo}. */
        void showAdded(@NonNull Runnable undo);
    }

    @NonNull private final Host host;

    public AiPagePlace(@NonNull Host host) {
        this.host = host;
    }

    @Override
    public boolean shows() {
        return host.laidOut();
    }

    @Override
    public boolean inFront() {
        return shows() && host.inFront();
    }

    @Override
    public boolean show() {
        return shows() && host.goToPage(true);
    }

    /**
     * Whether the wall should lay the AI page out under Terl: the desktop runs and the setting is
     * on. The wall adds its own conditions (Home shown) to this.
     */
    public boolean wanted() {
        return host.terl() && host.settingOn();
    }

    /**
     * A way into the Assistant (the drawer's entry, search, a leader key or Dock button, the
     * open-Assistant intent): the page, or under Terl the offer to turn it on and then the page,
     * or with Terl off the page added after Home 1 with Undo.
     */
    @NonNull
    public Outcome open() {
        if (host.terl()) {
            if (host.settingOn()) return host.goToPage(true) ? Outcome.WENT : Outcome.FAILED;
            host.offerToTurnOn(this::turnOnAndShow);
            return Outcome.OFFERED;
        }
        WallPages pages = host.pages();
        // No wall yet (a door before the wall is built): nothing to add to.
        if (pages == null) return Outcome.FAILED;
        if (pages.assistant() != null) return host.goToPage(true) ? Outcome.WENT : Outcome.FAILED;
        final int origin = host.currentPageId();
        int home = pages.homePages().isEmpty() ? -1 : pages.homePages().get(0).id;
        final int added = host.addPage(home >= 0 ? home : origin);
        if (added < 0) return Outcome.FAILED;
        host.goToPage(true);
        host.showAdded(() -> {
            host.removePage(added);
            if (origin >= 0) host.goToPageId(origin, true);
        });
        return Outcome.ADDED;
    }

    /** Turns the AI page on and goes to it (the offer's yes, the tip's tap). */
    public void turnOnAndShow() {
        host.turnSettingOn();
        host.goToPage(true);
    }

    /**
     * Whether the one-time tip inviting the user to turn the AI page on is due: under Terl, on
     * Home, with the launcher in front and nothing over it ({@code seeable}: resumed, focused, no
     * layer open), the page still off, and the tip never shown. Only a tip put up then counts as
     * shown.
     */
    public static boolean nudgeDue(boolean terl, boolean onHome, boolean seeable, boolean aiPageOn,
                                   boolean nudged) {
        return terl && onHome && seeable && !aiPageOn && !nudged;
    }
}
