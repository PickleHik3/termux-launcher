package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * One finger on the Dock, from where it goes down to its lift: what it landed on, and who has it now. The Dock makes
 * a new one at each down, so nothing of the last finger is left over, and a finger has one {@link Owner} at a time.
 * Pure: as the finger moves this says who takes it, a swipe of the Dock's first ({@link #swipe}) and then what is
 * left for the thing it landed on ({@link #claim}), and the view does it.
 */
final class DockFinger {

    /** What a finger lands on, and what a swipe from there is to {@link DockSwipePolicy}. */
    enum On {
        /** Nothing, before a press and on an empty Dock. */
        NOTHING(DockSwipePolicy.Start.OWN_TOUCH),
        /** A row of the layout's buttons, its empty room too where the row has pages; {@link #onButton} for a button. */
        BUTTONS(DockSwipePolicy.Start.OPEN),
        /** Home's page dots or numbers, or a Workspace's window marks. */
        MARKS(DockSwipePolicy.Start.MARKS),
        /** The Assistant's icon before a Workspace's window marks. */
        ASSISTANT(DockSwipePolicy.Start.OPEN),
        /** The "+n" after a Dock item's window marks. */
        MARKS_MORE(DockSwipePolicy.Start.OPEN),
        /** The marks' row beside the marks, while a swipe on the Dock does not move: a swipe steps one window. */
        MARK_ROW(DockSwipePolicy.Start.OWN_TOUCH),
        /** Another Workspace's number in the Workspaces capsule: a tap goes there, a hold opens Overview. */
        WORKSPACE(DockSwipePolicy.Start.OPEN),
        TOOL(DockSwipePolicy.Start.OPEN),
        SEARCH(DockSwipePolicy.Start.SEARCH),
        /** The four-arrow button. */
        NAVIGATION(DockSwipePolicy.Start.OWN_TOUCH),
        PINNED(DockSwipePolicy.Start.APPS_ROW),
        /** An icon of the Frequent apps item. */
        FREQUENT(DockSwipePolicy.Start.APPS_ROW),
        /** The run's next-apps cell (one row or the rail, with more pins than fit). */
        RUN_MORE(DockSwipePolicy.Start.APPS_ROW),
        /** A status item. */
        READING(DockSwipePolicy.Start.OPEN),
        /** The place badge, or the Workspaces reel in its place. */
        BADGE(DockSwipePolicy.Start.OPEN),
        /** The Dock's free room: a tap does nothing, a hold opens Overview. */
        BAR(DockSwipePolicy.Start.OPEN);

        @NonNull final DockSwipePolicy.Start start;

        On(@NonNull DockSwipePolicy.Start start) {
            this.start = start;
        }
    }

    /** Who has the finger. */
    enum Owner {
        /** What it landed on: a lift is a tap there, a rest a hold. */
        ITEM,
        /** A held mark, which goes with it. */
        MARK,
        /** The apps deck, whose pages it turns. */
        PAGES,
        /** A run of apps with no deck: far enough along, it turns one page. */
        RUN,
        /** The A–Z rail it raised from Search. */
        LETTERS,
        /** An app's quick reply, which opens once it is far enough up. */
        REPLY,
        /** Nobody: it left what it landed on, and a swipe may still take it. */
        NOBODY,
        /** Nobody any more: the rest of it does nothing here. */
        SPENT
    }

    /** What the Dock has and can do, asked as the finger moves. */
    interface Dock {
        /** Swipe on the Dock to move is on. */
        boolean swipeMoves();

        /** It is a side Dock with more buttons than it has room for. */
        boolean scrolls();

        /** Such a Dock has buttons past its bottom. */
        boolean moreBelow();

        /** The marks stand down a side Dock. */
        boolean marksGoDown();

        /** Home's page numbers have more past an end. */
        boolean numbersScroll();

        /** The pages of the apps deck; 0 with no deck. */
        int deckPages();

        /** The pages of the run of apps; 0 where a deck stands. */
        int runPages();

        /** Raises the A–Z rail, from {@code rawX} on the screen; false when it cannot rise. */
        boolean raiseLetters(float rawX);

        /** Whether the icon of {@code app} still shows its dot, and quick replies are on. */
        boolean dotted(@NonNull String app);

        /** Whether a message waits for a quick reply to {@code app}: asked once a finger. */
        boolean replyWaits(@NonNull String app);
    }

    /** What a swipe on the Dock comes to. */
    enum Swipe {
        /** Not a swipe, or what it began on has it. */
        NONE,
        /** It has left its spot with its way not clear yet: nothing has it, and it is no tap and no hold. */
        WAITS,
        /** From here on what it began on has it. */
        ITS_OWN,
        /** It scrolls a side Dock too short for its buttons. */
        SCROLLS,
        /** It turns a page of a run of apps. */
        TURNS_RUN,
        /** It moves the screen. */
        MOVES
    }

    /** What a movement that is no swipe of the Dock's does. */
    enum Claim {
        NONE,
        /** The A–Z rail has risen. */
        LETTERS,
        /** On its way up to the quick reply. */
        REPLY,
        REPLY_OPENS,
        /** It turns the apps deck's pages from here. */
        PAGES,
        /** To the window after or before, once. */
        STEPS_ON,
        STEPS_BACK,
        /** It left what it landed on: no tap and no hold. */
        LEAVES
    }

    /** Which way it first went past the slop. */
    private enum Went { NOWHERE, UP, ELSEWHERE }

    /** Where it went down, in the rows' coordinates and on the screen, and when. */
    final float x, y, rawX, rawY;
    final long time;
    private final float mSlop;

    @NonNull private On mOn = On.NOTHING;
    @NonNull private Owner mOwner = Owner.NOBODY;
    @NonNull private DockSwipePolicy.Start mStart = DockSwipePolicy.Start.OPEN;
    @NonNull private Went mWent = Went.NOWHERE;
    private boolean mOwnUp;
    private boolean mSwipeIsItems;
    private boolean mStrayed;
    @Nullable private Boolean mReplyWaits;

    /** Which of its kind it landed on, as the cells stood; -1 for none. */
    int index = -1;
    /** The Workspace {@link On#WORKSPACE} names. */
    int workspace = -1;
    /** It landed on a row whose pages turn. */
    boolean onTurningRow;
    /** It landed on the apps deck, whose pages a sideways swipe turns. */
    boolean onDeck;
    /** The Frequent app it landed on, held through a new ranking. */
    @Nullable ControlBarView.PinnedApp frequent;
    /**
     * The app it landed on when its icon showed a notification dot at that moment; null off the icons, on one without
     * a dot and on a search match. A dot or a pin that arrives under a resting finger starts no quick reply.
     */
    @Nullable String dottedApp;
    /** Its hold ran (a repeat, a lock, a menu): a move after it is no swipe. */
    boolean held;
    /** It holds a button with nothing to say or do: slid along the Dock, it moves. */
    boolean grabs;
    /** The app it holds, as an index of the pins or of the Frequent apps ({@link #on}). */
    int heldApp = -1;

    DockFinger(float x, float y, float rawX, float rawY, long time, float slopPx) {
        this.x = x;
        this.y = y;
        this.rawX = rawX;
        this.rawY = rawY;
        this.time = time;
        mSlop = Math.max(0f, slopPx);
    }

    /** No finger yet. */
    @NonNull
    static DockFinger none() {
        return new DockFinger(0f, 0f, 0f, 0f, 0L, 0f);
    }

    /** It landed on {@code on}, the {@code index}th of them. */
    void land(@NonNull On on, int index) {
        mOn = on;
        mStart = on.start;
        mOwner = Owner.ITEM;
        this.index = index;
    }

    /** It is on a button of {@link On#BUTTONS}, which has a second action a swipe up reaches or not. */
    void onButton(boolean secondAction) {
        mStart = DockSwipePolicy.Start.KEY;
        mOwnUp = secondAction;
    }

    /** Search's own swipe up, the A–Z rail, can rise. */
    void lettersCanRise() {
        mOwnUp = true;
    }

    /** It landed in the apps' run, on an icon or between two ({@link DockSwipePolicy#inAppsRow}). */
    void inAppsRow(boolean onApps) {
        mStart = DockSwipePolicy.inAppsRow(mStart, onApps);
    }

    /** What it landed on, whoever has it since. */
    @NonNull
    On on() {
        return mOn;
    }

    boolean on(@NonNull On on) {
        return mOn == on;
    }

    /** Whether it is still on the {@code on} it landed on, for its tap or hold. */
    boolean has(@NonNull On on) {
        return mOwner == Owner.ITEM && mOn == on;
    }

    /** The same of any tool. */
    boolean hasTool() {
        return has(On.TOOL) || has(On.SEARCH) || has(On.NAVIGATION);
    }

    /** The same of a status item. */
    boolean hasItem() {
        return has(On.READING);
    }

    @NonNull
    Owner owner() {
        return mOwner;
    }

    boolean spent() {
        return mOwner == Owner.SPENT;
    }

    /** It left its spot with its way not clear yet. */
    boolean strayed() {
        return mStrayed;
    }

    /** Something has it that ends when the Dock under it changes. */
    boolean live() {
        return mOwner != Owner.NOBODY && mOwner != Owner.SPENT;
    }

    /** What had it lets go. */
    void letGo() {
        if (mOwner != Owner.SPENT) mOwner = Owner.NOBODY;
    }

    void spend() {
        mOwner = Owner.SPENT;
    }

    /** The mark it holds goes with it. */
    void takeMark() {
        mOwner = Owner.MARK;
    }

    /** It turns the page of a run of apps: what it landed on has ended. */
    void takeRun() {
        mOwner = Owner.RUN;
    }

    /** Which way it goes, now at ({@code x}, {@code y}). */
    @NonNull
    JoystickSteps.Dir way(float x, float y) {
        return DockSwipePolicy.intentOf(x - this.x, y - this.y, mSlop);
    }

    /** Whether it is a slop or more from where it went down. */
    boolean moved(float x, float y) {
        return Math.hypot(x - this.x, y - this.y) > mSlop;
    }

    /** Whether, going {@code way}, it scrolls the Dock ({@link DockSwipePolicy#scrolls}). */
    boolean scrolls(@NonNull JoystickSteps.Dir way, @NonNull Dock dock) {
        return dock.scrolls()
            && DockSwipePolicy.scrolls(has(On.MARKS) && dock.numbersScroll(), ownUp(way, dock), dock.moreBelow(), way);
    }

    /**
     * What the swipe it makes, now at ({@code x}, {@code y}), comes to ({@link DockSwipePolicy}): the Dock's own
     * scroll, a page of its run of apps, the screen, or what it began on. Once that has it, it keeps it.
     */
    @NonNull
    Swipe swipe(float x, float y, @NonNull Dock dock) {
        if (!dock.swipeMoves() && !dock.scrolls() || held || mSwipeIsItems) return Swipe.NONE;
        JoystickSteps.Dir way = way(x, y);
        if (way == JoystickSteps.Dir.NONE) {
            if (!DockSwipePolicy.undecided(x - this.x, y - this.y, mSlop)) return Swipe.NONE;
            mStrayed = true;
            return Swipe.WAITS;
        }
        mStrayed = false;
        boolean sideways = DockSwipePolicy.sideways(way);
        if (scrolls(way, dock)) return Swipe.SCROLLS;
        // Up and down never move the screen on a Dock that scrolls.
        if (!dock.swipeMoves() || dock.scrolls() && !sideways) return itsOwn();
        if (mOwner == Owner.RUN || sideways && mStart == DockSwipePolicy.Start.APPS_ROW && dock.runPages() > 1) {
            return Swipe.TURNS_RUN;
        }
        // Sideways on what turns pages is its own: the turning button rows, and the apps deck with more than one
        // page (its empty room too), however fast the flick.
        boolean paged = onTurningRow || onDeck && dock.deckPages() > 1;
        return DockSwipePolicy.decide(true, mStart, ownUp(way, dock), paged, sideways != dock.marksGoDown(), way)
            == DockSwipePolicy.Answer.NAVIGATE ? Swipe.MOVES : itsOwn();
    }

    @NonNull
    private Swipe itsOwn() {
        mSwipeIsItems = true;
        return Swipe.ITS_OWN;
    }

    /** Whether what it went down on has a swipe up of its own now; asked only of a swipe going up. */
    private boolean ownUp(@NonNull JoystickSteps.Dir way, @NonNull Dock dock) {
        if (way != JoystickSteps.Dir.UP) return false;
        return mStart == DockSwipePolicy.Start.APPS_ROW ? replies(dock) : mOwnUp;
    }

    private boolean replies(@NonNull Dock dock) {
        if (dottedApp == null || !dock.dotted(dottedApp)) return false;
        if (mReplyWaits == null) mReplyWaits = dock.replyWaits(dottedApp);
        return mReplyWaits;
    }

    /**
     * What it does, now at ({@code x}, {@code y}), when that is no swipe of the Dock's. The first way it goes past
     * the slop decides, so a finger is never two of these; {@code density} is the screen's.
     */
    @NonNull
    Claim claim(float x, float y, float density, @NonNull Dock dock) {
        float dx = x - this.x;
        float dy = y - this.y;
        if (mWent == Went.NOWHERE && moved(x, y)) mWent = -dy > Math.abs(dx) ? Went.UP : Went.ELSEWHERE;
        if (mWent == Went.NOWHERE) return Claim.NONE;
        boolean up = mWent == Went.UP;
        if (mOwner == Owner.ITEM && up) {
            if (mOn == On.SEARCH) {
                // Search's slide up is the A–Z rail's alone: when that cannot rise, it raises nothing.
                if (dock.raiseLetters(rawX)) {
                    mOwner = Owner.LETTERS;
                    return Claim.LETTERS;
                }
            } else if (!(dock.marksGoDown() && (mOn == On.MARKS || mOn == On.MARK_ROW)) && replies(dock)) {
                mOwner = Owner.REPLY;
            }
        }
        if (mOwner == Owner.REPLY) {
            if (!QuickReplyGesture.opens(dx, dy, density)) return Claim.REPLY;
            mOwner = Owner.NOBODY;
            return Claim.REPLY_OPENS;
        }
        if (mOwner != Owner.ITEM) return Claim.NONE;
        if (!up && onDeck && dock.deckPages() > 1 && Math.abs(dx) >= Math.abs(dy)) {
            mOwner = Owner.PAGES;
            return Claim.PAGES;
        }
        // The marks go on under it (MarkSlide).
        if (mOn == On.MARKS) return Claim.NONE;
        mOwner = Owner.NOBODY;
        if (mOn == On.MARK_ROW && (!up || dock.marksGoDown())) {
            float along = dock.marksGoDown() ? dy : dx;
            float across = dock.marksGoDown() ? dx : dy;
            if (Math.abs(along) >= Math.abs(across)) return along > 0f ? Claim.STEPS_ON : Claim.STEPS_BACK;
        }
        return Claim.LEAVES;
    }
}
