package com.termux.app.wall;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.chrome.CornerTabGeometry;
import com.termux.app.chrome.CornerZones;
import com.termux.app.chrome.GlassAnchor;
import com.termux.app.chrome.GlassFilters;
import com.termux.app.chrome.GlassRefraction;
import com.termux.shared.termux.font.NerdFontSpans;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * The tab a wall page drops from the corner that was tapped: the same fill, stroke and motion a
 * terminal pane's tab has, so every place on the wall answers a corner tap the same way. It slides
 * out of whichever edge that corner is on — down from a top corner, up from a bottom one — and
 * lines up with whichever side it is on.
 *
 * <p>What the tab holds is the page's own business — the display window offers power and its
 * settings, the Widgets page offers its settings and an edit pencil, and while a widget is being
 * edited the same corner reads out the grid's size — so the buttons are handed in as
 * {@link Action}s and this view knows only how to lay them out, draw them and say which one a
 * finger landed on. The page keeps the touches: the view is never clickable, so it cannot stand
 * between a finger and whatever the page is drawing underneath.
 *
 * <p>A button is a 30dp square with a Nerd Font glyph or a mark drawn by hand, or a strip as wide
 * as its own text. Both are roomier than a pane's tab on purpose — these sit over a live picture
 * with no other chrome to steady the thumb, and the 22dp pair was missed as often as hit.
 *
 * <p>The frame the tab hangs off is the view's own bounds by default, which is what a page wants:
 * the view is laid over the page and the tab lands on the page's own corner. A terminal pane is
 * not a view of its own — one overlay draws the tabs of every pane on the wall — so that caller
 * hands in a {@link FrameSource} instead, and the tab is laid out and drawn inside whichever pane
 * it names, in the overlay's own coordinates.
 */
public final class PaneControlsView extends View implements com.termux.app.glass.GlassService.Shape {

    /**
     * The tab's one material, the same on every screen: the theme's panel colour as a scrim,
     * over the app's shared wallpaper blur when it has one. Two strengths, both fixed — the tab
     * does not follow the page's own tint or blur. Following them left the buttons on bare
     * terminal text when a pane's tint was faint. Fancier Glass is the one thing it does follow:
     * the blur is then drawn through the same refraction as the slab it grows out of, rimmed along
     * the tab's own free edge, with the scrim over it unchanged. The grain is the dock's own, laid
     * once and static ({@link #setGrainPercent}): a glass surface without it read as a different
     * material beside the ones that wear it.
     */
    /** The scrim's alpha, out of 255, over the wallpaper blur: enough to read on any picture. */
    public static final int SCRIM_ON_FROST_ALPHA = 184;
    /** The scrim's alpha, out of 255, standing alone: what the tab was always filled with. */
    public static final int SCRIM_ALPHA = 232;

    /** Told which button was run; the ids are the page's own. */
    public interface Listener {
        void onPaneControlAction(int id);
    }

    public static final int ACTION_NONE = -1;

    /** How deep the tab is once it is fully out. */
    private static final float TAB_HEIGHT_DP = 32f;

    /** Drawn in the theme's primary colour, as all but two of the buttons are. */
    public static final int TINT_PRIMARY = 0;
    /** Drawn in the tertiary colour: the pane-move grip, which is a handle rather than an action. */
    public static final int TINT_TERTIARY = 1;
    /** Drawn in the error colour, as a close is. */
    public static final int TINT_ERROR = 2;

    /**
     * A button's mark, for the few no font carries: the pane-move grip, the maximise box and the
     * close cross. The paint arrives already stroked and coloured for how far out the tab is, so a
     * mark draws its lines and leaves the colour alone.
     */
    public interface Mark {
        void draw(@NonNull Canvas canvas, @NonNull RectF button, @NonNull Paint paint,
                  float density);
    }

    /**
     * A button's name read afresh each time a screen reader asks, for the buttons whose press
     * does something different depending on state: minimal mode in or out, tiling on or off.
     * It must name what a press does now, so a fixed string would go stale.
     */
    public interface Description {
        @NonNull CharSequence get();
    }

    /**
     * One button of the tab: an id the page knows, and either a glyph, a short label, or a mark it
     * draws itself.
     */
    public static final class Action {
        final int id;
        @NonNull final String text;
        final boolean isGlyph;
        @Nullable final Mark mark;
        final int tint;
        /** What the button is called to accessibility services; a glyph has no words of its own. */
        @Nullable final CharSequence description;
        /** Names the button as it is now, when a fixed {@link #description} would go stale. */
        @Nullable final Description describer;
        /** Draws at its own cell's centre rather than its hit rectangle's; see {@link #inCell}. */
        boolean inCell;

        private Action(int id, @NonNull String text, boolean isGlyph, @Nullable Mark mark,
                       int tint, @Nullable CharSequence description) {
            this(id, text, isGlyph, mark, tint, description, null);
        }

        private Action(int id, @NonNull String text, boolean isGlyph, @Nullable Mark mark,
                       int tint, @Nullable CharSequence description,
                       @Nullable Description describer) {
            this.describer = describer;
            this.id = id;
            this.text = text;
            this.isGlyph = isGlyph;
            this.mark = mark;
            this.tint = tint;
            this.description = description;
        }

        /** A Nerd Font glyph in a square button. */
        @NonNull
        public static Action glyph(int id, @NonNull String glyph) {
            return glyph(id, glyph, (CharSequence) null);
        }

        /** A Nerd Font glyph in a square button, named for TalkBack by {@code description}. */
        @NonNull
        public static Action glyph(int id, @NonNull String glyph,
                                   @Nullable CharSequence description) {
            return new Action(id, glyph, true, null, TINT_PRIMARY, description);
        }

        /** A Nerd Font glyph whose name follows the state it is in. */
        @NonNull
        public static Action glyph(int id, @NonNull String glyph, @NonNull Description describer) {
            return new Action(id, glyph, true, null, TINT_PRIMARY, null, describer);
        }

        /**
         * Draws this button at the centre of its own cell. A hit rectangle at either end of the
         * tab is stretched toward the tab's edge, so a tab of only end buttons would draw them
         * closer than a cell and a gap; this keeps the pitch the interior buttons have.
         */
        @NonNull
        public Action inCell() {
            inCell = true;
            return this;
        }

        /** What a screen reader says for this button right now; null when it has no name. */
        @Nullable
        CharSequence spokenDescription() {
            if (describer != null) return describer.get();
            return description;
        }

        /** A short read-out — the grid's size, or the help question mark — as wide as its text. */
        @NonNull
        public static Action label(int id, @NonNull String text) {
            return new Action(id, text, false, null, TINT_PRIMARY, text);
        }

        /** A short read-out that a screen reader should name differently, such as the ? as Help. */
        @NonNull
        public static Action label(int id, @NonNull String text,
                                   @NonNull CharSequence description) {
            return new Action(id, text, false, null, TINT_PRIMARY, description);
        }

        /** A hand-drawn mark, in a square button the size a glyph's would be. */
        @NonNull
        public static Action drawn(int id, @NonNull Mark mark) {
            return drawn(id, mark, TINT_PRIMARY);
        }

        /** As above, in one of the tab's other colours. */
        @NonNull
        public static Action drawn(int id, @NonNull Mark mark, int tint) {
            return new Action(id, "", false, mark, tint, null);
        }

        /** As above, named by {@code describer} as the state is now. */
        @NonNull
        public static Action drawn(int id, @NonNull Mark mark, int tint,
                                   @NonNull Description describer) {
            return new Action(id, "", false, mark, tint, null, describer);
        }

        /** As above, named for TalkBack by {@code description}: a drawn mark has no words. */
        @NonNull
        public static Action drawn(int id, @NonNull Mark mark, int tint,
                                   @Nullable CharSequence description) {
            return new Action(id, "", false, mark, tint, description);
        }
    }

    /**
     * The frame a tab hangs off when it is not this view's own bounds: where it is, and the shape
     * it is drawn with. One instance is filled over and over, so nothing reads it after the call
     * that filled it.
     */
    public static final class Frame {
        /** The frame's bounds, in this view's coordinates. */
        public final RectF bounds = new RectF();
        /** The radius its corners are drawn at, as the user set it; 0 for a square frame. */
        public float radiusPx;
        /** The border it paints — the line the tab lines up inside, 0 when it paints none. */
        public float borderPx;
    }

    /** Where the tab's frame is now; asked afresh every time the tab is laid out or drawn. */
    public interface FrameSource {
        /** Fill {@code out}; false when there is no frame to hang a tab off any more. */
        boolean fillFrame(@NonNull Frame out);
    }

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The marks' own paint, so a hand-drawn button cannot disturb the tab's fill and stroke. */
    private final Paint mMarkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final RectF mTab = new RectF();
    private final List<Action> mActions = new ArrayList<>();
    /** The frame the tab is laid out inside: this view's bounds, or what a frame source says. */
    private final RectF mBounds = new RectF();
    /** Scratch for the shape the tab is painted through; never allocated per frame. */
    private final RectF mClip = new RectF();
    /** The static grain tile over the scrim, or null for none. */
    @Nullable private android.graphics.drawable.Drawable mGrain;
    private int mGrainPercent;
    /** The keyboard focus ring around one button; scratch, never allocated per frame. */
    private final RectF mFocusRing = new RectF();
    @Nullable private FrameSource mFrameSource;
    private final Frame mFrame = new Frame();
    /** One hit rectangle per action, in this view's coordinates; recomputed with the geometry. */
    private RectF[] mButtons = new RectF[0];
    /** Each action's asked-for width, in the order they are drawn. */
    private float[] mWidths = new float[0];
    private float[] mCellCenters = new float[0];
    private final RectF mDrawBox = new RectF();
    /**
     * The tab where it rests once fully out ({@link #restingTabBounds}), kept with what it was laid
     * out from — the corner, the frame and its border — and laid out again only when one moved or
     * the actions changed; never by moving the slide's progress.
     */
    private final RectF mRestingTab = new RectF();
    private RectF[] mRestingButtons = new RectF[0];
    private final RectF mRestingFrame = new RectF();
    private int mRestingCorner = CornerZones.NONE;
    private float mRestingBorderPx = -1f;
    private boolean mRestingValid;
    /** The ids drawn in the error colour rather than the primary one. */
    private final List<Integer> mAlerted = new ArrayList<>();
    @Nullable private ValueAnimator mAnimator;
    /** The radius the page is drawn at; 0 until a page says otherwise. */
    private float mPaneRadiusPx;
    /** The border the page paints — the line the tab lines up inside, 0 when it paints none. */
    private float mPaneBorderPx;
    /**
     * The tab's glass: the app's shared pre-blurred wallpaper frame, shown through the tab's
     * shape at the tab's position on screen, under the scrim. Null while the app has no blur
     * frame, and the scrim then stands alone.
     */
    @Nullable private Bitmap mFrostFrame;
    @Nullable private BitmapShader mFrostShader;
    private final Paint mFrostPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix mFrostMatrix = new Matrix();
    private final Rect mFrostRect = new Rect();
    /** Where the tab stands over the wallpaper; see {@link GlassAnchor#place}. */
    private final GlassAnchor.Placement mPlacement = new GlassAnchor.Placement();
    /** The wallpaper's live x-offset the frost follows, or null while nothing pans. */
    @Nullable private com.termux.app.chrome.WallpaperParallax mParallax;
    /** Draws the tab's frost again on any frame its page moved: the glass service asks, nobody pushes. */
    private final com.termux.app.chrome.SlabAim mSlabAim = new com.termux.app.chrome.SlabAim(this);
    @Nullable private ColorFilter mFrostFilter;
    /** The sink dim the frost paint's filter last undid; 255 for the plain frost. */
    private int mFilterKeptBrightness = 0xFF;
    /** Fancier Glass on the tab's blur, or null for the plain frost. */
    @Nullable private GlassRefraction.Look mLook;
    /** The program the blur draws through while {@link #mLook} is set and the phone runs one. */
    @Nullable private GlassRefraction.Program mProgram;
    /** Scratch for the frost's aim and the rim's rect; never allocated per frame. */
    private final GlassAnchor.Aim mAim = new GlassAnchor.Aim();
    private final float[] mRim = new float[4];
    /** Scratch for the tab's path points; never allocated per frame. */
    private final float[] mPathPoints = new float[CornerTabGeometry.PATH_POINTS * 2];
    /** The corner it comes out of; {@link CornerZones#NONE} until a page or the default says. */
    private int mCorner = CornerZones.NONE;
    private float mProgress;
    private boolean mShown;
    /** Sliding back in; cleared when the slide lands or a show() turns it round. */
    private boolean mRetracting;
    @Nullable private Listener mListener;

    public PaneControlsView(@NonNull Context context) {
        super(context);
        mGlyphPaint.setTypeface(NerdFontSpans.typeface(context));
        mGlyphPaint.setTextAlign(Paint.Align.CENTER);
        mGlyphPaint.setTextSize(sp(14));
        mLabelPaint.setTypeface(Typeface.DEFAULT_BOLD);
        mLabelPaint.setTextAlign(Paint.Align.CENTER);
        mLabelPaint.setTextSize(sp(12));
        mMarkPaint.setStyle(Paint.Style.STROKE);
        mMarkPaint.setStrokeCap(Paint.Cap.ROUND);
        mMarkPaint.setStrokeWidth(dp(1.35f));
        setWillNotDraw(false);
        setClickable(false);
        // Focusable only while the tab is out (see syncAccessibility), and never in touch mode:
        // the tab is reachable by Tab and the arrow keys but never takes the terminal's focus
        // off it by being touched or by appearing.
        setFocusable(false);
        setFocusableInTouchMode(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ViewCompat.setAccessibilityDelegate(this, mAccessibility);
    }

    /**
     * The tab's buttons as virtual views, while the tab is out: the view draws them itself, so
     * without this TalkBack finds nothing to name or press. Down, the view stays out of the tree
     * so the overlay it lives on never takes accessibility focus over the page.
     */
    private final ExploreByTouchHelper mAccessibility = new ExploreByTouchHelper(this) {
        private final RectF mBoundsF = new RectF();

        /**
         * What a screen reader says for a button: its description, else its label for a labelled
         * button, else nothing. Every caller names its glyphs and marks, so the nothing is a
         * guard, not a path: ExploreByTouchHelper throws on a node with neither text nor
         * description, and a silent node would be no use anyway.
         */
        @Nullable
        private CharSequence spoken(@Nullable Action action) {
            if (action == null) return null;
            CharSequence named = action.spokenDescription();
            if (named != null && named.length() > 0) return named;
            if (!action.isGlyph && action.mark == null && !action.text.isEmpty()) return action.text;
            return null;
        }

        @Override
        protected int getVirtualViewAt(float x, float y) {
            int id = actionAt(x, y);
            if (id == ACTION_NONE) return ExploreByTouchHelper.INVALID_ID;
            int index = indexOf(id);
            return index < 0 || spoken(mActions.get(index)) == null
                ? ExploreByTouchHelper.INVALID_ID : id;
        }

        @Override
        protected void getVisibleVirtualViews(List<Integer> virtualViewIds) {
            if (!isControlsShown()) return;
            for (Action action : mActions) {
                if (spoken(action) != null) virtualViewIds.add(action.id);
            }
        }

        @Override
        protected void onPopulateNodeForVirtualView(int virtualViewId,
                                                    @NonNull AccessibilityNodeInfoCompat node) {
            int index = indexOf(virtualViewId);
            Action action = index < 0 ? null : mActions.get(index);
            CharSequence spoken = spoken(action);
            // Never null: the helper requires text or a description on every node it hands out.
            node.setContentDescription(spoken != null ? spoken
                : getResources().getString(android.R.string.untitled));
            node.setClassName(android.widget.Button.class.getName());
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
            Rect bounds = new Rect(0, 0, 1, 1);
            if (actionBounds(virtualViewId, mBoundsF)) mBoundsF.roundOut(bounds);
            node.setBoundsInParent(bounds);
        }

        @Override
        protected boolean onPerformActionForVirtualView(int virtualViewId, int action,
                                                        @Nullable android.os.Bundle arguments) {
            return action == AccessibilityNodeInfoCompat.ACTION_CLICK && activate(virtualViewId);
        }

        @Override
        protected void onVirtualViewKeyboardFocusChanged(int virtualViewId, boolean hasFocus) {
            invalidate();
        }
    };

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return mAccessibility.dispatchKeyEvent(event) || super.dispatchKeyEvent(event);
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction,
                                  @Nullable Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        mAccessibility.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
    }

    @Override
    protected boolean dispatchHoverEvent(android.view.MotionEvent event) {
        return mAccessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event);
    }

    /** In the accessibility tree only while the tab is out and has buttons to name. */
    private void syncAccessibility() {
        int wanted = mShown && !mRetracting && !mActions.isEmpty()
            ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO;
        if (getImportantForAccessibility() != wanted) setImportantForAccessibility(wanted);
        // The same condition gates the keyboard: Tab and the arrows reach the buttons only while
        // the tab is out; when it goes, focus (and the helper's virtual focus) goes with it.
        boolean keyboardReachable = wanted == IMPORTANT_FOR_ACCESSIBILITY_YES;
        if (isFocusable() != keyboardReachable) setFocusable(keyboardReachable);
        mAccessibility.invalidateRoot();
    }

    public void setListener(@Nullable Listener listener) {
        mListener = listener;
    }

    /**
     * The shape the page draws itself with: the radius of its corners and the width of the border
     * it paints on them. Everything the tab lines up against comes from these two — it sits inside
     * the border's own line rather than against the bounding box behind it, and starts far enough
     * along that edge that the corner arc never cuts it. A page that paints no border passes 0 and
     * the tab lands on the bounding box, as a square page's always has.
     */
    public void setPaneBorder(float radiusPx, float strokePx) {
        float radius = Math.max(0f, radiusPx);
        float stroke = Math.max(0f, strokePx);
        if (mPaneRadiusPx == radius && mPaneBorderPx == stroke) return;
        mPaneRadiusPx = radius;
        mPaneBorderPx = stroke;
        invalidate();
    }

    /**
     * The blur the tab shows through its scrim: the app's shared pre-blurred wallpaper frame
     * ({@code frameRect} says where it lies on screen) and the frost's vibrancy filter. Pass a
     * null frame while the app has none — blur off, or no still picture — and the scrim stands
     * alone. Compared by identity, as the pane's own slab does: a re-dress with what the tab
     * already wears costs nothing.
     */
    public void setPaneGlass(@Nullable Bitmap frame, @NonNull Rect frameRect,
                             @Nullable ColorFilter frostFilter) {
        setPaneGlass(frame, frameRect, frostFilter, null);
    }

    /**
     * {@link #setPaneGlass(Bitmap, Rect, ColorFilter)} that also follows the wallpaper's
     * parallax, sampling the frame {@code parallax.offsetPx()} further along on every draw; null
     * while nothing pans.
     */
    public void setPaneGlass(@Nullable Bitmap frame, @NonNull Rect frameRect,
                             @Nullable ColorFilter frostFilter,
                             @Nullable com.termux.app.chrome.WallpaperParallax parallax) {
        setPaneGlass(frame, frameRect, frostFilter, parallax, null);
    }

    /** Whose glass this slab is, for the glass service's place: a window's until told otherwise. */
    public void wearAs(@NonNull com.termux.app.look.Wearer wearer) {
        mSlabAim.wearAs(wearer);
    }

    /**
     * {@link #setPaneGlass(Bitmap, Rect, ColorFilter, com.termux.app.chrome.WallpaperParallax)}
     * under Fancier Glass: the blur is bent at the tab's rim and lit along it, through
     * {@link GlassRefraction}, while the scrim over it stays the tab's own. Null is the plain
     * frost — the default mode, and what every phone below API 33 draws whatever it is handed.
     */
    public void setPaneGlass(@Nullable Bitmap frame, @NonNull Rect frameRect,
                             @Nullable ColorFilter frostFilter,
                             @Nullable com.termux.app.chrome.WallpaperParallax parallax,
                             @Nullable GlassRefraction.Look look) {
        Bitmap live = frame != null && !frame.isRecycled() ? frame : null;
        if (live == mFrostFrame && mFrostFilter == frostFilter && mFrostRect.equals(frameRect)
            && mParallax == parallax && Objects.equals(look, mLook)) {
            return;
        }
        mParallax = parallax;
        mSlabAim.setParallax(parallax);
        mLook = look;
        if (live != mFrostFrame || mFrostShader == null) {
            // CLAMP and a shader, as every other glass surface here draws the same frame: it does
            // not always reach the screen's full width, and a plain drawBitmap left a sharp strip.
            mFrostShader = live == null
                ? null : new BitmapShader(live, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        mFrostFrame = live;
        mFrostPaint.setColorFilter(frostFilter);
        mFilterKeptBrightness = 0xFF;
        mFrostFilter = frostFilter;
        mFrostRect.set(frameRect);
        syncRefraction();
        invalidate();
    }

    /**
     * Points the frost paint at the program or at the frame's own shader, whichever the look
     * asks for and the phone can run; on a dress, never per draw, since the program captures its
     * input when it is set.
     */
    private void syncRefraction() {
        BitmapShader shader = mFrostShader;
        GlassRefraction.Look look = mLook;
        if (look == null || shader == null || !GlassRefraction.available()) {
            mProgram = null;
            mFrostPaint.setShader(shader);
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        GlassRefraction.Program program = mProgram;
        if (program == null || program.density() != density) {
            program = GlassRefraction.Program.create(density);
        }
        mProgram = program;
        if (program == null) {
            // The driver refused the program: the plain frost is the look this phone gets.
            mFrostPaint.setShader(shader);
            return;
        }
        program.setLook(look);
        program.setInput(shader);
        program.applyTo(mFrostPaint);
    }

    /** True while the tab shows the wallpaper blur under its scrim. */
    public boolean hasPaneGlass() {
        return mFrostShader != null;
    }

    /** True while the tab's blur is drawn through the refraction program rather than plain. */
    public boolean refracts() {
        return mProgram != null;
    }

    /**
     * Where the tab's frame is, for a caller whose frame is not this view. The source is asked
     * afresh on every layout and every frame drawn, so a pane that moves under a tab already out
     * carries it along; it also answers the shape, which {@link #setPaneBorder} would otherwise
     * have to be told again every time the pane changed. Null puts the tab back on this view's
     * own bounds, which is where a page wants it.
     */
    public void setFrameSource(@Nullable FrameSource source) {
        mFrameSource = source;
        invalidate();
    }

    /**
     * Read where the tab's frame is now into {@link #mBounds}; false when there is none, which is
     * a pane that has gone while its tab was out.
     */
    private boolean readFrame() {
        if (mFrameSource == null) {
            mBounds.set(0f, 0f, getWidth(), getHeight());
            return getWidth() > 0 && getHeight() > 0;
        }
        if (!mFrameSource.fillFrame(mFrame)) {
            mBounds.setEmpty();
            return false;
        }
        mBounds.set(mFrame.bounds);
        mPaneRadiusPx = Math.max(0f, mFrame.radiusPx);
        mPaneBorderPx = Math.max(0f, mFrame.borderPx);
        return mBounds.width() > 0f && mBounds.height() > 0f;
    }

    /** The corner the tab is out of, or coming out of. */
    public int corner() {
        return mCorner == CornerZones.NONE ? defaultCorner() : mCorner;
    }

    /**
     * Where a tab nobody aimed goes: the top-trailing corner, which is where every place on the
     * wall has always carried its controls.
     */
    private int defaultCorner() {
        return CornerZones.corner(true, false, getLayoutDirection() == LAYOUT_DIRECTION_RTL);
    }

    /**
     * The buttons this tab carries, in reading order. Replacing them keeps whatever the tab is
     * doing — a page that swaps the pair for a read-out while the tab is out does not have to put
     * it away first — and an id that is no longer here loses its alert with it.
     */
    public void setActions(@NonNull Action... actions) {
        setActions(Arrays.asList(actions));
    }

    /** As above, for a caller that builds its buttons from the state it is in. */
    public void setActions(@NonNull Collection<Action> actions) {
        mActions.clear();
        mActions.addAll(actions);
        mButtons = new RectF[mActions.size()];
        mWidths = new float[mActions.size()];
        mCellCenters = new float[mActions.size()];
        for (int i = 0; i < mActions.size(); i++) mButtons[i] = new RectF();
        mRestingButtons = new RectF[mActions.size()];
        for (int i = 0; i < mActions.size(); i++) mRestingButtons[i] = new RectF();
        mRestingValid = false;
        for (int i = mAlerted.size() - 1; i >= 0; i--) {
            if (indexOf(mAlerted.get(i)) < 0) mAlerted.remove(i);
        }
        syncAccessibility();
        invalidate();
    }

    /**
     * Whether one button reads as an alert: the error colour, as a close does. The display window's
     * power glyph turns while a display is running.
     */
    public void setActionAlert(int id, boolean alert) {
        boolean was = mAlerted.contains(id);
        if (was == alert) return;
        if (alert) mAlerted.add(id);
        else mAlerted.remove(Integer.valueOf(id));
        invalidate();
    }

    /** Its glass is the tab alone, where it is drawn now; the rest of the view is clear. */
    @Override
    public boolean showsGlassAt(float x, float y) {
        if (!mShown || mProgress <= 0f || mActions.isEmpty()) return false;
        computeGeometry();
        return mTab.contains(x, y);
    }

    /** Out, or on its way out: a retracting tab is already gone to a tap, and show() brings it back. */
    public boolean isControlsShown() {
        return mShown && !mRetracting;
    }

    /**
     * Slide out at the top-trailing corner, for a tab nobody aimed — a mode's own chrome coming
     * out on its own, rather than a finger asking for it somewhere in particular.
     */
    public void show() {
        show(defaultCorner());
    }

    /**
     * Slide out at one corner. A tab still retracting turns round here rather than staying put -
     * the pencil puts the pair away and, in the same touch, editing asks for the grid's size in
     * its place. A tab already out at another corner starts again from the new one, so it always
     * comes out of the corner the finger asked at.
     */
    public void show(int corner) {
        boolean moved = corner() != corner;
        mCorner = corner;
        if (mShown && !mRetracting) {
            if (!moved) return;
            mProgress = 0f;
        }
        animateTo(1f, false);
        mShown = true;
        mRetracting = false;
        syncAccessibility();
    }

    /**
     * Out at once, with no motion: chrome that belongs to a mode the user is already in, rather
     * than a tab a finger asked for. A maximised pane's tab is re-asserted this way on every
     * render, and animating it there would make it flicker out and back on each one.
     */
    public void showNow(int corner) {
        if (mAnimator != null) mAnimator.cancel();
        mCorner = corner;
        mProgress = 1f;
        mShown = true;
        mRetracting = false;
        syncAccessibility();
        invalidate();
    }

    public void dismiss() {
        if (!mShown || mRetracting) return;
        animateTo(0f, true);
        mRetracting = true;
        syncAccessibility();
    }

    /**
     * Gone at once: the tab is making way for something that covers it whole, so sliding it out
     * from under the new thing would only be seen as a glitch at its edge.
     */
    public void dismissNow() {
        if (mAnimator != null) mAnimator.cancel();
        mProgress = 0f;
        mShown = false;
        mRetracting = false;
        mCorner = CornerZones.NONE;
        syncAccessibility();
        invalidate();
    }

    /** Run one button; false when the id is not on this tab. */
    public boolean activate(int id) {
        if (mListener == null || indexOf(id) < 0) return false;
        mListener.onPaneControlAction(id);
        // A state-named button (minimal, tiling) may read differently now.
        mAccessibility.invalidateRoot();
        return true;
    }

    /** The button at {@code (x, y)}, or {@link #ACTION_NONE}; nothing answers while half shown. */
    public int actionAt(float x, float y) {
        if (!mShown || mProgress < .35f || mActions.isEmpty()) return ACTION_NONE;
        computeGeometry();
        for (int i = 0; i < mButtons.length; i++) {
            if (mButtons[i].contains(x, y)) return mActions.get(i).id;
        }
        return ACTION_NONE;
    }

    /**
     * The bounds of one button while the tab is up, in this view's coordinates; false when the tab
     * is down, half shown, or carries no such action.
     */
    public boolean actionBounds(int id, @NonNull RectF out) {
        if (!isControlsShown() || mProgress < .35f) return false;
        int index = indexOf(id);
        if (index < 0) return false;
        computeGeometry();
        out.set(mButtons[index]);
        return !out.isEmpty();
    }

    /** Where the tab sits on screen, for a popup that has to hang off it. */
    public void tabBounds(@NonNull RectF out) {
        computeGeometry();
        out.set(mTab);
    }

    /**
     * Where the tab sits once fully out, while it is out or coming out; false when it is down or
     * going away. Unlike {@link #tabBounds} this does not follow the slide, so chrome that keeps
     * clear of the tab does not hop along with it.
     */
    public boolean restingTabBounds(@NonNull RectF out) {
        if (!isControlsShown()) return false;
        if (mActions.isEmpty() || !readFrame()) {
            out.setEmpty();
            return false;
        }
        int corner = corner();
        if (!mRestingValid || corner != mRestingCorner || mPaneBorderPx != mRestingBorderPx
            || !mBounds.equals(mRestingFrame)) {
            for (int i = 0; i < mActions.size(); i++) mWidths[i] = buttonWidth(mActions.get(i));
            CornerTabGeometry.layout(corner, mBounds, mWidths, mActions.size(), dp(8), dp(5),
                dp(TAB_HEIGHT_DP), mPaneBorderPx, dp(3),
                dp(CornerTabGeometry.TAB_CORNER_HOLD_DP), 1f, mRestingTab, mRestingButtons);
            mRestingCorner = corner;
            mRestingBorderPx = mPaneBorderPx;
            mRestingFrame.set(mBounds);
            mRestingValid = true;
        }
        out.set(mRestingTab);
        return !out.isEmpty();
    }

    private int indexOf(int id) {
        for (int i = 0; i < mActions.size(); i++) {
            if (mActions.get(i).id == id) return i;
        }
        return -1;
    }

    private void animateTo(float target, boolean clearOnEnd) {
        if (mAnimator != null) mAnimator.cancel();
        mAnimator = ValueAnimator.ofFloat(mProgress, target);
        mAnimator.setDuration(190L);
        mAnimator.setInterpolator(new DecelerateInterpolator(1.8f));
        mAnimator.addUpdateListener(animation -> {
            mProgress = (Float) animation.getAnimatedValue();
            invalidate();
        });
        mAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (clearOnEnd && mProgress <= 0f) {
                    mShown = false;
                    mRetracting = false;
                }
            }
        });
        mAnimator.start();
    }

    /** How wide one button is: a glyph's square, or the room its own text asks for. */
    private float buttonWidth(@NonNull Action action) {
        float square = dp(30);
        if (action.isGlyph || action.mark != null) return square;
        return Math.max(square, mLabelPaint.measureText(action.text) + dp(20));
    }

    /**
     * The tab at its corner: the buttons a finger's width apart in a 32dp tab. Where that lands is
     * {@link CornerTabGeometry}'s to say — the same rule a terminal pane's tab follows — and this
     * view brings only the sizes its own buttons wear.
     */
    private void computeGeometry() {
        if (mActions.isEmpty() || !readFrame()) {
            mTab.setEmpty();
            for (RectF button : mButtons) button.setEmpty();
            return;
        }
        for (int i = 0; i < mActions.size(); i++) mWidths[i] = buttonWidth(mActions.get(i));
        CornerTabGeometry.layout(corner(), mBounds, mWidths, mActions.size(), dp(8), dp(5),
            dp(TAB_HEIGHT_DP), mPaneBorderPx, dp(3),
            dp(CornerTabGeometry.TAB_CORNER_HOLD_DP), mProgress, mTab, mButtons, mCellCenters);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (!mShown || mProgress <= 0f || mActions.isEmpty()) return;
        computeGeometry();
        if (mTab.isEmpty()) return;
        Context context = getContext();
        int primary = MaterialColors.getColor(context, com.termux.shared.R.attr.termuxColorPrimary,
            ContextCompat.getColor(context, R.color.termux_primary));
        int surface = MaterialColors.getColor(context, com.termux.shared.R.attr.termuxColorSurfacePanel,
            ContextCompat.getColor(context, R.color.termux_surface_panel));
        int error = MaterialColors.getColor(context, com.termux.shared.R.attr.termuxColorError, Color.RED);
        int save = canvas.save();
        // Revealed through the page's own border, and clipped to the shape that border traces on
        // its inside: that clip is what rounds the tab's outer corner to the frame's own arc, and
        // what keeps everything the tab paints off the line. A page with no border clips to its
        // plain bounding box, which is what this always was.
        float arc = CornerTabGeometry.innerRadiusPx(mPaneRadiusPx, mPaneBorderPx);
        CornerTabGeometry.innerBounds(mBounds, mPaneBorderPx, mClip);
        if (arc > 0f) {
            mPath.reset();
            mPath.addRoundRect(mClip, arc, arc, Path.Direction.CW);
            canvas.clipPath(mPath);
        } else {
            canvas.clipRect(mClip);
        }

        // The tab's one free corner; the frame owns the other three, including the arc between the
        // tab and the frame side, and the edge that meets the frame side is a straight T-junction.
        float radius = CornerTabGeometry.tabCornerRadiusPx(arc, mTab.height(), mTab.width());
        // The fill runs a hair past the edge and is trimmed there by the clip, so no anti-aliased
        // seam opens up between the tab and the border it comes out from behind.
        CornerTabGeometry.buildTabFill(corner(), mClip, mTab, radius, dp(1), mPathPoints, mPath);
        drawMaterial(canvas, surface, radius);

        // One line around frame and tab together: the frame's own stroke is the tab's outer edge,
        // so all the tab draws is the boundary it shares with the page's interior. Drawing its
        // outer edge as well is what used to leave a second line beside the border.
        CornerTabGeometry.buildTabOutline(corner(), mClip, mTab, radius, mPathPoints, mPath);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(dp(CornerTabGeometry.TAB_OUTLINE_DP));
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setStrokeJoin(Paint.Join.ROUND);
        mPaint.setColor(ColorUtils.setAlphaComponent(primary, Math.round(225f * mProgress)));
        canvas.drawPath(mPath, mPaint);

        int alpha = Math.round(255f * mProgress);
        int tertiary = MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorTertiary, primary);
        for (int i = 0; i < mActions.size(); i++) {
            Action action = mActions.get(i);
            int tint = mAlerted.contains(action.id) ? error
                : action.tint == TINT_ERROR ? error
                : action.tint == TINT_TERTIARY ? tertiary : primary;
            int color = ColorUtils.setAlphaComponent(tint, alpha);
            if (hasFocus() && mAccessibility.getKeyboardFocusedVirtualViewId() == action.id) {
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(dp(1.5f));
                mPaint.setColor(color);
                mFocusRing.set(mButtons[i]);
                mFocusRing.inset(dp(2), dp(2));
                canvas.drawRoundRect(mFocusRing, dp(6), dp(6), mPaint);
            }
            RectF box = mButtons[i];
            if (action.inCell) {
                mDrawBox.set(box);
                mDrawBox.offset(mCellCenters[i] - box.centerX(), 0f);
                box = mDrawBox;
            }
            if (action.mark != null) {
                mMarkPaint.setStyle(Paint.Style.STROKE);
                mMarkPaint.setStrokeCap(Paint.Cap.ROUND);
                mMarkPaint.setStrokeWidth(dp(1.35f));
                mMarkPaint.setColor(color);
                action.mark.draw(canvas, box, mMarkPaint,
                    getResources().getDisplayMetrics().density);
            } else {
                drawText(canvas, box, action, color);
            }
        }
        canvas.restoreToCount(save);
    }

    /**
     * The tab's material, inside {@link #mPath}: the app's wallpaper blur at this tab's place
     * on screen under the panel scrim, or the scrim alone, stronger, when there is no blur. One
     * recipe for every screen — a terminal pane, the display window, the Widgets page — so the
     * buttons read the same wherever the corner is.
     *
     * @param radiusPx the tab's one free corner, which the refraction's rim turns
     */
    private void drawMaterial(@NonNull Canvas canvas, int surface, float radiusPx) {
        int save = canvas.save();
        canvas.clipPath(mPath);
        GlassRefraction.Program program = mProgram;
        // A software canvas refuses a RuntimeShader outright: a RealtimeBlurView drawing the
        // window into its bitmap is one. That pass only feeds another view's blur, so the tab
        // gives it the scrim alone rather than a draw that throws. A frame held in GPU memory
        // (HardwareFrame) is refused the same way.
        boolean frosted = mFrostFrame != null && !mFrostFrame.isRecycled() && mFrostShader != null
            && (canvas.isHardwareAccelerated()
                || (program == null && mFrostFrame.getConfig() != Bitmap.Config.HARDWARE));
        if (frosted) {
            aimFrost(mFrostFrame);
            if (program != null) {
                // The same aim, as uniforms; the rim runs along the tab's own free edge and its
                // one corner, and past the two edges that are the frame's.
                float[] aim = mAim.scaleOffset;
                program.setAim(aim[0], aim[1], aim[2], aim[3]);
                program.setFrameSize(mFrostFrame.getWidth(), mFrostFrame.getHeight());
                program.setLocal(mAim.local);
                GlassRefraction.Look look = mLook;
                float reach = look == null ? 0f
                    : GlassRefraction.seamReachPx(look, program.density(), radiusPx);
                GlassRefraction.rimRect(mRim, mTab.left, mTab.top, mTab.right, mTab.bottom, reach,
                    CornerTabGeometry.refractionSeams(corner()));
                program.setRect(mRim[0], mRim[1], mRim[2], mRim[3], radiusPx);
            } else {
                mAim.shaderMatrix(mFrostMatrix);
                mFrostShader.setLocalMatrix(mFrostMatrix);
            }
            mFrostPaint.setAlpha(Math.round(255f * mProgress));
            canvas.drawRect(mTab.left - dp(1), mTab.top - dp(1), mTab.right + dp(1),
                mTab.bottom + dp(1), mFrostPaint);
        }
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(scaleAlpha(ColorUtils.setAlphaComponent(surface,
            frosted ? SCRIM_ON_FROST_ALPHA : SCRIM_ALPHA)));
        canvas.drawRect(mClip, mPaint);
        if (mGrain != null) {
            mGrain.setBounds((int) Math.floor(mClip.left), (int) Math.floor(mClip.top),
                (int) Math.ceil(mClip.right), (int) Math.ceil(mClip.bottom));
            mGrain.draw(canvas);
        }
        canvas.restoreToCount(save);
    }

    /**
     * The Sheets grain over the tab's scrim, 0..100; 0 draws none. Static: the shared seeded tile,
     * so a tab at rest costs nothing more than before.
     */
    public void setGrainPercent(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        if (clamped == mGrainPercent) return;
        mGrainPercent = clamped;
        mGrain = clamped > 0
            ? com.termux.app.chrome.GlassLightModel.createGrainLayer(getResources(), clamped) : null;
        invalidate();
    }

    /** The colour at its own alpha scaled by the slide, so the material fades in with the tab. */
    private int scaleAlpha(int color) {
        return ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * mProgress));
    }

    /**
     * Aim the frost at the wallpaper under this view, into {@link #mAim}, exactly as the slab it
     * grows out of aims ({@link GlassAnchor#place}): past the page's slide, sink and tilt and the
     * wallpaper's parallax, so the tab shows the same screen-fixed wallpaper as the slab while
     * the page moves. Recomputed on every draw: the tab is out
     * only briefly and the overlay it lives in moves under the keyboard, so caching by position
     * buys nothing here and risks a stale aim.
     */
    private void aimFrost(@NonNull Bitmap frame) {
        GlassAnchor.place(this, mPlacement);
        mAim.set(mPlacement.toScreen, mFrostRect, frame.getWidth(), frame.getHeight(),
            mParallax == null ? 0f : mParallax.offsetPx(),
            mParallax == null ? 0f : mParallax.offsetYPx());
        // And past the sink's dim on the page's layer, as the slab does.
        int kept = mPlacement.keptBrightness;
        if (kept != mFilterKeptBrightness) {
            mFilterKeptBrightness = kept;
            mFrostPaint.setColorFilter(GlassFilters.undimmed(mFrostFilter, kept));
        }
    }

    private void drawText(@NonNull Canvas canvas, @NonNull RectF button, @NonNull Action action,
                          int color) {
        Paint paint = action.isGlyph ? mGlyphPaint : mLabelPaint;
        paint.setColor(color);
        float baseline = button.centerY() - (paint.ascent() + paint.descent()) / 2f;
        canvas.drawText(action.text, button.centerX(), baseline, paint);
    }

    /**
     * A detach lands whatever motion was under way. The terminal's pane tree takes this view off
     * its host and puts it back on every render, and a render follows the dismiss that the
     * minimal glyph asks for in the same call — so a cancelled retract used to leave the tab
     * fully drawn, {@code mShown} and {@code mRetracting} both true: nothing on the wall could put
     * it away again (a tap off it asks {@link #isControlsShown}, which said no) and nothing could
     * bring it back either. A retract that was cut short is a tab that is gone; a reveal that was
     * cut short is a tab that is out.
     */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mSlabAim.attach();
    }

    @Override
    protected void onDetachedFromWindow() {
        mSlabAim.detach();
        landMotion();
        super.onDetachedFromWindow();
    }

    /** Where the tab was heading, asserted at once; nothing while it is at rest. */
    private void landMotion() {
        if (mAnimator == null) return;
        ValueAnimator animator = mAnimator;
        mAnimator = null;
        animator.cancel();
        if (mRetracting) {
            mProgress = 0f;
            mShown = false;
            mRetracting = false;
            mCorner = CornerZones.NONE;
        } else if (mShown) {
            mProgress = 1f;
        }
        invalidate();
    }

    /** Font-scale-aware px for a size in sp. */
    private float sp(float value) {
        return android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, value,
            getResources().getDisplayMetrics());
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
