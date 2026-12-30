package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.tiling.PaneKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The pane card a pane's pill or its held mark opens (#496), pure. Under the pane's name
 * (with Rename and Close beside it) it holds three zones: the four states the pane can take, of
 * which exactly one is lit (Tiled, Maximised, Floating, Full screen); four actions (Split beside,
 * Split below, Minimise, Pin to all); and Send to, a chip per Workspace plus New, the one the
 * pane is in dimmed. A Linux app that takes a scale of its own keeps Scale as a fifth action, and a
 * terminal whose program reads the mouse has Send swipes to program there.
 *
 * <p>Sizing a tile (a third, a half, two thirds) is left to the gaps' handles and the width keys;
 * tabbing and stacking to the pill's drag. Nothing here opens a list.
 */
public final class PaneMenu {

    /** What the pane is: the state tiles, in the card's order. */
    public enum State { TILED, MAXIMISED, FLOATING, FULL_SCREEN }

    /** What a part of the card does to the pane it was opened for. */
    public enum Action {
        /** A state tile: the pane takes {@link Row#state} ({@link Subject#stepsTo}). */
        STATE,
        // The steps a state tile is made of.
        FLOAT, TILE, MAXIMISE, UNMAXIMISE, FULL_SCREEN, LEAVE_FULL_SCREEN,
        /** A new terminal splits the tile side by side. */
        SPLIT_BESIDE,
        /** A new terminal splits the tile top over bottom. */
        SPLIT_STACKED,
        MINIMISE, RESTORE,
        /** Pin to all on a tile: it floats and is pinned to every Workspace in one step. */
        FLOAT_AND_PIN,
        /** Pin to all on a Float, and its way back. */
        PIN, UNPIN,
        /** A Linux app's own scale. */
        SCALE,
        /** A terminal's sideways swipes go to its program, and back to changing window. */
        SWIPES_TO_PROGRAM, SWIPES_TO_WINDOWS,
        /** Names the pane: its tab, its card and its miniature say it. */
        RENAME,
        /** A Send to chip: the pane moves to {@link Row#place}. */
        MOVE,
        CLOSE
    }

    /** One part of the card: a state tile, an action, a Send to chip, Rename or Close. */
    public static final class Row {
        @NonNull public final Action action;
        /** A state tile's state; null for the others. */
        @Nullable public final State state;
        /** A chip's place; null for the others. */
        @Nullable public final Place place;
        /** A chip's Workspace name; null for none. */
        @Nullable public final String name;
        /** On a chip: the waiting Workspace, a new one at the end. */
        public final boolean newWorkspace;
        /** On a chip: the place the pane is in, dimmed. */
        public final boolean here;
        /** Lit with the accent: the pane's state tile, Pin to all while it is pinned, Send swipes to program while it does. */
        public final boolean lit;
        /** Whether a tap does anything; a part that cannot act is drawn quiet and takes no tap. */
        public final boolean enabled;
        /** On a Workspace's chip: the number it is shown with (the Display place takes none); else 0. */
        public final int shownNumber;

        private Row(@NonNull Action action, @Nullable State state, @Nullable Place place, @Nullable String name,
                    boolean newWorkspace, boolean here, boolean lit, boolean enabled) {
            this(action, state, place, name, newWorkspace, here, lit, enabled,
                place == null || place.isHome() ? 0 : place.workspaceNumber());
        }

        private Row(@NonNull Action action, @Nullable State state, @Nullable Place place, @Nullable String name,
                    boolean newWorkspace, boolean here, boolean lit, boolean enabled, int shownNumber) {
            this.shownNumber = shownNumber;
            this.action = action;
            this.state = state;
            this.place = place;
            this.name = name;
            this.newWorkspace = newWorkspace;
            this.here = here;
            this.lit = lit;
            this.enabled = enabled;
        }

        /** A plain part that acts. */
        @NonNull
        static Row of(@NonNull Action action) {
            return of(action, true);
        }

        @NonNull
        static Row of(@NonNull Action action, boolean enabled) {
            return new Row(action, null, null, null, false, false, false, enabled);
        }

        @NonNull
        static Row state(@NonNull State state, boolean lit, boolean enabled) {
            return new Row(Action.STATE, state, null, null, false, false, lit, enabled);
        }

        @NonNull
        static Row toggle(@NonNull Action action, boolean lit, boolean enabled) {
            return new Row(action, null, null, null, false, false, lit, enabled);
        }

        @NonNull
        static Row move(@NonNull Place place, @Nullable String name, boolean newWorkspace, boolean here,
                        boolean enabled) {
            return new Row(Action.MOVE, null, place, name, newWorkspace, here, false, enabled && !here);
        }

        /** {@link #move}, the Workspace named by the number it is shown with. */
        @NonNull
        static Row move(@NonNull Place place, @Nullable String name, boolean newWorkspace, boolean here,
                        boolean enabled, int shownNumber) {
            return new Row(Action.MOVE, null, place, name, newWorkspace, here, false, enabled && !here,
                shownNumber);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Row)) return false;
            Row that = (Row) other;
            return action == that.action && state == that.state && Objects.equals(place, that.place)
                && Objects.equals(name, that.name) && newWorkspace == that.newWorkspace && here == that.here
                && lit == that.lit && enabled == that.enabled && shownNumber == that.shownNumber;
        }

        @Override
        public int hashCode() {
            return Objects.hash(action, state, place, name, newWorkspace, here, lit, enabled, shownNumber);
        }

        @Override
        public String toString() {
            return action + (state != null ? " " + state : "") + (place != null ? " " + place : "");
        }
    }

    /** The pane a card is for and every part it holds, read once when it opens. */
    public static final class Subject {
        public final long pane;
        @NonNull public final PaneKind kind;
        /** The pane's state: the one lit tile. */
        @NonNull public final State state;
        /** The four state tiles, in {@link State} order, exactly one lit. */
        @NonNull public final List<Row> states;
        /** Split beside, Split below, Minimise (Restore), Pin to all; after them Scale or Send swipes to program. */
        @NonNull public final List<Row> actions;
        /** Send to: a chip per Workspace (the pane's own dimmed), Home while it is elsewhere, New. */
        @NonNull public final List<Row> sendTo;
        private final boolean mMinimised;
        private final boolean mFloating;
        private final boolean mMaximised;
        private final boolean mFullScreen;

        Subject(long pane, @NonNull PaneKind kind, @NonNull State state, @NonNull List<Row> states,
                @NonNull List<Row> actions, @NonNull List<Row> sendTo, boolean minimised, boolean floating,
                boolean maximised, boolean fullScreen) {
            this.pane = pane;
            this.kind = kind;
            this.state = state;
            this.states = Collections.unmodifiableList(states);
            this.actions = Collections.unmodifiableList(actions);
            this.sendTo = Collections.unmodifiableList(sendTo);
            mMinimised = minimised;
            mFloating = floating;
            mMaximised = maximised;
            mFullScreen = fullScreen;
        }

        /** Whether {@code other} holds the same parts, so a part read from one means the same in the other. */
        public boolean sameAs(@Nullable Subject other) {
            return other != null && pane == other.pane && state == other.state
                && states.equals(other.states) && actions.equals(other.actions) && sendTo.equals(other.sendTo);
        }

        /** The steps that take the pane from where it stands to {@code target}, in order. */
        @NonNull
        public List<Action> stepsTo(@NonNull State target) {
            return PaneMenu.stepsTo(target, mMinimised, mFloating, mMaximised, mFullScreen);
        }

        /**
         * Every part that acts, in the card's order: what a screen reader offers. Rename, the
         * states the pane is not in, the actions, the chips it can go to, Close.
         */
        @NonNull
        public List<Row> flat() {
            List<Row> flat = new ArrayList<>();
            flat.add(Row.of(Action.RENAME));
            for (Row row : states) if (row.enabled && !row.lit) flat.add(row);
            for (Row row : actions) if (row.enabled) flat.add(row);
            for (Row row : sendTo) if (row.enabled) flat.add(row);
            flat.add(Row.of(Action.CLOSE));
            return flat;
        }
    }

    private PaneMenu() {}

    /** The tile lit for a pane: full screen over floating over maximised; else it is tiled. */
    @NonNull
    static State stateOf(boolean floating, boolean maximised, boolean fullScreen) {
        if (fullScreen) return State.FULL_SCREEN;
        if (floating) return State.FLOATING;
        if (maximised) return State.MAXIMISED;
        return State.TILED;
    }

    /**
     * The steps from a pane standing so to {@code target}: a minimised one is shown first, full
     * screen is left before any other state, a Float tiles before it maximises (floating drops
     * Maximised by itself). None when it is there already.
     */
    @NonNull
    static List<Action> stepsTo(@NonNull State target, boolean minimised, boolean floating, boolean maximised,
                                boolean fullScreen) {
        List<Action> steps = new ArrayList<>();
        if (minimised) steps.add(Action.RESTORE);
        if (target == State.FULL_SCREEN) {
            if (!fullScreen) steps.add(Action.FULL_SCREEN);
            return steps;
        }
        if (fullScreen) steps.add(Action.LEAVE_FULL_SCREEN);
        switch (target) {
            case TILED:
                if (floating) steps.add(Action.TILE);
                else if (maximised) steps.add(Action.UNMAXIMISE);
                break;
            case MAXIMISED:
                if (floating) steps.add(Action.TILE);
                if (floating || !maximised) steps.add(Action.MAXIMISE);
                break;
            case FLOATING:
            default:
                if (!floating) steps.add(Action.FLOAT);
                break;
        }
        return steps;
    }

    /**
     * The card of pane {@code paneId} in {@code stack}; {@code scales} whether its content takes
     * a scale of its own, {@code sharesSwipes} whether its program and the row both want a sideways
     * swipe. Null when the stack has no such pane.
     */
    @Nullable
    public static Subject subjectOf(@NonNull TilingStack stack, long paneId, boolean scales, boolean sharesSwipes) {
        TilingPane pane = stack.pane(paneId);
        Place place = stack.placeOf(paneId);
        if (pane == null || place == null) return null;
        TilingWorkspace workspace = place.isHome() ? null : stack.workspace(place.workspaceNumber());
        PaneKind kind = pane.kind();
        boolean minimised = pane.isMinimised();
        boolean floating = pane.isFloat();
        boolean maximised = pane.isMaximised();
        boolean fullScreen = pane.isFullScreen();
        State state = stateOf(floating, maximised, fullScreen);
        // The Display place's pane fills it (ADR 0055): it is neither split, floated, put away nor
        // maximised; full screen still is.
        boolean inPlace = workspace != null && workspace.isDisplayPlace();

        // A Home page's panes are all Floats: the other states need a Workspace.
        List<Row> states = new ArrayList<>();
        for (State each : State.values())
            states.add(Row.state(each, each == state, inPlace ? each == State.TILED || each == State.FULL_SCREEN
                : workspace != null || each == State.FLOATING));

        boolean tile = workspace != null && !floating && !minimised && !fullScreen && !inPlace;
        List<Row> actions = new ArrayList<>();
        actions.add(Row.of(Action.SPLIT_BESIDE, tile));
        actions.add(Row.of(Action.SPLIT_STACKED, tile));
        actions.add(minimised ? Row.of(Action.RESTORE) : Row.of(Action.MINIMISE, !inPlace));
        boolean pinnable = !minimised && !fullScreen && !inPlace && (floating || workspace != null);
        actions.add(floating ? Row.toggle(pane.isPinned() ? Action.UNPIN : Action.PIN, pane.isPinned(), pinnable)
            : Row.toggle(Action.FLOAT_AND_PIN, false, pinnable));
        // A Linux app keeps its own scale (its DPI slider), as before the card.
        if (kind == PaneKind.LINUX_APP && scales) actions.add(Row.of(Action.SCALE, !minimised));
        if (kind == PaneKind.SHELL && sharesSwipes) {
            boolean toProgram = pane.sendsSwipesToProgram();
            actions.add(Row.toggle(toProgram ? Action.SWIPES_TO_WINDOWS : Action.SWIPES_TO_PROGRAM, toProgram, true));
        }

        return new Subject(paneId, kind, state, states, actions, sendTo(stack, place, workspace),
            minimised, floating, maximised, fullScreen);
    }

    /**
     * Send to: every Workspace with panes (the pane's own one {@link Row#here}), Home's page in
     * front when there is Home and the pane is not on it, and New, the waiting Workspace (which
     * does nothing for a pane alone in its Workspace, and is dimmed for it).
     */
    @NonNull
    private static List<Row> sendTo(@NonNull TilingStack stack, @NonNull Place place, @Nullable TilingWorkspace own) {
        List<Row> chips = new ArrayList<>();
        int count = stack.workspaceCount();
        for (int number = 1; number <= count; number++) {
            TilingWorkspace workspace = stack.workspace(number);
            // Only the place's own pane goes to the Display place (ADR 0055).
            if (workspace == null || number == count && workspace.isEmpty() || workspace.isDisplayPlace()) continue;
            chips.add(Row.move(Place.workspace(number), workspace.name(), false, workspace == own, true,
                stack.shownNumber(number)));
        }
        if (stack.homePageCount() > 0 && !place.isHome())
            chips.add(Row.move(Place.home(stack.homePage()), null, false, false, true));
        // New does nothing for a pane alone in its Workspace; the Display place's pane it takes out.
        boolean alone = own != null && own.panes().size() <= 1 && !own.isDisplayPlace();
        chips.add(Row.move(Place.workspace(Math.max(1, count)), null, true, false, !alone,
            stack.shownNumber(Math.max(1, count))));
        return chips;
    }
}
