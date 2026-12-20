package com.termux.app;

import android.app.Activity;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.az.AzBarFrame;
import com.termux.app.launcher.az.AzFloatingStripPolicy;
import com.termux.app.launcher.az.AzPinnedRow;
import com.termux.app.launcher.az.AzScrubGesture;
import com.termux.app.place.PlaceLayout;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The A-Z engine: the letters' scrub, the fan of apps beside the thumb and the layers that draw it
 * (az-engine spec). One per window. The letters themselves are a view the Dock stands over the A-Z
 * item's cells; this class owns what a finger on them does: it judges the gesture
 * ({@link AzScrubGesture}, pure), lays out and hit-tests the fan ({@link AzFloatingStripPolicy},
 * {@link com.termux.app.launcher.az.AzStripMatches}), drives the three effect layers and pages the
 * fan at its edges. The activity lends what it alone knows through {@link Host}.
 *
 * <p>The fan has two homes. Letters riding the Dock's Pinned apps row ({@link Host#pinnedRow})
 * fill that row with the letter's apps, as v1 did, and keep them there a while after the lift for a
 * tap; letters standing alone fan a floating strip of their own beside the thumb.
 */
public final class AzEngine {

    /** What the activity lends the engine: the views in use, the place they stand in, and the two things it does for it. */
    public interface Host {
        /** Whether the letters are on (the index serves a place now). */
        boolean indexEnabled();

        /** Whether the launcher's app catalogue is on at all. */
        boolean catalogEnabled();

        /** The letters' view in use: the Dock's, a side column's or the pull tab's; null for none. */
        @Nullable AzScrubRowView row();

        /** How far the pull tab's slide has carried the row from where it rests, px (0 for any other). */
        float rowSlideX();

        float rowSlideY();

        /** The screen edge the letters are docked against; the fan opens away from it. */
        @NonNull PlaceLayout.Edge barEdge();

        /** The suggestion bar: the app data the fan draws on and the focus the scrub hands it. */
        @Nullable SuggestionBarView suggestionBar();

        @Nullable LauncherAzGestureFxView underlay();

        @Nullable LauncherAzGestureFxView overlay();

        @Nullable LauncherAzGestureFxView labelOverlay();

        /** The suggestion bar is not being touched any more. */
        void suggestionBarInteractionEnded();

        /** A double tap on the letters locks the screen, by the method the user chose. */
        void lockScreenFromAzDoubleTap();

        /** Whether a scrub let go on an app opens nothing now (edit mode's miniature shows the letters). */
        default boolean launchesHeld() { return false; }

        /**
         * The Dock's Pinned apps row when the letters ride it, so the fan fills the row; null when
         * the letters stand alone and fan their own floating strip.
         */
        @Nullable default AzPinnedRow pinnedRow() { return null; }
    }

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;
    private final Handler mAzGestureHandler = new Handler(Looper.getMainLooper());
    /**
     * The scrub's decision machine. It owns every mode, threshold and timer the gesture is judged
     * by; this engine owns everything those decisions are applied to: the letter row, the
     * suggestion bar, the three effect layers and the {@code Choreographer} loop below.
     */
    private final AzScrubGesture mAzGesture = new AzScrubGesture(SystemClock::uptimeMillis);
    @Nullable private Choreographer.FrameCallback mAzEdgePagingFrameCallback;
    @Nullable private SuggestionBarView.AzDragFocusResult mAzCurrentFocusResult;
    @Nullable private Runnable mAzOverflowRefreshRunnable;
    private final RectF mAzRowRawBounds = new RectF();
    private final RectF mAppsRowRawBounds = new RectF();
    private final RectF mAzFocusLetterRawBounds = new RectF();
    private final int[] mAzViewLocation = new int[2];
    /**
     * The fan's strip: the rectangle it was drawn at, which is also the icon track handed to the
     * gesture, and the page's artwork, referenced from the budgeted icon store for the length of
     * the scrub and dropped on release.
     */
    private final List<Drawable> mAzStripIcons = new ArrayList<>();
    /** Per-slot focus-ring visuals, parallel to {@link #mAzStripIcons}, resolved alongside it. */
    private final List<FocusOutlineRenderer.Visual> mAzStripVisuals = new ArrayList<>();
    @Nullable private AzFloatingStripPolicy.Strip mAzStrip;
    /** The rectangle the strip was drawn at, which is the gesture's icon track while it stands. */
    private final RectF mAzStripRawBounds = new RectF();
    /** The focused strip slot, mapped back to the screen for the layers that draw it. */
    private final RectF mAzStripFocusRawBounds = new RectF();
    /** What the strip was last laid out for, so an unchanged page costs nothing to re-sync. */
    private char mAzStripSyncedLetter = '\0';
    private int mAzStripSyncedPage = -1;
    private final AzScrubRowView.LetterVisualMetrics mAzLetterVisualMetrics = new AzScrubRowView.LetterVisualMetrics();
    /** How long the letter's apps stay in the Pinned apps row after the lift, for a tap: v1's. */
    static final long PINNED_ROW_KEEP_MS = 5000L;
    /** The Pinned apps row this scrub fills, taken at the finger's down; null fans the strip. */
    @Nullable private AzPinnedRow mAzPinnedRow;
    /** {@link #mAzPinnedRow}'s rectangle on screen: the gesture's icon track while the letters ride it. */
    private final RectF mAzPinnedRowRawBounds = new RectF();
    /** The row that holds the letter's apps now, while the finger is down or in the keep after it. */
    @Nullable private AzPinnedRow mAzPinnedRowShowing;
    /** What the row was last filled with, so an unchanged page is not handed over again. */
    private char mAzPinnedSyncedLetter = '\0';
    private int mAzPinnedSyncedPage = -1;
    private final Runnable mAzPinnedRowKeepEnd = this::clearAzPinnedRow;
    /**
     * Whether the Pinned apps row stands past the letters, towards the edge they are on (the A-Z
     * row ordered above the apps): the finger then slides that way to reach it.
     */
    private boolean mAzPinnedRowOutward;
    /** The fan's state: the letter held, its ranked matches, the page showing, the focus. */
    @Nullable private com.termux.app.launcher.az.AzStripMatches mAzMatches;
    /** What a letter's scrub reports to; the activity wires it to the row it uses. */
    @NonNull private final AzScrubRowView.ScrubCallback mScrubCallback = new AzScrubRowView.ScrubCallback() {
        @Override
        public void onScrub(char letter, int selectionIndex, float touchX, float touchY,
                            float rawX, float rawY, long eventTimeMs,
                            @NonNull AzScrubRowView.GesturePhase phase) {
            handleAzGestureScrub(letter, selectionIndex, touchX, touchY, rawX, rawY, eventTimeMs, phase);
        }

        @Override
        public void onCancel() {
            resetAzGestureState(true);
        }

        @Override
        public void onDoubleTap() {
            mHost.lockScreenFromAzDoubleTap();
        }
    };

    public AzEngine(@NonNull Activity activity, @NonNull Host host) {
        mActivity = activity;
        mHost = host;
    }

    /** The callback a letters' view reports its scrub to. */
    @NonNull
    public AzScrubRowView.ScrubCallback scrubCallback() {
        return mScrubCallback;
    }

    /** Whether a scrub is in progress. */
    public boolean gestureActive() {
        return mAzGesture.isActive();
    }

    @Nullable private AzScrubRowView row() {
        return mHost.row();
    }

    @Nullable private SuggestionBarView bar() {
        return mHost.suggestionBar();
    }

    @Nullable private LauncherAzGestureFxView underlay() {
        return mHost.underlay();
    }

    @Nullable private LauncherAzGestureFxView overlay() {
        return mHost.overlay();
    }

    @Nullable private LauncherAzGestureFxView labelOverlay() {
        return mHost.labelOverlay();
    }

    private void handleAzGestureScrub(
        char letter,
        int selectionIndex,
        float touchX,
        float touchY,
        float rawX,
        float rawY,
        long eventTimeMs,
        @NonNull AzScrubRowView.GesturePhase phase
    ) {
        if (!mHost.indexEnabled() || bar() == null || row() == null) {
            return;
        }

        if (phase == AzScrubRowView.GesturePhase.DOWN) takeAzFanTarget();
        populateAzRowRawBounds();
        populateRawBounds(bar(), mAppsRowRawBounds);
        // The icon track: the Pinned apps row the letters ride, or the floating strip where they
        // stand alone. The strip's band is anchored to the letters, so it does not move as pages change
        // and the gesture can be judged against the rectangle the last sample drew.
        AzScrubGesture.Geometry geometry = azGestureGeometry();
        // Every point the gesture sees is in the canonical frame — a bar along the bottom with the
        // track above it — so its thresholds, corridors and wedges hold on whichever edge the bar
        // is really standing on. touchX/touchY arrive canonical from the bar itself.
        AzBarFrame frame = azBarFrame();
        float canonicalX = frame.canonicalX(rawX, rawY);
        float canonicalY = frame.canonicalY(rawX, rawY);

        AzScrubGesture.Decision decision;
        switch (phase) {
            case DOWN:
                decision = mAzGesture.onDown(letter, selectionIndex, touchX, touchY,
                    canonicalX, canonicalY, eventTimeMs, geometry);
                break;
            case UP:
                decision = mAzGesture.onUp(letter, selectionIndex, touchX, touchY,
                    canonicalX, canonicalY, eventTimeMs, geometry);
                break;
            case MOVE:
            default:
                decision = mAzGesture.onMove(letter, selectionIndex, touchX, touchY,
                    canonicalX, canonicalY, eventTimeMs, geometry);
                break;
        }

        // Whose row the finger is on now, so the letter row ticks only while the letters are what
        // it is choosing; an icon in the row above ticks for itself, per icon.
        row().setLetterHapticTicksSuspended(
            decision.mode != AzScrubGesture.Mode.AZ_TRACKING);

        if (decision.pinnedSymbolReset) {
            bar().clearAzFocusedEntry();
            bar().clearAzPreview();
            // The star asks for the pins: they come back to the row at once.
            clearAzPinnedRow();
            resetAzGestureState(false);
            updateAzOverflowAffordance();
            return;
        }

        // Landing on a letter starts rendering its matches now, so they are ready by release.
        if (phase == AzScrubRowView.GesturePhase.UP) {
            azMatches().endWarm();
        } else if (decision.mode == AzScrubGesture.Mode.AZ_TRACKING) {
            if (phase == AzScrubRowView.GesturePhase.DOWN) azMatches().endWarm();
            warmAzLetter(letter);
        }

        cancelAzOverflowRefresh();
        if (decision.track != null) {
            row().setInteractionMode(decision.track == AzScrubGesture.Track.WAVE
                ? AzScrubRowView.InteractionMode.WAVE_TRACK
                : AzScrubRowView.InteractionMode.INLINE_EMPHASIS_TRACK);
        }
        if (decision.applyLockedInline) {
            Character inlineLetter =
                decision.lockedInlineLetter == AzScrubGesture.Decision.NO_INLINE_LETTER
                    ? null
                    : Character.valueOf(decision.lockedInlineLetter);
            row().setLockedInlineLetter(inlineLetter);
        }
        if (decision.clearFocusedEntry) {
            bar().clearAzFocusedEntry();
        }
        if (decision.persistPreview) {
            if (mAzPinnedRow != null) {
                syncAzPinnedRow(decision.previewLetter, true);
            } else {
                // No strip: the letter matched nothing, so nothing was laid out.
                syncAzStandaloneStrip(decision.previewLetter, true);
            }
        }
        updateAzOverflowAffordance();

        SuggestionBarView.AzDragFocusResult focusResult = null;
        if (decision.requestFocusResolve) {
            focusResult = mAzPinnedRow != null
                ? resolveAzPinnedRowFocus(rawX, rawY)
                : resolveAzStripFocus(rawX, rawY);
        }
        if (labelOverlay() != null && mAzPinnedRow == null) {
            labelOverlay().setFloatingStripFocusedSlot(
                focusResult == null ? -1 : azMatches().focusedSlot());
        }
        mAzCurrentFocusResult = focusResult;
        updateAzOverlayState(focusResult, decision.overlayLetter);
        updateAzEdgePagingLoop(focusResult);

        if (decision.releasing) {
            boolean launched = false;
            if (decision.mode == AzScrubGesture.Mode.ICON_TRACKING_LOCKED
                && focusResult != null && focusResult.hasFocusEntry() && !mHost.launchesHeld()) {
                if (labelOverlay() != null) {
                    labelOverlay().dismissFocusedAppPreviewForLaunch();
                }
                launched = bar().launchAzStripEntry(focusResult.entry);
            }
            if (launched) {
                clearAzPinnedRow();
            } else if (mAzPinnedRowShowing != null) {
                // As v1's row did: the letter's apps stay for a tap, then the pins come back.
                mAzGestureHandler.removeCallbacks(mAzPinnedRowKeepEnd);
                mAzGestureHandler.postDelayed(mAzPinnedRowKeepEnd, PINNED_ROW_KEEP_MS);
            }
            resetAzGestureState(false);
            updateAzOverflowAffordance();
            if (!launched) {
                scheduleAzOverflowRefresh();
            }
        }
    }
    /**
     * Where this scrub's fan goes, decided once as the finger comes down: the Pinned apps row when
     * the host lends one that is on screen, else the floating strip. A row still holding the last
     * scrub's apps keeps them, since the new letter replaces them; anything else gets its pins back.
     */
    private void takeAzFanTarget() {
        mAzGestureHandler.removeCallbacks(mAzPinnedRowKeepEnd);
        AzPinnedRow row = mHost.pinnedRow();
        mAzPinnedRow = row != null && row.boundsOnScreen(mAzPinnedRowRawBounds) ? row : null;
        if (mAzPinnedRow == null) mAzPinnedRowRawBounds.setEmpty();
        mAzPinnedRowOutward = false;
        if (mAzPinnedRow != null) {
            populateAzRowRawBounds();
            if (!mAzRowRawBounds.isEmpty()) {
                AzBarFrame frame = azBarFrame();
                AzScrubGesture.Bounds track = frame.toCanonical(toAzBounds(mAzPinnedRowRawBounds));
                AzScrubGesture.Bounds letters = frame.toCanonical(toAzBounds(mAzRowRawBounds));
                // The canonical frame has the bar along the bottom: a track lower than the letters
                // is past them, towards the edge.
                mAzPinnedRowOutward = track.top + track.bottom > letters.top + letters.bottom;
            }
        }
        if (row() != null) row().setPreviewTrackOutward(mAzPinnedRowOutward);
        if (mAzPinnedRowShowing != null && mAzPinnedRowShowing != mAzPinnedRow) clearAzPinnedRow();
        // A row that gave its pins back by itself holds nothing of the last scrub's any more.
        if (mAzPinnedRowShowing != null && !mAzPinnedRowShowing.holdsApps()) {
            mAzPinnedRowShowing = null;
            mAzPinnedSyncedLetter = '\0';
            mAzPinnedSyncedPage = -1;
        }
    }

    /**
     * Fills the Pinned apps row with the page of the letter's apps the fan is on; a letter with none
     * gives the row its pins back.
     *
     * @param refreshMatches false to show another page of the letter already matched
     */
    private void syncAzPinnedRow(char letter, boolean refreshMatches) {
        AzPinnedRow row = mAzPinnedRow;
        if (row == null) return;
        if (refreshMatches) azMatches().preview(letter, Math.max(1, row.capacity()));
        char normalized = Character.toUpperCase(letter);
        int page = azMatches().pageIndex();
        // A touch sample per frame mostly lands on the letter the last one did: no hand-over then.
        // The row may have given its pins back on its own since; then it is filled again.
        if (mAzPinnedRowShowing == row && row.holdsApps() && normalized == mAzPinnedSyncedLetter
            && page == mAzPinnedSyncedPage) {
            return;
        }
        List<com.termux.app.launcher.model.LauncherAppEntry> pageApps = azMatches().visible();
        if (pageApps.isEmpty()) {
            clearAzPinnedRow();
            return;
        }
        row.show(new ArrayList<>(pageApps));
        mAzPinnedRowShowing = row;
        mAzPinnedSyncedLetter = normalized;
        mAzPinnedSyncedPage = page;
        // The row's cells were just re-placed; its band is read again for the icon track.
        if (!row.boundsOnScreen(mAzPinnedRowRawBounds)) mAzPinnedRowRawBounds.setEmpty();
    }

    /** Puts the pins back in the row the letter's apps were standing in, if any. */
    private void clearAzPinnedRow() {
        mAzGestureHandler.removeCallbacks(mAzPinnedRowKeepEnd);
        AzPinnedRow showing = mAzPinnedRowShowing;
        mAzPinnedRowShowing = null;
        mAzPinnedSyncedLetter = '\0';
        mAzPinnedSyncedPage = -1;
        if (showing != null) showing.show(new ArrayList<>());
    }

    /** What the finger at a screen point is on over the Pinned apps row filled with the letter's apps. */
    @NonNull
    private SuggestionBarView.AzDragFocusResult resolveAzPinnedRowFocus(float screenX, float screenY) {
        AzPinnedRow row = mAzPinnedRow;
        List<com.termux.app.launcher.model.LauncherAppEntry> visible = azMatches().visible();
        RectF icon = new RectF();
        int slot = row == null || mAzPinnedRowShowing != row || !row.holdsApps()
            ? -1 : row.slotAt(screenX, screenY, icon);
        com.termux.app.launcher.model.LauncherAppEntry entry =
            slot >= 0 && slot < visible.size() ? visible.get(slot) : null;
        boolean paged = azMatches().pageCount() > 1;
        int edge = AzFloatingStripPolicy.edgeAt(mAzPinnedRowRawBounds.left, mAzPinnedRowRawBounds.right,
            screenX, paged, mActivity.getResources().getDisplayMetrics().density);
        int barEdge = edge == AzFloatingStripPolicy.EDGE_LEFT ? SuggestionBarView.AZ_EDGE_LEFT
            : edge == AzFloatingStripPolicy.EDGE_RIGHT ? SuggestionBarView.AZ_EDGE_RIGHT
            : SuggestionBarView.AZ_EDGE_NONE;
        return new SuggestionBarView.AzDragFocusResult(entry, entry == null ? null : icon, null, null,
            null, barEdge, paged, paged);
    }

    /**
     * Re-lays the standalone index's floating strip for what the letter matches now, hands the
     * rectangle to the view that draws it and to the suggestion bar that hit-tests it, and returns
     * it so the next touch sample can use it as the gesture's icon track.
     *
     * @param refreshMatches false to re-lay the strip the letter already matched, without filtering
     * @return the strip, or null when the letter has no matches to show
     */
    @Nullable
    private AzFloatingStripPolicy.Strip syncAzStandaloneStrip(char letter, boolean refreshMatches) {
        LauncherAzGestureFxView host = labelOverlay();
        if (bar() == null || row() == null || host == null
            || row().getWidth() <= 0 || row().getHeight() <= 0) {
            return null;
        }
        // Measured against the letters, not the overlay that draws it: the overlay rests GONE and
        // has no width until something puts it on screen, and the strip is what would do that. The
        // band is laid out on the screen, because that is the only space in which "away from the
        // bar" and "towards the middle" are the same direction on all four edges.
        float density = mActivity.getResources().getDisplayMetrics().density;
        AzBarFrame frame = azBarFrame();
        AzScrubGesture.Bounds bar = azBarScreenBounds();
        AzScrubGesture.Bounds canvas = azStripCanvasBounds(bar);
        int slots = AzFloatingStripPolicy.slotsForLength(
            AzFloatingStripPolicy.availableLengthPx(mHost.barEdge(), bar, canvas, density), density);
        if (refreshMatches) {
            azMatches().preview(letter, slots);
        }
        // A scrub delivers a touch sample per frame and most of them land on the letter the last
        // one did. Re-resolving artwork and re-pushing the strip for an unchanged page would put a
        // handful of allocations on every frame of the gesture, so it is skipped.
        char normalized = Character.toUpperCase(letter);
        int page = azMatches().pageIndex();
        if (mAzStrip != null && normalized == mAzStripSyncedLetter && page == mAzStripSyncedPage) {
            return mAzStrip;
        }
        List<com.termux.app.launcher.model.LauncherAppEntry> entries = azMatches().visible();
        // The band follows the letter the thumb is holding, so the matches appear next to the
        // finger rather than in the middle of the bar. Only re-read here, when the letter or the
        // page changes — never per touch sample.
        float anchorX = (bar.left + bar.right) * 0.5f;
        float anchorY = (bar.top + bar.bottom) * 0.5f;
        RectF letterGlass = new RectF();
        row().getLetterFocusBoundsOnScreen(normalized, letterGlass);
        if (!letterGlass.isEmpty()) {
            anchorX = letterGlass.centerX();
            anchorY = letterGlass.centerY();
        }
        AzFloatingStripPolicy.Strip strip = entries.isEmpty() ? null : AzFloatingStripPolicy.layout(
            mHost.barEdge(), bar, canvas, anchorX, anchorY, entries.size(), density);
        if (strip == null) {
            clearAzStandaloneStrip();
            return null;
        }
        mAzStrip = strip;
        mAzStripSyncedLetter = normalized;
        mAzStripSyncedPage = page;
        // The band is already on screen, which is where the layers that draw it, the finger that
        // hit-tests it and the bubble that names its focused icon all live.
        mAzStripRawBounds.set(strip.left, strip.top, strip.right, strip.bottom);
        azMatches().setGeometry(strip);
        // Artwork straight from the budgeted icon store the row draws from — referenced, never
        // copied, and dropped again on release. The focus-ring visual for each slot is resolved
        // alongside it and shares the row's own cache, so re-showing an already-outlined icon
        // costs nothing beyond the list add.
        mAzStripIcons.clear();
        mAzStripVisuals.clear();
        int stripIconSizePx = Math.round(strip.iconSizePx);
        for (com.termux.app.launcher.model.LauncherAppEntry entry : entries) {
            Drawable artwork = com.termux.app.launcher.data.LauncherAppDataProvider
                .artworkFor(mActivity, entry);
            Drawable icon = artwork != null ? artwork : mActivity.getPackageManager().getDefaultActivityIcon();
            mAzStripIcons.add(icon);
            mAzStripVisuals.add(bar().resolveFocusOutlineVisual(icon, stripIconSizePx));
        }
        host.setBarFrame(frame);
        host.setFloatingStrip(strip, mAzStripIcons, mAzStripVisuals);
        host.setRowBounds(mAzStripRawBounds);
        return strip;
    }
    @NonNull
    public com.termux.app.launcher.az.AzStripMatches azMatches() {
        if (mAzMatches == null) {
            mAzMatches = new com.termux.app.launcher.az.AzStripMatches(
                new com.termux.app.launcher.az.AzStripMatches.Source() {
                    @Override public boolean ready() {
                        com.termux.app.launcher.data.LauncherAppDataProvider provider =
                            com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(mActivity);
                        if (provider.hasLoadedApps()) return true;
                        // Cold start: warm the catalogue and let the next touch sample pick the matches up.
                        provider.warmAsync(null);
                        return false;
                    }

                    @NonNull
                    @Override public List<com.termux.app.launcher.model.LauncherAppEntry> ranked(char letter) {
                        return bar() == null ? new ArrayList<>()
                            : bar().rankedAzCandidates(letter);
                    }
                });
        }
        return mAzMatches;
    }
    /** Renders the first page of the letter's matches ahead of the finger letting go. */
    private void warmAzLetter(char letter) {
        if (bar() == null || letter == AzScrubRowView.PINNED_APPS_SYMBOL) return;
        float density = mActivity.getResources().getDisplayMetrics().density;
        List<com.termux.app.launcher.model.LauncherAppEntry> page = azMatches().warm(letter,
            azMatches().slots() > 1 ? azMatches().slots() : AzFloatingStripPolicy.MAX_SLOTS);
        if (!page.isEmpty()) {
            bar().prefetchRenderedIcons(page,
                Math.round(AzFloatingStripPolicy.ICON_SIZE_DP * density));
        }
    }
    /** What the finger at a screen point is on over the floating fan, in the row's own vocabulary. */
    @NonNull
    private SuggestionBarView.AzDragFocusResult resolveAzStripFocus(float screenX, float screenY) {
        com.termux.app.launcher.az.AzStripMatches.Pick pick = azMatches().pick(screenX, screenY,
            mActivity.getResources().getDisplayMetrics().density);
        int edge = pick.edge == AzFloatingStripPolicy.EDGE_LEFT ? SuggestionBarView.AZ_EDGE_LEFT
            : pick.edge == AzFloatingStripPolicy.EDGE_RIGHT ? SuggestionBarView.AZ_EDGE_RIGHT
            : SuggestionBarView.AZ_EDGE_NONE;
        RectF bounds = pick.entry == null ? null
            : new RectF(pick.iconLeft, pick.iconTop, pick.iconRight, pick.iconBottom);
        return new SuggestionBarView.AzDragFocusResult(pick.entry, bounds, null, null, null, edge,
            pick.paged, pick.paged);
    }
    private void clearAzStandaloneStrip() {
        mAzStrip = null;
        mAzStripSyncedLetter = '\0';
        mAzStripSyncedPage = -1;
        mAzStripRawBounds.setEmpty();
        mAzStripIcons.clear();
        mAzStripVisuals.clear();
        if (bar() != null) {
            azMatches().clear();
        }
        if (labelOverlay() != null) {
            labelOverlay().setFloatingStrip(null, null);
        }
    }
    /**
     * The layout the scrub is judged against. The row rectangles are the {@code isShown()}-gated
     * ones already populated for the FX layers; the letter row's own position and height are read
     * ungated, because that is what the anchor arithmetic and the row-height thresholds used before
     * the gesture moved out of here.
     *
     * The icon track is the Pinned apps row the letters ride, or the floating strip's band where
     * they stand alone; both open away from the bar.
     */
    @NonNull
    private AzScrubGesture.Geometry azGestureGeometry() {
        AzBarFrame frame = azBarFrame();
        float azRowLeftRaw = 0f;
        float azRowTopRaw = 0f;
        float azRowHeightPx = 0f;
        if (row() != null) {
            AzScrubGesture.Bounds bar = frame.toCanonical(azBarScreenBounds());
            azRowLeftRaw = bar.left;
            // The band's own face, the one the track is on, which is the canonical top on every
            // edge because the chin always lands on the side the bar stands on.
            azRowTopRaw = bar.top;
            // The letters' band, not the view: the chin beside them is touchable space, and the
            // anchor arithmetic and the row-height thresholds below are all about where letters are.
            azRowHeightPx = row().letterBandThicknessPx();
        }
        return new AzScrubGesture.Geometry(azRowLeftRaw, azRowTopRaw, azRowHeightPx,
            0f,
            frame.toCanonical(toAzBounds(mAzRowRawBounds)),
            frame.toCanonical(toAzBounds(
                mAzPinnedRow != null ? mAzPinnedRowRawBounds : mAzStripRawBounds)),
            AzScrubGesture.Bounds.EMPTY,
            mActivity.getResources().getDisplayMetrics().density,
            // The strip grows away from the bar; the row the letters ride is on whichever side the
            // layout put it.
            mAzPinnedRow != null && mAzPinnedRowOutward ? -AzScrubGesture.FAN_SIGN : AzScrubGesture.FAN_SIGN);
    }
    /**
     * The room the floating strip is allowed to take, in screen coordinates like the bar it is
     * measured against: the bar's own span along itself, and the launcher's whole window across
     * it. The window is not the display in split screen or freeform, so its origin is read from
     * the root view on screen rather than assumed to be (0, 0).
     */
    @NonNull
    private AzScrubGesture.Bounds azStripCanvasBounds(@NonNull AzScrubGesture.Bounds bar) {
        android.util.DisplayMetrics metrics = mActivity.getResources().getDisplayMetrics();
        View root = mActivity.getWindow() != null ? mActivity.getWindow().getDecorView() : null;
        int[] origin = mAzViewLocation;
        float width = metrics.widthPixels;
        float height = metrics.heightPixels;
        float originX = 0f;
        float originY = 0f;
        if (root != null) {
            root.getLocationOnScreen(origin);
            originX = origin[0];
            originY = origin[1];
            if (root.getWidth() > 0) width = root.getWidth();
            if (root.getHeight() > 0) height = root.getHeight();
        }
        return AzFloatingStripPolicy.canvasBounds(mHost.barEdge().isOnSide(), bar, originX, originY,
            width, height);
    }
    /** The bar's own rectangle on screen, whether or not it is shown. */
    @NonNull
    private AzScrubGesture.Bounds azBarScreenBounds() {
        if (row() == null) return AzScrubGesture.Bounds.EMPTY;
        row().getLocationOnScreen(mAzViewLocation);
        // Where the bar rests, not where the pull tab's slide has carried it this frame.
        float left = mAzViewLocation[0] - azRowSlideX();
        float top = mAzViewLocation[1] - azRowSlideY();
        return new AzScrubGesture.Bounds(left, top, left + row().getWidth(),
            top + row().getHeight());
    }
    @NonNull
    private static AzScrubGesture.Bounds toAzBounds(@NonNull RectF bounds) {
        return bounds.isEmpty()
            ? AzScrubGesture.Bounds.EMPTY
            : new AzScrubGesture.Bounds(bounds.left, bounds.top, bounds.right, bounds.bottom);
    }
    @NonNull
    private static AzScrubGesture.Edge toAzEdge(int edge) {
        if (edge == SuggestionBarView.AZ_EDGE_LEFT) return AzScrubGesture.Edge.LEFT;
        if (edge == SuggestionBarView.AZ_EDGE_RIGHT) return AzScrubGesture.Edge.RIGHT;
        return AzScrubGesture.Edge.NONE;
    }
    private void updateAzOverlayState(@Nullable SuggestionBarView.AzDragFocusResult focusResult, char activeLetter) {
        if (!mHost.indexEnabled()) {
            return;
        }
        if (underlay() == null && overlay() == null) {
            return;
        }
        populateAzRowRawBounds();
        populateRawBounds(bar(), mAppsRowRawBounds);
        applyAzFxRowBounds();
        LauncherAzGestureFxView.InteractionMode interactionMode =
            mAzGesture.mode() == AzScrubGesture.Mode.ICON_TRACKING_LOCKED
                ? LauncherAzGestureFxView.InteractionMode.ICON_TRACK_LOCKED
                : LauncherAzGestureFxView.InteractionMode.LETTER_TRACK;
        RectF focusBounds;
        if (interactionMode == LauncherAzGestureFxView.InteractionMode.LETTER_TRACK && row() != null) {
            mAzLetterVisualMetrics.clear();
            boolean hasMetrics = row().getLetterVisualMetricsOnScreen(Character.toUpperCase(activeLetter), mAzLetterVisualMetrics);
            if (hasMetrics) {
                mAzFocusLetterRawBounds.set(mAzLetterVisualMetrics.glassBoundsRaw);
                focusBounds = mAzFocusLetterRawBounds;
            } else {
                mAzFocusLetterRawBounds.setEmpty();
                focusBounds = null;
            }
        } else if (focusResult != null && focusResult.iconBounds != null) {
            // The strip is laid out and hit-tested on the screen, so its focused slot already is
            // the rectangle the ring is drawn round.
            mAzStripFocusRawBounds.set(focusResult.iconBounds);
            focusBounds = mAzStripFocusRawBounds;
        } else {
            focusBounds = focusResult == null ? null : focusResult.iconBounds;
        }
        if (overlay() != null) {
            overlay().setFocusedIconOutline(
                focusResult == null ? null : focusResult.iconOutlineVisual,
                focusResult == null ? null : focusResult.iconOutlineBounds
            );
        }
        // The matches' own pages are the row's ticks, drawn by the strip that rides with the row.
        if (bar() != null) bar().publishPageTicks();

        applyAzFxDrag(
            mAzGesture.isActive(),
            azGestureScreenX(),
            focusBounds,
            interactionMode
        );
        Drawable focusedIcon = interactionMode == LauncherAzGestureFxView.InteractionMode.ICON_TRACK_LOCKED
            && focusResult != null
            && focusResult.entry != null
            ? com.termux.app.launcher.data.LauncherAppDataProvider.artworkFor(mActivity, focusResult.entry)
            : null;
        if (focusedIcon == null && interactionMode == LauncherAzGestureFxView.InteractionMode.ICON_TRACK_LOCKED
            && focusResult != null && focusResult.entry != null) {
            focusedIcon = mActivity.getPackageManager().getDefaultActivityIcon();
        }
        String focusedLabel = interactionMode == LauncherAzGestureFxView.InteractionMode.ICON_TRACK_LOCKED
            && focusResult != null
            && focusResult.entry != null
            ? focusResult.entry.label
            : null;
        applyAzFxFocusedAppIcon(focusedIcon, focusedLabel);
    }
    public void populateRawBounds(@Nullable View view, @NonNull RectF out) {
        if (view == null || !view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0) {
            out.setEmpty();
            return;
        }
        view.getLocationOnScreen(mAzViewLocation);
        out.set(mAzViewLocation[0], mAzViewLocation[1],
            mAzViewLocation[0] + view.getWidth(), mAzViewLocation[1] + view.getHeight());
    }
    public void updateAzOverflowAffordance() {
        if (!mHost.catalogEnabled()) {
            resetAzOverflowAffordanceState();
            return;
        }
        if ((underlay() == null && overlay() == null) || bar() == null) {
            return;
        }
        populateAzRowRawBounds();
        populateRawBounds(bar(), mAppsRowRawBounds);
        applyAzFxRowBounds();
        // The page ticks are the row's own strip now, on whichever edge it stands; nothing here
        // draws them. What is left is where the FX layers position themselves.
        if (bar() != null) bar().publishPageTicks();
    }
    /**
     * The row every FX layer positions itself against. Standing alone, the strip is that row for
     * the layer that draws it — that is what puts the preview bubble above the strip rather than
     * above an apps row which is not there.
     */
    private void applyAzFxRowBounds() {
        // The strip always floats away from the bar; the Pinned apps row may stand past the letters.
        boolean outward = mAzPinnedRow != null && mAzPinnedRowOutward;
        if (underlay() != null) {
            underlay().setRowBounds(mAppsRowRawBounds);
            underlay().setPreviewTrackOutward(outward);
        }
        if (overlay() != null) {
            overlay().setRowBounds(mAppsRowRawBounds);
            overlay().setPreviewTrackOutward(outward);
        }
        if (labelOverlay() != null) {
            // The name reads over whichever band holds the apps.
            labelOverlay().setRowBounds(mAzPinnedRow != null ? mAzPinnedRowRawBounds : mAzStripRawBounds);
            labelOverlay().setPreviewTrackOutward(outward);
        }
    }
    public void resetAzOverflowAffordanceState() {
        mHost.suggestionBarInteractionEnded();
        if (underlay() != null) {
            underlay().clearDrag();
            underlay().setVisibility(View.GONE);
        }
        if (overlay() != null) {
            overlay().clearDrag();
            overlay().setVisibility(View.GONE);
        }
        if (labelOverlay() != null) {
            labelOverlay().clearDrag();
            labelOverlay().setVisibility(View.GONE);
        }
    }
    /**
     * Standing alone, only the layer that hosts the strip is told about the focus: it draws the
     * strip, the ring on it and the preview bubble above it, so the other two would only paint a
     * second ring over the first.
     */
    private void applyAzFxDrag(boolean active, float rawX, @Nullable RectF focusedBoundsRaw,
                               @NonNull LauncherAzGestureFxView.InteractionMode mode) {
        RectF sharedBounds = null;
        if (underlay() != null) {
            underlay().updateDrag(active, rawX, sharedBounds, mode);
        }
        if (overlay() != null) {
            overlay().updateDrag(active, rawX, sharedBounds, mode);
        }
        if (labelOverlay() != null) {
            labelOverlay().updateDrag(active, rawX, focusedBoundsRaw, mode);
        }
    }
    private void applyAzFxFocusedAppIcon(@Nullable Drawable icon, @Nullable String label) {
        if (underlay() != null) {
            underlay().setFocusedAppPreviewIcon(null);
            underlay().setFocusedAppPreviewLabel(null);
        }
        if (overlay() != null) {
            overlay().setFocusedAppPreviewIcon(null);
            overlay().setFocusedAppPreviewLabel(null);
        }
        if (labelOverlay() != null) {
            labelOverlay().setFocusedAppPreviewLabel(label);
            labelOverlay().setFocusedAppPreviewIcon(icon);
        }
    }
    private void updateAzEdgePagingLoop(@Nullable SuggestionBarView.AzDragFocusResult focusResult) {
        if (!mHost.indexEnabled() || focusResult == null || bar() == null) {
            stopAzEdgePagingLoop();
            return;
        }
        AzScrubGesture.EdgeIntake intake =
            mAzGesture.onEdgeFocus(toAzEdge(focusResult.edge), mAzEdgePagingFrameCallback != null);
        switch (intake.action) {
            case STOP:
                stopAzEdgePagingLoop();
                return;
            case SUPPRESS:
            case CONTINUE:
                applyAzFxEdgeDwellProgress(intake.dwellProgress, azGestureScreenX(), azGestureScreenY());
                return;
            case START:
            default:
                break;
        }
        // The machine has already dropped the edge it was dwelling on; the frame callback is the
        // only half of the old loop this activity still owns.
        cancelAzEdgePagingFrameCallback();
        applyAzFxEdgeDwellProgress(intake.dwellProgress, azGestureScreenX(), azGestureScreenY());
        mAzEdgePagingFrameCallback = frameTimeNanos -> {
                if (!mAzGesture.isActive() || bar() == null) {
                    stopAzEdgePagingLoop();
                    return;
                }
                SuggestionBarView.AzDragFocusResult fresh = resolveAzFocusAtLastPoint();
                AzScrubGesture.EdgeFrame frame = mAzGesture.onEdgeFrame(toAzEdge(fresh.edge));
                if (frame.action == AzScrubGesture.FrameAction.REFOCUS) {
                    mAzCurrentFocusResult = fresh;
                    updateAzOverlayState(fresh, mAzGesture.lockedLetter());
                    updateAzEdgePagingLoop(fresh);
                    return;
                }
                applyAzFxEdgeDwellProgress(frame.dwellProgress, azGestureScreenX(), azGestureScreenY());
                if (frame.action == AzScrubGesture.FrameAction.WAIT) {
                    postNextAzEdgePagingFrame();
                    return;
                }
                boolean changed = requestAzPageDelta(frame.pageDelta);
                if (changed) {
                    if (labelOverlay() != null) {
                        labelOverlay().playFocusedAppPreviewSettle();
                    }
                    updateAzOverflowAffordance();
                }
                mAzEdgePagingFrameCallback = null;
                applyAzFxEdgeDwellProgress(0f, azGestureScreenX(), azGestureScreenY());
                mAzGestureHandler.postDelayed(() -> {
                    if (!mAzGesture.isActive() || bar() == null) return;
                    SuggestionBarView.AzDragFocusResult afterSwitch = resolveAzFocusAtLastPoint();
                    mAzCurrentFocusResult = afterSwitch;
                    updateAzOverlayState(afterSwitch, mAzGesture.lockedLetter());
                    updateAzEdgePagingLoop(afterSwitch);
                }, AzScrubGesture.EDGE_PAGE_REPEAT_INTERVAL_MS);
        };
        postNextAzEdgePagingFrame();
    }
    /**
     * Focus for the point the gesture last saw, over whichever surface is holding the matches. The
     * edge-paging loop re-resolves without a fresh touch sample, so it asks through here.
     */
    @NonNull
    private SuggestionBarView.AzDragFocusResult resolveAzFocusAtLastPoint() {
        // Both surfaces are hit-tested on the screen; the gesture remembers its last point in the
        // canonical frame, so it comes back through the transform first.
        if (mAzPinnedRow != null) {
            return resolveAzPinnedRowFocus(azGestureScreenX(), azGestureScreenY());
        }
        SuggestionBarView.AzDragFocusResult result = resolveAzStripFocus(
            azGestureScreenX(), azGestureScreenY());
        if (labelOverlay() != null) {
            labelOverlay().setFloatingStripFocusedSlot(azMatches().focusedSlot());
        }
        return result;
    }
    /** One page flip of whichever surface is holding the matches. */
    private boolean requestAzPageDelta(int pageDelta) {
        if (!azMatches().pageBy(pageDelta)) {
            return false;
        }
        // A flipped page is a different set of icons in the same band: re-lay it and re-push the
        // artwork, without re-filtering a letter that has not changed.
        if (mAzPinnedRow != null) {
            syncAzPinnedRow(mAzGesture.lockedLetter(), false);
        } else {
            syncAzStandaloneStrip(mAzGesture.lockedLetter(), false);
        }
        return true;
    }
    private void postNextAzEdgePagingFrame() {
        if (mAzEdgePagingFrameCallback != null) {
            Choreographer.getInstance().postFrameCallback(mAzEdgePagingFrameCallback);
        }
    }
    private void cancelAzEdgePagingFrameCallback() {
        if (mAzEdgePagingFrameCallback != null) {
            Choreographer.getInstance().removeFrameCallback(mAzEdgePagingFrameCallback);
            mAzEdgePagingFrameCallback = null;
        }
    }
    public void stopAzEdgePagingLoop() {
        cancelAzEdgePagingFrameCallback();
        mAzGesture.stopEdgePaging();
        applyAzFxEdgeDwellProgress(0f, azGestureScreenX(), azGestureScreenY());
    }
    /** The dwell bloom belongs on whichever layer is drawing the icons the dwell will page. */
    private void applyAzFxEdgeDwellProgress(float progress, float rawX, float rawY) {
        if (underlay() != null) {
            underlay().setEdgeDwellProgress(0f, rawX, rawY);
        }
        if (overlay() != null) {
            overlay().setEdgeDwellProgress(0f, rawX, rawY);
        }
        if (labelOverlay() != null) {
            labelOverlay().setEdgeDwellProgress(progress, rawX, rawY);
        }
    }
    private void scheduleAzOverflowRefresh() {
        if (!mHost.indexEnabled()) {
            return;
        }
        cancelAzOverflowRefresh();
        mAzOverflowRefreshRunnable = this::updateAzOverflowAffordance;
        mAzGestureHandler.postDelayed(mAzOverflowRefreshRunnable, AzScrubGesture.PREVIEW_TIMEOUT_REFRESH_MS);
    }
    public void cancelAzOverflowRefresh() {
        if (mAzOverflowRefreshRunnable != null) {
            mAzGestureHandler.removeCallbacks(mAzOverflowRefreshRunnable);
            mAzOverflowRefreshRunnable = null;
        }
    }
    public void resetAzGestureState(boolean clearPreview) {
        stopAzEdgePagingLoop();
        cancelAzOverflowRefresh();
        mAzGesture.reset();
        mAzCurrentFocusResult = null;
        // The strip's artwork is only borrowed from the icon store for the length of a scrub.
        clearAzStandaloneStrip();
        // A scrub cut short gives the row its pins back; a lift leaves them to the keep's timer.
        if (clearPreview) clearAzPinnedRow();
        mAzPinnedRow = null;
        mAzPinnedRowRawBounds.setEmpty();
        mAzPinnedRowOutward = false;
        if (row() != null) {
            row().setPreviewTrackOutward(false);
            row().setInteractionMode(AzScrubRowView.InteractionMode.WAVE_TRACK);
            row().setLockedInlineLetter(null);
            // The row owns the letter tick again; nothing is holding it now.
            row().setLetterHapticTicksSuspended(false);
        }
        if (bar() != null) {
            bar().clearAzFocusedEntry();
        }
        if (underlay() != null) {
            underlay().clearDrag();
        }
        if (overlay() != null) {
            overlay().clearDrag();
        }
        if (labelOverlay() != null) {
            labelOverlay().clearDrag();
        }
        if (clearPreview && bar() != null) {
            bar().clearAzPreviewIfShowing();
        }
    }
    /**
     * The letters' rectangle as the scrub measures it: where the view stands on the screen, less
     * whatever part of the pull tab's slide is still in flight, so a finger that took the tab is
     * judged against the bar where it is about to stand rather than where the spring has it now.
     */
    private void populateAzRowRawBounds() {
        populateRawBounds(row(), mAzRowRawBounds);
        if (mAzRowRawBounds.isEmpty()) return;
        mAzRowRawBounds.offset(-azRowSlideX(), -azRowSlideY());
    }
    private float azRowSlideX() {
        return mHost.rowSlideX();
    }
    private float azRowSlideY() {
        return mHost.rowSlideY();
    }
    /**
     * The map between the canonical bottom-bar frame the whole scrub is written in and the screen
     * it is happening on. Built from the edge actually applied, so it agrees with the views that
     * are laid out rather than with what the place is about to ask for.
     */
    @NonNull
    public AzBarFrame azBarFrame() {
        android.util.DisplayMetrics metrics = mActivity.getResources().getDisplayMetrics();
        return AzBarFrame.of(mHost.barEdge(), metrics.widthPixels, metrics.heightPixels);
    }
    /** Where the gesture's last point was on screen; the FX layers draw from that, not the frame. */
    private float azGestureScreenX() {
        return azBarFrame().screenX(mAzGesture.lastRawX(), mAzGesture.lastRawY());
    }
    private float azGestureScreenY() {
        return azBarFrame().screenY(mAzGesture.lastRawX(), mAzGesture.lastRawY());
    }
    /** TalkBack activated the strip on a letter: its first app opens. */
    public void openFirstAppOf(char letter) {
        if (bar() == null) return;
        com.termux.app.launcher.az.AzStripMatches matches = azMatches();
        if (!matches.preview(letter, AzFloatingStripPolicy.MAX_SLOTS)) return;
        List<com.termux.app.launcher.model.LauncherAppEntry> first = matches.visible();
        if (!first.isEmpty()) bar().launchAzStripEntry(first.get(0));
        matches.clear();
    }
}
