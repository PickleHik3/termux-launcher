package com.termux.app.launcher.home;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.DeclaredSlabs;
import com.termux.app.chrome.LivePicture;
import com.termux.app.glass.GlassEntry;
import com.termux.app.glass.GlassService;
import com.termux.app.wall.WidgetPaneFrame;

import java.util.List;
import java.util.function.IntSupplier;

/**
 * Home's glass: the widgets' and the Home floats' slabs that wear glass, declared to the glass
 * service through the Home page ({@link HomePage#declareGlass}). A slab asks for its picture with
 * {@link #wearWidget} or {@link #wearFloat} and gives it back with {@link #drop}; each change asks
 * the page registry to declare again, so the service's set follows the slabs.
 */
public final class HomeGlass implements WidgetPaneFrame.Glass {

    @NonNull private final GlassService mGlass;
    @NonNull private final DeclaredSlabs mSlabs;
    @NonNull private final IntSupplier mFloatBlurDp;
    /** The glass service's owner name for the routes Home gives its slabs. */
    static final String ROUTES_OWNER = "home";
    /** The neighbour place every slab held aside stands in: the Home page beside the one in front. */
    private static final int ASIDE_GROUP = Integer.MAX_VALUE;
    /** Who runs work once the Home page's turn is at rest; null runs it at once. */
    @Nullable private java.util.function.Consumer<Runnable> mAtRest;
    /** A turn traded the cells and its routes wait for the rest: nothing routes until then. */
    private boolean mTurning;
    /** Whether a slab is held aside: on the Home page beside the one in front, kept for the next turn. */
    @Nullable private java.util.function.Predicate<View> mAside;

    /**
     * {@code redeclare} makes the page registry declare every page's glass again;
     * {@code floatBlurDp} is a float's blur radius, the terminal glass's own.
     */
    public HomeGlass(@NonNull GlassService glass, @NonNull Runnable redeclare,
                     @NonNull IntSupplier floatBlurDp) {
        mGlass = glass;
        mSlabs = new DeclaredSlabs(glass, redeclare);
        mFloatBlurDp = floatBlurDp;
    }

    /**
     * A widget slab's live picture at {@code blurDp}; null while the glass service grants another
     * kind. {@code redress} runs when that kind moves; a slab already worn keeps its first one.
     */
    @Nullable
    public LivePicture wearWidget(@NonNull View slab, int blurDp, @Nullable Runnable redress) {
        // Stored over a still wallpaper, live over a moving one: one edge on both.
        if (slab instanceof com.termux.app.terminal.PaneGlassBackdropView) {
            ((com.termux.app.terminal.PaneGlassBackdropView) slab).setFrostsWhileLive(true);
        }
        LivePicture picture = mSlabs.wear(com.termux.app.glass.GlassSeat.WIDGET, slab, blurDp, redress);
        // A slab new to the page in front may have taken its Live slot from one held aside.
        return route() ? mSlabs.wear(com.termux.app.glass.GlassSeat.WIDGET, slab, blurDp, redress) : picture;
    }

    /**
     * Who says a slab is held aside ({@code WidgetPaneFrame#heldAside}); null for nobody. The
     * widgets of the Home page beside the one in front keep their cells, and their glass entries,
     * for the next turn: they are told to the glass service as off screen, so the Live slots go to
     * the page in front first and one held aside takes only what that leaves. Without this the
     * page left behind, whose slabs are older, kept the slots and the page turned to drew the
     * stored frame (the developer, 2026-12-12: a Tasks widget on the old blur with Live blur on).
     */
    public void setAside(@Nullable java.util.function.Predicate<View> aside) {
        setAside(aside, null);
    }

    /**
     * As above, with who runs work once a turn of Home page is at rest
     * ({@code WidgetPaneFrame#runAtRest}): the routes of a turn are told then, never while the
     * pages slide, so no slab changes its picture in motion (ADR 0029 section 4).
     */
    public void setAside(@Nullable java.util.function.Predicate<View> aside,
                         @Nullable java.util.function.Consumer<Runnable> atRest) {
        mAside = aside;
        mAtRest = atRest;
        route();
    }

    /**
     * Tells the glass service which slabs are held aside, as they stand now, and that a widget's
     * card follows the ground alone, only the ground being ever beneath it (a Float's stays on the
     * effect route, over whatever the page holds). Called when a slab is worn or dropped and when a turn of Home page traded the cells;
     * never as the page moves.
     *
     * @return whether a route moved, so a grant may have
     */
    private boolean route() {
        if (mTurning) return false;
        java.util.Map<com.termux.app.glass.GlassHandle, com.termux.app.glass.GlassRegistry.Routing> routes =
            new java.util.HashMap<>();
        java.util.function.Predicate<View> aside = mAside;
        mSlabs.each((slab, place, seat, blurPx) -> {
            boolean held = aside != null && aside.test(slab);
            if (seat == com.termux.app.glass.GlassSeat.WIDGET) {
                // Only the ground is ever beneath a widget's card (Floats and the Dock are drawn
                // over it), so it follows the ground alone: the card on the page beside, hidden
                // until a turn shows it, is stored before it slides in.
                routes.put(place, com.termux.app.glass.GlassRegistry.Routing.followingGround(
                    com.termux.app.glass.GlassRoute.EFFECT, 0L, !held,
                    held ? ASIDE_GROUP : com.termux.app.glass.GlassRegistry.Routing.NO_GROUP));
            } else if (held) {
                routes.put(place, new com.termux.app.glass.GlassRegistry.Routing(
                    com.termux.app.glass.GlassRoute.EFFECT, 0L, false, ASIDE_GROUP));
            }
        });
        if (routes.equals(mRoutes)) return false;
        mRoutes = routes;
        mGlass.setPlaceRoutes(ROUTES_OWNER, routes);
        return true;
    }

    @NonNull private java.util.Map<com.termux.app.glass.GlassHandle, com.termux.app.glass.GlassRegistry.Routing> mRoutes =
        new java.util.HashMap<>();

    /** {@link WidgetPaneFrame.Glass}: a widget slab's picture, as {@link #wearWidget}. */
    @Nullable
    @Override
    public LivePicture wear(@NonNull View slab, int blurDp, @Nullable Runnable redress) {
        return wearWidget(slab, blurDp, redress);
    }

    /** A Home float's slab, at the terminal glass's blur; as {@link #wearWidget}. */
    @Nullable
    public LivePicture wearFloat(@NonNull View slab, @Nullable Runnable redress) {
        return mSlabs.wear(com.termux.app.glass.GlassSeat.FLOAT, slab, mFloatBlurDp.getAsInt(),
            redress);
    }

    /** The slab gave its glass back: the next declaration leaves it out and the service lets go. */
    @Override
    public void drop(@NonNull View slab) {
        mSlabs.drop(slab);
        route();
    }

    /**
     * {@link WidgetPaneFrame.Glass}: a mid-swipe page swap moved widget cells between grids; the
     * service drops any recording that move turned into a loop.
     */
    @Override
    public void reparented(@NonNull List<View> cells, @NonNull View from) {
        mGlass.reparented(cells, from);
        // The turn traded the two pages' cells: the page arriving is in front once it rests.
        java.util.function.Consumer<Runnable> atRest = mAtRest;
        if (atRest == null) {
            route();
            return;
        }
        if (mTurning) return;
        mTurning = true;
        atRest.accept(() -> {
            mTurning = false;
            route();
        });
    }

    /** Adds one entry per slab that wears glass. */
    public void declare(@NonNull List<GlassEntry> out) {
        mSlabs.declare(out);
    }
}
