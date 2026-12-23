package com.termux.app.terminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.view.TerminalView;

/**
 * One pane's frame: the single owner of the shape the pane wears and of the clearance that shape
 * owes the terminal inside it.
 *
 * <p>Every way a pane is edged rounds its corners — the glass slab's radius, a float's card, the
 * focus stroke's own arc — while the terminal fills the frame corner to corner with rectangular
 * cell backgrounds. Left flush, the first and last column of the top and bottom rows sit under the
 * arc, which is how a prompt that paints its own background to the very edge came out clipped.
 *
 * <p>So the shape and its clearance are set together, from one radius: the glass keeps filling the
 * whole slab and the terminal is laid out clear of the arc: close to the rim at the top and
 * bottom, where rows are scarce, and as far in at the sides as that leaves the corner cells
 * inside the arc ({@link #onMeasure}). The clearance is spent as the child's margin rather than as this frame's padding, because
 * the frame's other child is the glass backdrop and it must still reach the corners the terminal
 * now stays out of.
 *
 * <p>The rim a pane wears is part of the same geometry. Its stroke is painted just inside the
 * outline, so the band this frame fills behind the terminal stops at the stroke's inner edge — the
 * fill and the rim are both anti-aliased against the same arc, and a fill that ran out to the
 * outline showed through as a dark hairline outside the rim wherever the two edges' coverage
 * disagreed — and along a straight edge the stroke, not the arc, is what the text is held off.
 */
public class PaneContentFrame extends FrameLayout implements TerminalView.PaddingFillListener,
        com.termux.app.chrome.LiveBackdrop.Container {

    /** How far off the rim's inner edge the text is kept along a straight edge. */
    private static final float EDGE_GAP_DP = 2f;

    private float mRequestedRadiusPx;
    private boolean mClipToShape;
    /**
     * Whether the frame is in its own layer because its press rig tips it, and clips to its
     * shape in its own draw rather than through its outline ({@link PaneTiltClip}).
     */
    private boolean mTiltLayered;
    /** Whether the frame is in its own layer because its effect's picture is carried ({@link #setCarried}). */
    private boolean mCarried;
    /** Whether this frame put its layer on ({@link #syncLayer}), so only it takes it off. */
    private boolean mOwnsLayer;
    /** The outline as a path, for the clip the frame draws itself while tipped. */
    private final Path mTiltClipPath = new Path();
    /** Width of the border drawn on this frame's foreground, 0 while it wears none. */
    private float mRimStrokePx;
    private View mContent;
    /** Set on a DOWN that landed in the clearance, so the rest of that gesture follows it. */
    private boolean mForwardingToContent;

    /** Reused across frames; painting the band allocates nothing once this exists. */
    private final Paint mPaddingFillPaint = new Paint();
    /** The rim's inner edge, re-built only when the size, radius or stroke actually changes, so
     *  clipping the band to it costs nothing on the frames it does not. */
    private final Path mBandClipPath = new Path();
    private boolean mBandClipPathDirty = true;
    /** Whether the top or bottom edge meets a bar of the window's own ({@link #setSquareEdges}). */
    private boolean mSquareTop;
    private boolean mSquareBottom;
    @NonNull private final float[] mBandRadii = new float[8];

    /**
     * How far above its laid-out bottom this frame's visible bottom stands, while the wall's
     * travel has the chrome's live edge over the room the pane still holds; 0 at rest. The shape
     * is drawn that much shorter, corners and all, so the pane ends where the rising chrome
     * begins ({@link #setTravelBottomInsetPx}).
     */
    private int mTravelBottomInsetPx;
    /** The room this pane fills as a bare window's, null for a card ({@link #setBareRoom}). */
    @Nullable private View mBareRoom;
    /** The clip a square frame, which does not clip to its outline, takes the inset through. */
    private final Rect mTravelClipRect = new Rect();

    /**
     * The terminal effect this card is drawn through, cut to the same card the outline draws, the
     * travel's shortened bottom included. It re-reads all of that before each frame, so a divider
     * drag, a re-dress or a wall page needs no call here.
     */
    private final RetroEffectBinder mRetroEffect = new RetroEffectBinder(this,
        new RetroEffectBinder.Shape() {
            @Override
            public float card(@NonNull View view, @NonNull float[] rect) {
                int height = visibleHeight();
                int top = cardTop();
                rect[0] = 0f;
                rect[1] = top;
                rect[2] = view.getWidth();
                rect[3] = height;
                // The bend is worked out over the card as laid out, so a travel cuts the picture
                // off at the rising chrome instead of squeezing it.
                rect[4] = view.getHeight();
                return cardRadiusPx(height - top);
            }

            @Override
            public View bareRoom() {
                return mBareRoom;
            }

            @Override
            public void wear(@NonNull View view, @Nullable android.graphics.RenderEffect effect) {
                setPictureEffect(effect);
            }

            @Override
            public boolean carries() {
                return true;
            }

            @Override
            public boolean tiled() {
                return mTiled;
            }

            @Override
            public void carry(boolean on, @NonNull float[] scale) {
                setCarried(on, scale);
            }

            @Override
            public void onRefreshed() {
                tellGlass();
            }

            @Override
            public boolean lightGround() {
                TerminalView terminal = mContent instanceof TerminalView ? (TerminalView) mContent : null;
                return terminal != null && terminal.mEmulator != null
                    && androidx.core.graphics.ColorUtils.calculateLuminance(0xFF000000
                        | terminal.mEmulator.mColors.mCurrentColors[
                            com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND]) > 0.5;
            }
        });
    /** Told as what the effect asks of the glass under the picture changes. */
    public interface GlassListener {
        /**
         * The picture is bent by {@code bend} over {@code rect}, in this frame's own px and reused,
         * and the glass under it is multiplied by {@code tint}, the ground round it by
         * {@code groundTint} (RGB, white for nothing).
         */
        void onGlass(float bend, @NonNull float[] rect, int tint, int groundTint);
    }

    @androidx.annotation.Nullable private GlassListener mGlassListener;
    private float mToldBend;
    private int mToldTint;
    private int mToldGroundTint;
    private final float[] mToldRect = new float[4];

    /** Who hears it from now on, told at once; null for nobody. */
    public void setGlassListener(@androidx.annotation.Nullable GlassListener listener) {
        mGlassListener = listener;
        mToldBend = -1f;
        tellGlass();
    }

    /** Before each frame the effect is re-read, and at a change of style: a compare at rest. */
    private void tellGlass() {
        GlassListener listener = mGlassListener;
        if (listener == null) return;
        float bend = retroBend(mBendRect);
        int tint = mRetroEffect.glassTint();
        int groundTint = mRetroEffect.groundTint();
        if (bend == mToldBend && tint == mToldTint && groundTint == mToldGroundTint
            && java.util.Arrays.equals(mBendRect, mToldRect)) return;
        mToldBend = bend;
        mToldTint = tint;
        mToldGroundTint = groundTint;
        System.arraycopy(mBendRect, 0, mToldRect, 0, 4);
        listener.onGlass(bend, mToldRect, tint, groundTint);
    }

    /** Scratch for {@link #retroBend} and the points mapped through it. */
    private final float[] mBendRect = new float[4];
    private final float[] mBendPoint = new float[2];
    /** The finger a touch is carried by ({@link #toPicture}). */
    private int mBendPointer;

    /** Re-capped on every ask: a divider drag resizes the frame without re-dressing the pane. */
    private final ViewOutlineProvider mShapeOutline = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            int height = Math.max(0, view.getHeight() - mTravelBottomInsetPx);
            int top = Math.min(mCardTopPx, height);
            outline.setRoundRect(0, top, view.getWidth(), height,
                PaneShape.radiusForBounds(mRequestedRadiusPx, view.getWidth(), height - top));
        }
    };

    public PaneContentFrame(Context context) {
        super(context);
        initPaddingFillPaint();
    }

    public PaneContentFrame(Context context, AttributeSet attrs) {
        super(context, attrs);
        initPaddingFillPaint();
    }

    public PaneContentFrame(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initPaddingFillPaint();
    }

    /** Off by default already, but stated explicitly: this band's rects share edges — with each
     *  other and with the terminal's own in-view slack — that are snapped to whole device pixels,
     *  and anti-aliasing would blend a translucent hairline into exactly those shared edges. */
    private void initPaddingFillPaint() {
        mPaddingFillPaint.setAntiAlias(false);
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    /** The height the shape is drawn at: the laid-out height less the travel's inset. */
    private int visibleHeight() {
        return Math.max(0, getHeight() - mTravelBottomInsetPx);
    }

    /**
     * How far below this frame's top its card (shape, rim, glass) starts: the status row's
     * band stands above a pane along the top of three or more columns
     * ({@code PaneRowPolicy.cardTopPx}); 0 everywhere else. Never past the card's bottom.
     */
    private int mCardTopPx;

    /** Where the card starts below this frame's top ({@link #setCardTopPx}). */
    private int cardTop() {
        return Math.min(mCardTopPx, visibleHeight());
    }

    /**
     * Starts this frame's card {@code topPx} below its top, where the status row stands as a band
     * above the panes; 0 puts the card back at the top. The content keeps its place (it already
     * holds the row's room, {@link #setStatusRowPx}), so the terminal keeps its size: the outline,
     * rim and glass clip move, nothing is laid out again. Compares first.
     */
    public void setCardTopPx(int topPx) {
        int top = Math.max(0, topPx);
        if (top == mCardTopPx) return;
        mCardTopPx = top;
        if (mClipToShape) invalidateOutline();
        applyCardClipBounds();
        fitForegroundToCard();
        mBandClipPathDirty = true;
        mRetroEffect.refresh();
        invalidate();
    }

    /** Where the card starts below this frame's top, in px; for the row's placement and tests. */
    public int cardTopPx() {
        return mCardTopPx;
    }

    /**
     * A square frame, which does not clip to its outline, takes the card's travel-shortened bottom
     * and dropped top through its clip bounds; none while it has neither.
     */
    private void applyCardClipBounds() {
        if (!mClipToShape && (mTravelBottomInsetPx > 0 || mCardTopPx > 0)) {
            mTravelClipRect.set(0, cardTop(), getWidth(), visibleHeight());
            setClipBounds(mTravelClipRect);
            mCardClipSet = true;
        } else if (mCardClipSet) {
            setClipBounds(null);
            mCardClipSet = false;
        }
    }

    /** Whether {@link #applyCardClipBounds} set the clip bounds, so only it takes them off. */
    private boolean mCardClipSet;

    /** The radius the card is drawn at, {@code height} tall; 0 while the frame clips to no shape. */
    private float cardRadiusPx(int height) {
        return mClipToShape ? PaneShape.radiusForBounds(mRequestedRadiusPx, getWidth(), height) : 0f;
    }

    /**
     * The bend the pane's picture is drawn with ({@link ScreenBend}), 0 while it is flat, and the
     * rect it is worked out over, {@code left, top, right, bottom} in this frame's own px: the
     * card as laid out. What is drawn over the pane follows the picture by it.
     */
    public float retroBend(@NonNull float[] rect) {
        rect[0] = 0f;
        rect[1] = Math.min(mCardTopPx, getHeight());
        rect[2] = getWidth();
        rect[3] = getHeight();
        return mRetroEffect.bend();
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mContent = findViewById(R.id.terminal_view);
        wirePaddingFillListener();
        if (mContent instanceof TerminalView) ((TerminalView) mContent).setPictureMap(mPictureMap);
    }

    /**
     * Plays a screen event on this pane's CRT picture ({@link RetroEffectBinder#fire}): nothing
     * unless the pane is drawn CRT and the Screen events switch is on.
     *
     * @return whether the event started
     */
    public boolean screenEvent(@NonNull PaneScreenEvent.Kind kind) {
        if (!mRetroEffect.style().usesCrt()) return false;
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
                .build(getContext(), false);
        return mRetroEffect.fire(kind, prefs == null || prefs.isTerminalScreenEventsEnabled());
    }

    /**
     * Re-reads the effect's own settings (Strength, Curve, Composite signal) and the Idle
     * animations switch, and re-checks the ambient gate
     * ({@link RetroEffectBinder#setAmbient}): run on attach, on every style, and whenever the
     * pane's window, visibility or the screen changes. With the switch off it posts nothing.
     */
    public void refreshAmbient() {
        // Null while the super constructor runs: FrameLayout may report visibility that early.
        if (mRetroEffect == null) return;
        boolean on = false;
        boolean composite = false;
        if (mRetroEffect.style() != PaneRetroStyle.NONE) {
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
                com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
                    .build(getContext(), false);
            if (prefs != null) {
                on = prefs.isIdleAnimationsEnabled();
                composite = prefs.isTerminalRetroCompositeEnabled();
                mRetroEffect.setTuning(RetroTuning.amount(prefs.getTerminalRetroStrength()),
                    RetroTuning.bend(prefs.getTerminalRetroCurve()));
            }
        }
        mRetroEffect.setAmbient(on);
        mRetroEffect.setComposite(composite);
    }

    /**
     * Draws the CRT picture dimmed (an unfocused pane of a window with more than one, spec
     * decision 8): one uniform, snapped, no frames.
     */
    public void setDimmed(boolean dimmed) {
        mRetroEffect.setDim(dimmed ? 1f : 0f);
    }

    /** The window's glass recording rule, while attached: a recording never draws a SurfaceView. */
    @androidx.annotation.Nullable private com.termux.app.glass.BackdropRecording mRecording;

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Found once here: drawChild reads it for every child of every recorded frame.
        mRecording = com.termux.app.glass.BackdropRecording.of(this);
        refreshAmbient();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mRecording = null;
        refreshAmbient();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        refreshAmbient();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        refreshAmbient();
    }

    @Override
    public void onScreenStateChanged(int screenState) {
        super.onScreenStateChanged(screenState);
        refreshAmbient();
    }

    /** Where the terminal's own points show in the bent picture, for its selection handles. */
    private final TerminalView.PictureMap mPictureMap = new TerminalView.PictureMap() {
        @Override
        public void shown(@NonNull float[] point) {
            map(point, true);
        }

        @Override
        public void source(@NonNull float[] point) {
            map(point, false);
        }

        private void map(@NonNull float[] point, boolean shown) {
            float bend = retroBend(mBendRect);
            View content = mContent;
            if (!(bend > 0f) || content == null) return;
            float x = point[0] + content.getLeft();
            float y = point[1] + content.getTop();
            if (shown) ScreenBend.shown(bend, mBendRect, x, y, point);
            else ScreenBend.source(bend, mBendRect, x, y, point);
            point[0] -= content.getLeft();
            point[1] -= content.getTop();
        }
    };

    /**
     * The child that owes the shape its clearance. A terminal pane finds its own on inflation; a
     * page whose content arrives later — the wall's widget grid — names it here.
     */
    public void setPaneContent(@Nullable View content) {
        if (mContent == content) return;
        if (mContent instanceof TerminalView)
            ((TerminalView) mContent).setPaddingFillListener(null);
        mContent = content;
        wirePaddingFillListener();
        requestLayout();
    }

    /** Tell the terminal child, if this is one, to notify this frame when its edge colours move —
     *  a child's own invalidate does not re-record this frame's display list on its own. */
    private void wirePaddingFillListener() {
        if (mContent instanceof TerminalView)
            ((TerminalView) mContent).setPaddingFillListener(this);
    }

    /** {@link TerminalView.PaddingFillListener}: the terminal's edge colours moved since last
     *  frame, so the band this frame paints around it needs to be repainted too. */
    @Override
    public void onPaddingFillColorsChanged() {
        invalidate();
    }

    /**
     * The shape this pane is drawn with.
     *
     * @param requestedRadiusPx the radius asked for against a full-height pane; the live size caps
     *     it (see {@link PaneShape#radiusForBounds}). 0 is a square pane, which clears nothing.
     * @param clipToShape whether this frame clips to that shape. A float clips on its own wrapper
     *     and a plain focus stroke does not clip at all, but both round the same corners and so
     *     owe the terminal the same clearance.
     */
    public void setPaneShape(float requestedRadiusPx, boolean clipToShape) {
        if (mRequestedRadiusPx == requestedRadiusPx && mClipToShape == clipToShape)
            return;
        mRequestedRadiusPx = requestedRadiusPx;
        mClipToShape = clipToShape;
        setOutlineProvider(clipToShape ? mShapeOutline : ViewOutlineProvider.BOUNDS);
        applyCardClipBounds();
        syncTiltClip(true);
        invalidateOutline();
        mBandClipPathDirty = true;
        mRetroEffect.refresh();
        requestLayout();
    }

    /** The pane is a tile of a Workspace ({@link HostedFloatSlot#tiled}), read at its next move. */
    void setTiled(boolean tiled) {
        mTiled = tiled;
    }

    private boolean mTiled;

    /** The room the pane fills with no card round it, its ground going on past it; null for a card. */
    public void setBareRoom(@Nullable View room) {
        if (mBareRoom == room) return;
        mBareRoom = room;
        mRetroEffect.refresh();
    }

    /**
     * Squares the corners on the edge a pane's titlebar meets ({@code top} or {@code bottom}):
     * the window's outline owns its corners there, so a full-screen program's ground filled into
     * this pane's margin runs straight into the bar instead of rounding under it.
     */
    public void setSquareEdges(boolean top, boolean bottom) {
        if (mSquareTop == top && mSquareBottom == bottom) return;
        mSquareTop = top;
        mSquareBottom = bottom;
        mBandClipPathDirty = true;
        invalidate();
    }

    /**
     * Squares the pane {@code child} holds on the edges its titlebar meets
     * ({@link #setSquareEdges}): {@code child} is the pane's frame itself (a Linux window, the
     * Display), or the holder a shell's frame stands directly inside. Any other view is left alone.
     */
    public static void squareEdgesOf(@NonNull View child, boolean top, boolean bottom) {
        if (child instanceof PaneContentFrame) {
            ((PaneContentFrame) child).setSquareEdges(top, bottom);
        } else if (child instanceof ViewGroup) {
            ViewGroup holder = (ViewGroup) child;
            for (int i = 0; i < holder.getChildCount(); i++) {
                View held = holder.getChildAt(i);
                if (held instanceof PaneContentFrame) {
                    ((PaneContentFrame) held).setSquareEdges(top, bottom);
                }
            }
        }
    }

    /** The band's corner radii, clockwise from top-left: {@code radius}, 0 on a squared edge. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    public float[] bandRadii(float radius) {
        float top = mSquareTop ? 0f : radius;
        float bottom = mSquareBottom ? 0f : radius;
        float[] r = mBandRadii;
        r[0] = r[1] = r[2] = r[3] = top;
        r[4] = r[5] = r[6] = r[7] = bottom;
        return r;
    }

    /**
     * The width of the border this frame's foreground draws, or 0 while it draws none. The band
     * behind the terminal stops at that border's inner edge, and along a straight edge the text is
     * held this far plus a hair off the frame — a square pane with a rim would otherwise lay its
     * first column under the stroke, since a square corner owes it no arc clearance.
     */
    public void setRimStrokePx(float strokePx) {
        float stroke = Math.max(0f, strokePx);
        if (mRimStrokePx == stroke)
            return;
        mRimStrokePx = stroke;
        mBandClipPathDirty = true;
        requestLayout();
        invalidate();
    }

    /**
     * Ends this frame's visible shape {@code insetPx} above its laid-out bottom, for as long as the
     * wall's travel keeps the chrome's edge over the room the pane holds; 0 puts the bottom back.
     * A transform of the outline (or, on a frame that clips to no shape, of its clip bounds), so a
     * slide costs no layout here; the settle's own pass lays the frame out at the size the inset
     * stood in for.
     */
    public void setTravelBottomInsetPx(int insetPx) {
        int inset = Math.max(0, insetPx);
        if (mTravelBottomInsetPx == inset)
            return;
        mTravelBottomInsetPx = inset;
        if (mClipToShape) invalidateOutline();
        applyCardClipBounds();
        fitForegroundToCard();
        mRetroEffect.refresh();
        invalidate();
    }

    /**
     * The rim is this frame's foreground, drawn on the frame's own bounds: while the travel
     * shortens the shape it is drawn on the shortened bounds instead, so the pane's bottom
     * corners close at the clip rather than under the chrome. Both rim drawables draw inside
     * {@link Drawable#getBounds()}; the view re-applies its full bounds after a size change or a
     * new foreground, which {@link #onDrawForeground} corrects on the next draw. A card dropped
     * below the status row's band ({@link #setCardTopPx}) has its rim drawn from the card's top.
     */
    private void fitForegroundToCard() {
        Drawable foreground = getForeground();
        if (foreground == null)
            return;
        int width = getWidth();
        int height = visibleHeight();
        int top = cardTop();
        Rect bounds = foreground.getBounds();
        if (bounds.left != 0 || bounds.top != top || bounds.right != width || bounds.bottom != height)
            foreground.setBounds(0, top, width, height);
    }

    /**
     * The terminal effect this card is drawn through; NONE, or a phone below API 33, takes it off.
     * Nothing else sets a render effect on this frame; the terminal's own frost is on the child, not
     * here. The effect takes no room of its own: turning one on or off never sizes the terminal.
     */
    public void setRetroStyle(@Nullable PaneRetroStyle style) {
        mRetroEffect.setStyle(style);
        refreshAmbient();
    }

    /** The look the card is drawn through: NONE wherever no effect can be drawn at all. */
    @NonNull
    public PaneRetroStyle retroStyle() {
        return mRetroEffect.style();
    }

    /** The status bar's thin row this pane holds above its content ({@link #setStatusRowPx}). */
    private int mStatusRowPx;

    /**
     * Holds the content {@code rowPx} further below the pane's top, where the status bar stands as
     * the thin row (PaneRowPolicy.paneTopInsetPx: the top pane, while the row stands); 0 gives it
     * back. Relays out only when it changes, once per change of place, never per frame.
     */
    public void setStatusRowPx(int rowPx) {
        int row = Math.max(0, rowPx);
        if (row == mStatusRowPx) return;
        mStatusRowPx = row;
        requestLayout();
    }

    /**
     * Where the enlarged status row lies over this pane, in this frame's coordinates; empty when
     * it does not. The row is drawn behind the pane, so the content gives way under it.
     */
    private final android.graphics.Rect mStatusRowCover = new android.graphics.Rect();

    /**
     * The enlarged thin row's ground over this pane ({@code left}..{@code bottom} in this frame's
     * coordinates), or an empty rect once it settles: the content is not drawn under it, so the
     * first row of text never shows through the row. Redraws only on a change.
     */
    public void setStatusRowCover(int left, int top, int right, int bottom) {
        if (mStatusRowCover.left == left && mStatusRowCover.top == top
            && mStatusRowCover.right == right && mStatusRowCover.bottom == bottom) return;
        mStatusRowCover.set(left, top, right, bottom);
        invalidate();
    }

    /** The row this pane holds above its content; 0 for every pane but the top one. */
    public int statusRowPx() {
        return mStatusRowPx;
    }

    /** The radius this pane rounds its corners at, as it was asked for. */
    public float requestedRadiusPx() {
        return mRequestedRadiusPx;
    }

    /** The span of the top line left unstroked round the camera ({@link #setTopGap}). */
    private int mTopGapStartPx;
    private int mTopGapEndPx;
    private int mTopGapDepthPx;

    /**
     * Breaks the rim's top line over {@code [startPx, endPx)} (this frame's own x, from its left),
     * down {@code depthPx}, where the camera stands over it; {@code endPx <= startPx} restores it.
     * Only the foreground's stroke is cut: the glass and the outline stay one card. Redraws only
     * when the span changes.
     */
    public void setTopGap(int startPx, int endPx, int depthPx) {
        if (endPx <= startPx) {
            startPx = 0;
            endPx = 0;
            depthPx = 0;
        }
        if (startPx == mTopGapStartPx && endPx == mTopGapEndPx && depthPx == mTopGapDepthPx) return;
        mTopGapStartPx = startPx;
        mTopGapEndPx = endPx;
        mTopGapDepthPx = depthPx;
        invalidate();
    }

    @Override
    public void setRotation(float rotation) {
        super.setRotation(rotation);
        syncTiltClip(false);
    }

    @Override
    public void setRotationX(float rotationX) {
        super.setRotationX(rotationX);
        syncTiltClip(false);
    }

    @Override
    public void setRotationY(float rotationY) {
        super.setRotationY(rotationY);
        syncTiltClip(false);
    }

    /**
     * Puts the frame in its own layer while it is tipped and clips to its shape there, or back on
     * its outline at rest ({@link PaneTiltClip}). {@code force} re-applies the outline clip after
     * the shape changed, even when the layer stays as it was.
     */
    private void syncTiltClip(boolean force) {
        boolean layered = PaneTiltClip.layered(mClipToShape, getRotation(), getRotationX(),
            getRotationY());
        if (layered == mTiltLayered && !force)
            return;
        boolean changed = layered != mTiltLayered;
        mTiltLayered = layered;
        syncLayer();
        boolean byOutline = PaneTiltClip.clipsByOutline(mClipToShape, layered);
        if (getClipToOutline() != byOutline)
            setClipToOutline(byOutline);
        if (changed)
            invalidate();
    }

    /** The frame's own layer, while it is tipped or its picture is carried. */
    private void syncLayer() {
        boolean layered = mTiltLayered || mCarried;
        if (layered && getLayerType() == LAYER_TYPE_NONE) {
            setLayerType(LAYER_TYPE_HARDWARE, mCarryPaint);
            mOwnsLayer = true;
        } else if (!layered && mOwnsLayer) {
            setLayerType(LAYER_TYPE_NONE, null);
            mOwnsLayer = false;
        }
    }

    /**
     * The content, recorded into a node of its own that carries the terminal effect; null with no
     * effect. The effect is on this node and not on the frame, so that the frame's own layer
     * ({@link #setCarried}) holds what the effect puts out: it is worked out inside that layer,
     * whole, and a move only draws the layer somewhere else.
     */
    @Nullable private android.graphics.RenderNode mPicture;

    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.S)
    private void setPictureEffect(@Nullable android.graphics.RenderEffect effect) {
        if (effect == null) {
            if (mPicture == null) return;
            mPicture.discardDisplayList();
            mPicture = null;
        } else {
            if (mPicture == null) mPicture = new android.graphics.RenderNode("PanePicture");
            mPicture.setRenderEffect(effect);
        }
        // With nothing of its own to draw the frame would skip draw(), where the node is recorded.
        setWillNotDraw(false);
        invalidate();
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        android.graphics.RenderNode picture = mPicture;
        // A software canvas has no render effects: a capture gets the plain picture, as ever.
        if (picture == null || !canvas.isHardwareAccelerated()
            || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) {
            super.draw(canvas);
            return;
        }
        picture.setPosition(0, 0, getWidth(), getHeight());
        android.graphics.RecordingCanvas into = picture.beginRecording();
        try {
            super.draw(into);
        } finally {
            picture.endRecording();
        }
        canvas.drawRenderNode(picture);
    }

    /** Multiplies the carried layer ({@link #setCarried}); no filter while it is white. */
    @NonNull private final Paint mCarryPaint = new Paint();
    @NonNull private final float[] mCarryScale = {1f, 1f, 1f};

    /**
     * Holds the frame, effect and all, as one layer while the pane moves, multiplied by
     * {@code scale}, RGB. A layer the size of the pane, for as long as the move lasts.
     */
    @androidx.annotation.VisibleForTesting
    void setCarried(boolean on, @NonNull float[] scale) {
        boolean scaled = on && !java.util.Arrays.equals(scale, mCarryScale);
        if (on == mCarried && !scaled) return;
        mCarried = on;
        if (on) System.arraycopy(scale, 0, mCarryScale, 0, 3);
        else java.util.Arrays.fill(mCarryScale, 1f);
        boolean white = mCarryScale[0] == 1f && mCarryScale[1] == 1f && mCarryScale[2] == 1f;
        mCarryPaint.setColorFilter(white ? null : new android.graphics.ColorMatrixColorFilter(
            new float[] {
                mCarryScale[0], 0f, 0f, 0f, 0f,
                0f, mCarryScale[1], 0f, 0f, 0f,
                0f, 0f, mCarryScale[2], 0f, 0f,
                0f, 0f, 0f, 1f, 0f}));
        syncLayer();
        if (mOwnsLayer) setLayerPaint(mCarryPaint);
        if (mContent instanceof TerminalView) ((TerminalView) mContent).holdBlink(on);
    }

    /** Whether the frame is in its tipped layer, clipping itself; for tests. */
    @androidx.annotation.VisibleForTesting
    boolean tiltLayered() {
        return mTiltLayered;
    }

    /**
     * Clips {@code canvas} to the outline ({@link #mShapeOutline}'s round rect) while the frame
     * clips itself; the save count to restore to, or -1 when it clips nothing here.
     */
    private int clipToShapeInDraw(Canvas canvas) {
        if (!PaneTiltClip.clipsInDraw(mClipToShape, mTiltLayered))
            return -1;
        int height = visibleHeight();
        int top = cardTop();
        float radius = PaneShape.radiusForBounds(mRequestedRadiusPx, getWidth(), height - top);
        mTiltClipPath.rewind();
        mTiltClipPath.addRoundRect(0f, top, getWidth(), height, radius, radius, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(mTiltClipPath);
        return save;
    }

    @Override
    public void onDrawForeground(Canvas canvas) {
        int clip = clipToShapeInDraw(canvas);
        try {
            drawForegroundRim(canvas);
        } finally {
            if (clip >= 0) canvas.restoreToCount(clip);
        }
    }

    /** The rim, broken over the camera's gap when there is one. */
    private void drawForegroundRim(Canvas canvas) {
        if (mTravelBottomInsetPx > 0 || mCardTopPx > 0)
            fitForegroundToCard();
        if (mTopGapEndPx <= mTopGapStartPx) {
            drawForegroundOnCard(canvas);
            return;
        }
        int save = canvas.save();
        try {
            canvas.clipOutRect(mTopGapStartPx, 0, mTopGapEndPx, mTopGapDepthPx);
            drawForegroundOnCard(canvas);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    /**
     * The foreground on the card's bounds. Under the status row's band the rim is drawn here
     * directly: the view's own pass would put its full bounds back on the first draw after a size
     * change, and with nothing drawing the frame again the rim would stay up in the band. The
     * frame draws no scroll bars or indicators of its own, so nothing else is skipped.
     */
    private void drawForegroundOnCard(Canvas canvas) {
        Drawable foreground = getForeground();
        if (mCardTopPx <= 0 || foreground == null) {
            super.onDrawForeground(canvas);
            return;
        }
        foreground.draw(canvas);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        android.os.Trace.beginSection("Pane.frame.sizeChanged");
        try {
            onSizeChangedImpl(w, h, oldw, oldh);
        } finally {
            android.os.Trace.endSection();
        }
    }

    private void onSizeChangedImpl(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mBandClipPathDirty = true;
        mRetroEffect.refresh();
        if (mTravelBottomInsetPx > 0 || mCardTopPx > 0) applyCardClipBounds();
    }

    /**
     * The rim's inner edge, in this frame's own bounds: the pane's rounded outline inset by the
     * stroke, at the radius the stroke's inner side turns ({@code GlassRimRenderer} strokes the
     * outline's radius less half its width, centred half its width in, so its inner edge is the
     * full stroke in at the radius less the full stroke). With no rim it is the outline itself —
     * the same shape the glass clips to, whether or not this frame is clipping. Nothing painted
     * behind the terminal may poke past it.
     */
    private Path getBandClipPath() {
        if (mBandClipPathDirty) {
            mBandClipPath.reset();
            int top = Math.min(mCardTopPx, getHeight());
            float radius = PaneShape.radiusForBounds(mRequestedRadiusPx, getWidth(),
                getHeight() - top);
            float inset = mRimStrokePx;
            float innerRadius = Math.max(0f, radius - inset);
            mBandClipPath.addRoundRect(inset, top + inset, getWidth() - inset, getHeight() - inset,
                bandRadii(innerRadius), Path.Direction.CW);
            mBandClipPathDirty = false;
        }
        return mBandClipPath;
    }

    /**
     * Paint the arc's own clearance — the margin {@link #onMeasure} held the terminal off the edge
     * by — with the same edge colours the terminal itself extends into its in-view slack. Drawn
     * just before the terminal child, so it lands over the glass backdrop and under the grid.
     *
     * <p>A plain shell leaves every edge colour transparent (its default background is never
     * painted), so this draws nothing and the glass or wallpaper behind the pane keeps showing.
     *
     * @return whether a band was painted, which is when the grid's own corners have to be held to
     *     the same clip (see {@link #drawChild})
     */
    private boolean drawPaddingFillBand(Canvas canvas) {
        if (!(mContent instanceof TerminalView)) return false;
        TerminalView terminal = (TerminalView) mContent;
        if (!terminal.isPaddingFillEnabled()) return false;
        int columns = terminal.getEdgeColumnCount();
        int rows = terminal.getEdgeRowCount();
        if (columns <= 0 || rows <= 0) return false;
        int contentLeft = mContent.getLeft();
        int contentTop = mContent.getTop();
        int contentRight = mContent.getRight();
        int contentBottom = mContent.getBottom();
        // A pane too small to wear any radius, or a content view that already reaches every edge,
        // has no margin at all to fill.
        if (contentLeft <= 0 && contentTop <= 0 && contentRight >= getWidth() && contentBottom >= getHeight())
            return false;

        // The thin status row stands in the top of this pane's margin, drawn behind the pane: the
        // bands start below it, so no edge colour paints over the row.
        float bandTop = PaneShape.fillBandTopPx(mStatusRowPx);
        int save = canvas.save();
        canvas.clipPath(getBandClipPath());
        // Top and bottom bands: one rect per run of equal-coloured columns, directly above/below
        // where those columns' own cells sit, so a coloured status bar or a solid full-screen app
        // reaches the pane's border. Edges come from getPaddingColumnLeft, the same rounding
        // TerminalRenderer#drawCellRect snaps a cell's own left/right edge to, so a band's inner
        // edge meets the grid with no gap and its outer neighbours meet each other the same way;
        // coalescing equal-coloured runs means two same-coloured columns share no internal edge
        // at all, however that rounding falls. The first run starts at this frame's own edge and
        // the last ends at it, so the band runs past the terminal's centring slack into the
        // corner square, in the corner cell's colour.
        int c = 0;
        while (c < columns) {
            int topColor = terminal.getEdgeColumnColorTop(c);
            int bottomColor = terminal.getEdgeColumnColorBottom(c);
            int runEnd = c + 1;
            while (runEnd < columns && terminal.getEdgeColumnColorTop(runEnd) == topColor
                && terminal.getEdgeColumnColorBottom(runEnd) == bottomColor) runEnd++;
            float left = c == 0 ? 0f : contentLeft + terminal.getPaddingColumnLeft(c);
            float right = runEnd == columns
                ? getWidth() : contentLeft + terminal.getPaddingColumnLeft(runEnd);
            fillRect(canvas, left, bandTop, right, contentTop, topColor);
            fillRect(canvas, left, contentBottom, right, getHeight(), bottomColor);
            c = runEnd;
        }
        // Left and right bands: one rect per run of equal-coloured rows, continuing that row's own
        // edge colour out to the view's flush side, with the same run-coalescing and edge-rounding.
        // The first run starts at this frame's top and the last ends at its bottom, so the band
        // also covers the margin beside the terminal's own headroom and leftover — the notch
        // that used to show the glass beside a full-screen program's last row — and meets the
        // top and bottom bands in the corner square, which both paint in the one colour the
        // corner cell has.
        int r = 0;
        while (r < rows) {
            int leftColor = terminal.getEdgeRowColorLeft(r);
            int rightColor = terminal.getEdgeRowColorRight(r);
            int runEnd = r + 1;
            while (runEnd < rows && terminal.getEdgeRowColorLeft(runEnd) == leftColor
                && terminal.getEdgeRowColorRight(runEnd) == rightColor) runEnd++;
            float top = r == 0 ? bandTop : contentTop + terminal.getPaddingRowTop(r);
            float bottom = runEnd == rows
                ? getHeight() : contentTop + terminal.getPaddingRowTop(runEnd);
            fillRect(canvas, 0f, top, contentLeft, bottom, leftColor);
            fillRect(canvas, contentRight, top, getWidth(), bottom, rightColor);
            r = runEnd;
        }
        canvas.restoreToCount(save);
        return true;
    }

    private void fillRect(Canvas canvas, float left, float top, float right, float bottom, int color) {
        if (color == 0) return;
        mPaddingFillPaint.setColor(color);
        canvas.drawRect(left, top, right, bottom, mPaddingFillPaint);
    }

    /**
     * Refresh the terminal's edge colours before anything this frame draws this pass reads them —
     * {@link #drawChild} below paints the band from them for the terminal child, and doing this
     * first is what keeps band and grid always the same frame's colours. Without it the band, drawn
     * before the terminal child's own {@code onDraw} had a chance to recompute them, painted with
     * whatever the last frame left behind; a change that arrived while this pane was off screen (an
     * alpha-faded wall page keeps drawing, so this still ran, but nothing invalidated it to catch
     * up) then showed the new grid over the old band for one more frame after the pane returned.
     *
     * <p>{@link com.termux.view.TerminalView#computeEdgeColorsIfEnabled} is allocation-free and
     * O(rows + columns); the terminal's own {@code onDraw} calls it again right after, redundantly
     * but just as cheaply, since nothing about padding fill depends on draw order to be correct on
     * its own account.
     */
    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (mContent instanceof TerminalView) ((TerminalView) mContent).computeEdgeColorsIfEnabled();
        int clip = clipToShapeInDraw(canvas);
        try {
            super.dispatchDraw(canvas);
        } finally {
            if (clip >= 0) canvas.restoreToCount(clip);
        }
    }

    /**
     * Draw the padding-fill band right before the terminal child is drawn, so it lands after the
     * glass backdrop (drawn in an earlier call, for the child added first) and under the grid.
     *
     * <p>While a band is painted the grid is drawn under the band's own clip too. The terminal's
     * box is inset to clear the outline's arc, not the stroke's inner arc, so a corner cell's own
     * background can still reach a couple of pixels under the rim's inner half on the diagonal —
     * fill and grid are one surface there, and cutting both at the same edge is what keeps that
     * corner from being the one place the rim reads darker.
     */
    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (child != mContent || mStatusRowCover.isEmpty())
            return drawChildUncovered(canvas, child, drawingTime);
        // The enlarged status row lies here, drawn behind the pane: the content gives way.
        int save = canvas.save();
        canvas.clipOutRect(mStatusRowCover);
        try {
            return drawChildUncovered(canvas, child, drawingTime);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private boolean drawChildUncovered(Canvas canvas, View child, long drawingTime) {
        // A backdrop recording never holds a SurfaceView (the display's): it would move the real surface.
        com.termux.app.glass.BackdropRecording recording = mRecording;
        if (recording != null && recording.skips(child)) return false;
        if (child != mContent || !drawPaddingFillBand(canvas))
            return super.drawChild(canvas, child, drawingTime);
        int save = canvas.save();
        canvas.clipPath(getBandClipPath());
        try {
            return super.drawChild(canvas, child, drawingTime);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    /** Where the terminal child's first row of cells starts below its own top edge, if it is one. */
    private int contentHeadroomPx() {
        return mContent instanceof TerminalView ? ((TerminalView) mContent).getFirstRowTopPx() : 0;
    }

    /**
     * Set the terminal's margins from the size this frame is about to take, before the children are
     * measured against it — so the pane lays out once at its cleared size and the PTY is told one
     * size, not the flush one and then the inset one.
     *
     * <p>The top and bottom are held only as far off the rim as the corner arc allows to be traded
     * for side clearance ({@link PaneShape#verticalInsetPx}), and the sides take the clearance
     * that keeps the corner cells inside the arc at that height ({@link PaneShape#sideInsetPx}):
     * rows are what a terminal is short of, so the vertical gap is the one that gives. No glyph is
     * ever cut by the arc. The terminal centres its grid in its view
     * ({@code TerminalView.getVerticalContentOffset()}, {@code getHorizontalContentOffset()}),
     * splitting the sub-cell leftover between opposite edges, so opposite gaps match to within half
     * a cell. The top's margin differs from the bottom's only by the first row's headroom
     * ({@code TerminalView.getFirstRowTopPx()}, the renderer's ascent allowance), which is
     * clearance the top already has ({@link PaneShape#topInsetPx}) — the first cell then sits as
     * far off the top as the last row's cells sit off the bottom.
     *
     * <p>Along a straight edge the rim's stroke, plus a hair, is what holds the text off the
     * border, so every margin is floored at that; on a square pane the floor is all there is.
     */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        android.os.Trace.beginSection("Pane.frame.measure");
        try {
            onMeasureImpl(widthMeasureSpec, heightMeasureSpec);
        } finally {
            android.os.Trace.endSection();
        }
    }

    private void onMeasureImpl(int widthMeasureSpec, int heightMeasureSpec) {
        if (mContent != null && mContent.getLayoutParams() instanceof MarginLayoutParams) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = MeasureSpec.getSize(heightMeasureSpec);
            float radius = PaneShape.radiusForBounds(mRequestedRadiusPx, width, height);
            float edgeFloor = mRimStrokePx > 0f
                ? mRimStrokePx + EDGE_GAP_DP * getResources().getDisplayMetrics().density : 0f;
            int floor = (int) Math.ceil(edgeFloor);
            int bottom = PaneShape.verticalInsetPx(radius, floor);
            int side = Math.max(PaneShape.sideInsetPx(radius, bottom), floor);
            int top = PaneShape.topInsetPx(bottom, contentHeadroomPx(), mStatusRowPx);
            MarginLayoutParams params = (MarginLayoutParams) mContent.getLayoutParams();
            if (params.leftMargin != side || params.topMargin != top
                || params.rightMargin != side || params.bottomMargin != bottom) {
                params.leftMargin = side;
                params.topMargin = top;
                params.rightMargin = side;
                params.bottomMargin = bottom;
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    /**
     * Hand a gesture that starts in the clearance to the content inside it.
     *
     * <p>The band the margin leaves belongs to no view — this frame is not clickable and the
     * terminal is laid out inside it — so a press on the pane's outermost pixels reached nothing at
     * all. It reads as terminal, being inside the pane's own edge, so the terminal is given it.
     *
     * <p>The coordinates are carried straight over into the child's space and left out of range on
     * purpose: negative, or past the far edge, is how the terminal hears "the first column" and
     * "the last row" ({@code TerminalEmulator.sendMouseEvent} pins a mouse report to the edge cell,
     * and {@code TerminalView} floors its own mapping the same way). This is already what happens
     * in a pane corner, where the interaction overlay forwards by the same offset-a-copy route;
     * {@link android.view.TouchDelegate} could not do it, since it re-centres the event on the
     * view it forwards to.
     *
     * <p>Only a gesture that <em>starts</em> in the clearance: one that starts on the child is
     * dispatched normally and reaches it exactly once. The corner overlay sits above the panes and
     * consumes the gestures it claims, so this never sees those either.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) mBendPointer = event.getPointerId(0);
        if (!toPicture(event, event.findPointerIndex(mBendPointer))) return dispatchFlatTouchEvent(event);
        float dx = mBendPoint[0];
        float dy = mBendPoint[1];
        event.offsetLocation(dx, dy);
        try {
            return dispatchFlatTouchEvent(event);
        } finally {
            event.offsetLocation(-dx, -dy);
        }
    }

    /** A mouse over a bent picture points at what shows under it, as a touch does. */
    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (!event.isFromSource(android.view.InputDevice.SOURCE_CLASS_POINTER) || !toPicture(event, 0))
            return super.dispatchGenericMotionEvent(event);
        float dx = mBendPoint[0];
        float dy = mBendPoint[1];
        event.offsetLocation(dx, dy);
        try {
            return super.dispatchGenericMotionEvent(event);
        } finally {
            event.offsetLocation(-dx, -dy);
        }
    }

    /**
     * How far {@code event}'s pointer {@code index} stands from the point of the picture that shows
     * under it, into {@link #mBendPoint}; false while the picture is flat. A touch passes the finger
     * that went down first: the others are carried by the same distance, and once it is up ({@code
     * index} below 0) by its last one, so that a change of finger does not read as a scroll.
     */
    private boolean toPicture(@NonNull MotionEvent event, int index) {
        // Null while the super constructor runs.
        float bend = mRetroEffect == null ? 0f : retroBend(mBendRect);
        if (!(bend > 0f)) return false;
        if (index < 0) return true;
        float x = event.getX(index);
        float y = event.getY(index);
        ScreenBend.source(bend, mBendRect, x, y, mBendPoint);
        mBendPoint[0] -= x;
        mBendPoint[1] -= y;
        return true;
    }

    private boolean dispatchFlatTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN)
            mForwardingToContent = isInClearance(event.getX(), event.getY());
        if (!mForwardingToContent)
            return super.dispatchTouchEvent(event);
        MotionEvent copy = MotionEvent.obtain(event);
        copy.offsetLocation(getScrollX() - mContent.getLeft(), getScrollY() - mContent.getTop());
        try {
            mContent.dispatchTouchEvent(copy);
        } finally {
            copy.recycle();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
                mForwardingToContent = false;
        }
        // Kept whatever the terminal made of it: the clearance is the pane's own edge, and a press
        // there must not fall through to whatever the pane is sitting on.
        return true;
    }

    /** Whether a point inside this frame lies in the band the content is held off the edge by. */
    private boolean isInClearance(float x, float y) {
        if (mContent == null || mContent.getParent() != this
            || mContent.getVisibility() == GONE)
            return false;
        return x < mContent.getLeft() || x >= mContent.getRight()
            || y < mContent.getTop() || y >= mContent.getBottom();
    }

    /** Live blur records what draws beneath a float's glass through this container. */
    @Override
    public void drawChildForBackdrop(@androidx.annotation.NonNull android.graphics.Canvas canvas,
                                     @androidx.annotation.NonNull android.view.View child) {
        drawChild(canvas, child, getDrawingTime());
    }
}
