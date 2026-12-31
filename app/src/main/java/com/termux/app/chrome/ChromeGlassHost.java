package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.look.TrmxGlass;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxSurface;
import com.termux.app.look.Wearer;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.HashMap;

/**
 * Trmx's chrome glass: what every sheet, bar, keyboard sheet, palette card and edit surface wears,
 * built over what the glass service grants ({@link TrmxGlassWear}). It decides where a glass
 * stands (a hole in a Workspace's tint or not), which window layer it joins, whether it samples
 * and may go Live, and what it stands on when it may not (the stored frame, the scene's frame or
 * its fill alone). Everything it needs from the activity comes through
 * {@link ChromeRenderer.Surfaces}.
 *
 * <p>Moved out of {@code TermuxActivity} as it was (candidate 7 of the glass architecture review,
 * 2026-12-18); each glass asks its {@link com.termux.app.look.Wearer} what it wears (ADR 0063).</p>
 */
public final class ChromeGlassHost {

    /** Held by a floored glass in place of a stored frame while the scene's published frame stands. */
    private static final Object SCENE_FRAME_STANDS = new Object();

    @NonNull private final ChromeRenderer mChrome;
    @NonNull private final ChromeRenderer.Surfaces mSurfaces;

    @Nullable private TrmxGlassWear mTrmxGlassWear;

    @Nullable private GlassSurfaceFactory mTintedGlassBase;
    @Nullable private GlassLook mTintedGlassBaseLook;
    private final HashMap<String, GlassSurfaceFactory> mTintedGlasses = new HashMap<>();

    public ChromeGlassHost(@NonNull ChromeRenderer chrome) {
        mChrome = chrome;
        mSurfaces = chrome.surfaces();
    }

    /**
     * The sheets' glass every edit surface wears (edit mode's bar and cards, the Dock editor, the
     * widget picker), asked per view as it is dressed (EditSurfaceLook): the SHEETS glass, with or
     * without the Trmx desktop (the glass service needs only the preferences and the chrome), or
     * null (the solid sheet fill) while those are not up.
     */
    @NonNull
    public com.termux.app.surfaces.EditSurfaceLook.Glass editSheetGlass() {
        return new com.termux.app.surfaces.EditSurfaceLook.Glass() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                // Edit surfaces keep the sheets' floor and a frost in every Look that lets anything
                // through; under an opaque one (Solid) they are plain cards (Wearer.EDIT_MODE).
                return ChromeGlassHost.this.glass(Wearer.EDIT_MODE, radiusPx, anchor, false);
            }

            @Override public void release(@NonNull View anchor) {
                wear().letGo(anchor);
            }

            @Override public int ink(@NonNull View anchor, int themeInk) {
                TrmxLookStore looks = mSurfaces.trmxLooks();
                com.termux.app.glass.GlassService service = com.termux.app.glass.GlassService.of(anchor);
                if (looks == null || service == null) return themeInk;
                TrmxGlass.Worn worn = looks.wear(Wearer.EDIT_MODE);
                // Floored glass lays no ground: the page's Wallpaper tint is not under these words.
                return service.ink(anchor, worn.opacityPercent / 100f,
                    tintedGlass(TrmxGlassSpecs.hueName(worn)).tintBase(worn.tintAmountPercent), false, themeInk);
            }
        };
    }

    /**
     * Trmx's glass for {@code wearer} at {@code radiusPx}, cut for {@code anchor}: Global's material
     * at the Opacity and Blur it wears ({@link TrmxLookStore#wear}: the Dock's own when it holds
     * them; the sheets, the Workspace list and Overview among them, wear the Dock's), over what the glass service grants
     * ({@link TrmxGlassWear}): the recorder's Live layers of what is beneath, windows included, or
     * the stored wallpaper frame. Each glass joins the service as its wearer.
     */
    @Nullable
    public Drawable glass(@NonNull Wearer wearer, float radiusPx, @NonNull View anchor) {
        return glass(wearer, radiusPx, anchor, false);
    }

    /**
     * The command palette's card: the sheets' glass, and under a CRT on a Workspace a piece of the same equipment as
     * the Dock it grows from and the keyboard it is typed on ({@link RetroCaseSkin}).
     */
    @Nullable
    public Drawable paletteCard(float radiusPx, @NonNull View anchor) {
        return inCase(glass(Wearer.SHEET, radiusPx, anchor, false), radiusPx, anchor, RetroCaseSkin.Slab.BARS, false);
    }

    /** Tells {@code skin} what lies under its slabs, for print to read there; what it was told stands in a crossing. */
    private void tellGround(@NonNull RetroCaseSkin skin) {
        View bar = mSurfaces.controlBarView();
        TrmxLookStore looks = mSurfaces.trmxLooks();
        if (bar == null || bar.getWidth() == 0 || looks == null || mChrome.ink().measuringStopped()) return;
        TrmxGlass.Worn worn = looks.wear(Wearer.DOCK);
        int[] at = new int[2];
        bar.getLocationOnScreen(at);
        int right = at[0] + bar.getWidth();
        // With no picture of the wallpaper to be had, a slab covers it as the glass does.
        boolean pictured = mSurfaces.wallpaperStillPossible() || sceneFrameStands(worn.blurDp, worn.opacityPercent);
        skin.setGround(pictured ? 0 : TrmxGlass.BARE_COVER_OPACITY_PERCENT,
            under(at[0], at[1], right, at[1] + bar.getHeight()),
            under(0, 0, bar.getRootView().getWidth(), Math.round(TOP_DP * density())),
            mChrome.ink().target(OnGlass.TARGET_BODY_TEXT));
    }

    /** How far down the screen the top bar reaches, near enough to read what lies under it, dp. */
    private static final float TOP_DP = 88f;

    /** What lies under a bar there with no glass on it: the wallpaper and the Workspace's tint; 0 until it is read. */
    @ColorInt
    private int under(int left, int top, int right, int bottom) {
        return mChrome.ink().faceUnderGlass(GlassBackdropCache.Band.DOCK, new Rect(left, top, right, bottom), 0f, 0);
    }

    /** {@code dressed}, {@code anchor}'s glass, wearing the equipment's plastic over it while a CRT is on. */
    @Nullable
    private Drawable inCase(@Nullable Drawable dressed, float radiusPx, @NonNull View anchor,
                            @NonNull RetroCaseSkin.Slab slab, boolean footGives) {
        RetroCaseSkin skin = mSurfaces.retroCase();
        if (skin != null && dressed instanceof TrmxGlassWear.SwappingGlass) {
            ((TrmxGlassWear.SwappingGlass) dressed).setCase(skin, radiusPx, slab, footGives);
            skin.follow(anchor);
        }
        return dressed;
    }

    /**
     * {@link #glass} for a sheet that stands on the stored wallpaper frame, never Live (a surface a
     * layer above the rest: the tip card, the Trmx key's hint card, the Dock's quick reply and A-Z
     * list): the sheets' raised glass, its floor with Thicker glass.
     */
    @Nullable
    public Drawable framedSheetGlass(float radiusPx, @NonNull View anchor) {
        return glass(Wearer.SHEET, radiusPx, anchor, true);
    }

    /**
     * Trmx's glass for {@code wearer}; {@code onFrame} stands it on the stored wallpaper frame,
     * never Live, as a floored wearer always stands (edit mode's own glass: the floors whole in
     * every Look).
     */
    @Nullable
    private Drawable glass(@NonNull Wearer wearer, float radiusPx, @NonNull View anchor,
                           boolean onFrame) {
        if (mSurfaces.preferences() == null) return null;
        TrmxLookStore looks = mSurfaces.trmxLooks();
        if (looks == null) return null;
        final boolean floored = onFrame || wearer.standsOnFrame();
        // The wearer's one answer: a sheet's Opacity wears the sheets' floor with Thicker glass on
        // (ADR 0031 section 2); what is beneath it is recorded and blurred, windows included.
        final TrmxGlass.Worn worn = looks.wear(wearer);
        final TrmxSurface surface = wearer.surface;
        final int blurDp = worn.blurDp;
        final int opacityPercent = worn.opacityPercent;
        View barView = mSurfaces.controlBarView();
        boolean bar = barView != null && anchor == barView;
        // The Floating style's Dock, top bar, pills and keyboard are base chrome: a hole in a
        // Workspace's tint as the windows are, Live or stored (WorkspaceGround#chromeAlpha).
        final boolean chromeHole = !floored && !mSurfaces.dockedForm()
            && (wearer == Wearer.DOCK || wearer == Wearer.DOCKED_KEYBOARD);
        mSurfaces.onChromeCard(anchor, radiusPx, chromeHole);
        float density = density();
        // Live whenever anything shows through, at any Blur, as the Home widgets' glass: a Look with
        // no Blur (Prism) still wears the picture of what is beneath, bent at its edge.
        boolean samples = SheetGlass.asksLive(opacityPercent);
        // A floored sheet stands on the stored wallpaper frame, never Live (Wearer#standsOnFrame).
        boolean liveAllowed = !floored;
        // The Dock and the keyboard are the equipment's plastic under a CRT.
        final boolean plastic = !onFrame && (wearer == Wearer.DOCK || wearer == Wearer.DOCKED_KEYBOARD
            || wearer == Wearer.FLOATING_KEYBOARD);
        Drawable dressed = wear().wear(anchor, wearer, blurDp * density, samples, liveAllowed,
            new TrmxGlassWear.Builder() {
                @Nullable @Override
                public Drawable build(@Nullable LivePicture live) {
                    return buildGlass(worn, radiusPx, anchor, live, bar, onFrame, chromeHole);
                }

                @Nullable @Override public Object frameNow() {
                    Bitmap frame = glassFrame(blurDp, opacityPercent);
                    if (frame != null) return frame;
                    // What buildGlass stands a covering glass on: the scene's frame, else its
                    // fill; a change either way (the scene out or gone, the wallpaper refused or
                    // read again) dresses it anew.
                    boolean covers = worn.coversWithoutLive(onFrame, mSurfaces.wallpaperStillPossible());
                    if (covers && sceneFrameStands(blurDp, opacityPercent)) return SCENE_FRAME_STANDS;
                    return covers && !floored ? TrmxGlassWear.NO_STILL : null;
                }

                // A wallpaper change's new frame is being blurred: the glass keeps the old one.
                @Override public boolean frameComing() {
                    return mChrome.blurCache().isPending(blurDp);
                }
            });
        if (!plastic) return dressed;
        // As see-through as its Opacity says; over a Docked sheet the keyboard's bed is the plastic there.
        RetroCaseSkin.Slab slab = wearer == Wearer.DOCK ? RetroCaseSkin.Slab.BARS : RetroCaseSkin.Slab.KEYBOARD;
        RetroCaseSkin skin = mSurfaces.retroCase();
        if (skin != null) {
            skin.setGroundReader(() -> tellGround(skin));
            skin.readGround();
            skin.setOpacity(slab, opacityPercent);
        }
        return inCase(dressed, radiusPx, anchor, slab, wearer == Wearer.DOCK && opacityPercent < 100);
    }

    /** Trmx's glass as {@link #glass} builds it: over {@code live}, else over the stored frame. */
    @NonNull
    private Drawable buildGlass(@NonNull TrmxGlass.Worn worn, float radiusPx, @NonNull View anchor,
                                @Nullable LivePicture live, boolean bar, boolean onFrame,
                                boolean chromeHole) {
        final int blurDp = worn.blurDp;
        final int opacityPercent = worn.opacityPercent;
        final boolean floored = onFrame || worn.wearer.standsOnFrame();
        // The material at the wearer's Opacity and Blur, mixing in its Tint (Auto mixes none).
        Bitmap frame = live != null ? null : glassFrame(blurDp, opacityPercent);
        // A floored glass with no still to stand on draws the scene's published frame while one is
        // out; with neither it covers with its fill alone (coverOpacityPercent). So does a raised
        // one where no still can be made at all (Show wallpaper off, a system wallpaper Android
        // will not hand over): it stands over other glass and text, and with no picture to blur
        // only its fill hides them. A still that is only baking leaves its fill as it is, so
        // nothing turns solid for a moment on start-up.
        boolean covers = live == null && worn.coversWithoutLive(onFrame,
            mSurfaces.wallpaperStillPossible());
        boolean sceneOnly = covers && frame == null && sceneFrameStands(blurDp, opacityPercent);
        int fillPercent = worn.fillWithoutLivePercent(covers, frame != null || sceneOnly);
        GlassStack.Spec spec = TrmxGlassSpecs.surface(radiusPx, mSurfaces.fancierGlassLook(),
            blurDp, fillPercent, worn.grainAt(blurDp), worn.tintAmountPercent, worn.rim);
        // The Docked Dock stands flush on the bottom edge across the screen: only its top edge, the
        // sheet's, is rimmed, so the card reads as one sheet with the keyboard under it.
        if (bar && mSurfaces.controlBarFlushOnBottom()) {
            spec = spec.withSeams(ChromeEdgeRule.LEFT | ChromeEdgeRule.RIGHT | ChromeEdgeRule.BOTTOM);
        }
        GlassSurfaceFactory glass = tintedGlass(TrmxGlassSpecs.hueName(worn));
        float density = density();
        if (live != null) {
            // Every Trmx glass wears the dock's physical glass on its Live picture (ADR 0033), as
            // Home's widget cards do: the bar, the sheets, the keyboard and the palette alike. Its
            // bend pass is counted with its effect layer (TrmxGlassWear.routeChrome).
            // The Dock and the keyboard may stand under a Linux window, on its colour.
            if (worn.wearer == Wearer.DOCK || worn.wearer == Wearer.DOCKED_KEYBOARD) spec = spec.withGround(true);
            // Raised glass shows the Workspaces' tint whole, over the windows too, as it does below.
            live.setTintsWindows(worn.wearer.stand == TrmxGlass.Stand.OVER);
            return TrmxGlassWear.overLive(glass, spec, density, live, true);
        }
        // Over the stored frame the glass draws the ground beneath it, as its Live picture records
        // it: on a Workspace that is the Wallpaper tint (WorkspaceGround), whole, or none on base
        // chrome, which the strip leaves out as it does the windows.
        // A floored glass (edit mode's own, the tip card) never depends on what lies beneath.
        if (!floored) spec = spec.withGround(true).withChromeGround(chromeHole);
        SharedFrameDrawable backdrop = frame != null
            ? new SharedFrameDrawable(frame, new Rect(mChrome.blurCache().frameRectRef()),
                mSurfaces.wallpaperParallax(), GlassAnchor.screen(anchor))
            : sceneOnly ? new SharedFrameDrawable(mSurfaces.wallpaperParallax(), GlassAnchor.screen(anchor))
            : null;
        Drawable stack = GlassStack.build(glass, spec, density, backdrop);
        // A floored sheet's interior never depends on what lies beneath: a solid of the theme's
        // surface under the frame, which a transparent wallpaper picture or no frame leaves bare.
        // The sheet's own surface for the theme or scheme in force (light ones included).
        return floored ? OpaqueBacking.under(
            spec.tintColor != null ? spec.tintColor : mSurfaces.glassBaseColor(), stack,
            radiusPx) : stack;
    }

    /**
     * {@code wearer}'s glass on the stored wallpaper frame, showing the wallpaper at {@code origin}: a
     * picture of it for a list, in no Live slot. Null where that glass shows no wallpaper (an opaque
     * Look, or none to read) or its frame is still being made.
     */
    @Nullable
    public Drawable sampleGlass(@NonNull Wearer wearer, float radiusPx, @NonNull GlassAnchor.Origin origin) {
        TrmxLookStore looks = mSurfaces.trmxLooks();
        if (looks == null || mSurfaces.preferences() == null) return null;
        TrmxGlass.Worn worn = looks.wear(wearer);
        Bitmap frame = glassFrame(worn.blurDp, worn.opacityPercent);
        if (frame == null) return null;
        GlassStack.Spec spec = TrmxGlassSpecs.surface(radiusPx, mSurfaces.fancierGlassLook(), worn.blurDp,
            worn.opacityPercent, worn.grainAt(worn.blurDp), worn.tintAmountPercent, worn.rim);
        return GlassStack.build(tintedGlass(TrmxGlassSpecs.hueName(worn)), spec, density(),
            new SharedFrameDrawable(frame, new Rect(mChrome.blurCache().frameRectRef()),
                mSurfaces.wallpaperParallax(), origin));
    }

    /** What the Dock's glass lays over what it stands on: its tint, as strong as its Opacity; 0 for no glass. */
    @ColorInt
    public int dockCoat() {
        TrmxLookStore looks = mSurfaces.trmxLooks();
        if (looks == null) return 0;
        TrmxGlass.Worn worn = looks.wear(Wearer.DOCK);
        return OnGlass.withAlpha(tintedGlass(TrmxGlassSpecs.hueName(worn)).tintBase(worn.tintAmountPercent),
            ChromePolicy.dockGlassBaseAlpha(worn.opacityPercent / 100f));
    }

    /** Whether the wallpaper scene has a published frame a sampling glass can draw now. */
    private boolean sceneFrameStands(int blurDp, int opacityPercent) {
        TermuxAppSharedPreferences preferences = mSurfaces.preferences();
        com.termux.app.chrome.scene.LiveSceneFrame.Frame scene =
            com.termux.app.chrome.scene.LiveSceneFrame.current();
        return WallpaperPicturePolicy.sceneStands(
            preferences == null || preferences.isUseSystemWallpaperEnabled(),
            SheetGlass.samplesBackdrop(blurDp, opacityPercent),
            scene != null && !scene.bitmap.isRecycled());
    }

    /** The chrome's glass in Trmx's Tint colour {@code tint}: as it is for Auto. */
    @NonNull
    public GlassSurfaceFactory tintedGlass(@NonNull String tint) {
        GlassSurfaceFactory glass = mChrome.glass();
        if (TrmxLookStore.tintAmountPercent(tint) == 0) return glass;
        // Chrome applies ask this per surface; one tinted factory per hue, until the base look moves.
        GlassLook baseLook = glass.look();
        if (glass != mTintedGlassBase || !baseLook.equals(mTintedGlassBaseLook)) {
            mTintedGlasses.clear();
            mTintedGlassBase = glass;
            mTintedGlassBaseLook = baseLook;
        }
        GlassSurfaceFactory tinted = mTintedGlasses.get(tint);
        if (tinted == null) {
            tinted = glass.withLook(baseLook.withHue(GlassLook.Hue.of(tint)));
            mTintedGlasses.put(tint, tinted);
        }
        return tinted;
    }

    /**
     * A tint surface (no backdrop of its own) in what {@code worn} says: its Opacity, the Blur
     * stop's grain, the Tint colour at its amount and the material rim, at {@code cornerRadiusPx}.
     * What Trmx's flat strips and cards wear where v1 built a dock surface from its own numbers.
     */
    @NonNull
    public Drawable tintSurface(@NonNull TrmxGlass.Worn worn, float opacityPercent,
                                float cornerRadiusPx) {
        return tintedGlass(TrmxGlassSpecs.hueName(worn)).surface(
            opacityPercent / 100f, 0f, 1f, false, worn.grainPercent, cornerRadiusPx, worn.rim, null,
            worn.tintAmountPercent);
    }

    /**
     * The stored frame a Trmx glass at {@code blurDp} and {@code opacityPercent} samples now: none
     * for an opaque glass (review P3-1) or while the cache has not baked it yet (it lands later and
     * {@link TrmxGlassWear#refreshStored} dresses the glass again).
     */
    @Nullable
    private Bitmap glassFrame(int blurDp, int opacityPercent) {
        if (!SheetGlass.samplesBackdrop(blurDp, opacityPercent)) return null;
        View wallpaperFrame = mSurfaces.findChromeView(R.id.activity_termux_root_view);
        if (wallpaperFrame == null || !mSurfaces.wallpaperSampleable()) return null;
        Bitmap frame = mChrome.blurCache().obtain(blurDp, wallpaperFrame);
        return frame == null || frame.isRecycled() ? null : frame;
    }

    /** Trmx's glass in the glass service, made on first use. */
    @NonNull
    public TrmxGlassWear wear() {
        if (mTrmxGlassWear == null) {
            mTrmxGlassWear = new TrmxGlassWear(mSurfaces::glassService);
        }
        return mTrmxGlassWear;
    }

    /** Trmx's glass in the glass service if anything has worn it yet; null otherwise. */
    @Nullable
    public TrmxGlassWear madeWear() {
        return mTrmxGlassWear;
    }

    private float density() {
        return mSurfaces.context().getResources().getDisplayMetrics().density;
    }
}
