package com.termux.app.dock;

import android.content.Context;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AzScrubRowView;
import com.termux.app.DockEdgeGlowView;
import com.termux.app.DockPlankController;
import com.termux.app.DockShelfView;
import com.termux.app.chrome.GlassRefraction;
import com.termux.app.DockSurfaceHostLayout;
import com.termux.R;
import com.termux.app.SuggestionBarView;
import com.termux.app.chrome.ChromeRenderer;
import com.termux.app.page.PageKind;
import com.termux.app.place.LayoutVariant;
import com.termux.app.place.PlaceLayout;
import com.termux.app.place.PlaceLayoutStore;
import com.termux.app.place.PlaceOrientation;
import com.termux.app.place.ResolvedArrangement;
import com.termux.app.place.SeamCrossing;
import com.termux.app.place.layout.IconSize;
import com.termux.app.wall.PageRef;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * The dock's events and state (ADR 0018 §1), handed to the dock's glass host
 * ({@link DockSurfaceHostLayout}) and its shelf ({@link DockShelfView}). It reaches the activity
 * only through {@link Host}.
 */
public final class DockController {

    /** What only the activity gives the dock. */
    public interface Host {
        /**
         * The Dock material's opacity, percent: the stored Dock value here; the activity answers
         * with the Dock's glass as the Look dresses it, so a Look pick reaches the plank.
         */
        default int dockOpacityPercent() {
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs = preferences();
            return prefs == null ? 100 : prefs.getAppBarOpacity(stackLookPage());
        }

        /** The bottom stack's one writer of transforms, which the plank's slab goes to. */
        @NonNull com.termux.app.StackRenderer stackRenderer();

        // -------------------------------------------------------------- window and views

        /** The window's view of {@code id}, looked up afresh; null while it has none. */
        @Nullable <T extends View> T findViewById(int id);
        /** The window's view of {@code id}, found once per tree; null while it has none. */
        @Nullable <T extends View> T hotView(int id);
        /** The activity, as the Context the dock's touch light is made with. */
        @NonNull Context context();
        /** The window's decor view, which the touch light's fade steps on. */
        @NonNull View decorView();
        /** The display's density. */
        float density();
        /** {@code dp} in px at the display's density. */
        float dpToPx(float dp);
        /** {@code color} with its alpha replaced by {@code alpha} (0..255, clamped). */
        int withAlphaComponent(int color, int alpha);
        /** Whether {@code view} is shown and holds the screen point {@code x}, {@code y}. */
        boolean viewContainsScreenPoint(@Nullable View view, float x, float y);
        /** The dock's pinned row; null before it is inflated. */
        @Nullable SuggestionBarView dockRow();
        /** The Search field when it stands shown in the row's band under the icons; else null. */
        @Nullable PromptLineFieldView promptFieldInRowBand();

        // -------------------------------------------------------------- preferences and motion

        /** Whether the preferences are read yet. */
        boolean hasPreferences();
        /** Whether reduced motion is on. */
        boolean isReducedMotionEnabled();

        // -------------------------------------------------------------- keyboard and drawer

        /** Whether the in-app keyboard is shown. */
        boolean isInAppKeyboardShown();
        /** Whether the in-app keyboard is up and shares the dock's glass. */
        boolean keyboardSharesDockGlass();
        /** Whether the app drawer has taken the gesture (its open drag starts on the dock). */
        boolean isAppDrawerEngaged();

        // -------------------------------------------------------------- layout and arrangement

        /** The place's layout as arranged now. */
        @NonNull PlaceLayout placeLayout();
        /** The dock's rows, which say whether the shelf is shown. */
        @NonNull DockRows dockRows();
        /** Whether the arrangement's Style is Floating (the panes', the bar's and the keys' answer). */
        boolean floatingStyle();
        /**
         * What the glass host wears at Home's rest while the two Floating cards stand apart
         * ({@link com.termux.app.place.SideCards}); null while it is dressed from the page in front.
         */
        @Nullable com.termux.app.place.RestCards.HostLook hostLook();
        /** Corners, the one Floating radius, px. */
        float layoutCornersPx();
        /** The page id whose look the stack's surfaces wear. */
        int stackLookPage();
        /** Whether the stack's sheets stand down on the joined frame's glass. */
        boolean stackStandsDownOnFrame();
        /** The display's metrics. */
        @NonNull DisplayMetrics displayMetrics();
        /** The orientation the place is arranged for now. */
        @NonNull PlaceOrientation currentPlaceOrientation();
        /** The display cutouts the content root pads, px, as last applied. */
        int cutoutInsetLeft();
        int cutoutInsetRight();
        /** The terminal toolbar's default height, px; 0 before it is measured. */
        float terminalToolbarDefaultHeight();
        /** The pinned slots the width rule fits where the preference is unset. */
        int calculateSuggestionBarMaxButtons(@NonNull DisplayMetrics metrics);
        /** The Home grid's margin, dp, the dock's side insets follow. */
        int homeMarginDp();
        /** Whether the pinned-apps row is the band next to the canvas, as the last walk found. */
        boolean appsRowNextToCanvas();

        // -------------------------------------------------------------- layout store and pages

        /** The preferences; null before they are read. */
        @Nullable TermuxAppSharedPreferences preferences();
        /** The layout store; null before the preferences are read. */
        @Nullable PlaceLayoutStore placeLayoutStore();
        /** {@code page}'s resolved arrangement: its layout, Style, Dock design and toggles. */
        @NonNull ResolvedArrangement arrangementOf(@NonNull PageRef page);
        @NonNull ResolvedArrangement arrangementOf(@NonNull PageKind page);
        /** The page {@code page} stands for in the arrangement (Home's page now, or the Terminal). */
        @NonNull PageRef arrangedPageOf(@NonNull PageKind page);
        /** The layout {@code page} wears. */
        @NonNull LayoutVariant layoutOf(@NonNull PageKind page);
        /** The arrangement store's revision. */
        int arrangementRevision();
        /** The icon size as it draws, capped by what the pinned apps fit at. */
        @NonNull IconSize drawnIconSize(@NonNull PlaceLayoutStore store);
        /** The page the chrome is committed to. */
        @NonNull PageKind lastWallPage();
        /** The half whose rows the stack stands now. */
        @NonNull PageKind stackDressPage();
        /** Whether the committed page's dock carries the Search field. */
        boolean committedSearchField();
        /** Whether the slab carries the field at rest. */
        boolean promptFieldWanted();
        /** How much of the Search field the dock is laid out with. */
        float promptFieldReveal();
        /** The field's share as last laid out. */
        float appliedPromptFieldReveal();
        /** The page whose half's rows the Drawer tile was last laid out for; null before one. */
        @Nullable PageKind drawerTileRowsPage();
        /** Whether the status bar is compact, and the edge it stands on. */
        boolean isStatusBarCompact();
        @NonNull PlaceLayout.Edge statusBarEdge();
        /** The count of half re-dresses that ran. */
        int halfRedressCount();
        /** The A–Z row and the pull tab's letters; null before they are made. */
        @Nullable AzScrubRowView azScrubRowView();
        @Nullable AzScrubRowView azTabRowView();
        /** The edge the A–Z bar stands on. */
        @NonNull PlaceLayout.Edge azBarEdge();
        /** Whether the in-app keyboard is made and visible. */
        boolean isInAppKeyboardVisible();

        // -------------------------------------------------------------- the chrome's shape model

        /** The shape model of the place on screen, and of {@code layout}. */
        @NonNull com.termux.app.place.ChromeShape chromeShape();
        @NonNull com.termux.app.place.ChromeShape chromeShape(@NonNull PlaceLayout layout);
        /**
         * The model's pieces of the dock's own rows, the keyboard's with them where the two share
         * one glass ({@code withKeyboard}).
         */
        @NonNull java.util.List<com.termux.app.place.ChromeShape.PieceId> dockPieceIds(
            boolean withKeyboard);
        /** The model's pieces for these elements, in order. */
        @NonNull java.util.List<com.termux.app.place.ChromeShape.PieceId> chromePieceIds(
            @NonNull java.util.List<com.termux.app.place.Element> elements);
        /** The edges of these pieces that wear the rim (ChromeEdgeRule). */
        int chromeRimEdges(@NonNull com.termux.app.place.ChromeShape.PieceId... ids);
        /** Whether the dock and the keyboard are one glass now (the chrome as it stands). */
        boolean unifiedKeyboardGlass();
        /**
         * Home's Docked card while the host is pinned as Home's under Docked and the cards stand
         * apart (#304), as Home's rest's answer cuts it; null otherwise, when the host is cut from
         * the page in front.
         */
        @Nullable
        default com.termux.app.place.RestCards.Card pinnedHomeDockCard() {
            return null;
        }
        /** Whether the joined Docked frame's glass is the sheets' now. */
        boolean frameStandsDown();

        // -------------------------------------------------------------- sheets off the dock

        /** The A–Z bar's thickness, and the air a bar off the dock keeps from the screen, px. */
        int azBarThicknessPx();
        int azBarHostMarginPx();
        /** Docked with the strip behind the status bar showing: whether it leads with these. */
        boolean dockedStatusStripLeadsWith(@NonNull PlaceLayout layout,
            @NonNull java.util.List<com.termux.app.place.Element> elements);
        /** Whether {@code sheet} runs on into the strip behind the status bar. */
        boolean continuesIntoStatusInsetStrip(@Nullable View sheet);
        /** Where {@code sheet}'s slice of the strip's light model starts, 0..1. */
        float statusInsetSheetSliceStart(@Nullable View sheet);
        /** {@code view}'s padding set; whether it moved. */
        boolean updateViewPadding(@Nullable View view, int left, int top, int right, int bottom);

        // -------------------------------------------------------------- glass

        /** The chrome's renderer; null before it is made. */
        @Nullable ChromeRenderer chrome();
        /** The dock's effect rebuilt once, as a key lens's frame does. */
        void rebuildBackdropGlassEffectForLens();
        /** Whether the glass effects' parameters are valid. */
        boolean glassParamsValid();
        /** The dock's glass program; null while none is up. */
        @Nullable GlassRefraction.Program dockGlassProgram();
        /** Whether a key's lens holds the dock's glass now. */
        boolean keyLensActive();
        /** The glass origin's offset, so the dock host's coordinates map to the effect's. */
        float glassOriginLeft();
        float glassOriginTop();
        /** Whether any glass touch light may run (the Fancier look on, no lazy mode or saver). */
        boolean isGlassTouchLightAllowed();
        /** The accent the dock's specular and rim glow are tinted with. */
        int resolveDockAccentColor();
        /** {@code glass}, or the deck's slab where the deck stands in for it. */
        @Nullable Drawable deckSlabOr(@Nullable Drawable glass);

        // -------------------------------------------------------------- crossing

        /** The crossing's seam, which answers the committed and travelling designs mid-slide. */
        @NonNull SeamCrossing seam();
        /** The page a pictured dip dressed the slab for on its first frame; null otherwise. */
        @Nullable PageKind dockDesignTravelledTo();
        void setDockDesignTravelledTo(@Nullable PageKind page);

        // -------------------------------------------------------------- callbacks into the activity

        /** The dock row's Drawer, palette and Float tiles laid out for the rows shown. */
        void syncDrawerTile();
        /** The apps bar's height pass; whether anything moved. */
        boolean updateAppLauncherBarHeight();
        /** The dock and geometry pass; whether the dock moved. */
        boolean setTerminalToolbarHeight(boolean requestTerminalResize);
        /** {@code viewId}'s bottom margin set; whether it moved. */
        boolean updateViewBottomMargin(int viewId, int marginBottom);
        /** The Search field laid out as {@code layout} has them. */
        boolean syncPromptLineField(@NonNull DockLayout layout);
        /** Every sheet off the dock glazed again against {@code layout} (the plank's among them). */
        void refreshOffDockGlass(@NonNull PlaceLayout layout);
        /** The content root asked to apply its insets again. */
        void requestRootInsets();
    }

    @NonNull private final Host mHost;
    /** The dock's layout and dress (the third cluster), behind this. */
    @NonNull private final DockDress mDress;
    /** The dock's surface: placement, shape, glass and shelf (the fourth cluster), behind this. */
    @NonNull private final DockSurface mSurface;

    public DockController(@NonNull Host host) {
        mHost = host;
        mDress = new DockDress(host, this);
        mSurface = new DockSurface(host, this);
    }

    // ------------------------------------------------------------------ Surface
    //
    // The activity's one entry to DockSurface: whether the dock floats, the capsule's radius, the
    // shape its glass host is cut to, the style's glass on the dock's program, the shelf, and
    // whether the program draws the dock's edge.

    /** Whether the dock is placed as the Floating card (DockPlacement). */
    public boolean dockFloats() {
        return mSurface.dockFloats();
    }

    /** {@link #dockFloats} for the dock measured in {@code floatingStyle}. */
    public boolean dockFloatsIn(boolean floatingStyle) {
        return mSurface.dockFloatsIn(floatingStyle);
    }

    // ------------------------------------------------------------------ The host's dress page
    //
    // While Home's card and the Terminal's extra-keys card stand apart, the glass host is Home's
    // card at every rest and across every crossing: its dress reads Home's rest, worked out from
    // the rest answer (RestCards.HostLook), and nothing the page in front says. Every reader of
    // the host's dress asks here; the extra-keys card and the rest of the dock keep asking
    // dockFloats and shownDockSurfaceSpec.

    /** What the host wears at Home's rest while the cards stand apart; null otherwise. */
    @Nullable
    public com.termux.app.place.RestCards.HostLook hostLook() {
        return mHost.hostLook();
    }

    /** {@link #dockFloats} for the glass host: Home's while the cards stand apart. */
    public boolean hostFloats() {
        com.termux.app.place.RestCards.HostLook look = hostLook();
        return look != null ? look.floats : dockFloats();
    }

    /** The slab spec the host wears: Home's design while the cards stand apart, else the dock's shown. */
    @NonNull
    public DockSurfaceSpec hostDressSpec() {
        return shownDockSurfaceSpec();
    }

    /** Whether the keyboard is up as the host's dress reads it: Home's rest while apart, else {@code front}. */
    public boolean hostKeyboardUp(boolean front) {
        com.termux.app.place.RestCards.HostLook look = hostLook();
        return look != null ? look.keyboardUp : front;
    }

    /** The host the controller reads the activity through, for the card's dress beside it. */
    @NonNull
    Host host() {
        return mHost;
    }

    /** The slab's glass, shape and shelf rules, which the extra-keys card is dressed by too. */
    @NonNull
    DockSurface surface() {
        return mSurface;
    }

    /**
     * The slab the Terminal's extra-keys card wears: the Terminal's own design (none, where its
     * layout shows no apps row), as the dock's capsule wears it at the Terminal's rest.
     */
    @NonNull
    DockSurfaceSpec keysCardSlabSpec() {
        return mDress.terminalSlabSpec();
    }

    /** The Floating card's radius for a surface this tall, Corners capped at half of it. */
    public float resolveDockCapsuleCornerRadiusPx(int surfaceHeightPx) {
        return mSurface.resolveDockCapsuleCornerRadiusPx(surfaceHeightPx);
    }

    /** What the dock material's tint covers of the frost under it, 0..1. */
    public float dockGlassCover() {
        return mSurface.dockGlassCover();
    }

    /** Whether the host's shape was cut once, and as what; see {@link #applyDockSurfaceShape}. */
    public boolean dockShapeCut() {
        return mSurface.dockShapeCut();
    }

    public boolean dockShapeCapsule() {
        return mSurface.dockShapeCapsule();
    }

    public int dockShapeHeightPx() {
        return mSurface.dockShapeHeightPx();
    }

    /** Cuts {@code surface} (the dock's host or the strip under the pill) to the dock's shape. */

    public void applyDockSurfaceShape(@NonNull View surface, boolean capsule, int surfaceHeightPx,
                                      boolean ownsInnerEdge, boolean innerRim) {
        mSurface.applyDockSurfaceShape(surface, capsule, surfaceHeightPx, ownsInnerEdge, innerRim);
    }

    /** Whether the dock's program draws its edge now (its effect installed). */
    public boolean dockGlassDrawsEdge() {
        return mSurface.dockGlassDrawsEdge();
    }

    /** Records whether the dock's program draws its edge; a change re-cuts the host's shape. */
    public void setDockProgramEdge(boolean drawsEdge) {
        mSurface.setDockProgramEdge(drawsEdge);
    }

    /** The slab's own spec for the glass program and the shelf. */
    @NonNull
    public DockSurfaceSpec dockSlabSpec() {
        return mSurface.dockSlabSpec();
    }

    /** The dock's style's own glass on its program (GlassEffects.Host). */
    @androidx.annotation.RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    public void applyDockSurfaceGlass(@NonNull GlassRefraction.Program program) {
        mSurface.applyDockSurfaceGlass(program);
    }

    /** The shelf under a floating slab, shown or put away for {@code state}. */
    public void syncDockShelf(@Nullable com.termux.app.chrome.ChromeSpec state) {
        mSurface.syncDockShelf(state);
    }

    /** The edge a pinned-apps row lies down on away from the dock; null where none does. */
    @Nullable
    public PlaceLayout.Edge offDockPlankEdge(@NonNull PlaceLayout layout) {
        return mSurface.offDockPlankEdge(layout);
    }

    /** The bars sharing the off-dock plank on {@code edge}, outermost first. */
    @NonNull
    public java.util.List<com.termux.app.place.Element> offDockPlankElements(
            @NonNull PlaceLayout layout, @Nullable PlaceLayout.Edge edge) {
        return mSurface.offDockPlankElements(layout, edge);
    }

    /** The air the plank keeps outside its sheet of glass. */
    public int offDockPlankAirPx(@NonNull java.util.List<com.termux.app.place.Element> onPlank) {
        return mSurface.offDockPlankAirPx(onPlank);
    }

    /** The plank's glass thickness as last sized. */
    public int offDockPlankGlassHeightPx() {
        return mSurface.offDockPlankGlassHeightPx();
    }

    /** The off-dock plank shown, sized or put away for {@code layout}; whether it changed. */
    public boolean syncOffDockPlank(@NonNull PlaceLayout layout) {
        return mSurface.syncOffDockPlank(layout);
    }

    /** The plank's glass glazed again, while the plank is up. */
    public void refreshOffDockPlankGlass(@NonNull PlaceLayout layout) {
        mSurface.refreshOffDockPlankGlass(layout);
    }

    /** The dock's own glass behind a sheet that is not on the dock (the plank, the A–Z bar). */
    public void applyOffDockPlankGlass(int glassId, int frostId, int surfaceId,
            @NonNull com.termux.app.chrome.SurfaceDirtyLedger.FrostRect frostKey,
            @NonNull com.termux.app.chrome.ChromeShapeOutlineProvider outline,
            @NonNull PlaceLayout.Edge edge, int heightPx,
            @NonNull java.util.List<com.termux.app.place.ChromeShape.PieceId> pieces,
            @NonNull PlaceLayout layout) {
        mSurface.applyOffDockPlankGlass(glassId, frostId, surfaceId, frostKey, outline, edge,
            heightPx, pieces, layout);
    }

    /** A look-only crossing begins: the tiles' glyphs drift between the inks of the two pages' faces. */
    public void beginTilesInkBlend(int faceFrom, int faceTo, double target) {
        SuggestionBarView row = mHost.dockRow();
        if (row != null) row.beginTileInkBlend(faceFrom, faceTo, target);
    }

    public void tilesInkBlend(float share) {
        SuggestionBarView row = mHost.dockRow();
        if (row != null) row.setTileInkBlend(share);
    }

    public void endTilesInkBlend() {
        SuggestionBarView row = mHost.dockRow();
        if (row != null) row.endTileInkBlend();
    }

    /** The row's own tiles' glyphs on the dock's face at {@code dockOpacity}. */
    public void syncDockTilesInk(float dockOpacity) {
        mSurface.syncDockTilesInk(dockOpacity);
    }

    // ------------------------------------------------------------------ Layout and dress
    //
    // The activity's one entry to DockDress: Dock geometry's snapshot and halves, the applied
    // layout and its cache, the Dock design each page wears and the dress a settle or a picked
    // design puts on the slab, and the band ease.

    /** Dock geometry, which the activity's stack layout measures the bottom stack with. */
    @NonNull
    public DockGeometry dockGeometry() {
        return mDress.dockGeometry();
    }

    /** The squeeze the last geometry pass found: an input to every snapshot until the next. */
    public void setDockSqueezePx(int squeezePx) {
        mDress.setDockSqueezePx(squeezePx);
    }

    /** One snapshot of both halves for the dock's geometry, rows standing for {@code rowsPage}. */
    @NonNull
    public DockGeometry.Snapshot dockSnapshot(@NonNull PlaceLayout arrangement,
                                              @NonNull PageKind rowsPage) {
        return mDress.dockSnapshot(arrangement, rowsPage);
    }

    /** {@code page}'s half, memoised while its facts stand. */
    @NonNull
    public DockGeometry.Half dockHalf(@NonNull PageKind page,
                                      @NonNull PlaceOrientation orientation,
                                      @NonNull PlaceLayout fallbackLayout) {
        return mDress.dockHalf(page, orientation, fallbackLayout);
    }

    @NonNull
    public DockGeometry.Half dockHalf(@NonNull PageRef page,
                                      @NonNull PlaceOrientation orientation,
                                      @NonNull PlaceLayout fallbackLayout) {
        return mDress.dockHalf(page, orientation, fallbackLayout);
    }

    /** The pinned slots a page of the row holds: the preference, or the width rule when unset. */
    public int dockSlotCount(@NonNull DisplayMetrics metrics) {
        return mDress.dockSlotCount(metrics);
    }

    /** The design the dock's rows on screen wear (DockRows#wornSurface). */
    @NonNull
    public DockSurfaceSpec shownDockSurfaceSpec() {
        return mDress.shownDockSurfaceSpec();
    }

    /** The Dock design {@code page}'s slab wears . */
    @NonNull
    public DockStyle wornDockDesign(@NonNull PageKind page) {
        return mDress.wornDockDesign(page);
    }

    /** The committed page's Dock design, or the travelling one mid-slide. */
    @NonNull
    public DockStyle committedDockDesign() {
        return mDress.committedDockDesign();
    }

    /** Whether the slab is already dressed for {@code design} and {@code searchField}. */
    public boolean slabWears(@NonNull DockStyle design, boolean searchField) {
        return mDress.slabWears(design, searchField);
    }

    /** Lays the dock out and dresses its glass again for the spec it wears now. */
    public void restyleDockSurface() {
        mDress.restyleDockSurface();
    }

    /** A settle from {@code from} to {@code to} that changes the dock's dress re-dresses it. */
    public void restyleDockSurfaceForPageIfChanged(@NonNull PageKind from,
                                                   @NonNull PageKind to) {
        mDress.restyleDockSurfaceForPageIfChanged(from, to);
    }

    /** The landing's commit notes (CommitDockDress), opened and closed around its dress. */
    @NonNull
    public CommitDockDress commitDockDress() {
        return mDress.commitDockDress();
    }

    /** A Dock design was picked: the slab eases to its new height; whether an ease started. */
    public boolean beginDockBandEase() {
        return mDress.beginDockBandEase();
    }

    /** Whether an ease of the slab's bands runs now. */
    public boolean dockBandEaseRunning() {
        return mDress.dockBandEaseRunning();
    }

    /** Where the ease stands for the Search field, 0..1. */
    public float promptFieldEaseValue() {
        return mDress.promptFieldEaseValue();
    }

    /** The store pinned to the layout the committed page's dock is dressed by. */
    @Nullable
    public PlaceLayoutStore committedDockStore() {
        return mDress.committedDockStore();
    }

    /** The store pinned to the layout {@code page}'s dock is dressed by. */
    @Nullable
    public PlaceLayoutStore dockStoreOf(@NonNull PageKind page) {
        return mDress.dockStoreOf(page);
    }

    /** Dock geometry's answer for the arrangement on screen, worked out now. */
    @NonNull
    public DockLayout getDockLayout() {
        return mDress.getDockLayout();
    }

    /** The dock the last geometry pass applied (ADR 0011), the one every writer reads. */
    @NonNull
    public DockLayout appliedDockLayout() {
        return mDress.appliedDockLayout();
    }

    /** The applied dock when the last pass measured it in {@code arrangement}, else worked out. */
    @NonNull
    public DockLayout dockLayoutIn(@NonNull PlaceLayout arrangement) {
        return mDress.dockLayoutIn(arrangement);
    }

    /** The dock's geometry for an arrangement the caller is applying. */
    @NonNull
    public DockLayout dockLayoutFor(@NonNull PlaceLayout layout) {
        return mDress.dockLayoutFor(layout);
    }

    /** True when this layout moved the dock. */
    public boolean applyDockLayout(@NonNull DockLayout layout) {
        return mDress.applyDockLayout(layout);
    }

    /** True when this layout, measured in {@code arrangement}, moved the dock. */
    public boolean applyDockLayout(@NonNull DockLayout layout, @Nullable PlaceLayout arrangement) {
        return mDress.applyDockLayout(layout, arrangement);
    }

    /** What the dock shows changed (Dock rows' listener). */
    public void onDockRowsChanged(@NonNull DockRows.Shown shown) {
        mDress.onDockRowsChanged(shown);
    }

    /**
     * A view's laid-out offset inside {@code ancestor}, from layout values only (a transform in
     * flight, such as the dock's press dip, is not baked in), or null when it is not under it.
     */
    @Nullable
    public static float[] layoutOffsetIn(@NonNull View view, @NonNull View ancestor) {
        float left = 0f;
        float top = 0f;
        for (View v = view; v != null; ) {
            if (v == ancestor) return new float[] {left, top};
            left += v.getLeft();
            top += v.getTop();
            android.view.ViewParent parent = v.getParent();
            if (parent instanceof View) {
                View p = (View) parent;
                left -= p.getScrollX();
                top -= p.getScrollY();
                v = p;
            } else {
                v = null;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ Plank effects and touch light
    //
    // The dock's reactive glass plank (DockPlankController: tilt, specular, accent rim glow) and
    // the dock icons' touch light (DockTouchFade), fed every touch the window dispatches, before
    // any view acts on it, and dressed with the dock's chrome pass.

    /** The plank's springs; null before the dock's views are wired ({@link #setupDockPlankFx}). */
    @Nullable
    public DockPlankController dockPlankController() {
        return mDockPlankController;
    }

    /** Reactive glass-plank physics for the dock (tilt, specular, accent rim glow). */
    @Nullable private DockPlankController mDockPlankController;
    /** The specular and glow views the plank was made with; a new tree makes a new plank. */
    @Nullable private View mDockPlankSpecular;
    @Nullable private View mDockPlankGlow;
    private boolean mDockPlankTouchInside = false;
    private float mDockPlankLeft = 0f;
    private float mDockPlankTop = 0f;
    private float mDockPlankWidth = 0f;
    private float mDockPlankHeight = 0f;
    private final int[] mDockPlankLocation = new int[2];
    private final int[] mDockPlankKeySurfaceLocation = new int[2];
    /**
     * The key surfaces that ride on the dock plank. Touches on these never drive the plank
     * physics — see {@link #isOnDockPlankKeySurface(float, float)}.
     */
    private static final int[] DOCK_PLANK_KEY_SURFACE_IDS = {
        R.id.inapp_keyboard_container,
        R.id.terminal_toolbar_view_pager,
    };

    /**
     * Observes (never consumes) touches over the dock to drive the reactive glass-plank physics:
     * the plank tilts toward the finger, dips on press, and the specular/rim glow track contact.
     * Bounds are captured once on ACTION_DOWN so the per-frame tilt transform can't feed back into
     * the hit-test, and reused for the rest of the gesture.
     */
    public void feedDockPlank(MotionEvent ev) {
        DockPlankController controller = mDockPlankController;
        if (controller == null) {
            return;
        }
        // The drawer's open drag starts on the dock; letting the plank keep tilting under it would
        // put two owners on the same views' transforms. The press that began the drag is handed
        // back the moment the drawer engages — otherwise the springs sit frozen at their aimed
        // targets (the UP never arrives here) and keep the rows tilted under the drawer's own lift.
        if (mHost.isAppDrawerEngaged()) {
            if (mDockPlankTouchInside) {
                mDockPlankTouchInside = false;
                controller.releaseToNeutral();
            }
            return;
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                View plank = mHost.stackRenderer().plankTargetView();
                mDockPlankTouchInside = false;
                if (plank == null || plank.getVisibility() != View.VISIBLE
                    || plank.getWidth() <= 0 || plank.getHeight() <= 0) {
                    break;
                }
                plank.getLocationOnScreen(mDockPlankLocation);
                mDockPlankLeft = mDockPlankLocation[0];
                mDockPlankTop = mDockPlankLocation[1];
                mDockPlankWidth = plank.getWidth();
                mDockPlankHeight = plank.getHeight();
                float x = ev.getRawX();
                float y = ev.getRawY();
                if (x >= mDockPlankLeft && x <= mDockPlankLeft + mDockPlankWidth
                    && y >= mDockPlankTop && y <= mDockPlankTop + mDockPlankHeight
                    && !isOnDockPlankKeySurface(x, y)) {
                    mDockPlankTouchInside = true;
                    controller.onPointerDown(
                        (x - mDockPlankLeft) / mDockPlankWidth,
                        (y - mDockPlankTop) / mDockPlankHeight);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (mDockPlankTouchInside && mDockPlankWidth > 0f && mDockPlankHeight > 0f) {
                    controller.onPointerMove(
                        (ev.getRawX() - mDockPlankLeft) / mDockPlankWidth,
                        (ev.getRawY() - mDockPlankTop) / mDockPlankHeight);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mDockPlankTouchInside) {
                    controller.onPointerUp();
                    mDockPlankTouchInside = false;
                }
                break;
            default:
                break;
        }
    }

    /**
     * Whether a touch lands on one of the key surfaces the plank carries rather than on the dock.
     *
     * <p>While the in-app keyboard is up the plank target is the whole accessory surface, and that
     * surface holds the keyboard and the extra-keys row alongside the dock. Feeding those touches
     * to the springs tilted and slid the entire plane on every keystroke, so the dock swayed while
     * you typed. The physics belong to pushing the dock, not to pressing a key.</p>
     */
    private boolean isOnDockPlankKeySurface(float rawX, float rawY) {
        for (int viewId : DOCK_PLANK_KEY_SURFACE_IDS) {
            View view = mHost.hotView(viewId);
            if (view == null || view.getVisibility() != View.VISIBLE
                || view.getWidth() <= 0 || view.getHeight() <= 0) {
                continue;
            }
            view.getLocationOnScreen(mDockPlankKeySurfaceLocation);
            float left = mDockPlankKeySurfaceLocation[0];
            float top = mDockPlankKeySurfaceLocation[1];
            if (rawX >= left && rawX <= left + view.getWidth()
                && rawY >= top && rawY <= top + view.getHeight()) {
                return true;
            }
        }
        return false;
    }

    /** The dock icons' touch light; built on the first press that may light, see {@link #dockTouchFade}. */
    @Nullable private com.termux.app.chrome.DockTouchFade mDockTouchFade;
    /** The finger now down landed on a dock icon and lit it. */
    private boolean mDockTouchLightDown;

    /**
     * Observes (never consumes) a press on a dock icon to light the glass under it
     * ({@link com.termux.app.chrome.DockTouchFade}): on at once on the down, nothing on a move,
     * a stepped fall on the lift. The click, the long-press and the drag are the icon's as before.
     */
    public void feedDockTouchLight(@NonNull MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mDockTouchLightDown = false;
                float[] at = dockTouchLightPoint(ev.getRawX(), ev.getRawY());
                if (at == null) return;
                mDockTouchLightDown = true;
                dockTouchFade().down(at[0], at[1]);
                return;
            }
            case MotionEvent.ACTION_MOVE:
                // The drawer's open drag starts on the dock and takes the gesture: let go as on a lift.
                if (mDockTouchLightDown && mHost.isAppDrawerEngaged()) {
                    mDockTouchLightDown = false;
                    dockTouchFade().up();
                }
                return;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!mDockTouchLightDown) return;
                mDockTouchLightDown = false;
                dockTouchFade().up();
                return;
            default:
                break;
        }
    }

    /**
     * Where a press at this screen point lights the dock's glass, in the dock backdrop's effect
     * coordinates (the key lens's mapping), or null when it is not on a dock icon over that
     * backdrop: below API 33, with no refracting backdrop up, while a key's lens holds the glass,
     * on the keys, or with the row off the dock (a rail or an off-dock plank has glass of its own).
     */
    @Nullable
    private float[] dockTouchLightPoint(float rawX, float rawY) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !mHost.glassParamsValid()
            || mHost.dockGlassProgram() == null || mHost.keyLensActive() || mHost.isAppDrawerEngaged()) return null;
        SuggestionBarView bar = mHost.dockRow();
        View container = mHost.hotView(R.id.accessory_stack_container);
        View surfaceHost = mHost.hotView(R.id.accessory_surface_host);
        View backdrop = mHost.hotView(R.id.accessory_blur_backdrop);
        if (bar == null || container == null || surfaceHost == null || backdrop == null
            || backdrop.getVisibility() != View.VISIBLE
            || !mHost.viewContainsScreenPoint(surfaceHost, rawX, rawY)
            || isOnDockPlankKeySurface(rawX, rawY)) return null;
        boolean onDock = false;
        for (android.view.ViewParent p = bar.getParent(); p != null; p = p.getParent()) {
            if (p == container) {
                onDock = true;
                break;
            }
        }
        if (!onDock || !bar.isIconAt(rawX, rawY)) return null;
        int[] hostLoc = new int[2];
        surfaceHost.getLocationOnScreen(hostLoc);
        return new float[] {rawX - hostLoc[0] + mHost.glassOriginLeft(), rawY - hostLoc[1] + mHost.glassOriginTop()};
    }

    /**
     * The fade, writing the light into the dock's program and rebuilding its effect once per step,
     * as the key lens does; gated as every glass touch light is ({@link #isGlassTouchLightAllowed}).
     */
    @NonNull
    private com.termux.app.chrome.DockTouchFade dockTouchFade() {
        if (mDockTouchFade != null) return mDockTouchFade;
        mDockTouchFade = new com.termux.app.chrome.DockTouchFade(mHost.context(), mHost.decorView(),
            new com.termux.app.chrome.DockTouchFade.Sink() {
                @Override public void light(float x, float y, float intensity) {
                    com.termux.app.chrome.GlassRefraction.Program program = mHost.dockGlassProgram();
                    if (program == null) return;
                    // A key's lens took the glass meanwhile: no light, and no rebuild of its effect.
                    if (mHost.keyLensActive()) {
                        program.clearTouch();
                        return;
                    }
                    program.setTouch(x, y, com.termux.app.chrome.GlassTouchLight.RADIUS_DP
                        * mHost.density(), intensity);
                    mHost.rebuildBackdropGlassEffectForLens();
                }

                @Override public void clear() {
                    com.termux.app.chrome.GlassRefraction.Program program = mHost.dockGlassProgram();
                    if (program == null) return;
                    program.clearTouch();
                    if (!mHost.keyLensActive()) mHost.rebuildBackdropGlassEffectForLens();
                }
            }, mHost::isGlassTouchLightAllowed);
        return mDockTouchFade;
    }

    /** Lazily wires the reactive glass-plank controller to the inflated dock views. */
    public void setupDockPlankFx() {
        if (mHost.findViewById(R.id.accessory_stack_container) == null) {
            return;
        }
        // The plank writes no transform of the stack's: it publishes its slab to the stack's
        // renderer, which tilts the container (keyboard down) or the glass host (keyboard up),
        // hands the rows standing on it the same slab, and composes it with the crossing's
        // translation. One controller for both, so its springs survive the keyboard's toggle.
        // The reactive layers of the slab that stands: the Terminal's card while it is the dock's
        // slab (the plank tilts it), the host otherwise.
        // Under Docked the Terminal's own host is that slab (#304).
        boolean onHost = mHost.stackRenderer().terminalHostStands();
        boolean onCard = !onHost && mHost.stackRenderer().keysCardStands();
        View specular = mHost.findViewById(onHost ? R.id.terminal_dock_specular_fx
            : onCard ? R.id.extra_keys_card_specular_fx : R.id.accessory_specular_fx);
        View glow = mHost.findViewById(onHost ? R.id.terminal_dock_edge_glow_fx
            : onCard ? R.id.extra_keys_card_edge_glow_fx : R.id.accessory_edge_glow_fx);
        if (mDockPlankController == null || mDockPlankSpecular != specular
            || mDockPlankGlow != glow) {
            if (mDockPlankController != null)
                mDockPlankController.reset();
            mDockPlankController = new DockPlankController(mHost.stackRenderer(), specular, glow);
            mDockPlankSpecular = specular;
            mDockPlankGlow = glow;
        }
        mDockPlankController.setReducedMotion(mHost.isReducedMotionEnabled());
    }

    /** Refreshes the plank FX drawables (accent/shape may change) and enables it for a shown dock. */
    public void refreshDockPlankFx(float materialAlpha) {
        setupDockPlankFx();
        if (mDockPlankController == null) {
            return;
        }
        int accent = mHost.resolveDockAccentColor();
        // Under Docked the Terminal's own host is that slab (#304).
        boolean onHost = mHost.stackRenderer().terminalHostStands();
        boolean onCard = !onHost && mHost.stackRenderer().keysCardStands();
        View specular = mHost.findViewById(onHost ? R.id.terminal_dock_specular_fx
            : onCard ? R.id.extra_keys_card_specular_fx : R.id.accessory_specular_fx);
        View glow = mHost.findViewById(onHost ? R.id.terminal_dock_edge_glow_fx
            : onCard ? R.id.extra_keys_card_edge_glow_fx : R.id.accessory_edge_glow_fx);
        View surfaceHost = mHost.findViewById(onHost ? R.id.terminal_dock_host
            : onCard ? R.id.extra_keys_card : R.id.accessory_surface_host);
        int surfaceHeightPx = surfaceHost != null ? surfaceHost.getHeight() : 0;
        boolean capsuleDock = onCard ? dockFloats() : hostFloats();
        dressPlankLayers(specular, glow, capsuleDock
            ? resolveDockCapsuleCornerRadiusPx(surfaceHeightPx) : 0f, accent, materialAlpha);
        // Both styles tilt now: the capsule free-floating with a press dip, the edge-to-edge bar
        // hinged at the screen edge and overscanned so its slide cannot open a strip at the sides.
        mDockPlankController.setMotionEnabled(true);
        mDockPlankController.setHingeMode(!capsuleDock);
        mDockPlankController.setReducedMotion(mHost.isReducedMotionEnabled());
        mDockPlankController.setEnabled(true);
    }

    /**
     * Dresses a slab's reactive layers: the specular that rides the touch point and the accent
     * rim glow, at {@code materialAlpha}, the glow cut to {@code radiusPx}. The host's layers and
     * the extra-keys card's ({@link KeysCardDress}) are dressed here.
     */
    void dressPlankLayers(@Nullable View specular, @Nullable View glow, float radiusPx, int accent,
                          float materialAlpha) {
        if (specular != null) {
            specular.setBackground(buildDockSpecularDrawable(accent));
            specular.setAlpha(materialAlpha);
        }
        if (glow instanceof DockEdgeGlowView) {
            DockEdgeGlowView glowView = (DockEdgeGlowView) glow;
            glowView.setAlpha(materialAlpha);
            glowView.setAccentColor(accent);
            glowView.setCornerRadiusPx(radiusPx);
            // Feather the rim into a soft glow instead of a hard outline (API 31+). The view draws
            // its rim inset from the edge so this blur stays inside the rounded clip at the corners.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                float blur = mHost.density() * 7f;
                glow.setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP));
            }
        }
    }

    /** Soft accent-tinted radial specular that rides the touch point across the glass. */
    @NonNull
    private Drawable buildDockSpecularDrawable(int accent) {
        GradientDrawable specular = new GradientDrawable();
        specular.setShape(GradientDrawable.RECTANGLE);
        specular.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        specular.setGradientCenter(0.5f, 0.5f);
        specular.setGradientRadius(mHost.dpToPx(120));
        // Wide and soft so it reads as caught light gliding over glass rather than a painted accent
        // disc under the finger — leaning white on the dark dock, and into shadow on the light one,
        // where a white pool under the finger is a pool of nothing.
        int caught = com.termux.app.chrome.ChromeShade.polarity()
            == com.termux.app.chrome.ChromeInk.Polarity.DARK_INK ? Color.BLACK : Color.WHITE;
        specular.setColors(new int[] {
            mHost.withAlphaComponent(caught, 70),
            mHost.withAlphaComponent(accent, 22),
            mHost.withAlphaComponent(accent, 0)
        });
        specular.setDither(true);
        return specular;
    }
}
