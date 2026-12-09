package com.termux.app.controlbar;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;

import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.icon.AppDeckArtRenderer;
import com.termux.app.launcher.icon.AppDeckBead;
import com.termux.app.launcher.icon.AppDeckGeometry;
import com.termux.app.launcher.notifications.NotificationDots;

/**
 * Draws Home's App deck (control bar refinement, "Home bar"): the deck's plane and the tools
 * pill's, the pinned apps' masked icons with their contact shadow, reflections and notification
 * beads, and the app-page rail. It draws what {@link AppDeckLayout.Geometry} placed; it never lays
 * out.
 *
 * <p>From Android 10 the icons are recorded once into display lists of their own: a node per icon
 * (so a press scales one), on a strip node (so a page swipe translates it), inside a window node
 * clipped to the deck's rounded plane (so reflections never leave the deck). A swipe or a press
 * then changes only a node's translation or scale; the icons are recorded again only after
 * {@link #invalidateContent} (new icons, pages, beads or art). Below 10 the same routine draws
 * them straight onto the bar's canvas. The rail is a handful of rects drawn straight every frame
 * the bar draws, since its active segment travels with the swipe.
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
    @NonNull private final RectF mRect = new RectF();
    @NonNull private final Path mClip = new Path();
    @NonNull private final float[] mDotXY = new float[2];
    /**
     * The deck's display lists (Android 10 on): the window, its strip and a node per icon. Typed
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
    /** Where the deck was last placed, so placing it again where it stands records nothing. */
    @NonNull private final AppDeckLayout.Geometry mPlaced = new AppDeckLayout.Geometry();

    DeckDrawer(@NonNull BarDrawKit kit) {
        mKit = kit;
        mReflection.setAlpha(Math.round(255f * AppDeckGeometry.REFLECTION_ALPHA));
    }

    /** The reflections' strength, 0 (off) to 100 ({@link AppDeckGeometry#reflectionAlpha}). */
    private int mReflectionStrength = com.termux.app.dock.PeekGlassGeometry.REFLECTION_DEFAULT;

    /** Sets the reflections' strength (#501); the deck is recorded again when it moved. */
    void setReflectionStrength(int strength) {
        if (strength == mReflectionStrength) return;
        mReflectionStrength = strength;
        mReflection.setAlpha(Math.round(255f * AppDeckGeometry.reflectionAlpha(strength)));
        mDirty = true;
    }

    /**
     * An app is carried over the deck: icon i draws {@code shifts[i]} px aside and {@code hidden}
     * not at all; null puts every icon back. Changes only nodes' properties, never a recording.
     */
    void setCarry(@Nullable float[] shifts, int count, int hidden) {
        mShifts = shifts;
        mShiftCount = shifts == null ? 0 : Math.min(count, shifts.length);
        mHidden = shifts == null ? -1 : hidden;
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
        // The apps' window: the plane's rounded end, and a straight edge where the leading cells
        // (the drawer) stand, so a page sliding out never passes under them.
        mRect.set(g.deckLeft - leadingOverhang(g), g.deckTop, g.deckRight, g.deckBottom);
        mClip.addRoundRect(mRect, g.radiusPx, g.radiusPx, Path.Direction.CW);
        mDirty = true;
    }

    /** How far the apps' rounded window reaches left of them: its radius when leading cells stand there. */
    private static float leadingOverhang(@NonNull AppDeckLayout.Geometry g) {
        return g.deckLeft > g.plateLeft ? g.radiusPx : 0f;
    }

    /** The deck's plane (a faint tint of the ink and a fine border) and the tools pill's capsule. */
    void drawPlanes(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g) {
        drawPlane(canvas, g.plateLeft, g.deckTop, g.deckRight, g.deckBottom, g.radiusPx);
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
        canvas.clipRect(g.deckLeft, g.deckTop, g.deckRight, g.deckBottom);
        canvas.translate(g.deckLeft - pagePos * g.pageWidth(), g.deckTop);
        for (int i = 0; i < source.appCount(); i++) {
            int page = g.pageOf(i);
            // Only the pages on screen: the one in front and, mid-swipe, its neighbour.
            if (Math.abs(page - pagePos) >= 1f) continue;
            if (i == mHidden || picked(i)) continue;
            int iconSaved = canvas.save();
            float shift = mShifts != null && i < mShiftCount ? mShifts[i] : 0f;
            canvas.translate(page * g.pageWidth() + g.slotLeft(g.slotOf(i)) - g.deckLeft + shift, 0f);
            if (i == pressed) canvas.scale(pressScale, pressScale, g.targetPx / 2f, g.iconCentreY - g.deckTop);
            drawIcon(canvas, g, source, i, 0f);
            canvas.restoreToCount(iconSaved);
        }
        canvas.restoreToCount(saved);
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void drawRecorded(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g,
                              @NonNull Source source, float pagePos, int pressed, float pressScale) {
        RenderNode window = mWindowNode instanceof RenderNode ? (RenderNode) mWindowNode : null;
        RenderNode strip = mStripNode instanceof RenderNode ? (RenderNode) mStripNode : null;
        if (window == null || strip == null) {
            window = new RenderNode("ControlBarDeck");
            strip = new RenderNode("ControlBarDeckStrip");
            window.setClipToOutline(true);
            strip.setClipToBounds(false);
            mWindowNode = window;
            mStripNode = strip;
            mDirty = true;
        }
        if (mDirty || !window.hasDisplayList()) record(window, strip, g, source);
        strip.setTranslationX(-pagePos * g.pageWidth());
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
        if (mShifts != null || mPicked != null || mNodesShifted) placeCarried(source.appCount());
        canvas.drawRenderNode(window);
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
            node.setTranslationX(shown && shifts != null && i < mShiftCount ? shifts[i] : 0f);
            node.setAlpha(shown && (i == mHidden || picked(i)) ? 0f : 1f);
        }
        mNodesShifted = shifts != null || mPicked != null;
    }

    /** Records every icon into its node, the nodes into the strip and the strip into the window. */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void record(@NonNull RenderNode window, @NonNull RenderNode strip,
                        @NonNull AppDeckLayout.Geometry g, @NonNull Source source) {
        mDirty = false;
        int deckW = Math.max(1, Math.round(g.deckWidth()));
        int deckH = Math.max(1, Math.round(g.deckHeight()));
        int left = Math.round(g.deckLeft);
        int top = Math.round(g.deckTop);
        window.setPosition(left, top, left + deckW, top + deckH);
        Outline outline = new Outline();
        // Past the window's left when leading cells stand there: its bounds square that edge.
        outline.setRoundRect(-Math.round(leadingOverhang(g)), 0, deckW, deckH, g.radiusPx);
        window.setOutline(outline);
        int count = source.appCount();
        if (mIconNodes.length < count) {
            Object[] grown = new Object[count];
            System.arraycopy(mIconNodes, 0, grown, 0, mIconNodes.length);
            mIconNodes = grown;
        }
        int stripW = Math.max(deckW, Math.round(g.pages * g.pageWidth()));
        strip.setPosition(0, 0, stripW, deckH);
        int target = Math.max(1, (int) Math.ceil(g.targetPx) + 1);
        float pivotY = g.iconCentreY - g.deckTop;
        for (int i = 0; i < count; i++) {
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
        RecordingCanvas windowCanvas = window.beginRecording(deckW, deckH);
        try {
            windowCanvas.drawRenderNode(strip);
        } finally {
            window.endRecording();
        }
    }

    /**
     * App {@code index}'s icon in a target whose left is at {@code x} and whose top is the deck's:
     * its contact shadow, the masked circle (its plain icon while the art renders), the
     * reflection under it, and the bead with its cropped reflection when it has a notification.
     */
    private void drawIcon(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g,
                          @NonNull Source source, int index, float x) {
        float density = g.iconDensity(mKit.density);
        int d = AppDeckGeometry.diameterPx(density);
        float ox = x + (g.targetPx - d) / 2f;
        float oy = g.iconCentreY - g.deckTop - d / 2f;
        AppDeckArt art = source.art(index);
        boolean reflections = source.reflections() && mReflectionStrength > 0;
        if (art != null) {
            Bitmap shadow = source.shadow();
            if (shadow != null) {
                float pad = AppDeckArtRenderer.shadowPadPx(density);
                canvas.drawBitmap(shadow, ox - pad, oy - pad, mBitmap);
            }
            canvas.drawBitmap(art.icon, ox, oy, mBitmap);
            if (reflections) {
                canvas.drawBitmap(art.reflection, ox, oy + d + AppDeckGeometry.reflectionGapPx(density),
                    mReflection);
            }
        } else {
            Drawable icon = source.app(index).icon;
            if (icon != null) {
                int l = Math.round(ox);
                int t = Math.round(oy);
                icon.setBounds(l, t, l + d, t + d);
                icon.draw(canvas);
            }
        }
        if (!source.dot(index)) return;
        AppDeckBead bead = source.bead();
        if (bead != null && art != null) {
            bead.draw(canvas, ox, oy, mBitmap);
            if (reflections) bead.drawReflection(canvas, ox, oy, mReflection);
            return;
        }
        // The plain dot while the bead renders, or over a plain icon.
        NotificationDots.centre(ox, oy, ox + d, oy + d, mDotXY);
        mDot.setColor(mKit.accent);
        canvas.drawCircle(mDotXY[0], mDotXY[1], NotificationDots.radiusPx(d, density), mDot);
    }

    /** The app-page rail at page position {@code pagePos}: hidden with one page. */
    void drawRail(@NonNull Canvas canvas, @NonNull AppDeckLayout.Geometry g, float pagePos) {
        if (g.pages <= 1) return;
        float density = mKit.density;
        float w = AppDeckLayout.RAIL_SEGMENT_WIDTH_DP * density;
        float h = AppDeckLayout.RAIL_SEGMENT_HEIGHT_DP * density;
        float step = w + AppDeckLayout.RAIL_GAP_DP * density;
        float left = g.railLeft(density);
        float top = g.railCentreY - h / 2f;
        mPlane.setStyle(Paint.Style.FILL);
        mPlane.setColor(ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * AppDeckLayout.RAIL_INACTIVE_INK)));
        for (int i = 0; i < g.pages; i++) {
            mRect.set(left + i * step, top, left + i * step + w, top + h);
            canvas.drawRoundRect(mRect, h / 2f, h / 2f, mPlane);
        }
        float active = g.activeSegmentLeft(pagePos, density);
        mPlane.setColor(ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * AppDeckLayout.RAIL_ACTIVE_INK)));
        mRect.set(active, top, active + w, top + h);
        canvas.drawRoundRect(mRect, h / 2f, h / 2f, mPlane);
    }
}
