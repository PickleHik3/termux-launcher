package com.termux.app.glass;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.FrameStep;
import com.termux.app.window.WindowLayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The glass service (ADR 0029 section 1): every glass surface registers one entry
 * ({@link GlassEntry}) and is told its kind; the service owns the grant, when it changes and the
 * commit. A surface decides nothing about timing.
 *
 * <p>Kinds change only on a policy event ({@link #setLiveOn}, {@link #setMemoryShort}, a Live slot
 * freeing), applied at once: the change books a frame, and that frame's glass commit, the frame
 * table's last step, re-dresses each surface whose kind moved: those that lost Live first, so the
 * recorder has their room, then the rest, each back to front. The same commit then records the Live
 * layers ({@link LiveCore}); while a Live picture is held it is armed to run on every drawn frame,
 * so at rest, with nothing drawing, it costs nothing.</p>
 */
public final class GlassService {

    /** A surface putting up the kind it was granted: its picture, or its stored frame. */
    public interface Redress {
        void onGranted(@NonNull GlassKind kind);
    }

    /**
     * A surface shown at another size than it is laid out at while something moves it (a pane on its
     * way): what stands beneath other glass is the box shown, from its own top left corner.
     */
    public interface ShownBox {
        int shownWidthPx();

        int shownHeightPx();
    }

    /** The Live core: records the Live surfaces' layers for the frame being drawn. */
    public interface LiveCore {
        /** Records what moved; whether any Live picture is still held. */
        boolean commitLive();

        /**
         * {@code cells} left {@code from} for another parent by detach and attach: drops, before
         * the next frame, any recording that would now draw a loop. How many pictures dropped.
         */
        default int reparented(@NonNull java.util.List<android.view.View> cells,
                               @NonNull android.view.View from) {
            return 0;
        }

        /**
         * Whether a recording of what is beneath {@code surface} would draw {@code view}'s place:
         * the view, or a container holding it, draws before the surface. False when the view is
         * not in what this core records.
         */
        default boolean recordsBeneath(@NonNull View surface, @NonNull View view) {
            return false;
        }

        /**
         * Drops every recording, so the next commit takes each anew: what is beneath was hidden or shown where it stands,
         * which a layer the graphics chip kept does not hear of when the same view is drawn outside it too.
         */
        default void startOver() {
        }

        /** Whether the wall is anywhere but at rest: what is beneath the glass is not looked at then. */
        default boolean moving() {
            return false;
        }
    }

    /** The next commit records every Live surface anew ({@link LiveCore#startOver}). */
    public void startLiveOver() {
        LiveCore core = mCore;
        if (core != null) core.startOver();
    }

    /**
     * Views moved between parents without a layout ({@link LiveCore#reparented}); the Live core
     * drops any recording the move turned into a loop. How many pictures dropped.
     */
    public int reparented(@NonNull java.util.List<android.view.View> cells,
                          @NonNull android.view.View from) {
        LiveCore core = mCore;
        return core == null ? 0 : core.reparented(cells, from);
    }

    /**
     * The recorder's side of a Live picture, held by the host. The picture is an Object because
     * this package does not know the chrome's types; {@link #livePicture} casts it back.
     */
    public interface LiveSource {
        /** The Live picture of {@code surface} at {@code radiusPx} and the budget's {@code priority}; null for none. */
        @Nullable Object attach(@NonNull View surface, float radiusPx, int priority);

        /** Lets go of the picture {@code surface} holds. */
        void detach(@NonNull View surface);
    }

    /** Re-dresses in one commit at most this many times the entries there are, then stops. */
    private static final int REDRESS_ROUNDS = 4;

    @NonNull private final GlassRegistry mRegistry = new GlassRegistry();
    @NonNull private final LegibilityStore mLegibility = new LegibilityStore();
    @NonNull private final HashMap<String, Redress> mRedress = new HashMap<>();
    @Nullable private final FramePipeline mFrames;
    @Nullable private LiveCore mCore;
    @Nullable private LiveSource mLiveSource;
    /** Owner to the elements it registered through {@link #declare}. */
    @NonNull private final HashMap<String, Set<String>> mDeclared = new HashMap<>();
    private int mPolicyEvents;
    /** The sheet that covers the page now ({@link #cover}), null for none, and its window rect. */
    @Nullable private String mCoverElement;
    @NonNull private final android.graphics.Rect mCover = new android.graphics.Rect();
    @NonNull private final int[] mWhere = new int[2];
    @Nullable private BroadcastReceiver mPowerSave;
    private boolean mLiveHeld;

    /**
     * What ink reads on raised glass: the window's legibility engine, behind the service as the
     * picture is. Asked at rest, after a layout, never per frame.
     */
    public interface InkEngine {
        /**
         * {@code themeInk} where it reads on the face the glass shows at {@code screenRect} (the
         * wallpaper there, under the launcher's ground when {@code overGround}, under a fill of
         * {@code tintRgb} at {@code opacity}, 0..1), else the nearest tone that does, held to the
         * user's Contrast; {@code themeInk} while nothing can be read there.
         */
        int ink(@NonNull android.graphics.Rect screenRect, float opacity, int tintRgb,
                boolean overGround, int themeInk);

        /** That face with no ground, opaque; transparent while nothing can be read there. */
        int face(@NonNull android.graphics.Rect screenRect, float opacity, int tintRgb);

        /**
         * The alpha (0 to 255) the shell pane at {@code spot} wears its ground in:
         * {@code lookAlpha} (the Windows Opacity's), lifted as far as its text needs to
         * read there. {@code ground} is the ground's colour, {@code foreground} the palette's ink.
         */
        default int paneGroundAlpha(@NonNull WindowSpot spot, int lookAlpha, int ground, int foreground) {
            return lookAlpha;
        }

        /**
         * The opaque colour behind that ground which text in {@code foreground} is to read on; transparent where
         * the launcher shows no wallpaper.
         */
        default int behindPane(@NonNull WindowSpot spot, int foreground) {
            return android.graphics.Color.TRANSPARENT;
        }

        /** Moves when something an answer was measured on has moved, so panes are dressed again. */
        default int generation() {
            return 0;
        }
    }

    @Nullable private InkEngine mInk;
    @NonNull private final int[] mInkAt = new int[2];

    /** The window's {@link InkEngine}; null leaves every surface its theme's inks. */
    public void setInkEngine(@Nullable InkEngine engine) {
        mInk = engine;
    }

    /**
     * The ink text in {@code themeInk} wears on {@code surface}'s raised glass where it stands now
     * ({@link InkEngine#ink} over the surface's rect on screen); {@code themeInk} while the surface
     * is not laid out or the window has no engine.
     */
    public int ink(@NonNull View surface, float opacity, int tintRgb, boolean overGround,
                   int themeInk) {
        if (mInk == null || !surface.isAttachedToWindow() || surface.getWidth() <= 0
                || surface.getHeight() <= 0) return themeInk;
        surface.getLocationOnScreen(mInkAt);
        return mInk.ink(new android.graphics.Rect(mInkAt[0], mInkAt[1],
            mInkAt[0] + surface.getWidth(), mInkAt[1] + surface.getHeight()), opacity, tintRgb,
            overGround, themeInk);
    }

    /** {@link InkEngine#ink} at a rect on screen; {@code themeInk} with no engine. */
    public int ink(@NonNull android.graphics.Rect screenRect, float opacity, int tintRgb,
                   boolean overGround, int themeInk) {
        return mInk == null ? themeInk : mInk.ink(screenRect, opacity, tintRgb, overGround, themeInk);
    }

    /** {@link InkEngine#paneGroundAlpha}; {@code lookAlpha} with no engine. */
    public int paneGroundAlpha(@NonNull WindowSpot spot, int lookAlpha, int ground, int foreground) {
        return mInk == null ? lookAlpha : mInk.paneGroundAlpha(spot, lookAlpha, ground, foreground);
    }

    /** {@link InkEngine#behindPane}; transparent with no engine. */
    public int behindPane(@NonNull WindowSpot spot, int foreground) {
        return mInk == null ? android.graphics.Color.TRANSPARENT : mInk.behindPane(spot, foreground);
    }

    /** {@link InkEngine#generation}; 0 with no engine. */
    public int inkGeneration() {
        return mInk == null ? 0 : mInk.generation();
    }

    /** {@link InkEngine#face} at a rect on screen; transparent with no engine. */
    public int face(@NonNull android.graphics.Rect screenRect, float opacity, int tintRgb) {
        return mInk == null ? android.graphics.Color.TRANSPARENT
            : mInk.face(screenRect, opacity, tintRgb);
    }

    /**
     * Makes {@code service} the glass service of every surface in {@code decor}'s window. A recreated
     * activity gets the window of the one before, whose service the layouts stop telling here.
     */
    public static void install(@NonNull View decor, @Nullable GlassService service) {
        ViewTreeObserver layouts = decor.getViewTreeObserver();
        Object before = decor.getTag(R.id.glass_service);
        if (before instanceof GlassService)
            layouts.removeOnGlobalLayoutListener(((GlassService) before).mOnLayout);
        decor.setTag(R.id.glass_service, service);
        if (service != null) layouts.addOnGlobalLayoutListener(service.mOnLayout);
    }

    /** A layout may put glass beneath glass, or take it away: looked at once the window rests. */
    private final ViewTreeObserver.OnGlobalLayoutListener mOnLayout = this::beneathMayMove;

    /** The glass service of the window {@code view} is in; null before one is installed or off a window. */
    @Nullable
    public static GlassService of(@NonNull View view) {
        Object tag = view.getRootView().getTag(R.id.glass_service);
        return tag instanceof GlassService ? (GlassService) tag : null;
    }

    /** What this window's glass recordings leave out. */
    @NonNull private final BackdropRecording mRecording = new BackdropRecording();

    /** What this window's glass recordings leave out: its SurfaceViews and the views left out. */
    @NonNull
    public BackdropRecording recording() {
        return mRecording;
    }

    /** {@code frames} runs the commit as its last step; null for a service without a window. */
    public GlassService(@Nullable FramePipeline frames) {
        mFrames = frames;
        if (frames != null) frames.bind(FrameStep.GLASS_COMMIT, this::commit);
    }

    /**
     * The legibility corrections, one per page and band (ADR 0029 section 9): measured at rest,
     * blended by a crossing, which measures nothing.
     */
    @NonNull
    public LegibilityStore legibility() {
        return mLegibility;
    }

    public void setLiveCore(@Nullable LiveCore core) {
        mCore = core;
        beneathMayMove();
    }

    public void setLiveSource(@Nullable LiveSource source) {
        mLiveSource = source;
    }

    /**
     * {@code element}'s Live picture at {@code radiusPx}, as a {@code type}: null when it has no
     * entry, when its granted kind is not Live or it draws by the parity route (a picture it held
     * is let go: the parity route draws the stored frame, no recorder), when no source is set, or
     * when the source's picture is not a {@code type}.
     */
    @Nullable
    <P> P livePicture(@NonNull String element, float radiusPx, @NonNull Class<P> type) {
        GlassEntry entry = mRegistry.entry(element);
        if (entry == null) return null;
        LiveSource source = mLiveSource;
        if (mRegistry.granted(element) != GlassKind.LIVE
                || mRegistry.route(element) == GlassRoute.PARITY) {
            if (source != null) source.detach(entry.view);
            return null;
        }
        if (source == null) return null;
        Object picture = source.attach(entry.view, radiusPx, entry.priority);
        return type.isInstance(picture) ? type.cast(picture) : null;
    }

    /**
     * Makes {@code entries} the whole set {@code owner} has registered: new ones register (and,
     * with {@code redressNew}, are told their kind through their redress), the ones declared again
     * only take the redress, the ones left out are let go. One the owner declares again with another
     * view changes hands: that view takes its place, and the one before lets go. An entry refused as
     * a twin is not the owner's, so letting go never takes another view's element.
     */
    public void declare(@NonNull String owner, @NonNull List<GlassEntry> entries,
                        boolean redressNew) {
        Set<String> old = mDeclared.get(owner);
        Set<String> now = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            GlassEntry entry = entries.get(i);
            boolean known = old != null && old.contains(entry.element);
            GlassKind kind = register(entry, entry.redress);
            if (kind == null && known) {
                letGo(entry.element);
                kind = register(entry, entry.redress);
            }
            if (kind == null) continue;
            now.add(entry.element);
            if (!known && redressNew && entry.redress != null) entry.redress.onGranted(kind);
        }
        if (old != null) {
            for (String element : old) {
                if (!now.contains(element)) letGo(element);
            }
        }
        if (now.isEmpty()) mDeclared.remove(owner);
        else mDeclared.put(owner, now);
    }

    /** Takes {@code element}'s picture and entry from the view that holds it. */
    private void letGo(@NonNull String element) {
        GlassEntry held = mRegistry.entry(element);
        if (held != null && mLiveSource != null) mLiveSource.detach(held.view);
        unregister(element);
    }

    /** Whether a view other than {@code view} holds {@code element}. */
    boolean heldByAnother(@NonNull String element, @NonNull View view) {
        GlassEntry held = mRegistry.entry(element);
        return held != null && held.view != view;
    }

    /** Lets go of everything {@code owner} declared. */
    public void undeclare(@NonNull String owner) {
        declare(owner, java.util.Collections.emptyList(), false);
    }

    /** The Live core took its first picture or let go of its last: the commit runs on every drawn frame while one is held. */
    public void liveHeld(boolean held) {
        mLiveHeld = held;
        arm();
    }

    /**
     * The commit runs on every drawn frame while a Live picture is held, a surface asks to be
     * visited each frame ({@link GlassEntry#frame}) or a surface is on the stored frame for want of
     * anything beneath it (glass coming in is looked for, ADR 0067 decision 7); otherwise only on a
     * frame a policy event booked.
     */
    private void arm() {
        if (mFrames != null) {
            mFrames.arm(FrameStep.GLASS_COMMIT,
                mLiveHeld || mRegistry.frameCount() > 0
                    || (mRegistry.liveOn() && mRegistry.anyClearBeneath()));
        }
    }

    /** Joins so far: each join's name is its seat and this number. */
    private int mJoined;

    /**
     * {@code view} joins as a frame follower standing at {@code seat}: it stands on the stored
     * wallpaper frame, never takes a Live slot, and {@code frame} is asked on every drawn frame
     * whether its place or the wallpaper's pan moved. It stands behind the widgets of its layer
     * ({@link #followerPriority}). Each call is a new place: the caller holds one handle at a time.
     */
    @NonNull
    public GlassHandle join(@NonNull View view, @NonNull GlassSeat seat,
                            @NonNull GlassEntry.Frame frame) {
        return join(view, seat, GlassKind.WALLPAPER, followerPriority(view, seat), frame, null);
    }

    @NonNull
    private GlassHandle join(@NonNull View view, @NonNull GlassSeat seat,
                             @NonNull GlassKind wants, int priority,
                             @Nullable GlassEntry.Frame frame, @Nullable Redress redress) {
        String element = name(seat);
        WindowLayer layer = layerOf(view, seat);
        register(new GlassEntry(element, view, wants, priority, layer, frame), redress);
        return new GlassHandle(this, element, view, seat, layer, priority, false, false);
    }

    /**
     * {@code view} joins at {@code seat} with nothing registered yet: it says what it wants each
     * time it is dressed ({@link GlassHandle#want}), and the service places it in the layer the
     * view stands in then.
     */
    @NonNull
    public GlassHandle join(@NonNull View view, @NonNull GlassSeat seat) {
        return new GlassHandle(this, name(seat), view, seat, layerOf(view, seat), seat.priority,
            true, false);
    }

    /**
     * As {@link #join(View, GlassSeat)}, standing in {@code layer} at every want whatever host
     * draws the view: the Dock's cards are laid out among the pages but stand with the Dock.
     */
    @NonNull
    public GlassHandle join(@NonNull View view, @NonNull GlassSeat seat,
                            @NonNull WindowLayer layer) {
        return new GlassHandle(this, name(seat), view, seat, layer, seat.priority, true, true);
    }

    @NonNull
    private String name(@NonNull GlassSeat seat) {
        return seat.name().toLowerCase(java.util.Locale.ROOT) + "#" + (++mJoined);
    }

    /**
     * A place named by its caller, at the layer and budget place it gives ({@link GlassHandle#place}):
     * a window's glass, named by its pane. The tiling desktop routes a pane before its glass joins
     * (a pane the render builds anew registers on its route), so the route must name the pane, and
     * no handle exists yet to key it by. Nothing is registered until it wants a kind.
     */
    @NonNull
    public GlassHandle named(@NonNull String element, @NonNull View view, @NonNull WindowLayer layer,
                             int priority) {
        return new GlassHandle(this, element, view, null, layer, priority, true, false);
    }

    /** The layer {@code view} stands in; while it stands in none, {@code seat}'s. */
    @NonNull
    static WindowLayer layerOf(@NonNull View view, @NonNull GlassSeat seat) {
        WindowLayer actual = com.termux.app.window.WindowLayers.layerOf(view);
        return actual != null ? actual : seat.layer;
    }

    /**
     * A frame follower's place in the commit within its layer: on the chrome with the Dock's own
     * glass, else behind widgets and Floats, the worst, as it never takes a Live slot.
     */
    static int followerPriority(@NonNull View view, @NonNull GlassSeat seat) {
        return layerOf(view, seat) == WindowLayer.CHROME ? GlassEntry.PRIORITY_DOCK
            : GlassEntry.PRIORITY_WIDGET;
    }

    /**
     * Registers {@code entry} and grants its kind; {@code redress} is told when a policy event
     * moves it. The kind now, or null when another view already holds the element (no twins).
     * Registering the same element and view again only takes the new {@code redress}.
     */
    @Nullable
    GlassKind register(@NonNull GlassEntry entry, @Nullable Redress redress) {
        GlassEntry held = mRegistry.entry(entry.element);
        if (held != null) {
            if (held.view != entry.view) return null;
        } else {
            mRegistry.register(entry, coveredNow(entry));
            arm();
            afterGrants();
            beneathMayMove();
            // A surface this one displaced from a Live slot lets its picture go now, before the
            // newcomer takes one in the recorder: the registry is the only budget.
            redressMoved(entry.element);
        }
        if (redress != null) mRedress.put(entry.element, redress);
        return mRegistry.granted(entry.element);
    }

    /**
     * {@code element}'s sheet stands at rest over {@code windowRect}: every surface it covers
     * ({@link GlassCover}) gives up its Live slot until {@link #uncover}, so the sheet's own glass
     * and what rides on it get Live first. A policy event, applied at the next commit. Read once
     * here from the views' places, never per frame; a surface that registers meanwhile is tested
     * as it comes.
     */
    void cover(@NonNull String element, @NonNull android.graphics.Rect windowRect) {
        beneathMayMove();
        if (mRegistry.entry(element) == null || windowRect.isEmpty()) {
            uncover(element);
            return;
        }
        mCoverElement = element;
        mCover.set(windowRect);
        HashSet<String> covered = new HashSet<>();
        for (int i = 0; i < mRegistry.size(); i++) {
            GlassEntry entry = mRegistry.entryAt(i);
            if (coveredNow(entry)) covered.add(entry.element);
        }
        mRegistry.setCovered(covered);
        afterGrants();
    }

    /** {@code element}'s sheet left its rest: every surface it covered may hold Live again. */
    void uncover(@NonNull String element) {
        if (!element.equals(mCoverElement)) return;
        mCoverElement = null;
        mCover.setEmpty();
        mRegistry.setCovered(java.util.Collections.emptySet());
        afterGrants();
    }

    /** Whether the sheet covering the page now covers {@code entry}. */
    private boolean coveredNow(@NonNull GlassEntry entry) {
        String sheet = mCoverElement;
        if (sheet == null || sheet.equals(entry.element)) return false;
        GlassEntry cover = mRegistry.entry(sheet);
        if (cover == null) return false;
        View view = entry.view;
        boolean shown = view.isShown();
        if (shown) view.getLocationInWindow(mWhere);
        return GlassCover.covered(entry.layer.number(), shown, mWhere[0], mWhere[1],
            mWhere[0] + view.getWidth(), mWhere[1] + view.getHeight(), cover.layer.number(),
            mCover.left, mCover.top, mCover.right, mCover.bottom);
    }

    /** The kind {@code element} holds when {@code view} registered it; null otherwise. */
    @Nullable
    GlassKind grantedTo(@NonNull String element, @NonNull Object view) {
        GlassEntry held = mRegistry.entry(element);
        return held == null || held.view != view ? null : mRegistry.granted(element);
    }

    /** Takes {@code element}'s entry out; a Live slot it held goes to the best surface waiting. */
    void unregister(@NonNull String element) {
        if (!mRegistry.unregister(element)) return;
        // The covering sheet going lets everything it covered back.
        if (element.equals(mCoverElement)) {
            mCoverElement = null;
            mCover.setEmpty();
            mRegistry.setCovered(java.util.Collections.emptySet());
        }
        mRedress.remove(element);
        arm();
        afterGrants();
        beneathMayMove();
    }

    /** The Live policy's answer now (the switch, battery saver and what Live needs). */
    public void setLiveOn(boolean on) {
        mRegistry.setLiveOn(on);
        arm();
        afterGrants();
        beneathMayMove();
    }

    /**
     * Whether the ground beneath the glass stands still: no scene or video plays on the wallpaper.
     * Only over a still ground does glass with nothing else beneath it take the parity route
     * ({@link GlassRoutePolicy}). A policy event.
     */
    public void setGroundStill(boolean still) {
        mRegistry.setGroundStill(still);
        afterGrants();
        beneathMayMove();
    }

    @Nullable private Handler mBeneathHandler;
    @NonNull private final Runnable mBeneathCheck = this::checkBeneath;

    /**
     * Something that may move glass beneath glass happened (a layout, a surface registered or let
     * go, a route or the Live policy told): what is beneath is looked at once the window has stood
     * {@link GlassRoutePolicy#QUIET_MS} with nothing more. Main thread; cheap, so a layout may call
     * it as often as it likes.
     */
    public void beneathMayMove() {
        Handler handler = mBeneathHandler;
        if (handler == null) mBeneathHandler = handler = new Handler(Looper.getMainLooper());
        handler.removeCallbacks(mBeneathCheck);
        handler.postDelayed(mBeneathCheck, GlassRoutePolicy.QUIET_MS);
    }

    /**
     * At rest: every surface whose route follows what is beneath it is told whether only the ground
     * is there, a policy event when any moved. Only while Live is on (routes matter to a Live grant
     * alone) and never while the wall moves; a surface not shown or not laid out is not looked at,
     * and keeps the route it has: the Dock comes back from full screen as it went, and goes live
     * only where glass has come beneath it ({@link #promoteEntering}).
     */
    @androidx.annotation.VisibleForTesting
    void checkBeneath() {
        LiveCore core = mCore;
        if (core == null || !mRegistry.liveOn()) return;
        if (core.moving()) {
            beneathMayMove();
            return;
        }
        HashSet<String> clear = new HashSet<>();
        for (int i = 0; i < mRegistry.size(); i++) {
            GlassRegistry.Routing routing = mRegistry.routingAt(i);
            if (!routing.followsBeneath) continue;
            View surface = mRegistry.entryAt(i).view;
            if (!surface.isShown() || !surface.isLaidOut()) {
                if (mRegistry.clearBeneathAt(i)) clear.add(mRegistry.entryAt(i).element);
                continue;
            }
            if (!glassBeneath(surface, routing.marginPx, core, null)) clear.add(mRegistry.entryAt(i).element);
        }
        mRegistry.setClearBeneath(clear);
        arm();
        afterGrants();
    }

    @NonNull private final Runnable mPromote = this::promoteEntering;

    /**
     * In the glass commit, before each frame the window draws: whether other glass has come where
     * the blur of a surface on the stored frame reads (a window dragged, opening or growing towards
     * it). If so, that surface goes live just after this frame ({@link #promoteEntering}) instead of
     * once the window rests. The commit is armed for it only while some surface is on the stored
     * frame for want of anything beneath it ({@link #arm}); nothing allocated, and nothing looked at
     * unless Live is on and the ground still.
     */
    private void lookForEntering() {
        if (entering() >= 0) {
            Handler handler = mBeneathHandler;
            if (handler == null) mBeneathHandler = handler = new Handler(Looper.getMainLooper());
            handler.removeCallbacks(mPromote);
            handler.post(mPromote);
        }
    }

    /**
     * The index of the first surface on the stored frame that other glass now reads into; -1 when
     * none (or Live is off, or the wall moves: no route changes then, as at rest).
     */
    private int entering() {
        LiveCore core = mCore;
        // A moving ground keeps every route its own: nothing to promote.
        if (core == null || !mRegistry.liveOn() || !mRegistry.groundStill() || core.moving()) return -1;
        for (int i = 0; i < mRegistry.size(); i++) {
            if (!mRegistry.clearBeneathAt(i)) continue;
            GlassEntry entry = mRegistry.entryAt(i);
            if (!entry.view.isShown() || !entry.view.isLaidOut()) continue;
            if (glassBeneath(entry.view, mRegistry.routingAt(i).marginPx, core, entry.layer)) return i;
        }
        return -1;
    }

    /**
     * Takes every surface other glass has come into out of the stored set, so it goes live; going
     * back to the stored frame stays {@link #checkBeneath}'s, at rest. A policy event when any moved.
     */
    @androidx.annotation.VisibleForTesting
    void promoteEntering() {
        LiveCore core = mCore;
        if (entering() < 0 || core == null) return;
        HashSet<String> clear = new HashSet<>();
        for (int i = 0; i < mRegistry.size(); i++) {
            if (!mRegistry.clearBeneathAt(i)) continue;
            View surface = mRegistry.entryAt(i).view;
            boolean entered = surface.isShown() && surface.isLaidOut()
                && glassBeneath(surface, mRegistry.routingAt(i).marginPx, core, mRegistry.entryAt(i).layer);
            if (!entered) clear.add(mRegistry.entryAt(i).element);
        }
        mRegistry.setClearBeneath(clear);
        arm();
        afterGrants();
        beneathMayMove();
    }

    @NonNull private final int[] mBeneathAt = new int[2];

    /**
     * Whether a shown, laid-out glass surface other than {@code surface} stands where its blur
     * reads ({@code marginPx} past its edges) and is drawn beneath it ({@link LiveCore#recordsBeneath}).
     * Given {@code layer}, the surface's own, glass in a layer above it is passed over before the
     * Z walk: drawn over it, never beneath (the drawer or the palette over the Dock, every frame).
     */
    private boolean glassBeneath(@NonNull View surface, int marginPx, @NonNull LiveCore core,
                                 @Nullable WindowLayer layer) {
        surface.getLocationInWindow(mWhere);
        int left = mWhere[0];
        int top = mWhere[1];
        int right = left + surface.getWidth();
        int bottom = top + surface.getHeight();
        for (int j = 0; j < mRegistry.size(); j++) {
            View other = mRegistry.entryAt(j).view;
            if (other == surface || !other.isShown() || !other.isLaidOut()) continue;
            if (layer != null && mRegistry.entryAt(j).layer.ordinal() > layer.ordinal()) continue;
            if (other.getRootView() != surface.getRootView() || isWithin(other, surface)) continue;
            other.getLocationInWindow(mBeneathAt);
            ShownBox box = other instanceof ShownBox ? (ShownBox) other : null;
            int width = box == null ? other.getWidth() : box.shownWidthPx();
            int height = box == null ? other.getHeight() : box.shownHeightPx();
            View window = surface.getRootView();
            if (!GlassRoutePolicy.reads(left, top, right, bottom, marginPx, mBeneathAt[0],
                    mBeneathAt[1], mBeneathAt[0] + width, mBeneathAt[1] + height,
                    window.getWidth(), window.getHeight())) {
                continue;
            }
            if (core.recordsBeneath(surface, other)) return true;
        }
        return false;
    }

    /** A memory trim let the blur frames go, or the window came back after one. */
    public void setMemoryShort(boolean memoryShort) {
        mRegistry.setMemoryShort(memoryShort);
        afterGrants();
    }

    /**
     * {@code owner}'s routes at rest, for places it holds: as {@link #setRoutes}, told at once so
     * the set moves the grants in one policy event.
     */
    public void setPlaceRoutes(@NonNull String owner,
                               @NonNull java.util.Map<GlassHandle, GlassRegistry.Routing> routes) {
        java.util.Map<String, GlassRegistry.Routing> byElement = new java.util.HashMap<>();
        for (java.util.Map.Entry<GlassHandle, GlassRegistry.Routing> route : routes.entrySet()) {
            byElement.put(route.getKey().element(), route.getValue());
        }
        setRoutes(owner, byElement);
    }

    /** The kind granted to {@code view}'s entry; null when it holds none. A scan: for tests. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    public GlassKind grantedOf(@NonNull View view) {
        for (int i = 0; i < mRegistry.size(); i++) {
            if (mRegistry.entryAt(i).view == view) return mRegistry.grantedAt(i);
        }
        return null;
    }

    /** {@code view}'s entry; null when it holds none. A scan: for tests. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    public GlassEntry entryOf(@NonNull View view) {
        for (int i = 0; i < mRegistry.size(); i++) {
            if (mRegistry.entryAt(i).view == view) return mRegistry.entryAt(i);
        }
        return null;
    }

    /**
     * {@code owner}'s routes at rest (live window residency; each owner replaces only its own): a
     * policy event when a grant or a granted route moved; each surface whose route moved is dressed again in the next commit.
     */
    public void setRoutes(@NonNull String owner, @NonNull java.util.Map<String, GlassRegistry.Routing> routes) {
        mRegistry.setRoutes(owner, routes);
        afterGrants();
        beneathMayMove();
    }

    /** The area, in px, hot effect-route surfaces may take together (a RAM tier's, at rest). */
    public void setEffectAreaBudget(long areaPx) {
        mRegistry.setEffectAreaBudget(areaPx);
        afterGrants();
    }

    /** The route {@code element}'s grant draws by; null when it has no entry. */
    @Nullable
    public GlassRoute route(@NonNull String element) {
        return mRegistry.route(element);
    }

    /** The hot effect-route surfaces' area together, in px: what the budget holds. */
    public long effectAreaPx() {
        return mRegistry.effectAreaPx();
    }

    /** The entry of {@code element}; null when it has none. */
    @Nullable
    @androidx.annotation.VisibleForTesting
    public GlassEntry entry(@NonNull String element) {
        return mRegistry.entry(element);
    }

    /** The kind granted to {@code element}; null when it has no entry. */
    @Nullable
    @androidx.annotation.VisibleForTesting
    public GlassKind granted(@NonNull String element) {
        return mRegistry.granted(element);
    }

    /** How many policy events moved a kind: the guards' count. */
    public int policyEvents() {
        return mPolicyEvents;
    }

    /**
     * A registered view whose glass covers only part of it, or none (one that only keeps other
     * glass aimed): it says where, so a popup over the rest of it is not counted as on glass.
     */
    public interface Shape {
        /** Whether the view shows glass at {@code (x, y)} of its own, px. */
        boolean showsGlassAt(float x, float y);
    }

    /**
     * Whether a registered glass surface shown in {@code popup}'s window lies under the point
     * {@code (x, y)} of that window, leaving out {@code popup} and what is in it (its own
     * backdrop). Read when a popup is placed ({@code PopupGlassPolicy#standsOnGlass}).
     */
    public boolean holdsGlassAt(int x, int y, @NonNull View popup) {
        int[] at = new int[2];
        for (int i = 0; i < mRegistry.size(); i++) {
            View surface = mRegistry.entryAt(i).view;
            if (!surface.isShown() || surface.getRootView() != popup.getRootView()) continue;
            if (isWithin(surface, popup)) continue;
            surface.getLocationInWindow(at);
            if (x >= at[0] && x < at[0] + surface.getWidth()
                && y >= at[1] && y < at[1] + surface.getHeight()
                && (!(surface instanceof Shape) || ((Shape) surface).showsGlassAt(x - at[0], y - at[1]))) {
                return true;
            }
        }
        return false;
    }

    @NonNull private final int[] mAt = new int[2];

    /**
     * Whether glass that records what is beneath it stands over {@code view} now: a shown surface
     * granted Live or a Snapshot, whose rect on screen meets the view's, and whose recording draws
     * the view's place ({@link LiveCore#recordsBeneath}). A surface not laid out yet counts
     * wherever it records the view: it is opening, and its rect is not known until its layout.
     * Glass beneath the view (a pane's own slab) and glass elsewhere on screen do not count. Read
     * before every drawn frame while a Linux window stands on its own layer, which a recording
     * cannot draw (ADR 0058); no allocation.
     */
    public boolean recordsOver(@NonNull View view) {
        LiveCore core = mCore;
        // Not isShown: a Linux window on its layer keeps its view attached but INVISIBLE.
        if (core == null || !view.isAttachedToWindow()) return false;
        view.getLocationOnScreen(mWhere);
        int left = mWhere[0];
        int top = mWhere[1];
        int right = left + view.getWidth();
        int bottom = top + view.getHeight();
        for (int i = 0; i < mRegistry.size(); i++) {
            GlassKind kind = mRegistry.grantedAt(i);
            if (kind != GlassKind.LIVE && kind != GlassKind.SNAPSHOT) continue;
            View surface = mRegistry.entryAt(i).view;
            if (surface == view || !surface.isShown()) continue;
            if (surface.isLaidOut()) {
                surface.getLocationOnScreen(mAt);
                if (mAt[0] >= right || mAt[0] + surface.getWidth() <= left
                    || mAt[1] >= bottom || mAt[1] + surface.getHeight() <= top) {
                    continue;
                }
            }
            if (core.recordsBeneath(surface, view)) return true;
        }
        return false;
    }

    private static boolean isWithin(@NonNull View view, @NonNull View ancestor) {
        for (View at = view; at != null;
             at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            if (at == ancestor) return true;
        }
        return false;
    }

    /** How many surfaces are registered. */
    @androidx.annotation.VisibleForTesting
    public int size() {
        return mRegistry.size();
    }

    /**
     * Calls {@code onChange} when battery saver turns on or off, a policy input of Live; null
     * stops listening.
     */
    public void watchPowerSave(@NonNull Context context, @Nullable Runnable onChange) {
        if (mPowerSave != null) {
            try {
                context.unregisterReceiver(mPowerSave);
            } catch (IllegalArgumentException ignored) {
                // Never registered with this context, or already gone.
            }
            mPowerSave = null;
        }
        if (onChange == null) return;
        mPowerSave = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                onChange.run();
            }
        };
        context.registerReceiver(mPowerSave,
            new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED));
    }

    private void afterGrants() {
        if (!mRegistry.anyChanged()) return;
        mPolicyEvents++;
        if (mFrames != null) mFrames.requestFrame(FrameStep.GLASS_COMMIT);
    }

    /**
     * The frame table's last step: every surface whose kind moved puts up its new kind, back to
     * front; then the Live core records this frame's layers. A surface that registers or lets go
     * while it is re-dressed is taken in the same commit.
     */
    void commit() {
        lookForEntering();
        redressMoved(null);
        mRegistry.settled();
        // Surfaces that need a word every drawn frame, back to front: after the re-dress, so a
        // surface put up this frame is the one visited.
        for (int i = 0; i < mRegistry.size(); i++) {
            GlassEntry.Frame frame = mRegistry.entryAt(i).frame;
            if (frame != null) frame.onFrame();
        }
        LiveCore core = mCore;
        if (core != null) liveHeld(core.commitLive());
    }

    /**
     * Tells every surface whose kind moved its new kind, those that lost Live first and then back
     * to front, except {@code skip} (the
     * surface that has just registered and was told its kind by the registration). A surface that
     * registers or lets go while it is re-dressed is taken in the same pass.
     */
    private void redressMoved(@Nullable String skip) {
        int rounds = REDRESS_ROUNDS * (mRegistry.size() + 1);
        while (rounds-- > 0 && mRegistry.anyChanged()) {
            // A surface that lost Live goes first: it gives its picture back before one that
            // gained Live asks, so a full recorder has the room (a route change trades slots
            // between surfaces of one priority, and the recorder refuses an equal rank).
            int next = -1;
            for (int i = 0; i < mRegistry.size(); i++) {
                if (!mRegistry.changedAt(i)) continue;
                if (next < 0) next = i;
                if (mRegistry.grantedAt(i) != GlassKind.LIVE) {
                    next = i;
                    break;
                }
            }
            for (int i = Math.max(0, next); i < mRegistry.size(); i++) {
                if (!mRegistry.takeChanged(i)) continue;
                String element = mRegistry.entryAt(i).element;
                Redress redress = element.equals(skip) ? null : mRedress.get(element);
                GlassKind kind = mRegistry.grantedAt(i);
                if (redress != null) redress.onGranted(kind);
                // The redress may have changed the registry: start the walk again.
                break;
            }
        }
    }
}
