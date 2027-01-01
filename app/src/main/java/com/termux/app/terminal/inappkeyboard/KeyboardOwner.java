package com.termux.app.terminal.inappkeyboard;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Who raised the launcher's keyboard, and so who lowers it (the keyboard model,
 * {@code project-docs/active/keyboard-model-2026-12-03.md}), pure. One rule: whoever raised the
 * keyboard lowers it.
 *
 * <ul>
 *   <li>Raised by you ({@link Raiser#USER}: a pull-up on the peek card or handle, a tap on a
 *   terminal, the keyboard key): it stays up through window closes, {@code exit}, focus moving,
 *   a Wayland app in front, a trip to Home, the drawer, screen off and on, leaving and coming
 *   back, and a restart. Only you lower it.</li>
 *   <li>Raised by something else (a Linux or page field, {@link Raiser#FIELD}; the palette or
 *   another field that opened for typing, {@link Raiser#ENTRY}; the drawer's search,
 *   {@link Raiser#DRAWER_SEARCH}; a Linux display's mouse mode, {@link Raiser#MOUSE_MODE}; edit
 *   mode's keyboard card, {@link Raiser#EDITOR}): it goes down when that thing
 *   {@link Event ends}, unless you raised it yourself meanwhile.</li>
 *   <li>Down by you is "away for now": a terminal tap or a field taking focus brings it back.
 *   Nothing locks it down. A tap that moved focus to another pane only focuses it
 *   ({@code TermuxTerminalViewClient#tapOnlyFocuses}); the next tap on that pane brings it back.</li>
 * </ul>
 *
 * <p>Some places put the keyboard out of sight for a while and give it back by themselves
 * ({@link Away}, a park): Home arriving in front of a Workspace, the drawer's list scrolling, a
 * hardware keyboard attached. The owner stays while it is parked, so the place's return brings it
 * back as its raiser left it; that raiser ending meanwhile drops the park. Yours away for Home is
 * only lent to what raises it there (the drawer's search, the palette, a field, you with a tap on a
 * terminal of Home's): it is theirs while it is up and goes back to its park when that ends or Home
 * turns its page. Leave Home with it up, and it is the Workspace's; the keyboard key and the
 * keyboard's handle take it away for good.</p>
 *
 * <p><b>The one record.</b> This owner is the only record of up or down, parked where, and whose;
 * the keyboard keeps none of its own. It works in two phases: the keyboard asks what an
 * {@link Event} means ({@link #on}), applies the answer through its gates, and confirms what
 * actually happened ({@link #showDone}, {@link #hideDone}, with an {@link Outcome}). State is
 * committed only on a confirmation, so a show a gate refused or a hide the height editor skipped
 * changes nothing here, and the owner can never say parked while the keyboard is up. An answer
 * that needs no keyboard change ({@link Do#NOTHING}) is committed as it is given: a claim of a
 * keyboard already up, a park forgotten.</p>
 *
 * <p>Three invariants hold after every step (the property test drives random sequences):</p>
 * <ul>
 *   <li><b>A.</b> The owner is set exactly while the keyboard is up or parked; a parked keyboard
 *   is down. A show that names no raiser is yours (a parked keyboard coming back keeps its
 *   raiser), and one of yours the drawer's list or a hardware keyboard parked stays yours whoever
 *   brings it back; every hide but a park clears the owner, or gives a lent keyboard back to Home's
 *   park ({@link #handsBack}). Home, the drawer's list and a hardware
 *   keyboard are parks (they give it back by themselves); the wall's page change, a person's
 *   hide, switching the keyboard off or disabling it in settings, and the teardown are ends (only
 *   a person, or a show of its own, raises it again). A hide of a keyboard already down changes
 *   nothing, except a person's hide (the handle, Back, the hide key, the popup's close) of a
 *   parked one, which ends the park.</li>
 *   <li><b>B.</b> Only a keyboard you raised outlives the activity ({@link #restoreState},
 *   {@link #restore}): a field, an entry or the drawer's search died with it, and its own focus
 *   event raises the keyboard again.</li>
 *   <li><b>C.</b> {@link #memory()} is {@link Memory#DOWN} unless the owner is you, or yours is lent.</li>
 * </ul>
 */
public final class KeyboardOwner {

    /** Who raised the keyboard now up. */
    public enum Raiser {
        /** You: a pull-up, a terminal tap, a terminal you floated, the keyboard key, a tool or chord you used. */
        USER,
        /** A text field took focus: a Linux app's, a page's (the assistant's composer), the Display's. */
        FIELD,
        /** Something opened for typing: the command palette, a rename, a find strip. */
        ENTRY,
        /** The app drawer's search. */
        DRAWER_SEARCH,
        /** A Linux display's mouse mode: the keyboard its touchpad stands in. */
        MOUSE_MODE,
        /** Edit mode's keyboard card: the keyboard shown to be edited. */
        EDITOR
    }

    /** Where a parked keyboard is out of sight for now, to come back when the place gives it back. */
    public enum Away {
        NONE, HOME, DRAWER,
        /** Down for an attached hardware keyboard (the setting asks this one to step aside); back when it goes. */
        HARDWARE
    }

    /** What happened, as the model names it. */
    public enum Event {
        /** A tap on a terminal (a tap, not a scroll: the terminal view decides). */
        TERMINAL_TAP,
        /** A pull-up or tap on the peek card or the handle, or the keyboard key raising it. */
        PULL_UP,
        /** You put it away: the handle's swipe or tap, Back, the hide key, the handle popup's close. */
        PUT_AWAY,
        /** A text field took focus (a Linux app's, a page's). */
        FIELD_FOCUSED,
        /** That field lost focus, its window lost focus or went. */
        FIELD_LEFT,
        /** The command palette (or another field opened for typing) opened. */
        ENTRY_OPENED,
        /** The palette closed. */
        ENTRY_CLOSED,
        /** The drawer's search asked for the keyboard. */
        DRAWER_SEARCH_OPENED,
        /** The drawer closed: what its search raised goes. */
        DRAWER_SEARCH_ENDED,
        /** Mouse mode raised the keyboard its touchpad stands in. */
        MOUSE_MODE_RAISED,
        /** Mouse mode let its touchpad's frame go: what it raised goes. */
        MOUSE_MODE_ENDED,
        /** Edit mode's keyboard card raised the keyboard it edits. */
        EDITOR_OPENED,
        /** That editor's session or card ended: what it raised goes. */
        EDITOR_CLOSED,
        /** The drawer's list scrolled the keyboard away. */
        DRAWER_SCROLLED,
        /** The drawer closed: a keyboard its scroll put away comes back. */
        DRAWER_CLOSED,
        /** Home came in front of a Workspace (and does not want the keyboard itself). */
        HOME_ARRIVED,
        /** The Assistant beside a Workspace came in front of it, and your keyboard came along. */
        ASSISTANT_ARRIVED,
        /** A Workspace came back in front of Home, or of the Assistant beside it. */
        HOME_LEFT,
        /** The hardware keyboard went (or the setting stopped asking this one to step aside). */
        HARDWARE_KEYBOARD_GONE,
        /** A window closed, whatever comes next. */
        WINDOW_CLOSED,
        /** The focused terminal's shell exited. */
        SHELL_EXITED,
        /**
         * A Home terminal's focus ended and nothing took it: a tap on Home beside it, a home press,
         * edit mode, its minimise, its slot gone, the Workspace naming no pane for it. The keyboard
         * goes with it (whoever raised it).
         */
        HOME_TERMINAL_PUT_AWAY,
        /**
         * Home's page turned away from the focused Float: nobody lowered the keyboard; it rides out
         * with the page, and the pager's rest records it.
         */
        HOME_TERMINAL_TURNED_AWAY,
        /** Focus moved between windows (a terminal, a Wayland app, the Display). */
        FOCUS_MOVED,
        /** The screen went off, or you left the launcher. */
        LEFT_LAUNCHER,
        /** The screen came on, or you came back. */
        RETURNED
    }

    /** What the keyboard does for an {@link Event}. */
    public enum Do { NOTHING, SHOW, HIDE }

    /** What became of a show or hide the keyboard ran; the second phase of every change. */
    public enum Outcome {
        /** It happened at once. */
        APPLIED,
        /**
         * The mover took it as the keyboard's one move: the keyboard heads that way now, and the
         * move's landing is confirmed again as its own show or hide.
         */
        DEFERRED,
        /** A gate kept it out: the keyboard is switched off. */
        REFUSED,
        /**
         * The hardware keyboard setting kept an automatic show out: with the keyboard down this is
         * a {@link Away#HARDWARE} park for the show's raiser, back when the hardware keyboard goes.
         */
        REFUSED_FOR_HARDWARE,
        /** Not run: the height editor holds the keyboard up. */
        SKIPPED
    }

    /** What a restart brings back. */
    public enum Memory {
        DOWN,
        UP,
        /** Up, but away for Home: down on Home, back when a Workspace comes in front. */
        UP_AWAY_HOME
    }

    /** Where the {@link Memory} is kept between launcher starts. */
    public interface Store {
        /** What was last written, or null when nothing ever was. */
        @Nullable Memory read();

        void write(@NonNull Memory memory);
    }

    @Nullable private Raiser mOwner;
    @NonNull private Away mAway = Away.NONE;
    /** Up, or heading up in a move; the keyboard confirms every change of it. */
    private boolean mUp;
    /** The Workspace's, lent to what raised it on Home ({@link #mOwner}, which may be you) or to the Assistant beside it. */
    private boolean mLent;
    /** The hide that put a keyboard away for Home as a move still to land; its landing is no hide of its own. */
    @Nullable private TermuxInAppKeyboard.HideReason mGivingBack;

    /** Whether the keyboard is the Workspace's, away for Home, lent to what raised it there. */
    boolean lent() {
        return mLent;
    }

    /** Who raised the keyboard up now (or parked); null when it is down by you or nobody. */
    @Nullable
    public Raiser owner() {
        return mOwner;
    }

    @NonNull
    public Away away() {
        return mAway;
    }

    /** Whether the keyboard is up (or heading up in a move), as last confirmed. */
    public boolean up() {
        return mUp;
    }

    // ---- Phase one: what an event means -------------------------------------------------------

    /**
     * What to do for {@code event}. A {@link Do#SHOW} or {@link Do#HIDE} commits nothing yet: the
     * keyboard confirms it ({@link #showDone}, {@link #hideDone}) with the raiser
     * {@link #raiserOf} names and the place {@link #parksAt} names. {@link Do#NOTHING} is
     * committed now.
     */
    @NonNull
    public Do on(@NonNull Event event) {
        switch (event) {
            case TERMINAL_TAP:
            case PULL_UP:
                if (!mUp) return Do.SHOW;
                // Up already: you claim it, so its raiser's end no longer lowers it.
                mOwner = Raiser.USER;
                return Do.NOTHING;
            case PUT_AWAY:
                if (mUp) return Do.HIDE;
                // Down already: a person's hide of a parked keyboard ends the park.
                forget();
                return Do.NOTHING;
            case FIELD_FOCUSED:
            case ENTRY_OPENED:
            case DRAWER_SEARCH_OPENED:
            case MOUSE_MODE_RAISED:
            case EDITOR_OPENED:
                // Something else asking for a keyboard already up owns nothing; the same kind
                // asking again at rest (another field taking focus) is the one it is up for now.
                // Asked again while the wall moves, it keeps its page: nothing says which end asked.
                if (mUp && mOwner == raiserOf(event)) {
                    Object place = mPlaces.placeNow();
                    if (place != null) mRaisedOn = place;
                }
                return mUp ? Do.NOTHING : Do.SHOW;
            case FIELD_LEFT:
                return end(Raiser.FIELD);
            case ENTRY_CLOSED:
                return end(Raiser.ENTRY);
            case DRAWER_SEARCH_ENDED:
                return end(Raiser.DRAWER_SEARCH);
            case MOUSE_MODE_ENDED:
                return end(Raiser.MOUSE_MODE);
            case EDITOR_CLOSED:
                return end(Raiser.EDITOR);
            case HOME_ARRIVED:
                if (mUp) return Do.HIDE;
                // Parked for a hardware keyboard already: away for Home now, so the hardware
                // keyboard going on Home brings nothing back; the Workspace's return does (and
                // parks it for the hardware keyboard again if that is still there).
                if (mAway == Away.HARDWARE) {
                    if (mLent) endRaise();
                    else mAway = Away.HOME;
                }
                return Do.NOTHING;
            case ASSISTANT_ARRIVED:
                // It stays as it stands, only lent: what puts it down there gives the Workspace its own back. Also one
                // the drawer's list or a hardware keyboard put away, which comes up there.
                if (mOwner == Raiser.USER && mAway != Away.HOME) mLent = true;
                return Do.NOTHING;
            case HOME_TERMINAL_PUT_AWAY:
                // Whoever raised it: the keyboard follows the focus you ended. Down already (or
                // parked): nothing to do, and a park is not ended by it.
                return mUp ? Do.HIDE : Do.NOTHING;
            case DRAWER_SCROLLED:
                // A place parks whoever's keyboard is up; one down has nothing to park.
                return mUp ? Do.HIDE : Do.NOTHING;
            case HOME_LEFT:
                // Lent and still up (or parked since): it is where you had it, so the Workspace's again.
                if (mLent) {
                    mOwner = Raiser.USER;
                    mLent = false;
                }
                return unpark(Away.HOME);
            case DRAWER_CLOSED:
                return unpark(Away.DRAWER);
            case HARDWARE_KEYBOARD_GONE:
                return unpark(Away.HARDWARE);
            case WINDOW_CLOSED:
            case SHELL_EXITED:
            case HOME_TERMINAL_TURNED_AWAY:
            case FOCUS_MOVED:
            case LEFT_LAUNCHER:
            case RETURNED:
            default:
                // Nobody lowered it: it stays as it is, whoever raised it.
                return Do.NOTHING;
        }
    }

    // ---- Pages: what a field, an entry or the drawer's search raised is its page's ------------

    /** Where a raise belongs: the place in front, or null while the wall moves. */
    public interface PlaceSource {
        /** The place a raise now belongs to; null while the wall moves (its settle names it). */
        @Nullable Object placeNow();
    }

    @NonNull private PlaceSource mPlaces = () -> null;
    /** The place the up keyboard's raiser raised it for; null until a settle names it. */
    @Nullable private Object mRaisedOn;

    /** Where raises are stamped from; set once by the keyboard. */
    public void setPlaceSource(@NonNull PlaceSource places) {
        mPlaces = places;
    }

    /** The place the keyboard's raiser raised it for; null when not named (yet). */
    @Nullable
    public Object raisedOn() {
        return mRaisedOn;
    }

    /** What a wall page change does to the keyboard now up ({@link #onPageCommitted}). */
    public enum PageChange {
        /** The arriving place's rest decides, as for any keyboard: yours, down, parked, the page left's. */
        PLACE,
        /** Raised for the page left and the arriving place wants it up: it stays, as yours. */
        HANDOVER,
        /** Raised for the arriving page (a field that took focus as the wall slid): it stays up. */
        ARRIVING
    }

    /**
     * The wall came to rest on {@code place} (every settle, a slide that came back included): a
     * raise made while it moved belongs to it, parked since (a hardware keyboard) or not.
     */
    public void onWallSettled(@NonNull Object place) {
        if (mRaisedOn == null && isPageRaiser(mOwner)) mRaisedOn = place;
    }

    /**
     * Whether the keyboard is up (or heading up in a move), not parked, for a field, an entry or
     * the drawer's search: none of them yours, so the page left does not remember it up.
     */
    public boolean heldByPageRaiser() {
        return mUp && mAway == Away.NONE && isPageRaiser(mOwner);
    }

    private static boolean isPageRaiser(@Nullable Raiser raiser) {
        return raiser == Raiser.FIELD || raiser == Raiser.ENTRY || raiser == Raiser.DRAWER_SEARCH;
    }

    /**
     * The wall committed to {@code arrived} from {@code left} ({@link #onWallSettled} first), whose
     * rest wants the keyboard up or not. A keyboard raised for the page left ends with it: the
     * arriving place's rest takes it down ({@link PageChange#PLACE}) or, wanting it up, keeps it as
     * its own ({@link PageChange#HANDOVER}: no hide and show). One raised for the arriving page
     * stays up whatever its rest says ({@link PageChange#ARRIVING}). A hand-over is committed now;
     * the rest's hide is confirmed as any hide ({@link #hideDone}). One of those parked (a hardware
     * keyboard, the drawer) for the page left is forgotten, so its return brings nothing back
     * there; a user's, or one parked for the arriving page, is left as it is.
     * <p>
     * Known limit: while the wall moves, a field of the same kind that focuses on the arriving
     * page while the left page's field still holds the keyboard keeps the left page's stamp, so
     * the arriving field can lose its keyboard; telling them apart needs the field to report its
     * own page.
     */
    @NonNull
    public PageChange onPageCommitted(@NonNull Object left, @NonNull Object arrived,
                                      boolean arrivingWantsKeyboard) {
        if (!mUp && (mAway == Away.HARDWARE || mAway == Away.DRAWER) && isPageRaiser(mOwner)
                && left.equals(mRaisedOn) && !arrived.equals(mRaisedOn)) {
            endRaise();
            return PageChange.PLACE;
        }
        if (!heldByPageRaiser()) return PageChange.PLACE;
        if (arrived.equals(mRaisedOn)) return PageChange.ARRIVING;
        if (!left.equals(mRaisedOn) || !arrivingWantsKeyboard) return PageChange.PLACE;
        mOwner = Raiser.USER;
        mRaisedOn = null;
        return PageChange.HANDOVER;
    }

    /** {@code raiser}'s thing ended: what it raised goes, unless somebody else claimed it since. */
    @NonNull
    private Do end(@NonNull Raiser raiser) {
        if (mOwner != raiser) return Do.NOTHING;
        if (mUp) return Do.HIDE;
        // Parked: forgotten, so the place's return brings nothing back.
        endRaise();
        return Do.NOTHING;
    }

    @NonNull
    private Do unpark(@NonNull Away place) {
        // Parked means down and owned (invariant A): it comes back as its raiser's.
        return mAway == place ? Do.SHOW : Do.NOTHING;
    }

    /**
     * The event a Home terminal's focus going to no terminal is for the keyboard (the focus
     * owner's {@code Change}, cause by cause); null for a cause that takes focus. One table, and
     * the outcomes the keyboard had before it moved here: focus ended with nothing taking it
     * lowers, a page turn rides, a hand-over or a close keeps it.
     */
    @Nullable
    public static Event eventFor(@NonNull com.termux.app.terminal.TerminalFocus.Cause cause) {
        switch (cause) {
            case TAPPED_BESIDE:
            case HOME_LEFT:
            case HOME_EDIT:
            case LEFT_SLOT:
            case WORKSPACE_RELEASED:
                return Event.HOME_TERMINAL_PUT_AWAY;
            case PAGE_TURNED:
                return Event.HOME_TERMINAL_TURNED_AWAY;
            case WORKSPACE_HANDOVER:
                return Event.FOCUS_MOVED;
            case CLOSED:
                return Event.WINDOW_CLOSED;
            default:
                return null;
        }
    }

    /** The raiser a show answering {@code event} names; null for a parked keyboard's own return. */
    @Nullable
    public static Raiser raiserOf(@NonNull Event event) {
        switch (event) {
            case TERMINAL_TAP:
            case PULL_UP:
                return Raiser.USER;
            case FIELD_FOCUSED:
                return Raiser.FIELD;
            case ENTRY_OPENED:
                return Raiser.ENTRY;
            case DRAWER_SEARCH_OPENED:
                return Raiser.DRAWER_SEARCH;
            case MOUSE_MODE_RAISED:
                return Raiser.MOUSE_MODE;
            case EDITOR_OPENED:
                return Raiser.EDITOR;
            default:
                return null;
        }
    }

    /** Where a hide answering {@code event} parks the keyboard; {@link Away#NONE} for an end. */
    @NonNull
    public static Away parksAt(@NonNull Event event) {
        switch (event) {
            case HOME_ARRIVED:
                return Away.HOME;
            case DRAWER_SCROLLED:
                return Away.DRAWER;
            default:
                return Away.NONE;
        }
    }

    // ---- Phase two: what actually happened ----------------------------------------------------

    /**
     * The keyboard ran a show naming {@code raiser} (null: a parked keyboard's own return, else
     * yours), which {@code claims} a keyboard already up for you or not, and it came out as
     * {@code outcome}.
     */
    public void showDone(@Nullable Raiser raiser, boolean claims, @NonNull Outcome outcome) {
        switch (outcome) {
            case APPLIED:
            case DEFERRED:
                if (mUp) {
                    if (claims || mOwner == null) mOwner = Raiser.USER;
                } else {
                    raisedFromDown(raiser);
                    mRaisedOn = mPlaces.placeNow();
                }
                mUp = true;
                mAway = Away.NONE;
                mGivingBack = null;
                return;
            case REFUSED_FOR_HARDWARE:
                if (mUp) return;
                // Down for the hardware keyboard, the raiser's until it goes.
                raisedFromDown(raiser);
                mRaisedOn = mPlaces.placeNow();
                mAway = Away.HARDWARE;
                return;
            case REFUSED:
            case SKIPPED:
            default:
                // Nothing changed on screen, so nothing changes here.
        }
    }

    /** Sets whose a keyboard is that {@code raiser} brings up from down, and whether it is lent. */
    private void raisedFromDown(@Nullable Raiser raiser) {
        if (mOwner == Raiser.USER && mAway == Away.HOME && raiser != null) {
            // Down on Home for you: what raises it here lowers it here, and the Workspace gets it back.
            mOwner = raiser;
            mLent = true;
            return;
        }
        mOwner = raiserFromDown(raiser);
    }

    /**
     * Who owns a keyboard a show naming {@code raiser} brings up from down (or parks for the
     * hardware keyboard). A keyboard you raised that the drawer's list or a hardware keyboard
     * parked stays yours whoever brings it back (the drawer's search over a list that scrolled it
     * away): you raised it, so only you lower it. Otherwise the raiser named; none named, a parked keyboard's own return keeps its
     * owner, and a show from nothing is yours.
     */
    @NonNull
    private Raiser raiserFromDown(@Nullable Raiser raiser) {
        if (mOwner == Raiser.USER) return Raiser.USER;
        return raiser != null ? raiser : mOwner != null ? mOwner : Raiser.USER;
    }

    /**
     * The keyboard ran a hide for {@code reason}, parking it at {@code parkTo} ({@link Away#NONE}:
     * an end), and it came out as {@code outcome}.
     */
    public void hideDone(@NonNull TermuxInAppKeyboard.HideReason reason, @NonNull Away parkTo,
                         @NonNull Outcome outcome) {
        if (outcome != Outcome.APPLIED && outcome != Outcome.DEFERRED) return;
        if (!mUp) {
            if (mGivingBack != null && (reason == mGivingBack || handsBack(reason))) {
                // Its landing, or asked for once more on the way down (Back twice).
                mGivingBack = outcome == Outcome.DEFERRED ? reason : null;
                return;
            }
            // Down already: nothing changes, unless a person puts a parked keyboard away.
            if (isPersons(reason)) forget();
            return;
        }
        mUp = false;
        if (parkTo == Away.NONE) {
            if (mLent && outcome == Outcome.DEFERRED && handsBack(reason)) mGivingBack = reason;
            if (handsBack(reason)) endRaise();
            else forget();
            return;
        }
        if (parkTo == Away.HOME && outcome == Outcome.DEFERRED) mGivingBack = reason;
        if (parkTo == Away.HOME && mLent) {
            endRaise();
            return;
        }
        // An up keyboard always has an owner (invariant A); a stray one is yours.
        if (mOwner == null) mOwner = Raiser.USER;
        mAway = parkTo;
    }

    /**
     * Whether a hide for {@code reason} ends only what is typed into now, or is Home turning to a
     * page that has none, so a lent keyboard goes back to Home's park; the keyboard key and the
     * setting off end it altogether.
     */
    private static boolean handsBack(@NonNull TermuxInAppKeyboard.HideReason reason) {
        return reason == TermuxInAppKeyboard.HideReason.USER_EVENT
            || reason == TermuxInAppKeyboard.HideReason.TOOL
            || reason == TermuxInAppKeyboard.HideReason.FOCUS
            || reason == TermuxInAppKeyboard.HideReason.WALL_PAGE
            || reason == TermuxInAppKeyboard.HideReason.DRAWER_SEARCH;
    }

    /** Whether a hide for {@code reason} is a person putting the keyboard away. */
    static boolean isPersons(@NonNull TermuxInAppKeyboard.HideReason reason) {
        return reason == TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION
            || reason == TermuxInAppKeyboard.HideReason.USER_EVENT
            || reason == TermuxInAppKeyboard.HideReason.TOOL;
    }

    /** Whether a show for {@code reason} on a keyboard already up is you claiming it. */
    static boolean claims(@NonNull TermuxInAppKeyboard.ShowReason reason) {
        return reason == TermuxInAppKeyboard.ShowReason.TERMINAL_TAP
            || reason == TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION;
    }

    /** The raiser a show for {@code reason} names; null for one that names nobody. */
    @Nullable
    static Raiser raiserFor(@NonNull TermuxInAppKeyboard.ShowReason reason) {
        switch (reason) {
            case TERMINAL_TAP:
            case KEYBOARD_ACTION:
            case TOOL:
                return Raiser.USER;
            case FOCUS:
                return Raiser.FIELD;
            case TEXT_ENTRY:
                return Raiser.ENTRY;
            case DRAWER_SEARCH:
                return Raiser.DRAWER_SEARCH;
            default:
                return null;
        }
    }

    /**
     * {@code event} happened while the keyboard is disabled in settings (it is down; a park that
     * disabling kept is still recorded): nothing goes up or down, but the record follows. A place
     * giving a parked keyboard back forgets the park, so switching the keyboard on again there
     * brings it up ({@link #enabledAgain}) instead of keeping it away for a place no longer in
     * front; an end forgets its raiser's park as {@link #on} does.
     */
    public void onWhileDisabled(@NonNull Event event) {
        if (on(event) == Do.SHOW && !mUp && isUnpark(event)) forget();
    }

    private static boolean isUnpark(@NonNull Event event) {
        return event == Event.HOME_LEFT || event == Event.DRAWER_CLOSED
            || event == Event.HARDWARE_KEYBOARD_GONE;
    }

    /** The raiser is done with a keyboard now down: nobody's, or yours away for Home again if it was lent. */
    private void endRaise() {
        boolean lent = mLent;
        forget();
        if (!lent) return;
        mOwner = Raiser.USER;
        mAway = Away.HOME;
    }

    /** Down, nobody's, parked nowhere. */
    private void forget() {
        mLent = false;
        mOwner = null;
        mRaisedOn = null;
        mAway = Away.NONE;
    }

    // ---- Starts: an instance, a restart, the feature on again ---------------------------------

    /**
     * The keyboard is starting as {@link #restore}/{@link #restoreState} left it: switched off
     * ({@code turnedOff}) it starts down and nobody's (an end); up with a hardware keyboard the
     * setting yields to ({@code hardware}) it is parked for it. Returns whether it starts up.
     */
    public boolean started(boolean turnedOff, boolean hardware) {
        if (turnedOff) {
            mUp = false;
            forget();
        } else if (mUp && hardware) {
            mUp = false;
            mAway = Away.HARDWARE;
        }
        return mUp;
    }

    /**
     * The keyboard was switched on in settings again (disabling it ended an up keyboard and kept a
     * parked one): a park for Home or the drawer stays; otherwise it comes up as its owner's, or
     * yours, since whoever switched it on is about to type ({@link #started} then decides off and
     * hardware). Returns whether it starts up.
     */
    public boolean enabledAgain(boolean turnedOff, boolean hardware) {
        if (!turnedOff && (mAway == Away.HOME || mAway == Away.DRAWER)) return false;
        if (mOwner == null) mOwner = Raiser.USER;
        mAway = Away.NONE;
        mUp = true;
        return started(turnedOff, hardware);
    }

    /**
     * What a restart should bring back: a keyboard you raised (up, or away for Home); one
     * something else raised (a field, the palette or another entry, the drawer's search) has ended
     * by the time of a restart, so down.
     */
    @NonNull
    public Memory memory() {
        if (mLent && mOwner != Raiser.USER) return Memory.UP_AWAY_HOME;
        if (mOwner != Raiser.USER) return Memory.DOWN;
        if (mAway == Away.HOME) return Memory.UP_AWAY_HOME;
        // The drawer is gone after a restart, and a hardware keyboard is looked at again: what
        // they put away is up, and is put away again if they still say so.
        return Memory.UP;
    }

    /**
     * Takes {@code memory} back after a restart (null: nothing was ever written, and the keyboard
     * starts up as it always did); true when the keyboard starts up.
     */
    public boolean restore(@Nullable Memory memory) {
        if (memory == null) memory = Memory.UP;
        switch (memory) {
            case UP:
                return restoreState(Raiser.USER, Away.NONE, false);
            case UP_AWAY_HOME:
                return restoreState(Raiser.USER, Away.HOME, false);
            case DOWN:
            default:
                return restoreState(null, Away.NONE, false);
        }
    }

    /**
     * Takes back what {@link #owner()}, {@link #away()} and {@link #lent()} were before the activity went, in a
     * recreate or a restart: only a keyboard you raised outlives it (a field, an entry or the
     * drawer's search died with the activity: its own focus event raises it again). Returns
     * whether the keyboard starts up; yours away for Home starts down, away; every other place
     * (the drawer, a hardware keyboard) is looked at again, so it is up.
     */
    public boolean restoreState(@Nullable Raiser owner, @NonNull Away away, boolean lent) {
        if (owner != Raiser.USER) {
            mUp = false;
            forget();
            return false;
        }
        mOwner = Raiser.USER;
        mLent = lent && away != Away.HOME;
        mAway = away == Away.HOME ? Away.HOME : Away.NONE;
        mUp = mAway == Away.NONE;
        return mUp;
    }
}
