package com.termux.app.chrome;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetView;
import com.termux.app.launcher.widget.builtin.WidgetLiveGlass;
import com.termux.app.terminal.PaneGlass;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.terminal.PaneSurfaceStyle;

import java.util.function.Supplier;

/**
 * What a Home card wears over its glass slab, held in one place for both views that wear it:
 * a built-in widget's card and the AI page's chat pane (ADR 0025, amended 2026-12-06). The view
 * owns its slab, its veil and its paint; this module owns the order the dress is made in and
 * the state between passes: the blur frame held only while shown, the glass entry held only
 * while the slab wears glass and is present, and the card solved against the page's inks (lift,
 * veil, even-out, or the solid card and its edge rim). A fix to that order lands once, here.
 *
 * <p>The seam is {@link GlassDoor}: the widget reaches the glass service through its page
 * ({@code GlassSource}), the pane through the page it stands on ({@link DeclaredSlabs}); the module
 * does not care which. The card's own rules are the statics here; the widget's stay in
 * {@link BuiltinWidgetGlass}.</p>
 *
 * <p>Main thread. Asked on a dress pass, when the view moves, shows or leaves; never per frame.</p>
 */
public final class HomeCardSkin {

    /** Where a slab's live picture comes from and goes back to. */
    public interface GlassDoor {
        /** {@code slab}'s picture at {@code blurDp}; null while the service grants another kind. */
        @Nullable
        LivePicture wear(@NonNull PaneGlassBackdropView slab, int blurDp, @Nullable Runnable redress);

        /** {@code slab} stopped wearing glass or left: its entry and picture go. */
        void drop(@NonNull PaneGlassBackdropView slab);
    }

    /** The look a Home card wears, from the wall's pane style; null with no style. */
    @Nullable
    public static LookGlassStyle look(@Nullable PaneSurfaceStyle wallStyle) {
        return wallStyle == null ? null : wallStyle.lookGlass();
    }

    /**
     * Whether a card that follows the page wears its glass now ({@link BuiltinWidgetGlass#glassWorn}
     * with the page's switch, which the Look's spec carries: glass off is a solid Widgets cell).
     */
    public static boolean glassWorn(@Nullable PaneSurfaceStyle look, boolean frameReady,
                                    @NonNull BuiltinWidgetGlass.SystemAsks asks) {
        return BuiltinWidgetGlass.glassWorn(true, false, PaneGlass.isActive(look), frameReady,
            asks.batterySaver, asks.outlineText, asks.highContrast);
    }

    /** The card's colour on the side {@code dark} asks for (the page's pale ink, or night). */
    @ColorInt
    public static int card(@NonNull Context context, boolean dark) {
        return BuiltinWidgetStyle.cardOn(context, dark);
    }

    /** The door of a widget card: its page, which implements {@code GlassSource}. */
    @NonNull
    public static GlassDoor sourceDoor(@NonNull BuiltinWidgetView.GlassSource source) {
        return new GlassDoor() {
            @Nullable @Override
            public LivePicture wear(@NonNull PaneGlassBackdropView slab, int blurDp,
                                    @Nullable Runnable redress) {
                return source.attachLiveGlass(slab, redress);
            }

            @Override public void drop(@NonNull PaneGlassBackdropView slab) {
                source.detachLiveGlass(slab);
            }
        };
    }

    /** The door of a page's own slab: declared through that page, sitting as a widget's card. */
    @NonNull
    public static GlassDoor declaredDoor(@NonNull DeclaredSlabs slabs) {
        // A card like Home's: it follows the ground, and keeps the frosted edge Live glass draws.
        slabs.followGround();
        return new GlassDoor() {
            @Nullable @Override
            public LivePicture wear(@NonNull PaneGlassBackdropView slab, int blurDp,
                                    @Nullable Runnable redress) {
                slab.setFrostsWhileLive(true);
                return slabs.wear(com.termux.app.glass.GlassSeat.WIDGET, slab, blurDp, redress);
            }

            @Override public void drop(@NonNull PaneGlassBackdropView slab) {
                slabs.drop(slab);
            }
        };
    }

    /**
     * Whether the blur frame is held: only while the card is attached and shown (the wall keeps
     * off-screen pages attached) and no system ask puts the glass down. Pure.
     */
    public static boolean frameWanted(boolean attached, boolean shown,
                                      @NonNull BuiltinWidgetGlass.SystemAsks asks) {
        return attached && shown && BuiltinWidgetGlass.holdsFrame(true, false, asks.batterySaver,
            asks.outlineText, asks.highContrast);
    }

    /**
     * Whether the slab asks for a glass entry: it wears glass, is visible, the card is present (a
     * widget: has a page; the pane: attached and shown) and the phone can record it. Pure.
     */
    public static boolean liveWanted(int sdkInt, boolean slabWorn, boolean slabVisible,
                                     boolean present) {
        return present && slabVisible && WidgetLiveGlass.wants(sdkInt, slabWorn);
    }

    @NonNull private final Runnable mRedress;
    @Nullable private GlassDoor mDoor;
    @Nullable private Supplier<GlassDoor> mDoorSource;
    @Nullable private LookGlassStyle mHeldLook;
    private boolean mLiveAsked;
    @Nullable private BuiltinWidgetGlass.SystemWatch mWatch;

    // The card as last solved.
    @ColorInt private int mFill = Color.TRANSPARENT;
    private boolean mEdgeRim;
    @ColorInt private int mGround = Color.TRANSPARENT;
    private final Rect mRect = new Rect();
    private final int[] mOrigin = new int[2];
    private final int[] mRoot = new int[2];
    private final WidgetBody.Answer mBody = new WidgetBody.Answer();

    /** {@code redress} runs when the glass service moves the slab's kind: the view asks again. */
    public HomeCardSkin(@NonNull Runnable redress) {
        mRedress = redress;
    }

    /** The glass door the slab reaches the service through; null while there is none. */
    public void setDoor(@Nullable GlassDoor door) {
        mDoor = door;
    }

    /** A door made the first time the slab wants one (a page's slabs exist only once asked). */
    public void setDoorSource(@Nullable Supplier<GlassDoor> source) {
        mDoorSource = source;
    }

    // --- Frame -----------------------------------------------------------------------------

    /**
     * Holds {@code look}'s blur frame for the pane while it may wear it; null puts it down. The
     * view passes {@code look} only while {@link #frameWanted}, so the frame is held while shown.
     */
    public void holdFrame(@Nullable LookGlassStyle look) {
        if (mHeldLook == look) return;
        if (mHeldLook != null) mHeldLook.setPaneWorn(false);
        mHeldLook = look;
        if (look != null) look.setPaneWorn(true);
    }

    // --- Live glass ------------------------------------------------------------------------

    /**
     * Gives {@code slab} the glass entry while {@link #liveWanted} and puts it back otherwise: the
     * slab then draws the kind the service grants (Live blur's picture, or the stored frame), and
     * with the entry gone, the stored frame.
     */
    public void syncLive(@Nullable PaneGlassBackdropView slab, boolean slabWorn, boolean present,
                         int blurDp) {
        if (slab == null) return;
        boolean want = liveWanted(Build.VERSION.SDK_INT, slabWorn,
            slab.getVisibility() == View.VISIBLE, present);
        if (want && mDoor == null && mDoorSource != null) mDoor = mDoorSource.get();
        GlassDoor door = mDoor;
        if (want && door != null) {
            mLiveAsked = true;
            slab.setLivePicture(door.wear(slab, blurDp, mRedress));
        } else if (mLiveAsked || slab.livePicture() != null) {
            mLiveAsked = false;
            slab.setLivePicture(null);
            if (door != null) door.drop(slab);
        }
    }

    /** The card left the window: the frame is put down and the slab's entry goes. */
    public void release(@Nullable PaneGlassBackdropView slab) {
        holdFrame(null);
        syncLive(slab, false, false, 0);
    }

    // --- System asks -----------------------------------------------------------------------

    /**
     * Calls {@code onChange} when battery saver, outline text or high contrast flips, so the
     * card dresses again without waiting for a pass. Only a card that owns no page watches (the
     * pane); widget cards are re-dressed by their page's watch. Idempotent.
     */
    public void watchSystem(@NonNull Context context, @NonNull Runnable onChange) {
        if (mWatch == null) mWatch = new BuiltinWidgetGlass.SystemWatch(context, onChange);
        mWatch.start();
    }

    public void unwatchSystem() {
        if (mWatch != null) mWatch.stop();
    }

    // --- The card ----------------------------------------------------------------------------

    /**
     * Places {@code view}'s laid-out rect on screen for the ink band; false with no size to ask.
     * Read the answer from {@link #rect} and {@link #originX}/{@link #originY}.
     */
    public boolean place(@NonNull View view) {
        if (view.getWidth() <= 0 || view.getHeight() <= 0) return false;
        GlassAnchor.layoutOriginOnScreen(view, mOrigin, mRoot);
        mRect.set(mOrigin[0], mOrigin[1], mOrigin[0] + view.getWidth(),
            mOrigin[1] + view.getHeight());
        return true;
    }

    /**
     * Solves the card at {@code view}'s rect: on {@code glassWorn} the lift and veil over the slab
     * tinted {@code tint} and the slab's even-out; else the solid {@code card}, with its edge rim
     * where it would vanish into the wallpaper. The veil is held to the target over the weakest
     * text {@code textInk} and the accent {@code graphicInk} the card draws (ADR 0014). With no
     * {@code ink} (a picker card, a test) or no size the answer is the lift or the plain card.
     *
     * @return whether the fill or the rim moved, so the view paints again
     */
    public boolean solve(@NonNull View view, @Nullable WidgetInkSource ink,
                         @Nullable PaneGlassBackdropView slab, boolean glassWorn,
                         @ColorInt int card, @ColorInt int tint, @ColorInt int textInk,
                         @ColorInt int graphicInk) {
        int tintNow = glassWorn ? tint : Color.TRANSPARENT;
        int fill = glassWorn ? WidgetBody.lift(card, tintNow) : Color.TRANSPARENT;
        boolean rim = false;
        int ground = card;
        if (slab != null && (ink == null || !glassWorn)) slab.setEvenOut(null);
        if (ink != null && place(view)) {
            WidgetBody.solve(ink, mRect, glassWorn, card, tintNow, textInk, graphicInk, mBody);
            ground = mBody.resolution.surface;
            if (slab != null) slab.setEvenOut(glassWorn ? mBody.evenOut : null);
            if (glassWorn) fill = mBody.fill;
            else rim = BuiltinWidgetGlass.edgeRimWanted(card, ink.widgetWallpaper(mRect));
        }
        boolean moved = fill != mFill || rim != mEdgeRim;
        mFill = fill;
        mEdgeRim = rim;
        mGround = ground;
        return moved;
    }

    /** The card is no card (a Bare widget): no fill, no rim, the content stands on {@code ground}. */
    public boolean clearCard(@ColorInt int ground) {
        boolean moved = mFill != Color.TRANSPARENT || mEdgeRim;
        mFill = Color.TRANSPARENT;
        mEdgeRim = false;
        mGround = ground;
        return moved;
    }

    /** The card's fill over the slab (the lift and veil); transparent on the solid card. */
    @ColorInt public int fill() { return mFill; }

    /** Whether the solid card draws its rim at the outline role. */
    public boolean edgeRim() { return mEdgeRim; }

    /** The opaque colour the content stands on, as last solved. */
    @ColorInt public int ground() { return mGround; }

    public void setGround(@ColorInt int ground) { mGround = ground; }

    /** The rect {@link #place} last found, in root coordinates. */
    @NonNull public Rect rect() { return mRect; }

    public int originX() { return mOrigin[0]; }

    public int originY() { return mOrigin[1]; }
}
