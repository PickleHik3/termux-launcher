package com.termux.app.chrome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.glass.GlassEntry;
import com.termux.app.glass.GlassHandle;
import com.termux.app.glass.GlassKind;
import com.termux.app.glass.GlassService;
import com.termux.app.window.WindowLayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

/**
 * Trmx's glass in the glass service (ADR 0029, ADR 0031 section 2, ADR 0040): every surface that
 * wears Trmx's glass (the control bar, its full-screen pill and reading card, the sheets) is an
 * entry of the registry for as long as its view is in the window, so it records what is beneath
 * it, windows and pages included, and blurs that.
 *
 * <ul>
 *   <li>The chrome (the control bar, the keyboard, the sheets) joins the glass service as its
 *   wearer ({@link GlassHandle}): the service names it and stands it in the layer its view stands
 *   in, at the Dock's priority, one place per view.</li>
 *   <li>Every window's glass is an entry too ({@link #paneElement}), at the tiles' or the
 *   Floats' priority (live pane residency): granted Live, it draws by the route the desktop
 *   set at rest, the stored frame at the same strength on the parity route (no recorder, no
 *   slot) or the recorder's layers on the effect route.</li>
 * </ul>
 *
 * <p>The service grants the kind from the Live blur switch and its policy. Granted Live, the glass
 * is the recorder's layers (ground, pages, local) under the Trmx material (the surface's own
 * Opacity and Blur, ADR 0040); granted anything else, the stored pre-blurred wallpaper frame, as
 * before. A policy event re-dresses the glass in place: the drawable a view was handed swaps what
 * it draws, so no owner has to dress again. The stored frame is re-dressed when the frame it
 * would sample lands or changes ({@link #refreshStored}), and redrawn when the wallpaper pans
 * ({@link #invalidateStored}), so the bar follows a Home page change as the dock did.</p>
 */
public final class TrmxGlassWear {

    /** Builds one view's glass for what it is granted. */
    public interface Builder {
        /**
         * The glass over {@code live}, the recorder's picture of what is beneath; null for the
         * stored frame.
         */
        @Nullable
        Drawable build(@Nullable LivePicture live);

        /**
         * The stored frame the glass would sample now, compared by identity to the one it was
         * built with ({@link #restores}); null when it samples none.
         */
        @Nullable
        Object frameNow();

        /**
         * Whether the frame {@link #frameNow} cannot answer yet is on its way (the cache is
         * blurring it): a glass holding a frame keeps it until that one lands
         * ({@link #keepsHeld}). False when nothing will come, so the glass is dressed with what
         * there is.
         */
        default boolean frameComing() {
            return false;
        }
    }

    /** The service, read when a glass is worn: null before the window has one. */
    public interface Service {
        @Nullable
        GlassService glass();
    }

    @NonNull private final Service mService;
    @NonNull private final HashMap<View, Worn> mWorn = new HashMap<>();


    @NonNull private final Runnable mScenePresence = this::refreshStored;

    public TrmxGlassWear(@NonNull Service service) {
        mService = service;
    }

    /** The registry element of pane {@code paneId}'s glass. */
    @NonNull
    public static String paneElement(long paneId) {
        return "terl-window-" + paneId;
    }

    /**
     * The kind a Trmx glass asks for: Live where the recorder can draw it (on the GPU, Android 12
     * and later, in the launcher's window), else nothing to ask for, and the stored frame stands.
     * The service grants Live or the stored frame from the Live blur switch and its policy.
     */
    @Nullable
    public static GlassKind wants(int sdkInt, boolean samples) {
        if (!samples) return null;
        return PanelBackdropPolicy.layered(sdkInt, true) ? GlassKind.LIVE : null;
    }

    /**
     * Whether a glass that wears the stored frame is dressed again: when the frame it would sample
     * now is not the one it holds (it landed after the glass was dressed, the wallpaper or the
     * radius changed, the cache let it go). A Live glass draws the recorder's layers, never this.
     */
    public static boolean restores(boolean live, @Nullable Object heldFrame, @Nullable Object frameNow) {
        return !live && heldFrame != frameNow;
    }

    /**
     * Whether a stored-frame glass keeps the frame it holds rather than being dressed with none: a
     * wallpaper change emptied the cache and the new frame is still being blurred ({@code coming}).
     * The glass shows the old wallpaper's blur for that moment, never the tint alone (the sheets
     * went see-through for seconds after every photo try, emulator 12-05), and swaps once the new
     * frame lands; the old one is let go at that swap. With nothing coming it is dressed bare, so
     * a frame that cannot be made never pins the old one.
     */
    public static boolean keepsHeld(boolean live, @Nullable Object heldFrame, @Nullable Object frameNow,
                                    boolean coming) {
        return !live && heldFrame != null && frameNow == null && coming;
    }

    /** Whether {@code w}, a stored-frame glass, is dressed again now: its frame moved, and not to a gap. */
    private static boolean redressStored(@NonNull Worn w) {
        Object now = w.builder.frameNow();
        if (!restores(w.live, w.heldFrame, now)) return false;
        return !keepsHeld(w.live, w.heldFrame, now, w.builder.frameComing());
    }

    /**
     * {@code anchor}'s glass: registered as {@code element} in the window layer it stands in
     * ({@code layer} while it stands in none) while it samples what
     * is beneath ({@code samples}), built by {@code builder} for the kind the service grants. Asked
     * again on every dress; the drawable handed back re-dresses itself on a policy event.
     */
    @NonNull
    public Drawable wear(@NonNull View anchor, @NonNull String element, @NonNull WindowLayer layer,
                         float blurRadiusPx, boolean samples, @NonNull Builder builder) {
        return wear(anchor, element, layer, GlassEntry.PRIORITY_DOCK, blurRadiusPx, samples, builder);
    }

    /**
     * {@link #wear(View, String, WindowLayer, float, boolean, Builder)} at the budget's
     * {@code priority} ({@code GlassEntry.PRIORITY_*}): a pane's glass is a tile's or a Float's.
     */
    @NonNull
    public Drawable wear(@NonNull View anchor, @NonNull String element, @NonNull WindowLayer layer,
                         int priority, float blurRadiusPx, boolean samples, @NonNull Builder builder) {
        return wear(anchor, element, layer, priority, blurRadiusPx, samples, true, builder);
    }

    /**
     * {@link #wear(View, String, WindowLayer, int, float, boolean, Builder)}; with {@code liveAllowed}
     * false the glass never asks for Live and wears the stored wallpaper frame, so nothing beneath
     * it shows through (a floored sheet, {@code Wearer.DRAWER}).
     */
    @NonNull
    public Drawable wear(@NonNull View anchor, @NonNull String element, @NonNull WindowLayer layer,
                         int priority, float blurRadiusPx, boolean samples, boolean liveAllowed,
                         @NonNull Builder builder) {
        Worn worn = worn(anchor, element, null);
        worn.layer = layer;
        worn.priority = priority;
        return dressNew(worn, blurRadiusPx, samples, liveAllowed, builder);
    }

    /**
     * {@code anchor}'s glass as {@code wearer}'s: it joins the glass service as that wearer, which
     * names it and places it in the layer it stands in and the budget its wearer has
     * ({@link GlassService#join(View, com.termux.app.look.Wearer)}); otherwise as
     * {@link #wear(View, String, WindowLayer, int, float, boolean, boolean, Builder)}. The chrome's
     * door: the Dock, the keyboard and the sheets.
     */
    @NonNull
    public Drawable wear(@NonNull View anchor, @NonNull com.termux.app.look.Wearer wearer,
                         float blurRadiusPx, boolean samples, boolean liveAllowed,
                         @NonNull Builder builder) {
        Worn worn = worn(anchor, null, wearer);
        // Where it stands while the view is in no layer host: the sheets' layer for theirs, else
        // the chrome's, as the chrome named it.
        worn.layer = wearer.surface == com.termux.app.look.TrmxSurface.SHEETS
            ? WindowLayer.SHEETS : WindowLayer.CHROME;
        worn.priority = GlassEntry.PRIORITY_DOCK;
        return dressNew(worn, blurRadiusPx, samples, liveAllowed, builder);
    }

    /** {@code anchor}'s worn glass under that name or wearer; another one it wore is let go. */
    @NonNull
    private Worn worn(@NonNull View anchor, @Nullable String element,
                      @Nullable com.termux.app.look.Wearer wearer) {
        // A glass standing on the scene's frame is dressed again as the scene comes and goes.
        com.termux.app.chrome.scene.LiveSceneFrame.setPresenceListener(mScenePresence);
        Worn worn = mWorn.get(anchor);
        // The same name, or a wearer of the same surface that stands where it stood (the keyboard
        // turning Floating), is the same glass worn another way: it keeps its place and its Live
        // picture, as it kept its surface's name, and never pops to the stored frame and back. A
        // sheet worn as the floored drawer stands on the stored frame instead: it joins again, so
        // it never keeps a Live slot it no longer draws.
        boolean same = worn != null && java.util.Objects.equals(worn.element, element)
            && (worn.wearer == null) == (wearer == null)
            && (wearer == null || (worn.wearer.surface == wearer.surface
                && worn.wearer.standsOnFrame() == wearer.standsOnFrame()));
        if (worn != null && !same) {
            release(anchor);
            worn = null;
        }
        if (worn == null) {
            worn = new Worn(anchor, element, wearer);
            mWorn.put(anchor, worn);
        }
        worn.wearer = wearer;
        return worn;
    }

    @NonNull
    private Drawable dressNew(@NonNull Worn worn, float blurRadiusPx, boolean samples,
                              boolean liveAllowed, @NonNull Builder builder) {
        worn.blurRadiusPx = Math.max(0f, blurRadiusPx);
        worn.samples = samples;
        worn.liveAllowed = liveAllowed;
        worn.builder = builder;
        worn.glass = new SwappingGlass();
        dress(worn);
        return worn.glass;
    }

    /**
     * What a glass's {@link Builder#frameNow} answers while no stored frame can ever be made (the
     * wallpaper's picture refused): a covered glass is dressed again when that turns, either way.
     */
    public static final Object NO_STILL = new Object();

    /** Dresses every stored-frame glass again whose frame moved ({@link #restores}). */
    public void refreshStored() {
        if (mWorn.isEmpty()) return;
        List<Worn> worn = new ArrayList<>(mWorn.values());
        for (int i = 0; i < worn.size(); i++) {
            Worn w = worn.get(i);
            // A glass refused a Live picture asks again on the same passes: the recorder may have
            // room now (another surface let its picture go), which no grant change reports.
            if (w.refused || redressStored(w)) dress(w);
        }
    }

    /** The wallpaper panned: every stored-frame glass samples it where it is drawn now. */
    public void invalidateStored() {
        for (Worn w : mWorn.values()) {
            if (!w.live && w.heldFrame != null) w.anchor.invalidate();
        }
    }

    /** Whether any Trmx glass holds {@code frame}: the cache must not recycle it under it. */
    public boolean holds(@Nullable Object frame) {
        if (frame == null) return false;
        for (Worn w : mWorn.values()) if (w.heldFrame == frame) return true;
        return false;
    }

    /**
     * The blur cache was cleared (a new wallpaper, a trim): every stored-frame glass keeps the
     * frame it draws while the cache blurs its replacement ({@link #keepsHeld}), and is dressed
     * with that one by {@link #refreshStored} as it lands; the old frame is let go at that swap.
     * When no replacement is coming, it is dressed now with what the cache has (nothing), so the
     * drawable lets the frame go. Either way {@link #holds} answers for the frame while the
     * drawable draws it: the bookkeeping follows what the drawable holds (review P2). Called after
     * the clear, posted.
     */
    public void onCacheCleared() {
        if (mWorn.isEmpty()) return;
        List<Worn> worn = new ArrayList<>(mWorn.values());
        for (int i = 0; i < worn.size(); i++) {
            Worn w = worn.get(i);
            if (!w.live && w.heldFrame != null && mWorn.get(w.anchor) == w && redressStored(w)) dress(w);
        }
    }

    /** Lets {@code anchor}'s Trmx glass go, if it wears one: its entry, its picture and its frame. */
    public void letGo(@NonNull View anchor) {
        release(anchor);
    }

    /** Lets every Trmx glass go: its entry, its picture and the frame it held. */
    public void releaseAll() {
        for (View anchor : new ArrayList<>(mWorn.keySet())) release(anchor);
    }

    /** The elements worn now; for tests. */
    @VisibleForTesting
    @NonNull
    List<String> elements() {
        List<String> out = new ArrayList<>();
        for (Worn w : mWorn.values()) out.add(w.name());
        return out;
    }

    /** Registers (or lets go of) the entry for what the glass samples now, then builds it. */
    private void dress(@NonNull Worn worn) {
        // The layer the view actually stands in, not one inferred from its look (review P2: a hint
        // wears the sheets' look but stands in the chrome layer); the one given only stands in
        // while the view is in no layer host.
        WindowLayer actual = com.termux.app.window.WindowLayers.layerOf(worn.anchor);
        if (actual != null) worn.layer = actual;
        GlassService glass = mService.glass();
        GlassKind wants = worn.liveAllowed ? wants(Build.VERSION.SDK_INT, worn.samples) : null;
        LivePicture live = null;
        if (glass != null && wants != null && worn.anchor.isAttachedToWindow()) {
            Worn w = worn;
            GlassHandle place = worn.place(glass);
            place.want(wants, kind -> onGranted(w));
            // A twin (another view holds the element) is refused: it wears the stored frame.
            GlassKind granted = place.granted();
            // Asked whatever the grant: granted Live it attaches; granted anything else it lets
            // go of a recording kept from a Live grant now lost, so the slot goes to the next
            // surface (review P1: a stale recording kept a newly granted surface off Live).
            if (granted != null) {
                live = place.livePicture(worn.blurRadiusPx, LivePicture.class);
            }
            // Granted Live but refused a picture (the recorder full): asked again when room frees.
            // The parity route draws the stored frame by design, which is no refusal.
            worn.refused = granted == GlassKind.LIVE && live == null
                && place.route() != com.termux.app.glass.GlassRoute.PARITY;
            if (granted != null) cover(place, worn);
            routeChrome(place, worn);
        } else if (glass != null) {
            GlassHandle place = worn.place(glass);
            if (worn.samples && worn.anchor.isAttachedToWindow()) {
                // No Live to ask for: the stored frame stands. It is still the wallpaper drawn, so
                // the element is a Wallpaper surface in its layer, as the slabs are (ADR 0029).
                Worn w = worn;
                place.want(GlassKind.WALLPAPER, kind -> onGranted(w));
            } else {
                // Nothing sampled (an opaque glass) or no view in the window: no entry.
                place.want(null, null);
            }
            worn.covered.setEmpty();
            worn.refused = false;
            place.routing(null);
        }
        boolean wasLive = worn.live;
        Object wasHeld = worn.heldFrame;
        worn.live = live != null;
        worn.heldFrame = live != null ? null : worn.builder.frameNow();
        Drawable built = worn.builder.build(live);
        SwappingGlass target = worn.glass;
        if (target != null) target.show(built);
        // A stored frame swapped: the view draws its background again once, whatever wraps it.
        if (!worn.live && wasHeld != worn.heldFrame) worn.anchor.invalidate();
        // A recording let go frees a slot: a glass refused one asks again.
        if (wasLive && !worn.live) retryRefused(worn);
    }

    /** Every glass granted Live but refused a picture asks for it again (a slot freed), but {@code except}. */
    private void retryRefused(@Nullable Worn except) {
        if (mWorn.isEmpty()) return;
        List<Worn> worn = new ArrayList<>(mWorn.values());
        for (int i = 0; i < worn.size(); i++) {
            Worn w = worn.get(i);
            if (w != except && w.refused && mWorn.get(w.anchor) == w) dress(w);
        }
    }

    /**
     * A sheet at rest covers what it hides (ADR 0029 section 4, {@code GlassCover}): the service
     * takes the Live slots of the surfaces wholly under it, so the sheet and what rides on it are
     * Live first, as v1's drawer card does. Its rest rectangle is its laid-out place in the window,
     * the translations of its opening and closing left out; told once per change, never per frame.
     * The cover goes with the sheet's entry ({@link GlassService#unregister} uncovers).
     */
    private void cover(@NonNull GlassHandle place, @NonNull Worn worn) {
        if (!covers(worn.layer)) return;
        restRectInWindow(worn.anchor, mCoverRect);
        if (mCoverRect.isEmpty() || mCoverRect.equals(worn.covered)) return;
        worn.covered.set(mCoverRect);
        place.cover(mCoverRect);
    }

    /**
     * The bar's or a sheet's glass counts its effect layer in the Live area budget (review P3-2):
     * the effect route, on screen, the surface and its blur margin each side, and its bend pass
     * ({@link LiveBackdrop#bendAreaPx}). The Dock, the keyboard and the bars take it only while
     * something other than a still ground is beneath them ({@link com.termux.app.glass.GlassRoutePolicy});
     * a sheet, over whatever the page holds, always. A window's glass is routed by the tiling
     * desktop, which knows its ring, not here.
     */
    private void routeChrome(@NonNull GlassHandle place, @NonNull Worn worn) {
        if (worn.priority != GlassEntry.PRIORITY_DOCK) return;
        int margin = Math.round(worn.blurRadiusPx);
        long area = LiveBackdrop.effectAreaPx(worn.anchor.getWidth(), worn.anchor.getHeight(), margin)
            + LiveBackdrop.bendAreaPx(worn.anchor.getWidth(), worn.anchor.getHeight());
        com.termux.app.glass.GlassRegistry.Routing routing = covers(worn.layer)
            ? new com.termux.app.glass.GlassRegistry.Routing(com.termux.app.glass.GlassRoute.EFFECT, area, true)
            : com.termux.app.glass.GlassRegistry.Routing.followingBeneath(
                com.termux.app.glass.GlassRoute.EFFECT, area, true,
                com.termux.app.glass.GlassRegistry.Routing.NO_GROUP, margin);
        place.routing(routing);
    }

    /** The bar's and sheets' routings told the service; for tests. */
    @VisibleForTesting
    @NonNull
    java.util.Map<String, com.termux.app.glass.GlassRegistry.Routing> chromeRoutes() {
        java.util.Map<String, com.termux.app.glass.GlassRegistry.Routing> out = new HashMap<>();
        for (Worn w : mWorn.values()) {
            com.termux.app.glass.GlassRegistry.Routing routing = w.place == null ? null : w.place.routing();
            if (routing != null) out.put(w.name(), routing);
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    /** Whether a Trmx glass in {@code layer} covers what is beneath it at rest: the sheets do. */
    public static boolean covers(@NonNull WindowLayer layer) {
        return layer == WindowLayer.SHEETS;
    }

    /**
     * {@code view}'s laid-out rectangle in its window: its parents' layout offsets less their
     * scroll, without any translation, so a sheet sliding open is covered where it comes to rest.
     */
    static void restRectInWindow(@NonNull View view, @NonNull Rect out) {
        int left = 0;
        int top = 0;
        View at = view;
        while (true) {
            left += at.getLeft();
            top += at.getTop();
            if (!(at.getParent() instanceof View)) break;
            View parent = (View) at.getParent();
            left -= parent.getScrollX();
            top -= parent.getScrollY();
            at = parent;
        }
        out.set(left, top, left + view.getWidth(), top + view.getHeight());
    }

    @NonNull private final Rect mCoverRect = new Rect();

    /** A policy event moved the kind: the glass is dressed again as what it is granted now. */
    private void onGranted(@NonNull Worn worn) {
        if (mWorn.get(worn.anchor) != worn) return;
        dress(worn);
    }

    private void release(@NonNull View anchor) {
        Worn worn = mWorn.remove(anchor);
        if (worn == null) return;
        if (mWorn.isEmpty()) {
            com.termux.app.chrome.scene.LiveSceneFrame.clearPresenceListener(mScenePresence);
        }
        anchor.removeOnAttachStateChangeListener(worn);
        anchor.removeOnLayoutChangeListener(worn);
        // Letting the entry go uncovers what the sheet covered (GlassService#unregister).
        if (worn.place != null) worn.place.release();
        worn.place = null;
        worn.heldFrame = null;
        worn.covered.setEmpty();
        // Its picture went with its entry: a glass refused one may take the slot.
        if (worn.live) retryRefused(null);
    }

    /** One view's Trmx glass: its entry, how it was dressed, and the drawable it was handed. */
    private final class Worn implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener {
        @NonNull final View anchor;
        /** The name its caller gave it (a window's), or null for a wearer's, which the service names. */
        @Nullable final String element;
        /** Whose glass it is now; another of the same surface keeps the place it joined with. */
        @Nullable com.termux.app.look.Wearer wearer;
        /** Its place in the glass service, and the service it is in; null until first dressed in one. */
        @Nullable GlassHandle place;
        @Nullable GlassService placeService;
        @NonNull WindowLayer layer = WindowLayer.SHEETS;
        int priority = GlassEntry.PRIORITY_DOCK;
        float blurRadiusPx;
        boolean samples;
        /** Whether it may ask for Live; false wears the stored frame only. */
        boolean liveAllowed = true;
        @NonNull Builder builder = NO_BUILDER;
        @Nullable SwappingGlass glass;
        /** Whether it draws the recorder's Live picture now. */
        boolean live;
        /** The stored frame it was built with; null for none (or while Live). */
        @Nullable Object heldFrame;
        /** Granted Live but refused a picture by the recorder (full): asked again when one frees. */
        boolean refused;
        /** The rest rectangle the service was told it covers; empty for none. */
        @NonNull final Rect covered = new Rect();

        Worn(@NonNull View anchor, @Nullable String element,
             @Nullable com.termux.app.look.Wearer wearer) {
            this.wearer = wearer;
            this.anchor = anchor;
            this.element = element;
            anchor.addOnAttachStateChangeListener(this);
            anchor.addOnLayoutChangeListener(this);
        }

        /**
         * Its place in {@code glass}: joined as its wearer, or under its caller's name, at the
         * layer and budget place it stands at now. A new service (the window's own was replaced)
         * takes a new place and lets the old one go.
         */
        @NonNull
        GlassHandle place(@NonNull GlassService glass) {
            if (place != null && placeService != glass) {
                place.release();
                place = null;
            }
            if (place == null) {
                place = wearer != null ? glass.join(anchor, wearer.seat())
                    : glass.named(element, anchor, layer, priority);
                placeService = glass;
            }
            place.place(layer, priority);
            return place;
        }

        /** Its caller's name for it, else its wearer's; for tests. */
        @NonNull
        String name() {
            return element != null ? element : wearer.name();
        }

        /** The bar or a sheet took its size: its effect area is told again (a sheet has none when dressed). */
        @Override public void onLayoutChange(View v, int left, int top, int right, int bottom, int oldLeft,
                                             int oldTop, int oldRight, int oldBottom) {
            if (right - left == oldRight - oldLeft && bottom - top == oldBottom - oldTop) return;
            if (mWorn.get(anchor) == this && place != null && place.granted() != null) {
                routeChrome(place, this);
            }
        }

        /** Dressed before it was in the window: it registers now. */
        @Override public void onViewAttachedToWindow(@NonNull View v) {
            if (mWorn.get(anchor) == this && glass != null) dress(this);
        }

        /** A sheet that closed leaves the window: its entry and picture go, so it holds no pixels. */
        @Override public void onViewDetachedFromWindow(@NonNull View v) {
            release(anchor);
        }
    }

    private static final Builder NO_BUILDER = new Builder() {
        @Nullable @Override public Drawable build(@Nullable LivePicture live) { return null; }
        @Nullable @Override public Object frameNow() { return null; }
    };

    /**
     * The glass over the recorder's Live picture: the picture, frosted as a stored frame is
     * ({@link GlassFilters#frost(int)}), then the Trmx material (tint, grain), cut to the rounded
     * outline. With {@code refract} (every Trmx glass since 2026-12-13, which wears the dock's
     * glass, ADR 0033; each surface keeps its program across dresses, {@link KeptPrograms}) the
     * picture is drawn through the physical glass program as the dock's backdrop is
     * ({@link GlassRefraction}, the rim and the bent edge from the shader) and the material lays
     * no rim of its own: one rim. Without it, or where the program cannot run, the picture is
     * plain and the material draws the rim, as v1's panels wear their Live picture. A spec that
     * draws the ground ({@link GlassStack.Spec#drawsGround}) lays the colour of a Linux window's
     * keyboard over the picture ({@link BelowOverPicture}); the rest of the ground is in it.
     */
    @NonNull
    public static Drawable overLive(@NonNull GlassSurfaceFactory glass, @NonNull GlassStack.Spec spec,
                                    float density, @NonNull LivePicture live, boolean refract) {
        Drawable picture = live.drawable();
        picture.setColorFilter(GlassFilters.frost(Math.round(spec.tintAlpha * 100f)));
        Drawable shown = new ContentBoxPicture(picture, live.surface());
        // The surface's own program, kept across its dresses (KeptPrograms): never compiled anew
        // as a policy event dresses every glass again.
        GlassRefraction.Program program = refract
            ? PROGRAMS.programFor(live.surface(), density, () -> refraction(density)) : null;
        if (program != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shown = new RefractedPicture(shown, program, spec.look, density, spec.cornerRadiusPx,
                spec.seams);
        }
        Drawable material = GlassStack.build(glass, liveMaterialSpec(spec, program != null),
            density, null);
        LayerDrawable layers;
        if (spec.drawsGround()) {
            GroundUnderGlass below = GroundUnderGlass.belowOnly("live");
            GroundUnderGlass.bind(below, live.surface());
            layers = new BelowOverPicture(shown, below, material);
        } else {
            layers = new LayerDrawable(new Drawable[] {shown, material});
        }
        return new OutlinedGlass(layers, spec.cornerRadiusPx);
    }

    /**
     * A Live glass with the colour of a Linux window's keyboard between its picture and its
     * material, as {@link GlassStack#build} lays it over a stored frame; the picture is not drawn
     * where that colour covers it whole ({@link GroundUnderGlass#hidesFrame}).
     */
    static final class BelowOverPicture extends LayerDrawable {
        @NonNull private final GroundUnderGlass mBelow;
        @NonNull private final Drawable mMaterial;

        BelowOverPicture(@NonNull Drawable picture, @NonNull GroundUnderGlass below,
                         @NonNull Drawable material) {
            super(new Drawable[] {picture, below, material});
            mBelow = below;
            mMaterial = material;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (!mBelow.hidesFrame()) {
                super.draw(canvas);
                return;
            }
            mBelow.draw(canvas);
            mMaterial.draw(canvas);
        }
    }

    /**
     * The material over a Live picture: {@code spec} with no outline of its own (the stack is cut
     * once, round both), and no rim where the picture is drawn through the program, whose rim is
     * the surface's one (ADR 0033: the rim is drawn once, by the shader).
     */
    @NonNull
    static GlassStack.Spec liveMaterialSpec(@NonNull GlassStack.Spec spec, boolean programRim) {
        GlassStack.Spec material = spec.withOwnOutline(false);
        return programRim ? material.withRim(false) : material;
    }

    /** Each Live surface's bend program ({@link #overLive}). */
    private static final KeptPrograms<GlassRefraction.Program> PROGRAMS = new KeptPrograms<>();

    /** A refraction program for a Live picture, or null where none can run (below Android 13). */
    @Nullable
    static GlassRefraction.Program refraction(float density) {
        if (!GlassRefraction.available() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return null;
        }
        try {
            // At the pass's scale: the look's dp become the smaller node's px.
            // The node's own pixels are the content: the picture, which takes the glass's colour
            // as the dock's does.
            return GlassRefraction.Program.overContent(density / REFRACTION_SCALE);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * How much smaller than the surface the refraction pass runs: half on each side. The picture
     * under it is held at a quarter, or at this same half where the glass does not blur
     * ({@link LivePicture#scaleFor}), so nothing of the picture is lost.
     * The pass's offscreen layer, a quarter of the surface's pixels, is counted with the surface's
     * effect layer in the residency's area budget ({@link LiveBackdrop#bendAreaPx}); a full-size
     * pass would be four times that.
     */
    static final int REFRACTION_SCALE = 2;

    /** The refraction pass's offscreen layer for a surface {@code width} by {@code height} px, in bytes. */
    static long refractionBytes(int width, int height) {
        long w = (Math.max(0, width) + REFRACTION_SCALE - 1) / REFRACTION_SCALE;
        long h = (Math.max(0, height) + REFRACTION_SCALE - 1) / REFRACTION_SCALE;
        return w * h * 4L;
    }

    /**
     * A Live picture drawn through the physical glass program: the picture is recorded into a node of its own, at
     * {@link #REFRACTION_SCALE}, whose effect is the program's runtime shader over it, so the rim,
     * the bent edge and the light on it are the shader's; the node is drawn scaled back up. The
     * node is recorded again on each draw (it holds the picture's blur node by reference, a
     * handful of operations); the effect is built again only when the bounds or the
     * glass's top move (each frame of a Dock changing height), since an effect copies the program's
     * uniforms as they are. A software canvas draws the picture plain.
     */
    @androidx.annotation.RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    static final class RefractedPicture extends Drawable implements Drawable.Callback,
            ScreenCurve.Curved, GlassTop.Topped, GlassEdge.Edged, GlassCorner.Rounded {
        @NonNull private final Drawable mPicture;
        @NonNull private final GlassRefraction.Program mProgram;
        @NonNull private final android.graphics.RenderNode mNode =
            new android.graphics.RenderNode("trmx-glass-bend");
        private final float mDensity;
        private float mRadiusPx;
        private final int mSeams;
        private float mReachPx;
        @NonNull private final GlassRefraction.Look mLook;
        @NonNull private final float[] mRim = new float[4];
        private int mNodeWidth;
        private int mNodeHeight;

        /** {@code program} made at the pass's density ({@link #refraction}), the surface's divided. */
        RefractedPicture(@NonNull Drawable picture, @NonNull GlassRefraction.Program program,
                         @NonNull GlassRefraction.Look look, float density, float radiusPx,
                         int seams) {
            mPicture = picture;
            mProgram = program;
            mDensity = density / REFRACTION_SCALE;
            mSeams = seams;
            mLook = look;
            setRadius(radiusPx / REFRACTION_SCALE);
            program.setLook(look);
            picture.setCallback(this);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            mPicture.setBounds(bounds);
            mNodeWidth = (bounds.width() + REFRACTION_SCALE - 1) / REFRACTION_SCALE;
            mNodeHeight = (bounds.height() + REFRACTION_SCALE - 1) / REFRACTION_SCALE;
            mNode.setPosition(0, 0, mNodeWidth, mNodeHeight);
            makeEffect();
        }

        private float mCurveBend;
        @NonNull private final float[] mCurveRect = new float[4];

        @Override
        public void setScreenCurve(float bend, float left, float top, float right, float bottom) {
            float[] r = mCurveRect;
            if (bend == mCurveBend && (bend == 0f
                || (r[0] == left && r[1] == top && r[2] == right && r[3] == bottom))) return;
            mCurveBend = bend;
            r[0] = left;
            r[1] = top;
            r[2] = right;
            r[3] = bottom;
            makeEffect();
            invalidateSelf();
        }

        /** The rim's top edge below the bounds' own, surface px ({@link GlassTop}). */
        private int mTopPx;

        @Override
        public void setGlassTopPx(int topPx) {
            if (mTopPx == topPx) return;
            mTopPx = topPx;
            makeEffect();
            invalidateSelf();
        }

        private void setRadius(float radiusPx) {
            mRadiusPx = radiusPx;
            mReachPx = GlassRefraction.seamReachPx(mLook, mDensity, radiusPx);
        }

        @Override
        public void setCornerRadiusPx(float radiusPx) {
            if (mRadiusPx == radiusPx / REFRACTION_SCALE) return;
            setRadius(radiusPx / REFRACTION_SCALE);
            makeEffect();
            invalidateSelf();
        }

        private float mEdgeOut = GlassEdge.AS_DRESSED;

        @Override
        public void setEdgeOut(float share) {
            if (mEdgeOut == share) return;
            mEdgeOut = share;
            makeEffect();
            invalidateSelf();
        }

        /** The effect copies its uniforms: made again as the bounds, the top, the edge, the corner or the curve moves. */
        private void makeEffect() {
            if (mNodeWidth <= 0 || mNodeHeight <= 0) return;
            GlassRefraction.rimRect(mRim, 0f, mTopPx / (float) REFRACTION_SCALE, mNodeWidth, mNodeHeight, mReachPx, mSeams,
                mEdgeOut);
            // The program is the surface's, shared with whatever picture replaced this one
            // (KeptPrograms): every uniform the effect copies is this picture's own.
            mProgram.setLook(mLook);
            mProgram.setRect(mRim[0], mRim[1], mRim[2], mRim[3],
                GlassRefraction.rectRadiusPx(mRim[0], mRim[1], mRim[2], mRim[3], mRadiusPx));
            // A curved picture reads past the node at the corners, which holds nothing there: the
            // samples are held to its edge.
            if (mCurveBend > 0f) mProgram.setFrameSize(mNodeWidth, mNodeHeight);
            else mProgram.setFrameUnbounded();
            float s = REFRACTION_SCALE;
            mProgram.setCurve(mCurveBend, mCurveRect[0] / s, mCurveRect[1] / s, mCurveRect[2] / s,
                mCurveRect[3] / s);
            mNode.setRenderEffect(mProgram.effect());
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            if (!(canvas instanceof android.graphics.RecordingCanvas) || bounds.isEmpty()
                    || mNodeWidth <= 0 || mNodeHeight <= 0) {
                mPicture.draw(canvas);
                return;
            }
            android.graphics.RecordingCanvas node = mNode.beginRecording(mNodeWidth, mNodeHeight);
            try {
                node.scale(1f / REFRACTION_SCALE, 1f / REFRACTION_SCALE);
                node.translate(-bounds.left, -bounds.top);
                mPicture.draw(node);
            } finally {
                mNode.endRecording();
            }
            int save = canvas.save();
            canvas.translate(bounds.left, bounds.top);
            canvas.scale(REFRACTION_SCALE, REFRACTION_SCALE);
            ((android.graphics.RecordingCanvas) canvas).drawRenderNode(mNode);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { mPicture.setAlpha(alpha); }

        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {
            mPicture.setColorFilter(colorFilter);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Override public void invalidateDrawable(@NonNull Drawable who) { invalidateSelf(); }

        @Override public void scheduleDrawable(@NonNull Drawable who, @NonNull Runnable what, long when) {
            scheduleSelf(what, when);
        }

        @Override public void unscheduleDrawable(@NonNull Drawable who, @NonNull Runnable what) {
            unscheduleSelf(what);
        }
    }

    /**
     * The Live picture drawn as a view's background: the picture expects its holder to have moved
     * the canvas to the content box (an ImageView does), which a background is not, so it is moved
     * there first.
     */
    static final class ContentBoxPicture extends DrawableWrapper {
        @NonNull private final View mSurface;

        ContentBoxPicture(@NonNull Drawable picture, @NonNull View surface) {
            super(picture);
            mSurface = surface;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            int left = mSurface.getPaddingLeft();
            int top = mSurface.getPaddingTop();
            if (left == 0 && top == 0) {
                super.draw(canvas);
                return;
            }
            int save = canvas.save();
            canvas.translate(left, top);
            super.draw(canvas);
            canvas.restoreToCount(save);
        }
    }

    /**
     * The drawable a view is handed: it draws whatever its glass was last dressed as, so a policy
     * event or a landed frame swaps the picture without the owner dressing again.
     */
    public static final class SwappingGlass extends DrawableWrapper
            implements UnderLight.Lit, GlassCorner.Rounded, ScreenCurve.Curved, GlassTop.Topped,
            GlassEdge.Edged, GlassFoot.Footed {
        /** The light beneath ({@link UnderLight}), handed to every glass this one shows. */
        private int mUnderColour;
        private float mUnderStrength;
        /** Whether the glass shown draws the light, as last answered; the owner hears when a swap changes it. */
        private boolean mLights;
        @Nullable private Runnable mOnLightsChanged;

        public SwappingGlass() {
            super(null);
        }

        public void show(@Nullable Drawable glass) {
            Rect bounds = getBounds();
            UnderLight.watch(getDrawable(), null);
            setDrawable(glass);
            boolean lights = false;
            if (glass != null) {
                glass.setBounds(bounds);
                if (mCornerPx >= 0f) GlassCorner.apply(glass, mCornerPx);
                if (mCurveBend > 0f) ScreenCurve.apply(glass, mCurveBend, mCurveRect);
                if (mTopPx != 0) GlassTop.apply(glass, mTopPx);
                if (mEdgeOut != GlassEdge.AS_DRESSED) GlassEdge.apply(glass, mEdgeOut);
                lights = UnderLight.apply(glass, mUnderColour, mUnderStrength);
                if (mOnLightsChanged != null) UnderLight.watch(glass, mGlassChanged);
            }
            invalidateSelf();
            if (lights == mLights) return;
            mLights = lights;
            Runnable listener = mOnLightsChanged;
            if (listener != null) listener.run();
        }

        @Override
        public boolean setUnderLight(int colour, float strength) {
            mUnderColour = colour;
            mUnderStrength = strength;
            mLights = UnderLight.apply(getDrawable(), colour, strength);
            return mLights;
        }

        @Override
        public void setOnLightsChanged(@Nullable Runnable listener) {
            mOnLightsChanged = listener;
            UnderLight.watch(getDrawable(), listener == null ? null : mGlassChanged);
        }

        /** The glass shown tells it can now (or no longer) show the light: ask again, tell the owner. */
        private final Runnable mGlassChanged = () -> {
            mLights = UnderLight.apply(getDrawable(), mUnderColour, mUnderStrength);
            Runnable listener = mOnLightsChanged;
            if (listener != null) listener.run();
        };

        /** The screen effect's curve as last set, kept across a swap of the picture. */
        private float mCurveBend;
        @NonNull private final float[] mCurveRect = new float[4];

        @Override
        public void setScreenCurve(float bend, float left, float top, float right, float bottom) {
            mCurveBend = bend;
            mCurveRect[0] = left;
            mCurveRect[1] = top;
            mCurveRect[2] = right;
            mCurveRect[3] = bottom;
            ScreenCurve.apply(getDrawable(), bend, mCurveRect);
        }

        /** The rim's top as last set, kept across a swap of the picture. */
        private int mTopPx;

        @Override
        public void setGlassTopPx(int topPx) {
            if (mTopPx == topPx) return;
            mTopPx = topPx;
            GlassTop.apply(getDrawable(), topPx);
        }

        /** Where the edge stands as last set, kept across a swap of the picture. */
        private float mEdgeOut = GlassEdge.AS_DRESSED;

        @Override
        public void setEdgeOut(float share) {
            if (mEdgeOut == share) return;
            mEdgeOut = share;
            GlassEdge.apply(getDrawable(), share);
        }

        /** The outline's corner as last set, kept across a swap of the picture; -1 until set. */
        private float mCornerPx = -1f;

        @Override
        public void setCornerRadiusPx(float radiusPx) {
            mCornerPx = radiusPx;
            GlassCorner.apply(getDrawable(), radiusPx);
        }

        /** The equipment this surface is dressed as while a screen effect is on, over its glass. */
        @Nullable private RetroCaseSkin mCase;
        private float mCaseCornerPx;
        @NonNull private RetroCaseSkin.Slab mCaseSlab = RetroCaseSkin.Slab.BARS;
        private boolean mCaseFootGives;
        private int mFootPx;
        private float mFootCovered;

        /**
         * Wears {@code skin}'s plastic over the glass, as far as it has come in, in a corner of {@code radiusPx} and
         * as see-through as {@code slab} is. {@code footGives}: where a see-through keyboard covers the
         * foot ({@link GlassFoot}), its bed is the plastic there and this gives way to it.
         */
        void setCase(@NonNull RetroCaseSkin skin, float radiusPx, @NonNull RetroCaseSkin.Slab slab, boolean footGives) {
            mCase = skin;
            mCaseCornerPx = radiusPx;
            mCaseSlab = slab;
            mCaseFootGives = footGives;
        }

        @Override
        public void setGlassFoot(int footPx, float covered) {
            if (footPx == mFootPx && covered == mFootCovered) return;
            mFootPx = footPx;
            mFootCovered = covered;
            if (mCase != null && mCaseFootGives) invalidateSelf();
        }

        /** The plastic, but for its foot, of which only {@code foot} is left. */
        private void drawCaseOnFoot(@NonNull Canvas canvas, @NonNull RetroCaseSkin skin, float radiusPx, float solid,
                                    float foot) {
            Rect b = getBounds();
            int from = b.bottom - mFootPx;
            int save = canvas.save();
            canvas.clipRect(b.left, b.top, b.right, from);
            skin.drawSlab(canvas, mCaseSlab, b, radiusPx, mTopPx, solid);
            canvas.restoreToCount(save);
            if (foot <= 0f) return;
            save = canvas.save();
            canvas.clipRect(b.left, from, b.right, b.bottom);
            skin.drawSlab(canvas, mCaseSlab, b, radiusPx, mTopPx, foot);
            canvas.restoreToCount(save);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            RetroCaseSkin skin = mCase;
            float foot = mCaseFootGives && mFootPx > 0 ? 1f - mFootCovered : 1f;
            // A slab held solid for its print keeps its glass drawn: Android empties a picture nothing draws, and
            // the next style would come up with none.
            boolean through = skin == null || !skin.hides() || skin.asked(mCaseSlab) < 100 || foot < 1f;
            float solid = skin == null ? 1f : skin.solid(mCaseSlab);
            if (getDrawable() != null && through) {
                GlassWash.apply(getDrawable(), skin == null || solid >= 1f ? 1f : 1f - skin.share());
                super.draw(canvas);
            }
            if (skin == null) return;
            float corner = mCornerPx >= 0f ? mCornerPx : mCaseCornerPx;
            if (foot < 1f) drawCaseOnFoot(canvas, skin, corner, solid, foot);
            else skin.drawSlab(canvas, mCaseSlab, getBounds(), corner, mTopPx, solid);
        }

        @Override
        public int getOpacity() {
            return getDrawable() == null ? PixelFormat.TRANSPARENT : PixelFormat.TRANSLUCENT;
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            if (getDrawable() != null) super.setColorFilter(colorFilter);
        }
    }
}
