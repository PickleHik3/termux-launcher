package com.termux.app.controlbar;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;

import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.icon.AppDeckArtRenderer;
import com.termux.app.launcher.icon.AppDeckBead;
import com.termux.app.launcher.icon.AppDeckGeometry;
import com.termux.app.launcher.notifications.NotificationDots;

/**
 * Draws Home's App deck (control bar refinement, "Home bar"): the deck's plane and the tools
 * pill's, the pinned apps' masked icons with their contact shadow, reflections and notification
 * beads, and the page line on the deck's bottom border. It draws what {@link AppDeckLayout.Geometry} placed; it never lays
 * out.
 *
 * <p>From Android 10 the icons are recorded once into display lists of their own: a node per icon
 * (so a press scales one), on a strip node (so a page swipe translates it), inside a pane node
 * clipped to the deck's rounded plane (so reflections never leave the deck). A swipe or a press
 * then changes only a node's translation or scale; the icons are recorded again only after
 * {@link #invalidateContent} (new icons, pages, beads or art). Below 10 the same routine draws
 * them straight onto the bar's canvas. The page line is a rect or two drawn straight every frame
 * the bar draws, since its lit stretch travels with the swipe.
 */
final class DeckDrawer {

    /** What the deck shows, read when it is recorded. */
    interface Source {
        int appCount();

        @NonNull ControlBarView.PinnedApp app(int index);

        @Nullable AppDeckArt art(int index);

        @Nullable Bitmap shadow();

        @Nullable AppDeckBead bead();

        boolean dot(int index);

        /** Whether reflections are drawn: off under battery saver and the system's contrast asks. */
        boolean reflections();
    }

    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mPlane = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mBitmap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    @NonNull private final Paint mReflection = new Paint(Paint.FILTER_BITMAP_FLAG);
    @NonNull private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final GlyphInk mGlyphs = new GlyphInk();
    /** The deck holds a glyph as recorded, in {@link #mGlyphInk}: only then does an ink that moves record it again. */
    private boolean mHoldsGlyph;
    private int mGlyphInk;
    @NonNull private final RectF mRect = new RectF();
    @NonNull private final Path mClip = new Path();
    @NonNull private final float[] mDotXY = new float[2];
    /**
     * The deck's display lists (Android 10 on): the pane, its strip and a node per icon. Typed
     * as Object so the class still loads where RenderNode is not.
     */
    @Nullable private Object mWindowNode;
    @Nullable private Object mStripNode;
    @NonNull private Object[] mIconNodes = new Object[0];
    /** The icon node whose scale is not 1, so a new press can put it back. */
    private int mScaledNode = -1;
    private boolean mDirty = true;
    /**
     * An app carried over the deck: each icon's sideways shift around the gap, in px (the view's
     * array, read at draw; null for none), and the lifted icon hidden in its slot (-1 none).
     */
    @Nullable private float[] mShifts;
    private int mShiftCount;
    private int mHidden = -1;
    /** Icons picked into a carry held elsewhere, hidden in their slots (the view's array; null none). */
    @Nullable private boolean[] mPicked;
    private int mPickedCount;
    /** The icon nodes still carry a shift or a hide, to be put back once the carry ends. */
    private boolean mNodesShifted;
    /**
     * A pin arriving from the App menu ({@link DeckArrival}): each icon's offset from its place
     * (the view's array; null for none), and the arriving icon's scale and opacity.
     */
    @Nullable private float[] mArrivalOffsets;
    private int mArrivalCount;
    private int mArriving = -1;
    private float mArrivingScale = 1f;
    private float mArrivingAlpha = 1f;
    /** The icon nodes still carry an arrival's frame, to be put back once it ends. */
    private boolean mNodesArrived;
    /** Where the deck was last placed, so placing it again where it stands records nothing. */
    @NonNull private final AppDeckLayout.Geometry mPlaced = new AppDeckLayout.Geometry();

    DeckDrawer(@NonNull BarDrawKit kit) {
        mKit = kit;
        mReflection.setAlpha(Math.round(255f * AppDeckGeometry.REFLECTION_ALPHA));
    }

    /** The ink of the deck's glyphs as it is now. */
    private int glyphInk() {
        return mKit.keptInk(mKit.ownInk);
    }

    /**
     * {@code app}'s picture for a carry, as the deck draws it: its {@code art}, or its plain icon
     * while that renders; a glyph in {@code ink}.
     */
    @Nullable
    static Drawable picture(@NonNull Resources resources, @NonNull ControlBarView.PinnedApp app,
                            @Nullable AppDeckArt art, int ink) {
        Drawable picture = art == null ? app.icon : new BitmapDrawable(resources, art.icon);
        if (picture == null || !LauncherEntries.wearsGlyph(app.entry)) return picture;
        // The plain icon may be the icon store's own: the ink goes on a copy.
        Drawable.ConstantState state = picture.getConstantState();
        if (state == null) return picture;
        Drawable own = state.newDrawable(resources).mutate();
        own.setTint(ink);
        return own;
    }


    /**
     * An app is carried over the deck: icon i draws {@code shifts[2i]} px aside and {@code shifts[2i+1]} px down (to another row) and {@code hidden}
     * not at all; null puts every icon back. Changes only nodes' properties, never a recording.
     */
    void setCarry(@Nullable float[] shifts, int count, int hidden) {
        mShifts = shifts;
        mShiftCount = shifts == null ? 0 : Math.min(count, shifts.length / 2);
        mHidden = shifts == null ? -1 : hidden;
    }

    /**
     * An arrival's frame: icon i draws {@code offsets[2i]} px across and {@code offsets[2i+1]} down
     * from its place, and icon {@code arriving} at {@code scale} and {@code alpha}; null puts every
     * icon back. Changes only nodes' properties, never a recording. A carry, when one runs, wins.
     */
    void setArrival(@Nullable float[] offsets, int count, int arriving, float scale, float alpha) {
        mArrivalOffsets = offsets;
        mArrivalCount = offsets == null ? 0 : Math.min(count, offsets.length / 2);
        mArriving = offsets == null ? -1 : arriving;
        mArrivingScale = scale;
        mArrivingAlpha = alpha;
    }

    private boolean arrivalShown() {
        return mArrivalOffsets != null && mShifts == null;
    }

    /** Icons {@code picked[i]} (of {@code count}) show empty; null shows them all again. */
    void setPicked(@Nullable boolean[] picked, int count) {
        mPicked = picked;
        mPickedCount = picked == null ? 0 : Math.min(count, picked.length);
    }

    private boolean picked(int i) {
        boolean[] picked = mPicked;
        return picked != null && i < mPickedCount && picked[i];
    }

    /** The icons, the pages, a bead or art changed: the deck is recorded again on its next draw. */
    void invalidateContent() {
        mDirty = true;
    }

    /** The deck was placed again: its clip follows, and its contents are recorded again. */
    void setGeometry(@NonNull AppDeckLayout.Geometry g) {
        if (mPlaced.samePlace(g)) return;
        mPlaced.set(g);
        mClip.reset();
        // The apps' pane: the plane's rounded end, and a straight edge where the leading cells
        // (the drawer) stand, so a page sliding out never passes under them.
        int bleed = shadowBleedPx(g);
        mRect.set(g.deckLeft - leadingOverhang(g), g.deckTop - bleed, g.deckRight, g.deckBottom + bleed);
        mClip.addRoundRect(mRect, g.radiusPx, g.radiusPx, Path.Direction.CW);
        mDirty = true;
    }

    /** How far the apps' rounded pane reaches left of them: its radius when leading cells stand there. */
    private static float leadingOverhang(@NonNull AppDeckLayout.Geometry g) {
        return g.deckLeft > g.plateLeft ? g.radiusPx : 0f;
    }

    /**
     * How far the icons' pane reaches past the deck above and below: with no container and no
     * reflection the largest icons stand so near its edges that their shadows would end in a line.
     */
    private int shadowBleedPx(@NonNull AppDeckLayout.Geometry g) {
        return g.container || g.reflection ? 0 : AppDeckArtRenderer.shadowPadPx(g.iconDensity(mKit.density));
    }

    /** The deck's plane (a faint tint of the ink and a fine border) and the tools pill's capsule. */
    void drawPlanes(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g, boolean outline) {
        if (outline) drawPlane(canvas, g.plateLeft, g.deckTop, g.deckRight, g.deckBottom, g.radiusPx);
        if (g.pillRight > g.pillLeft) {
            // The tools pill is a capsule, not a second deck plane.
            mRect.set(g.pillLeft, g.deckTop, g.pillRight, g.deckBottom);
            mKit.capsule.draw(canvas, mRect, g.radiusPx, mKit.capsuleBacking, mKit.ink,
                CapsuleLook.Role.TOOLS);
            // The thin divider between the apps and the four-arrow button.
            float density = mKit.density;
            float left = g.dividerLeft(density);
            mPlane.setStyle(Paint.Style.FILL);
            mPlane.setColor(ColorUtils.setAlphaComponent(mKit.ink, AppDeckLayout.DIVIDER_ALPHA));
            mRect.set(left, g.dividerTop(density), left + AppDeckLayout.DIVIDER_DP * density,
                g.dividerBottom(density));
            canvas.drawRect(mRect, mPlane);
        }
    }

    private void drawPlane(@NonNull Canvas canvas, float l, float t, float r, float b, float radius) {
        com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
        if (plastic == null || !plastic.hides()) drawGlassPlane(canvas, l, t, r, b, radius);
        if (plastic == null) return;
        mRect.set(l, t, r, b);
        plastic.drawWell(canvas, mRect, radius);
    }

    private void drawGlassPlane(@NonNull Canvas canvas, float l, float t, float r, float b, float radius) {
        mPlane.setStyle(Paint.Style.FILL);
        mPlane.setColor(ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * AppDeckLayout.TINT_INK)));
        mRect.set(l, t, r, b);
        canvas.drawRoundRect(mRect, radius, radius, mPlane);
        float stroke = mKit.dp(AppDeckLayout.BORDER_DP);
        mPlane.setStyle(Paint.Style.STROKE);
        mPlane.setStrokeWidth(stroke);
        mPlane.setColor(ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * AppDeckLayout.BORDER_INK)));
        mRect.inset(stroke / 2f, stroke / 2f);
        canvas.drawRoundRect(mRect, radius - stroke / 2f, radius - stroke / 2f, mPlane);
        mPlane.setStyle(Paint.Style.FILL);
    }

    /**
     * The icons, at page position {@code pagePos}, app {@code pressed} (or -1) scaled by
     * {@code pressScale}.
     */
    void drawContent(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g, @NonNull Source source,
                     float pagePos, int pressed, float pressScale) {
        if (g.deckWidth() <= 0f || g.deckHeight() <= 0f || g.perPage <= 0) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && canvas.isHardwareAccelerated()) {
            drawRecorded(canvas, g, source, pagePos, pressed, pressScale);
            return;
        }
        int saved = canvas.save();
        canvas.clipPath(mClip);
        int bleed = shadowBleedPx(g);
        canvas.clipRect(g.deckLeft, g.deckTop - bleed, g.deckRight, g.deckBottom + bleed);
        canvas.translate(g.deckLeft - pagePos * g.pageWidth(), g.deckTop);
        for (int i = 0; i < source.appCount(); i++) {
            int page = g.pageOf(i);
            // Only the pages on screen: the one in front and, mid-swipe, its neighbour.
            if (Math.abs(page - pagePos) >= 1f) continue;
            if (i == mHidden || picked(i)) continue;
            int iconSaved = canvas.save();
            boolean shifted = mShifts != null && i < mShiftCount;
            boolean arrived = arrivalShown() && i < mArrivalCount;
            int slot = g.slotOf(i);
            canvas.translate(page * g.pageWidth() + g.slotLeft(slot) - g.deckLeft
                    + (shifted ? mShifts[2 * i] : arrived ? mArrivalOffsets[2 * i] : 0f),
                shifted ? mShifts[2 * i + 1] : arrived ? mArrivalOffsets[2 * i + 1] : 0f);
            if (i == pressed) canvas.scale(pressScale, pressScale, g.targetPx / 2f, g.slotCentreY(slot) - g.deckTop);
            if (arrivalShown() && i == mArriving) {
                if (mArrivingAlpha <= 0f || mArrivingScale <= 0f) {
                    canvas.restoreToCount(iconSaved);
                    continue;
                }
                canvas.scale(mArrivingScale, mArrivingScale, g.targetPx / 2f, g.slotCentreY(slot) - g.deckTop);
                if (mArrivingAlpha < 1f) {
                    canvas.saveLayerAlpha(0f, 0f, g.targetPx, g.deckHeight(),
                        Math.round(255f * mArrivingAlpha));
                }
            }
            drawIcon(canvas, g, source, i, 0f);
            canvas.restoreToCount(iconSaved);
        }
        canvas.restoreToCount(saved);
    }

    /** The deck's pane with its icons recorded, once for each hand of them and each place. */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    @NonNull
    private RenderNode recorded(@NonNull AppDeckLayout.Geometry g, @NonNull Source source) {
        RenderNode pane = mWindowNode instanceof RenderNode ? (RenderNode) mWindowNode : null;
        RenderNode strip = mStripNode instanceof RenderNode ? (RenderNode) mStripNode : null;
        if (pane == null || strip == null) {
            pane = new RenderNode("ControlBarDeck");
            strip = new RenderNode("ControlBarDeckStrip");
            pane.setClipToOutline(true);
            strip.setClipToBounds(false);
            mWindowNode = pane;
            mStripNode = strip;
            mDirty = true;
        }
        if (mDirty || !pane.hasDisplayList() || mHoldsGlyph && mGlyphInk != glyphInk()) record(pane, strip, g, source);
        return pane;
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void drawRecorded(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g,
                              @NonNull Source source, float pagePos, int pressed, float pressScale) {
        if (mNodesMoved) placeBack();
        RenderNode pane = recorded(g, source);
        ((RenderNode) mStripNode).setTranslationX(-pagePos * g.pageWidth());
        if (mScaledNode >= 0 && mScaledNode != pressed && mScaledNode < mIconNodes.length) {
            RenderNode was = (RenderNode) mIconNodes[mScaledNode];
            was.setScaleX(1f);
            was.setScaleY(1f);
        }
        mScaledNode = -1;
        if (pressed >= 0 && pressed < mIconNodes.length && mIconNodes[pressed] instanceof RenderNode) {
            RenderNode node = (RenderNode) mIconNodes[pressed];
            node.setScaleX(pressScale);
            node.setScaleY(pressScale);
            mScaledNode = pressed;
        }
        // The arrival first: a carry that starts while one is put back owns the nodes' places.
        if (arrivalShown() || mNodesArrived) placeArrival(source.appCount(), pressed);
        if (mShifts != null || mPicked != null || mNodesShifted) placeCarried(source.appCount());
        canvas.drawRenderNode(pane);
    }

    /** The numbers {@link DeckMove} answers with; reused. */
    @NonNull private final float[] mMoveAt = new float[5];
    @NonNull private final RectF mMovePlane = new RectF();
    /** The nodes stand where a move's frame left them, to be put back once it ends. */
    private boolean mNodesMoved;

    /**
     * The deck on its way ({@code move}): its plane, its icons, those that go out of {@code leaving} (the
     * bar as it stood) and its page line. Changes only nodes' properties, never a recording.
     */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    void drawMoving(@NonNull RecordingCanvas canvas, @NonNull AppDeckLayout.Geometry g, @NonNull Source source,
                    float pagePos, boolean outline, float lineLevel, @NonNull DeckMove move, @NonNull RenderNode leaving) {
        float radius = move.plane(g, mMovePlane);
        if (mMovePlane.width() < 1f || g.perPage <= 0) return;
        float left = mMovePlane.left, top = mMovePlane.top, right = mMovePlane.right, bottom = mMovePlane.bottom;
        if (outline) drawPlane(canvas, left, top, right, bottom, radius);
        int bleed = shadowBleedPx(g);
        if (move.gone() > 0 && move.goneShown() > 0f) {
            int saved = canvas.saveLayerAlpha(left, top - bleed, right, bottom + bleed, Math.round(255f * move.goneShown()));
            mClipMoving.reset();
            mClipMoving.addRoundRect(left, top - bleed, right, bottom + bleed, radius, radius, Path.Direction.CW);
            canvas.clipPath(mClipMoving);
            for (int i = 0; i < move.gone(); i++) {
                int icon = canvas.save();
                canvas.translate(move.gone(g, pagePos, i, mRect), 0f);
                canvas.clipRect(mRect);
                canvas.drawRenderNode(leaving);
                canvas.restoreToCount(icon);
            }
            canvas.restoreToCount(saved);
        }
        if (source.appCount() > 0) {
            RenderNode pane = recorded(g, source);
            ((RenderNode) mStripNode).setTranslationX(-pagePos * g.pageWidth());
            int paneLeft = Math.round(left);
            int paneTop = Math.round(top) - bleed;
            int paneRight = Math.max(paneLeft + 1, Math.round(right));
            pane.setPosition(paneLeft, paneTop, paneRight, Math.max(paneTop + 1, Math.round(bottom) + bleed));
            Outline shape = new Outline();
            shape.setRoundRect(0, 0, pane.getWidth(), pane.getHeight(), radius);
            pane.setOutline(shape);
            float across = AppDeckGeometry.diameterPx(g.iconDensity(mKit.density));
            for (int i = 0; i < source.appCount(); i++) {
                RenderNode node = (RenderNode) mIconNodes[i];
                move.icon(g, pagePos, i, mMoveAt);
                int slot = g.slotOf(i);
                float restX = (g.pageOf(i) - pagePos) * g.pageWidth() + g.slotLeft(slot) - g.deckLeft + g.targetPx / 2f;
                node.setTranslationX(mMoveAt[0] - paneLeft - restX);
                node.setTranslationY(mMoveAt[1] - top - (g.slotCentreY(slot) - g.deckTop));
                node.setScaleX(mMoveAt[2] / across);
                node.setScaleY(mMoveAt[2] / across);
                node.setAlpha(i == mHidden || picked(i) ? 0f : mMoveAt[3]);
            }
            mNodesMoved = true;
            canvas.drawRenderNode(pane);
        }
        int pages = move.pageLine(g, pagePos, mMoveAt);
        if (pages > 1) {
            drawPageLine(canvas, mMoveAt[0], mMoveAt[4], mMoveAt[2], mMoveAt[1], g.pageLineY, g.container,
                lineLevel, mMoveAt[3]);
        }
    }

    @NonNull private final Path mClipMoving = new Path();

    /** The move is over: every node goes back to its own place on the next draw. */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void placeBack() {
        for (Object each : mIconNodes) {
            if (!(each instanceof RenderNode)) continue;
            RenderNode node = (RenderNode) each;
            node.setTranslationX(0f);
            node.setTranslationY(0f);
            node.setAlpha(1f);
        }
        mNodesMoved = false;
        // The recording sets the pane's place and shape, and the icons' scale.
        mDirty = true;
    }

    /**
     * Each icon node's shift and hide for the carry, or back to rest once it is over. Every node
     * kept is put back, not only the {@code count} shown now: a lifted last pin that left the deck
     * leaves its node past the count, and a pin added back later (the move's Undo) reuses it.
     */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void placeCarried(int count) {
        float[] shifts = mShifts;
        int n = mIconNodes.length;
        for (int i = 0; i < n; i++) {
            if (!(mIconNodes[i] instanceof RenderNode)) continue;
            RenderNode node = (RenderNode) mIconNodes[i];
            boolean shown = i < count;
            boolean shifted = shown && shifts != null && i < mShiftCount;
            node.setTranslationX(shifted ? shifts[2 * i] : 0f);
            node.setTranslationY(shifted ? shifts[2 * i + 1] : 0f);
            node.setAlpha(shown && (i == mHidden || picked(i)) ? 0f : 1f);
        }
        mNodesShifted = shifts != null || mPicked != null;
    }

    /**
     * Each icon node's place, and the arriving one's scale and opacity, for the arrival's frame,
     * or back to rest once it is over (the pressed icon keeps its press scale).
     */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void placeArrival(int count, int pressed) {
        boolean shown = arrivalShown();
        float[] offsets = mArrivalOffsets;
        int n = mIconNodes.length;
        for (int i = 0; i < n; i++) {
            if (!(mIconNodes[i] instanceof RenderNode)) continue;
            RenderNode node = (RenderNode) mIconNodes[i];
            boolean moved = shown && offsets != null && i < count && i < mArrivalCount;
            node.setTranslationX(moved ? offsets[2 * i] : 0f);
            node.setTranslationY(moved ? offsets[2 * i + 1] : 0f);
            if (shown && i == mArriving) {
                node.setScaleX(mArrivingScale);
                node.setScaleY(mArrivingScale);
                node.setAlpha(mArrivingAlpha);
            } else if (mNodesArrived && i == mArrivedNode) {
                if (i != pressed) {
                    node.setScaleX(1f);
                    node.setScaleY(1f);
                }
                node.setAlpha(1f);
            }
        }
        mArrivedNode = shown ? mArriving : -1;
        mNodesArrived = shown;
    }

    /** The node the last arrival frame scaled, so its end puts it back. */
    private int mArrivedNode = -1;

    /** Records every icon into its node, the nodes into the strip and the strip into the pane. */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void record(@NonNull RenderNode pane, @NonNull RenderNode strip,
                        @NonNull AppDeckLayout.Geometry g, @NonNull Source source) {
        mDirty = false;
        mHoldsGlyph = false;
        int deckW = Math.max(1, Math.round(g.deckWidth()));
        int deckH = Math.max(1, Math.round(g.deckHeight()));
        int left = Math.round(g.deckLeft);
        int top = Math.round(g.deckTop);
        int bleed = shadowBleedPx(g);
        int paneH = deckH + 2 * bleed;
        pane.setPosition(left, top - bleed, left + deckW, top - bleed + paneH);
        Outline outline = new Outline();
        // Past the pane's left when leading cells stand there: its bounds square that edge.
        outline.setRoundRect(-Math.round(leadingOverhang(g)), 0, deckW, paneH, g.radiusPx);
        pane.setOutline(outline);
        int count = source.appCount();
        if (mIconNodes.length < count) {
            Object[] grown = new Object[count];
            System.arraycopy(mIconNodes, 0, grown, 0, mIconNodes.length);
            mIconNodes = grown;
        }
        int stripW = Math.max(deckW, Math.round(g.pages * g.pageWidth()));
        strip.setPosition(0, bleed, stripW, bleed + deckH);
        int target = Math.max(1, (int) Math.ceil(g.targetPx) + 1);
        for (int i = 0; i < count; i++) {
            float pivotY = g.slotCentreY(g.slotOf(i)) - g.deckTop;
            RenderNode node = mIconNodes[i] instanceof RenderNode ? (RenderNode) mIconNodes[i] : null;
            if (node == null) {
                node = new RenderNode("ControlBarDeckIcon");
                node.setClipToBounds(false);
                mIconNodes[i] = node;
            }
            float x = g.pageOf(i) * g.pageWidth() + g.slotLeft(g.slotOf(i)) - g.deckLeft;
            int nodeLeft = (int) Math.floor(x);
            float fraction = x - nodeLeft;
            node.setPosition(nodeLeft, 0, nodeLeft + target, deckH);
            node.setPivotX(fraction + g.targetPx / 2f);
            node.setPivotY(pivotY);
            node.setScaleX(1f);
            node.setScaleY(1f);
            RecordingCanvas recording = node.beginRecording(target, deckH);
            try {
                drawIcon(recording, g, source, i, fraction);
            } finally {
                node.endRecording();
            }
        }
        mScaledNode = -1;
        RecordingCanvas stripCanvas = strip.beginRecording(stripW, deckH);
        try {
            for (int i = 0; i < count; i++) stripCanvas.drawRenderNode((RenderNode) mIconNodes[i]);
        } finally {
            strip.endRecording();
        }
        RecordingCanvas windowCanvas = pane.beginRecording(deckW, paneH);
        try {
            windowCanvas.drawRenderNode(strip);
        } finally {
            pane.endRecording();
        }
    }

    /**
     * App {@code index}'s icon in a target whose left is at {@code x} and whose top is the deck's:
     * its contact shadow, its art (its plain icon while that renders), the
     * reflection under it, and the bead with its cropped reflection when it has a notification.
     */
    private void drawIcon(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g,
                          @NonNull Source source, int index, float x) {
        float density = g.iconDensity(mKit.density);
        int d = AppDeckGeometry.diameterPx(density);
        float ox = x + (g.targetPx - d) / 2f;
        float oy = g.slotCentreY(g.slotOf(index)) - g.deckTop - d / 2f;
        AppDeckArt art = source.art(index);
        int rendered = art == null ? d : art.icon.getWidth();
        if (rendered == d || rendered <= 0) {
            drawIcon(canvas, g, source, index, art, ox, oy, d, density);
            return;
        }
        // Art of another size (the deck placed for a picture of itself, a new Icon size still
        // rendering, or more apps than are held at full size) is drawn to this one.
        float scale = (float) d / rendered;
        int saved = canvas.save();
        canvas.translate(ox, oy);
        canvas.scale(scale, scale);
        drawIcon(canvas, g, source, index, art, 0f, 0f, rendered, density / scale);
        canvas.restoreToCount(saved);
    }

    /** The icon with its box's top left at ({@code ox}, {@code oy}), {@code d} across. */
    private void drawIcon(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g, @NonNull Source source,
                          int index, @Nullable AppDeckArt art, float ox, float oy, int d, float density) {
        // A reflection stands under its icon: in rows it would lie on the icon below.
        boolean reflections = source.reflections() && g.rowsShown <= 1;
        ControlBarView.PinnedApp app = source.app(index);
        boolean glyph = LauncherEntries.wearsGlyph(app.entry);
        if (glyph) {
            mHoldsGlyph = true;
            mGlyphInk = glyphInk();
            mGlyphs.set(mGlyphInk);
        }
        if (art != null) {
            Bitmap shadow = art.isCircle() ? source.shadow() : art.ownShadow;
            if (shadow != null) {
                float pad = AppDeckArtRenderer.shadowPadPx(density);
                // To the icon's size: one of the two may still be the size before (DeckArtFeed.art).
                mRect.set(ox - pad, oy - pad, ox + d + pad, oy + d + pad);
                canvas.drawBitmap(shadow, null, mRect, mBitmap);
            }
            canvas.drawBitmap(art.icon, ox, oy, glyph ? mGlyphs.icon : mBitmap);
            if (reflections) {
                canvas.drawBitmap(art.reflection, ox, oy + d + AppDeckGeometry.reflectionGapPx(density),
                    glyph ? mGlyphs.reflection : mReflection);
            }
        } else {
            Drawable icon = app.icon;
            if (icon != null) {
                // As big as its art will be, so nothing changes size as that arrives.
                int inset = AppDeckArtRenderer.insetPx(icon, d);
                int l = Math.round(ox);
                int t = Math.round(oy);
                icon.setBounds(l + inset, t + inset, l + d - inset, t + d - inset);
                if (glyph) mGlyphs.draw(canvas, icon);
                else icon.draw(canvas);
            }
        }
        if (!source.dot(index)) return;
        AppDeckBead bead = source.bead();
        if (bead != null && art != null) {
            bead.draw(canvas, ox, oy, d, mBitmap);
            if (reflections) bead.drawReflection(canvas, ox, oy, d, mReflection);
            return;
        }
        // The plain dot while the bead renders, or over a plain icon.
        NotificationDots.centre(ox, oy, ox + d, oy + d, mDotXY);
        mDot.setColor(mKit.keptAccent());
        canvas.drawCircle(mDotXY[0], mDotXY[1], NotificationDots.radiusPx(d, density), mDot);
    }

    /**
     * The page line on the deck's bottom border at page position {@code pagePos}: the page in
     * front's stretch lit ({@link PageLight}), over the container's border or, with no container, over a
     * thin track of its own. {@code level} is how much of the light shows ({@link PageLineLight});
     * the track keeps its ink. Hidden with one page.
     */
    void drawPageLine(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g, float pagePos, float level) {
        if (g.pages <= 1) return;
        float stretch = g.pageStretch();
        drawPageLine(canvas, g.pageLineLeft(), stretch * g.pages, g.litLeft(pagePos), stretch, g.pageLineY,
            g.container, level, 1f);
    }

    /** The line {@code length} from {@code left}, lit for {@code stretch} from {@code lit}; {@code shown}, how much of it all shows. */
    private void drawPageLine(@NonNull Canvas canvas, float left, float length, float lit, float stretch, float y,
                              boolean container, float level, float shown) {
        mPlane.setStyle(Paint.Style.FILL);
        if (!container) {
            mPlane.setColor(ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * AppDeckLayout.PAGE_TRACK_INK * shown)));
            drawLine(canvas, left, left + length, y, mKit.dp(AppDeckLayout.PAGE_TRACK_DP));
        }
        int light = mKit.pageLight();
        float glow = mKit.dp(AppDeckLayout.PAGE_GLOW_DP);
        mPlane.setColor(ColorUtils.setAlphaComponent(light, Math.round(255f * AppDeckLayout.PAGE_GLOW_INK * level * shown)));
        drawLine(canvas, lit - glow, lit + stretch + glow, y, mKit.dp(AppDeckLayout.PAGE_LINE_DP) + 2f * glow);
        mPlane.setColor(ColorUtils.setAlphaComponent(light, Math.round(255f * level * shown)));
        drawLine(canvas, lit, lit + stretch, y, mKit.dp(AppDeckLayout.PAGE_LINE_DP));
    }

    private void drawLine(@NonNull Canvas canvas, float l, float r, float cy, float thick) {
        mRect.set(l, cy - thick / 2f, r, cy + thick / 2f);
        canvas.drawRoundRect(mRect, thick / 2f, thick / 2f, mPlane);
    }
}
