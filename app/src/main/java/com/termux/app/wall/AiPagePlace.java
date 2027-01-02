package com.termux.app.wall;

import androidx.annotation.NonNull;

import com.termux.app.page.AiPageReach;

/**
 * Where the AI (Assistant) page stands and every way to it: the page left of Home 1 while the Home
 * setting <b>AI page</b> ({@code home.ai_page}) is on (ADR 0043). A way in with the setting off
 * offers to turn it on first, but for the first time the Assistant is opened (ADR 0105); nothing offers it by itself.
 *
 * <p>The chrome reads it as an {@link AiPageReach}; whether it shows is the wall's own answer
 * ({@link Host#laidOut}), so the pill, the Switcher and Overview never offer a page the wall did
 * not lay out. The activity's {@link Host} does the work; the decisions are here.
 */
public final class AiPagePlace implements AiPageReach {

    /** What {@link #open} did. */
    public enum Outcome { WENT, OFFERED, FAILED }

    /** The wall, the setting and the offer, as the AI page needs them. */
    public interface Host {
        /** The setting "AI page" (Settings › AI › Assistant). */
        boolean settingOn();

        /** Whether the user opens the Assistant for the first time: its page then comes with it, and nothing is asked. */
        default boolean opensFirst() {
            return false;
        }

        /** Turns the setting on; the wall lays the page out by {@link #goToPage}. */
        void turnSettingOn();

        /** Whether the wall lays an Assistant page out now, by its own rule. */
        boolean laidOut();

        /** Whether the Assistant page is in front, with no Workspace over it. */
        boolean inFront();

        /** Whether the wall stands on the Assistant page, in front or behind a Workspace. */
        boolean behind();

        /** Whether it stands beside a Workspace while it is in front. */
        boolean besideWorkspace();

        /**
         * Goes to the Assistant's page: from a Workspace the one beside it comes in, else the wall turns to
         * its cell in Home's row. False when the wall has none.
         */
        boolean goToPage(boolean animate);

        /** Asks whether to turn the AI page on; {@code turnOn} runs when the user agrees. */
        void offerToTurnOn(@NonNull Runnable turnOn);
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
    public boolean behind() {
        return shows() && host.behind();
    }

    @Override
    public boolean besideWorkspace() {
        return inFront() && host.besideWorkspace();
    }

    @Override
    public boolean show() {
        return shows() && host.goToPage(true);
    }

    /**
     * A way into the Assistant (the drawer's entry, search, a leader key or Dock button, the
     * open-Assistant intent): the page, or the offer to turn it on and then the page.
     */
    @NonNull
    public Outcome open() {
        if (host.settingOn()) return host.goToPage(true) ? Outcome.WENT : Outcome.FAILED;
        if (host.opensFirst()) {
            host.turnSettingOn();
            return host.goToPage(true) ? Outcome.WENT : Outcome.FAILED;
        }
        host.offerToTurnOn(this::turnOnAndShow);
        return Outcome.OFFERED;
    }

    /** Turns the AI page on and goes to it (the offer's yes, the tip's tap). */
    public void turnOnAndShow() {
        host.turnSettingOn();
        host.goToPage(true);
    }
}
