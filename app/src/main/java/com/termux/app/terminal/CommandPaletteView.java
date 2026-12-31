package com.termux.app.terminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.termux.R;
import com.termux.app.chrome.GlassTokens;
import com.termux.app.chrome.RetroCase;
import com.termux.app.chrome.RetroCaseSkin;
import com.termux.app.launcher.icon.FocusOutlineRenderer;
import com.termux.app.launcher.widget.HomeSwipePolicy;
import com.termux.app.launcher.widget.builtin.GlanceReading;
import com.termux.app.terminal.inappkeyboard.InAppKeyboardPaletteFactory;
import com.termux.app.wall.BorderDrag;

import java.util.ArrayList;
import java.util.List;

/**
 * The command palette's drawn surface: a query line under lines of result tiles, the best match
 * beside the query line and the rest filling the lines upward, scrolling past the fourth
 * ({@link CommandPaletteTiles}), on its own glass or over a glass the host gives it.
 *
 * <p>Everything is drawn on one canvas rather than composed from child views because the whole
 * rectangle is spring-animated from the space bar every frame: a view tree would need a measure
 * and layout pass per frame, and the clipped list that stands on its bottom edge with its focus
 * wash has no natural widget anyway.
 *
 * <p>The backdrop blur is not drawn here. The host stacks the panel's backdrop
 * ({@code chrome.PanelBackdrop}) clipped to this rectangle's outline underneath; this view draws
 * the tint, gradient, specular, rim and content over it.
 *
 * <p>Colors resolve through Material roles and every label is contrast-checked against the
 * composited glass with {@link InAppKeyboardPaletteFactory#ensureContrast}, because the live
 * wallpaper shows through the blur.
 */
public final class CommandPaletteView extends View implements RetroCaseSkin.Inked {

    public interface Callbacks {
        /** A tap landed on the row at {@code index} in the current row list. */
        void onRowTapped(int index);

        /**
         * A tap landed on the trailing chip of the row at {@code index}: the
         * row's own action, the contact results' call button.
         */
        void onRowActionTapped(int index);

        /** A long press landed on the row at {@code index}: the secondary action for that row. */
        void onRowLongPressed(int index);

        /** A tap landed outside the palette, or a swipe that began there was let go. */
        void onOutsideTapped();

        /** The card was swiped down: far enough or fast enough to put it away. */
        default void onSwipedDown() {}

        /**
         * A tap landed on the Glance line: on its item ({@code item}), or on the date and the
         * weather.
         */
        default void onGlanceTapped(boolean item) {}

        /** A long press landed on the Glance line. */
        default void onGlanceLongPressed() {}

        /** A tap landed on the offer the Glance line shows after a long press. */
        default void onGlanceHideTapped() {}
    }

    /**
     * Where the in-app keyboard, the floating keyboard's frame and the dock stand at a touch, as
     * {@code left, top, right, bottom} quadruples in this view's coordinates. Asked on each
     * touch-down, since a floating keyboard can be dragged while the palette is open.
     */
    public interface PassThroughSource {
        @Nullable
        float[] passThroughRects();
    }

    public static final int KIND_CATEGORY = 0;
    public static final int KIND_ENTRY = 1;
    public static final int KIND_NOTICE = 2;

    /** One line of the ledger: a category rule, an action row, or a full-width notice. */
    public static final class Row {
        final int kind;
        final String primary;
        @Nullable final String description;
        final String shortcut;
        /** What the row shows at its end, quietly: a chord, or what Enter does with it. */
        final String detail;
        final boolean enabled;
        /** Leading artwork, for app rows; text rows leave the gutter out entirely. */
        @Nullable final Drawable icon;
        /** The icon is a bare glyph, drawn in the ink of the name beside it. */
        final boolean glyph;
        /** The letters of the circle a contact wears in the icon's place; empty for every other row. */
        @NonNull final String initials;
        /**
         * Trailing chip the row carries, or {@code null} for rows without one.
         * The contact results' call button: the one row kind with an action
         * beside its name, so it is the only kind that draws one.
         */
        @Nullable final Action action;

        private Row(int kind, @NonNull String primary, @Nullable String description,
                    @NonNull String shortcut, @NonNull String detail, boolean enabled,
                    @Nullable Drawable icon, boolean glyph, @NonNull String initials,
                    @Nullable Action action) {
            this.kind = kind;
            this.primary = primary;
            this.description = description;
            this.shortcut = shortcut;
            this.detail = detail;
            this.enabled = enabled;
            this.icon = icon;
            this.glyph = glyph;
            this.initials = initials;
            this.action = action;
        }

        @NonNull
        public static Row category(@NonNull String label) {
            return new Row(KIND_CATEGORY, label, null, "", "", true, null, false, "", null);
        }

        @NonNull
        public static Row notice(@NonNull String text) {
            return new Row(KIND_NOTICE, text, null, "", "", true, null, false, "", null);
        }

        @NonNull
        public static Row entry(@NonNull String title, @Nullable String description,
                                @NonNull String shortcut, boolean enabled) {
            return entry(title, description, shortcut, enabled, null);
        }

        @NonNull
        public static Row entry(@NonNull String title, @Nullable String description,
                                @NonNull String shortcut, boolean enabled,
                                @Nullable Drawable icon) {
            return entry(title, description, shortcut, enabled, icon, null);
        }

        @NonNull
        public static Row entry(@NonNull String title, @Nullable String description,
                                @NonNull String shortcut, boolean enabled,
                                @Nullable Drawable icon, @Nullable Action action) {
            return entry(title, description, shortcut, shortcut, enabled, icon, action);
        }

        /** An entry whose end shows {@code detail} where it differs from the spoken shortcut. */
        @NonNull
        public static Row entry(@NonNull String title, @Nullable String description,
                                @NonNull String shortcut, @NonNull String detail,
                                boolean enabled, @Nullable Drawable icon,
                                @Nullable Action action) {
            return new Row(KIND_ENTRY, title, description, shortcut, detail, enabled, icon, false, "",
                action);
        }

        /** This row led by a circle of {@code initials}, as a contact is. */
        @NonNull
        Row withInitials(@NonNull String initials) {
            return new Row(kind, primary, description, shortcut, detail, enabled, icon, glyph, initials, action);
        }

        /** This row with its icon in the name's ink. The view tints the drawable: hand it one of its own. */
        @NonNull
        Row withGlyph() {
            return new Row(kind, primary, description, shortcut, detail, enabled, icon, true, initials, action);
        }

        /** Whether something stands before the name. */
        boolean isLed() {
            return icon != null || !initials.isEmpty();
        }

        /**
         * A trailing chip: an icon drawn inside its own round, so a
         * contact's call button is a button, not a word. Tapping it
         * opens the dialer on the row's number; the user places the call.
         */
        public static final class Action {
            @NonNull public final Drawable icon;

            public Action(@NonNull Drawable icon) {
                this.icon = icon;
            }
        }

        public boolean isSelectable() {
            return kind == KIND_ENTRY;
        }
    }

    // Geometry, in dp, from the handoff's 412 x 920 dp reference frame.
    /**
     * The filter row, and so the closed palette: Material's 48dp minimum touch height, tall enough
     * that a mid-range Corner radius reads as a rounded rect rather than a pill. Its type is
     * single-line and ellipsized and its baseline is centred in it, so it holds at 1.3x font scale.
     */
    private static final float FILTER_ROW_H = 48f;
    private static final float ARG_ROW_H = 30f;
    /**
     * The Glance line on the card's top edge: the date and the weather now at its start, the one
     * item at its end, on one line.
     */
    private static final float GLANCE_H = 36f;
    /** From the date to the weather, and the least room left between the weather and the item. */
    private static final float GLANCE_GAP = 10f;
    /** A Glance icon's square, and the gap from it to its words. */
    private static final float GLANCE_ICON = 16f;
    private static final float GLANCE_ICON_GAP = 5f;
    /** The least width worth giving the item's words before it is left out. */
    private static final float GLANCE_ITEM_MIN = 48f;
    private static final float ROW_PAD_LEFT = 14f;
    private static final float ROW_PAD_RIGHT = 12f;
    /** The phone inside the call chip's round. */
    private static final float ACTION_ICON_DP = 12f;
    /** How far outside its drawn round a tap still lands on the call chip: the round alone is too small for a thumb. */
    private static final float ACTION_TAP_SLOP_DP = 12f;
    /** Room kept beside the selected chip as the row scrolls to it, so the next one peeks. */
    private static final float VIEWPORT_SLACK = 26f;
    /** A contact's letters, as a share of its circle's radius. */
    private static final float INITIALS_SIZE = 0.8f;
    /** How much of the accent a contact's circle takes over the glass. */
    private static final float INITIALS_TINT = 0.36f;
    private static final float HAIRLINE = 1f;
    /** Head of the argument row when the caller does not supply one of its own. */
    private static final String DEFAULT_ARGUMENT_PROMPT = "arg ❯";
    private static final float SPECULAR_RADIUS = 320f;

    // Drop shadow, drawn here rather than taken from View elevation: the caster would have to be
    // the full-screen glass pane, whose platform shadow came out as a flat band under the bottom
    // edge with square ends that ignored the rounded corners. These rings are concentric with the
    // animated rounded rect, so the corners stay round and the falloff is smooth. Each ring is
    // faint and they accumulate outward-to-inward into a ramp.
    private static final float SHADOW_SPREAD = 14f;
    private static final float SHADOW_DROP = 5f;
    // Many thin rings rather than a few thick ones: at 7 rings the accumulation stepped in
    // measurable ~4-level plateaus, which is the banding that makes a faked shadow look faked.
    private static final int SHADOW_RINGS = 14;
    private static final int SHADOW_RING_ALPHA = 4;

    /** Fling decay per frame, and the speeds at which a fling starts and stops. */
    private static final float FLING_DECAY = 0.90f;
    private static final float FLING_MIN_START_DP = 60f;
    private static final float FLING_MIN_KEEP_DP = 24f;

    // Type sizes, in dp for a stable ledger grid under any font scale.
    // Material 3's type scale (sp), in the palette's monospace face: the field is a search bar
    // (body large), rows a dense list (body medium title, body small supporting line), chips,
    // categories and meta labels (label medium / small).
    private static final float M3_BODY_LARGE = 16f;
    private static final float M3_BODY_MEDIUM = 14f;
    private static final float M3_LABEL_SMALL = 11f;
    private static final float SIZE_CRUMB = M3_LABEL_SMALL;
    private static final float SIZE_META = M3_LABEL_SMALL;
    private static final float SIZE_FILTER = M3_BODY_LARGE;
    private static final float SIZE_CATEGORY = M3_LABEL_SMALL;
    private static final float SIZE_ROW = M3_BODY_MEDIUM;
    /**
     * Smallest the search hint shrinks to before it ellipsizes: the category rules' size, the
     * smallest type this view already sets.
     */
    private static final float SIZE_PLACEHOLDER_MIN = SIZE_CATEGORY;
    /**
     * Half a blink. The platform's own text cursor is on for this long and off for this long, and
     * the palette's has to read as the same thing: a line that is taking what you type.
     */
    private static final long CARET_BLINK_MS = 500L;
    /** How wide the caret is. A hairline read as part of the glyph beside it. */
    private static final float CARET_W = 2f;

    private final float mDensity;
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mMono = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    /** A contact's letters, heavier than the names since they are small. */
    private final TextPaint mInitials = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    /** The system sans: the control bar's query line, count chip and tile names. */
    private final TextPaint mSans = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    // The rows' places, cached per rows list, so a draw allocates nothing once the arrays have
    // grown to the rows.
    private boolean mOverHostGlass;
    private boolean[] mTileEntry = new boolean[0];
    /** Each row's bottom edge, up from the results' own; its height; and its place along the line. */
    private float[] mTileUpDp = new float[0];
    private float[] mTileHeightDp = new float[0];
    private int[] mTileColumn = new int[0];
    /** The rest of a name or a notice on its second line; null for one that keeps to one line. */
    private String[] mTileSecond = new String[0];
    /** One tile's width and height. */
    private float mTileWidthDp;
    private float mTileLineDp = CommandPaletteTiles.TILE_H_DP;
    /** The results' whole height, the pads above and below included. */
    private float mTileContentDp;
    @Nullable private List<Row> mTileRows;
    /** The width and type scale the tiles were measured for: either changing measures them again. */
    private float mTileFitWidth = -1f;
    private float mTileFitScale = -1f;
    private int mTileFill;
    private int mTileBorder;
    private int mTileFocusFill;
    private int mTileFocusBorder;
    private int mChipTint;
    private final RectF mTileRect = new RectF();
    /** A contact's initial: the mono face, bold, in the primary. */
    /** The 1 px round on an app icon's bounds. */
    private final RectF mRect = new RectF();
    private final RectF mFrame = new RectF();
    private final Path mShadowClip = new Path();
    /**
     * The rounded frame as a clip path. Every body and list fill is a square-cornered drawRect, so
     * clipping them to a plain rect let anything flush with the frame's bottom paint into the
     * corner arcs the surface's drawRoundRect leaves empty. Cached because it is rebuilt only when
     * the animated frame moves, not once per fill.
     */
    private final Path mFramePath = new Path();
    private boolean mFramePathDirty = true;
    /**
     * Region the overlay is modal over. The view fills the activity so the sprout can start at
     * the space bar, but only this rectangle may swallow touches — everything below it is the
     * in-app keyboard, and taps there have to reach the keys or the palette could never be typed
     * into.
     */
    private final RectF mModalBounds = new RectF();
    /** {@link #mModalBounds} packed for {@link CommandPaletteTouchPolicy}. */
    private final float[] mModalQuad = new float[4];
    /** The keyboard and the dock, which take their own touches even inside the modal bounds. */
    @Nullable private PassThroughSource mPassThrough;
    /**
     * The call chips of the visible rows, by row index. Rebuilt with every
     * draw of the list, so a chip can only be tapped
     * where it was just painted.
     */
    private final SparseArray<RectF> mActionRects = new SparseArray<>();

    @Nullable private Callbacks mCallbacks;

    private int mGlassBase;
    private int mPrimary;
    private int mOnSurface;
    /** {@link #mOnSurface} for the glance, which stands on the card itself. */
    private int mGlanceInk;
    private int mOnSurfaceVariant;
    private int mMeta;
    private int mChipFill;
    /** The selected row: secondary container under on-secondary-container ink. */
    private int mSelectedFill;
    private int mSelectedInk;
    /** What a call chip's phone is drawn in, and the icon it was last given to. */
    private int mActionInk;
    @Nullable private Drawable mActionInked;
    /** A contact's circle and the letters on it. */
    private int mInitialsFill;
    private int mInitialsInk;
    private int mSelectedMeta;
    private float mRadius;
    private float mBodyAlpha;
    private float mProgress;

    private List<Row> mRows = new ArrayList<>();
    /** The Glance line on the card's top edge, or null for none. */
    @Nullable private GlanceReading.Line mGlance;
    /** Whether the Glance line shows its offer to hide it in place of its item. */
    private boolean mGlanceOffer;
    private String mGlanceHideLabel = "";
    /** Where the item, or the offer, was last drawn; empty when the line has neither. */
    private final RectF mGlanceEndRect = new RectF();
    /**
     * The Glance line's two icons, the sky's and the item's, as the Home widget draws them. Made
     * once after the line or the inks change, at the next draw, and kept; null for none.
     */
    @Nullable private Drawable mGlanceSky;
    @Nullable private Drawable mGlanceItemIcon;
    private boolean mGlanceIconsStale = true;
    private int mWarm;
    private int mFocusIndex = -1;
    private String mMetaText = "";
    private String mCrumb = "";
    private String mQuery = "";
    private String mQueryPlaceholder = "";
    /** Width of the frame once fully open; what the hint is fitted to. 0 until the host says. */
    private float mOpenFrameWidth;
    /** The hint's fitted type size, and the hint and open width it was fitted for. */
    private float mPlaceholderSize;
    @Nullable private String mPlaceholderFitText;
    private float mPlaceholderFitWidth = -1f;
    /** Caret index into the active buffer (query or argument value); values past the end clamp. */
    private int mQueryCursor = Integer.MAX_VALUE;
    /** Whether the caret is in its on half. Always true while it is not blinking at all. */
    private boolean mCaretOn = true;
    /** Whether the blink is running; nothing is posted while the palette is closed. */
    private boolean mCaretBlinking;
    private boolean mArgumentMode;
    private String mArgumentPlaceholder = "";
    /** Prompt drawn at the head of the argument row; capture mode replaces the default. */
    @NonNull private String mArgumentPrompt = DEFAULT_ARGUMENT_PROMPT;
    private String mArgumentValue = "";
    /** How far the results are scrolled up from the best match, px. */
    private float mScrollOffset;

    private final float mTouchSlop;
    /** True while the offset is the finger's rather than the focused row's. */
    private boolean mUserScrolled;
    private boolean mDragging;
    /** The finger went past the slop from a press on the card: its release is no tap. */
    private boolean mMovedOnCard;
    /** The finger pulls the card down, with no results left above to scroll to. */
    private boolean mPullingDown;
    /** Pending long-press callback, or null when none is armed. */
    @Nullable private Runnable mLongPress;
    /** Set once a long press has acted, so the following UP does not also tap the row. */
    private boolean mLongPressFired;
    private float mDownX;
    private float mDownY;
    private float mLastTouchY;
    private final PaletteAccessibility mAccessibility;
    @Nullable private VelocityTracker mVelocity;
    private float mFlingVelocity;
    private final Runnable mFlingStep = this::stepFling;

    public CommandPaletteView(@NonNull Context context) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mMono.setTypeface(Typeface.MONOSPACE);
        mSans.setTypeface(Typeface.DEFAULT);
        mInitials.setTypeface(Typeface.DEFAULT_BOLD);
        mInitials.setTextAlign(Paint.Align.CENTER);
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(HAIRLINE * mDensity);
        setClickable(true);
        mAccessibility = new PaletteAccessibility(this);
        ViewCompat.setAccessibilityDelegate(this, mAccessibility);
        ViewCompat.setImportantForAccessibility(this, ViewCompat.IMPORTANT_FOR_ACCESSIBILITY_YES);
        refreshPalette();
    }

    @Override
    public boolean dispatchHoverEvent(MotionEvent event) {
        // Touch exploration finds the virtual rows through hover events.
        return mAccessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event);
    }

    /** Where the sheet's glass comes from: the in-app keyboard's palette, so the two match. */
    public interface GlassBaseSource {
        @ColorInt int glassBaseColor();

        /** The tint's alpha over the backdrop: the dock's own unless the source wears another glass. */
        default int glassBaseAlpha() {
            return DEFAULT_GLASS_ALPHA;
        }
    }

    /**
     * What the palette's words stand on where its card rests, and the contrast they are held to:
     * the glass is clear, so they are solved on what shows through it (Trmx's raised glass).
     */
    public interface InkGround {
        /** The face the glass shows over {@code screenRect}, opaque; transparent while unread. */
        @ColorInt int faceAt(@NonNull Rect screenRect);

        /** The contrast body text is held to: the user's Contrast. */
        double bodyTarget();
    }

    @Nullable private InkGround mInkGround;
    /** The face last read where the card rests ({@link #reinkAtRest}); transparent for none. */
    @ColorInt private int mInkFace = Color.TRANSPARENT;
    @NonNull private final int[] mRestAt = new int[2];

    /** Where the words are solved from on the next {@link #refreshPalette()}; null for the glass's tint. */
    public void setInkGround(@Nullable InkGround ground) {
        if (ground == mInkGround) return;
        mInkGround = ground;
        mInkFace = Color.TRANSPARENT;
    }

    /**
     * The card came to rest: its words are solved again on the face read there when it moved.
     * Posted from the landing frame, never from a draw.
     */
    private void reinkAtRest() {
        InkGround ground = mInkGround;
        if (ground == null || mFrame.isEmpty() || !isAttachedToWindow()) return;
        getLocationOnScreen(mRestAt);
        int face = ground.faceAt(new Rect(Math.round(mFrame.left) + mRestAt[0],
            Math.round(mFrame.top) + mRestAt[1], Math.round(mFrame.right) + mRestAt[0],
            Math.round(mFrame.bottom) + mRestAt[1]));
        if (face == mInkFace) return;
        mInkFace = face;
        refreshPalette();
    }

    /** The equipment a CRT dresses the chrome as ({@link #setRetroCase}); null where there is none. */
    @Nullable private RetroCaseSkin mCaseSkin;
    /** The case the card is a piece of now, as the words are inked for it; null while it is glass. */
    @Nullable private RetroCase mCase;
    /** What glows on the case's display, and its quieter words there. */
    private int mDisplayInk;
    private int mDisplayMeta;
    @NonNull private final RectF mKeyRect = new RectF();
    private float mKeyRadius;
    /** A key of the case, {@link #mKeyRect} in a corner of {@link #mKeyRadius}. */
    @NonNull private final RetroCaseSkin.Shape mKeyShape =
        (canvas, paint) -> canvas.drawRoundRect(mKeyRect, mKeyRadius, mKeyRadius, paint);
    /** How far the case's display stands in from the card's sides, in line with the chips, and from its foot, dp. */
    private static final float DISPLAY_SIDE = CommandPaletteTiles.SIDE_PAD_DP;
    private static final float DISPLAY_FOOT = 8f;
    private static final float DISPLAY_TOP = 2f;
    /** How far the words on the display stand in from its ends, dp. */
    private static final float DISPLAY_PAD = 10f;

    /**
     * The equipment the card's host lays under it on a Workspace while a CRT is on, for the next
     * {@link #refreshPalette()}: the query line is then its display and the chips its keys, as the Dock's readings
     * and the keyboard's keys are ({@link RetroCaseSkin}).
     */
    public void setRetroCase(@Nullable RetroCaseSkin skin) {
        if (skin == mCaseSkin) return;
        mCaseSkin = skin;
        if (skin != null) skin.follow(this);
    }

    /** The case came under the card or left it. Shut, the next opening inks the words. */
    @Override
    public void onCaseTurned() {
        if (mProgress > 0f) refreshPalette();
    }

    /** The words and fills of the case, over the ones chosen for glass. */
    private void inkForCase(@NonNull RetroCase worn, @ColorInt int slab, double target) {
        // The glance and the names between the chips stand on the slab, the chips' own words on their caps.
        mOnSurface = worn.letter;
        mGlanceInk = worn.words;
        mOnSurfaceVariant = InAppKeyboardPaletteFactory.ensureContrast(worn.quiet, slab, target);
        mMeta = InAppKeyboardPaletteFactory.ensureContrast(worn.dim, worn.key, target);
        mPrimary = InAppKeyboardPaletteFactory.ensureContrast(worn.lit, slab, target);
        mSelectedFill = worn.enter;
        mSelectedInk = worn.enterInk;
        mSelectedMeta = InAppKeyboardPaletteFactory.ensureContrast(
            ColorUtils.blendARGB(worn.enterInk, worn.enter, 0.2f), worn.enter, target);
        mChipFill = worn.functionKey;
        // As quiet as the call button beside it: a lit round would read as the selected key.
        mInitialsFill = worn.functionKey;
        mInitialsInk = InAppKeyboardPaletteFactory.ensureContrast(worn.lit, worn.functionKey, target);
        int glass = ColorUtils.compositeColors(worn.entry, worn.bed);
        mDisplayInk = worn.displayInk;
        mDisplayMeta = InAppKeyboardPaletteFactory.ensureContrast(
            ColorUtils.blendARGB(worn.displayInk, glass, 0.35f), glass, target);
    }

    /** The case's display, from {@code top} to the card's foot: the query's line, and the argument's under it. */
    private void drawDisplayLines(@NonNull Canvas canvas, @NonNull RetroCaseSkin skin, float top) {
        float side = dp(DISPLAY_SIDE);
        float foot = dp(DISPLAY_FOOT);
        mRect.set(mFrame.left + side, top + dp(DISPLAY_TOP), mFrame.right - side, mFrame.bottom - foot);
        // Concentric with the card it stands in, no rounder than a pill.
        float radius = Math.min(dp(FILTER_ROW_H) - foot, mRect.height()) / 2f;
        skin.drawEntry(canvas, mRect, Math.min(radius, Math.max(dp(4f), mRadius - foot)));
    }

    /** Where the query's and the argument's lines start and end, and how far they stand up from the card's foot. */
    private float lineLeft() {
        return mFrame.left + dp(mCase != null ? DISPLAY_SIDE + DISPLAY_PAD : ROW_PAD_LEFT);
    }

    private float lineRight() {
        return mFrame.right - dp(mCase != null ? DISPLAY_SIDE + DISPLAY_PAD : ROW_PAD_RIGHT);
    }

    private float lineLift() {
        return mCase != null ? dp(DISPLAY_FOOT - DISPLAY_TOP) : 0f;
    }

    /** The glass base's alpha over the backdrop, the dock's own tint alpha. */
    static final int DEFAULT_GLASS_ALPHA = 158;
    private int mGlassAlpha = DEFAULT_GLASS_ALPHA;

    @Nullable private GlassBaseSource mGlassBaseSource;

    /** The sheet's glass from {@code source} on the next {@link #refreshPalette()}; null for the dock's. */
    public void setGlassBaseSource(@Nullable GlassBaseSource source) {
        mGlassBaseSource = source;
    }

    public void setCallbacks(@Nullable Callbacks callbacks) {
        mCallbacks = callbacks;
    }

    /** Re-resolves every role. Called on theme, wallpaper-color and configuration changes. */
    public void refreshPalette() {
        Context context = getContext();
        GlassBaseSource source = mGlassBaseSource;
        mGlassBase = source != null ? source.glassBaseColor()
            : InAppKeyboardPaletteFactory.resolveDockGlassBaseColor(context);
        mGlassAlpha = source != null ? Math.max(0, Math.min(255, source.glassBaseAlpha()))
            : DEFAULT_GLASS_ALPHA;
        // Roles through the launcher's scheme while it owns the chrome, as the rest of it reads them.
        CommandPaletteRoles roles = CommandPaletteRoles.resolve(context, mGlassBase);
        mPrimary = roles.primary;
        int onSurface = roles.onSurface;
        int onSurfaceVariant = roles.onSurfaceVariant;

        // Reference background for the contrast pass: the glass tint plus its darkening
        // gradient, composited down to something opaque to measure against.
        int overGlass = ColorUtils.compositeColors(
            ColorUtils.setAlphaComponent(GlassTokens.SHADE, 40), mGlassBase);
        // On clear glass the words stand on what shows through it, read where the card rests, and
        // are held to the user's Contrast; else on the tint, at the keycaps' floor.
        InkGround ground = mInkGround;
        double target = ground != null ? ground.bodyTarget() : InAppKeyboardPaletteFactory.TEXT_CONTRAST;
        if (Color.alpha(mInkFace) != 0) overGlass = mInkFace;
        mOnSurface = InAppKeyboardPaletteFactory.ensureContrast(onSurface, overGlass, target);
        mOnSurfaceVariant = InAppKeyboardPaletteFactory.ensureContrast(onSurfaceVariant, overGlass, target);
        mMeta = ColorUtils.setAlphaComponent(mOnSurfaceVariant, 212);
        mPrimary = InAppKeyboardPaletteFactory.ensureContrast(mPrimary, overGlass, target);

        // The selected row and its chip sit on the secondary container (Material's selected
        // pair), opaque. Ink is checked against that fill.
        int chipOverGlass = roles.secondaryContainer | 0xFF000000;
        mChipFill = chipOverGlass;
        mSelectedFill = chipOverGlass;
        mSelectedInk = InAppKeyboardPaletteFactory.ensureContrast(roles.onSecondaryContainer,
            chipOverGlass, target);
        mSelectedMeta = ColorUtils.setAlphaComponent(mSelectedInk, 212);
        mInitialsFill = ColorUtils.blendARGB(overGlass | 0xFF000000, mPrimary, INITIALS_TINT);
        mInitialsInk = InAppKeyboardPaletteFactory.ensureContrast(onSurface, mInitialsFill, target);
        // Tiles are a faint wash of the ink with its own hairline; the selected one takes the
        // scheme accent's tint and outline.
        mTileFill = ColorUtils.setAlphaComponent(mOnSurface, 15);
        mTileBorder = ColorUtils.setAlphaComponent(mOnSurface, 26);
        mTileFocusFill = ColorUtils.setAlphaComponent(mPrimary, 46);
        mTileFocusBorder = ColorUtils.setAlphaComponent(mPrimary, 200);
        mChipTint = ColorUtils.setAlphaComponent(mOnSurface, 20);
        // The sun and a caution wear the widgets' warm accent, checked like the other inks.
        mWarm = InAppKeyboardPaletteFactory.ensureContrast(
            ContextCompat.getColor(context, R.color.termux_place_display), overGlass, target);
        mGlanceInk = mOnSurface;
        RetroCase was = mCase;
        mCase = mCaseSkin == null || !mOverHostGlass ? null : mCaseSkin.inFront();
        // The display has less room for the hint: it is fitted again.
        if ((was == null) != (mCase == null)) mPlaceholderFitWidth = -1f;
        if (mCase != null) {
            // What shows through a thin slab is part of what they stand on.
            int slab = mCaseSkin.slabSeen();
            inkForCase(mCase, slab, target);
            mWarm = InAppKeyboardPaletteFactory.ensureContrast(
                ContextCompat.getColor(context, R.color.termux_place_display), slab, target);
        }
        mActionInk = InAppKeyboardPaletteFactory.ensureContrast(mOnSurface, mChipFill | 0xFF000000, target);
        mActionInked = null;
        mGlanceIconsStale = true;
        invalidate();
    }

    /** Sets the animated rectangle and the content's fade driven by the sprout progress. */
    public void setFrame(@NonNull RectF frame, float radius, float bodyAlpha, float progress) {
        mFrame.set(frame);
        mRadius = radius;
        mFramePathDirty = true;
        mBodyAlpha = clamp01(bodyAlpha);
        float previousProgress = mProgress;
        mProgress = clamp01(progress);
        // Landed: the words take the ink that reads where the card rests.
        if (previousProgress < 1f && mProgress >= 1f && mInkGround != null) post(this::reinkAtRest);
        // Only the palette appearing or going away changes what a screen reader can reach; the
        // frames in between would flood it with events.
        if ((previousProgress > 0.01f) != (mProgress > 0.01f)) mAccessibility.invalidateRoot();
        invalidate();
    }

    /**
     * Sets the rectangle inside which taps belong to the palette. Taps outside it fall through to
     * whatever is underneath — in practice the in-app keyboard.
     */
    public void setModalBounds(@NonNull RectF bounds) {
        mModalBounds.set(bounds);
        mModalQuad[0] = bounds.left;
        mModalQuad[1] = bounds.top;
        mModalQuad[2] = bounds.right;
        mModalQuad[3] = bounds.bottom;
    }

    /** What lies inside the modal bounds and still takes its own touches (see the source). */
    public void setPassThroughSource(@Nullable PassThroughSource source) {
        mPassThrough = source;
    }

    public void setRows(@NonNull List<Row> rows, int focusIndex) {
        // New results start on the best match; a focus move hands the viewport back to the focused
        // tile from where it stands, so a tile already in view keeps the scroll.
        if (rows != mRows) {
            resetScroll();
        } else if (focusIndex != mFocusIndex) {
            abortFling();
            mUserScrolled = false;
        }
        mRows = rows;
        mFocusIndex = focusIndex;
        // Call chips are placed by the next draw; until then none is tappable.
        mActionRects.clear();
        mAccessibility.invalidateRoot();
        invalidate();
    }

    /** Drops a manual scroll and any fling, so the next draw follows the focused row again. */
    public void resetScroll() {
        abortFling();
        mUserScrolled = false;
        mScrollOffset = 0f;
    }

    public void setHeader(@NonNull String metaText, @NonNull String crumb) {
        mMetaText = metaText;
        mCrumb = crumb;
        mAccessibility.invalidateRoot();
        invalidate();
    }

    public void setQuery(@NonNull String query, @NonNull String placeholder) {
        mQuery = query;
        mQueryPlaceholder = placeholder;
        restartCaret();
        mAccessibility.invalidateRoot();
        invalidate();
    }

    /**
     * The frame's width once the sprout has settled. The search hint is fitted to this rather than
     * to the animated frame, so it keeps one size while the palette grows.
     */
    public void setOpenFrameWidth(float widthPx) {
        if (widthPx == mOpenFrameWidth) return;
        mOpenFrameWidth = widthPx;
        invalidate();
    }

    public void setQueryCursor(int cursor) {
        mQueryCursor = cursor;
        restartCaret();
        invalidate();
    }

    /**
     * Put the caret back in its on half and start the half-blink over, the way a text cursor stays
     * solid while the keys are coming. Does nothing while the caret is not blinking, so a closed
     * palette still posts nothing.
     */
    private void restartCaret() {
        if (!mCaretBlinking) return;
        removeCallbacks(mCaretBlink);
        mCaretOn = true;
        postDelayed(mCaretBlink, CARET_BLINK_MS);
    }

    /** Advance of the text before the caret, so the caret can sit mid-string. */
    private float measureToCursor(@NonNull TextPaint paint, @NonNull String text) {
        int cursor = Math.max(0, Math.min(mQueryCursor, text.length()));
        return paint.measureText(text.substring(0, cursor));
    }

    /**
     * Argument mode: the rows collapse to one instruction and the value being typed moves from
     * the filter field down to its own row, so the field never shows the argument buffer.
     */
    public void setArgumentMode(boolean argumentMode, @NonNull String placeholder,
                                @NonNull String value) {
        setArgumentMode(argumentMode, placeholder, value, DEFAULT_ARGUMENT_PROMPT);
    }

    /** As above, with a prompt of its own: capture mode reads "key ❯" rather than "arg ❯". */
    public void setArgumentMode(boolean argumentMode, @NonNull String placeholder,
                                @NonNull String value, @NonNull String prompt) {
        mArgumentPrompt = prompt;
        mArgumentMode = argumentMode;
        mArgumentPlaceholder = placeholder;
        mArgumentValue = value;
        restartCaret();
        mAccessibility.invalidateRoot();
        invalidate();
    }

    /**
     * Transient confirmation line, drawn on its own at {@code left}/{@code baselineY} once the
     * palette has collapsed — the handoff prints it at the prompt, but writing into the shell
     * would land in whatever the user is composing, so it is drawn over the terminal instead.
     */
    /**
     * The filter row: what the palette is with no rows under it, and so the floor the height
     * spring collapses to when the query is empty.
     */
    /** The palette's own rows around the list: the filter row under it, and the Glance line over it while shown. */
    public float chromeHeight() {
        return dp(FILTER_ROW_H) + (mGlance != null ? dp(GLANCE_H) : 0f)
            + (mArgumentMode ? dp(ARG_ROW_H) : 0f);
    }

    /**
     * Shows {@code line} on the card's top edge, or takes the line away with null. {@code offer}
     * swaps its item for {@code hideLabel}, the offer a long press on the line asks for.
     */
    public void setGlance(@Nullable GlanceReading.Line line, boolean offer,
                          @NonNull String hideLabel) {
        boolean same = line == null ? mGlance == null : line.sameAs(mGlance);
        if (same && offer == mGlanceOffer && hideLabel.equals(mGlanceHideLabel)) return;
        mGlance = line;
        mGlanceOffer = offer;
        mGlanceHideLabel = hideLabel;
        mGlanceEndRect.setEmpty();
        mGlanceIconsStale = true;
        mAccessibility.invalidateRoot();
        invalidate();
    }

    /** Makes the line's icons again after the line or the inks moved. */
    private void ensureGlanceIcons(@NonNull GlanceReading.Line line) {
        if (!mGlanceIconsStale) return;
        mGlanceIconsStale = false;
        mGlanceSky = null;
        mGlanceItemIcon = null;
        com.termux.app.statusbar.WeatherIcons.Icon sky = line.weatherGlyph.isEmpty() ? null
            : com.termux.app.statusbar.WeatherIcons.forKey(line.weatherGlyph);
        if (sky != null) {
            // The widget's quiet sky: the cloud in the line's ink, the sun or moon in its accent.
            com.termux.app.statusbar.WeatherIconDrawable drawable =
                new com.termux.app.statusbar.WeatherIconDrawable(getContext());
            drawable.set(sky, com.termux.app.statusbar.WeatherPalette.of(
                com.termux.app.statusbar.WeatherPalette.Mode.QUIET, mPrimary, mOnSurfaceVariant,
                line.sky == GlanceReading.Sky.SUN ? mWarm : mPrimary));
            mGlanceSky = drawable;
        }
        mGlanceItemIcon = com.termux.app.launcher.widget.builtin.WidgetIcons.drawable(getContext(),
            line.itemGlyph, line.itemCaution ? mWarm : mGlanceInk);
    }

    /** Whether the Glance line is shown. */
    public boolean showsGlance() {
        return mGlance != null;
    }

    /** The Glance line's band in view coordinates; empty when it is not shown. */
    @NonNull
    RectF glanceBand() {
        RectF band = new RectF();
        if (mGlance != null)
            band.set(mFrame.left, mFrame.top, mFrame.right, listTop());
        return band;
    }

    /** The filter row's band in view coordinates: the card's bottom edge, over the argument row. */
    @NonNull
    RectF filterBand() {
        float top = filterTop();
        return new RectF(mFrame.left, top, mFrame.right, top + dp(FILTER_ROW_H));
    }

    /**
     * Draws the content only, over a glass the host lays under the frame (the floating card's
     * under Trmx). Set by the controller on each show.
     */
    public void setOverHostGlass(boolean over) {
        if (mOverHostGlass == over) return;
        mOverHostGlass = over;
        // The case is under the host's glass alone: the words follow.
        if (mCaseSkin != null) refreshPalette();
        invalidate();
    }

    /** What the results want of the card: their lines, up to the ones shown before they scroll. */
    public float wantedResultsHeight() {
        ensureTiles();
        return dp(CommandPaletteTiles.wantedHeight(mTileUpDp, mTileHeightDp, mRows.size(),
            mTileContentDp, mTileLineDp));
    }

    /** Where an arrow moves the selection from row {@code from} over the rows as they stand. */
    int step(int from, @NonNull CommandPaletteTiles.Way way) {
        ensureTiles();
        return CommandPaletteTiles.step(from, way, mTileEntry, mTileUpDp, mTileColumn, mRows.size());
    }

    /** The width the rows are laid against: the settled frame's. */
    private float tileLayoutWidth() {
        return mOpenFrameWidth > 0f ? mOpenFrameWidth : mFrame.width();
    }

    /**
     * Measures and places the rows when the list, the open width or the type scale changed; else a
     * compare. Every tile is one size; a name too long for its tile runs onto a second line.
     */
    private void ensureTiles() {
        float width = tileLayoutWidth();
        float scale = sp(1f);
        if (mTileRows == mRows && mTileFitWidth == width && mTileFitScale == scale) return;
        int count = mRows.size();
        if (mTileEntry.length < count) {
            mTileEntry = new boolean[count];
            mTileUpDp = new float[count];
            mTileHeightDp = new float[count];
            mTileColumn = new int[count];
            mTileSecond = new String[count];
        }
        int columns = CommandPaletteTiles.columnsFor(width / mDensity, scale / mDensity);
        mTileWidthDp = CommandPaletteTiles.tileWidth(width / mDensity, columns);
        mSans.setTextSize(sp(SIZE_ROW));
        mTileLineDp = CommandPaletteTiles.tileHeight(lineHeightOf(mSans) / mDensity);
        for (int i = 0; i < count; i++) {
            Row row = mRows.get(i);
            mTileEntry[i] = row.kind == KIND_ENTRY;
            mTileHeightDp[i] = row.kind == KIND_CATEGORY
                ? CommandPaletteTiles.CATEGORY_H_DP * Math.max(1f, scale / mDensity) : mTileLineDp;
            mTileSecond[i] = row.kind == KIND_CATEGORY ? null
                : secondLine(row.primary, mTileEntry[i] ? nameRoom(row)
                    : width - dp(2f * (CommandPaletteTiles.SIDE_PAD_DP + CommandPaletteTiles.TILE_PAD_DP)));
        }
        mTileContentDp = CommandPaletteTiles.layout(mTileEntry, mTileHeightDp, count, columns,
            mTileUpDp, mTileColumn);
        mTileRows = mRows;
        mTileFitWidth = width;
        mTileFitScale = scale;
    }

    /** The room a tile leaves {@code row}'s name between what leads it and its call chip, px. */
    private float nameRoom(@NonNull Row row) {
        float room = mTileWidthDp - 2f * CommandPaletteTiles.TILE_PAD_DP;
        if (row.isLed()) room -= CommandPaletteTiles.ICON_DP + CommandPaletteTiles.ICON_GAP_DP;
        if (row.action != null) room -= CommandPaletteTiles.ACTION_DP + CommandPaletteTiles.ACTION_GAP_DP;
        return Math.max(0f, dp(room));
    }

    /**
     * What of {@code name} goes on a second line in {@code room} px, broken at a space or after a
     * hyphen; null when it fits one line, or when its first word alone does not and is cut.
     */
    @Nullable
    private String secondLine(@NonNull String name, float room) {
        mSans.setTextSize(sp(SIZE_ROW));
        if (mSans.measureText(name) <= room) return null;
        int fits = mSans.breakText(name, true, room, null);
        int end = Math.max(name.lastIndexOf(' ', fits), name.lastIndexOf('-', fits - 1));
        return end <= 0 || end + 1 >= name.length() ? null : name.substring(end + 1);
    }

    /** Where {@code name}'s first line ends before {@code second}: a dot between two parts gives way to the break. */
    private static int firstLineEnd(@NonNull String name, @NonNull String second) {
        int end = name.length() - second.length();
        if (name.charAt(end - 1) == '-') return end;
        end--;
        return end > 2 && name.startsWith(" ·", end - 2) ? end - 2 : end;
    }

    /** The paint a label is drawn in: a category in the mono face, spaced; a notice in the sans. */
    @NonNull
    private TextPaint labelPaint(@NonNull Row row) {
        if (row.kind == KIND_CATEGORY) {
            mMono.setTextSize(sp(SIZE_CATEGORY));
            mMono.setLetterSpacing(0.1f);
            return mMono;
        }
        mSans.setTextSize(sp(SIZE_ROW));
        mSans.setLetterSpacing(0f);
        return mSans;
    }

    /** Row {@code index} in view coordinates, scrolled, into {@link #mTileRect}: a tile, or a label's whole line. */
    private RectF tileRect(int index) {
        ensureTiles();
        float left = mFrame.left + dp(CommandPaletteTiles.SIDE_PAD_DP);
        float width = mFrame.width() - dp(2f * CommandPaletteTiles.SIDE_PAD_DP);
        if (mTileEntry[index]) {
            left += dp(mTileColumn[index] * (mTileWidthDp + CommandPaletteTiles.TILE_GAP_DP));
            width = dp(mTileWidthDp);
        }
        float bottom = listBottom() + mScrollOffset - dp(mTileUpDp[index]);
        mTileRect.set(left, bottom - dp(mTileHeightDp[index]), left + width, bottom);
        return mTileRect;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (mFrame.isEmpty() || mProgress <= 0.001f) return;

        // Over the host's glass the content is all there is: no fill, shadow or rim of its own.
        if (!mOverHostGlass) drawSurface(canvas);
        if (mBodyAlpha > 0.004f) drawBody(canvas);
        if (!mOverHostGlass) drawRim(canvas);
    }

    // The spec's `0 18px 40px` drop shadow used to be faked with three concentric black rounded
    // rects at 30/18/7dp spread, because hardware canvases only honour setShadowLayer for text.
    // At 30dp the outermost one reached past the keycap strip, so the palette read as three
    // stacked panels behind the search box rather than one floating rectangle. The rim and the
    // backdrop blur carry the separation on their own.

    /**
     * A gradient kept until where it stands or its colours change: a redraw for the caret's blink
     * makes none. Each counts what it made, for a test.
     */
    private static final class KeptGradient {
        @Nullable private Shader mShader;
        private float mA = Float.NaN;
        private float mB;
        private float mC;
        private int mFrom;
        private int mTo;
        int made;

        /** A vertical gradient from {@code from} at {@code top} to {@code to} at {@code bottom}. */
        @NonNull
        Shader vertical(float top, float bottom, int from, int to) {
            if (mShader == null || top != mA || bottom != mB || from != mFrom || to != mTo) {
                mShader = new LinearGradient(0f, top, 0f, bottom, from, to, Shader.TileMode.CLAMP);
                mA = top;
                mB = bottom;
                mFrom = from;
                mTo = to;
                made++;
            }
            return mShader;
        }

        /** The glass's specular glow: {@code centre} at its middle, gone by {@code radius}. */
        @NonNull
        Shader specular(float x, float y, float radius, int centre) {
            if (mShader == null || x != mA || y != mB || radius != mC || centre != mFrom) {
                mShader = new RadialGradient(x, y, radius,
                    new int[] {centre, ColorUtils.setAlphaComponent(centre, 0), Color.TRANSPARENT},
                    new float[] {0f, 0.68f, 1f}, Shader.TileMode.CLAMP);
                mA = x;
                mB = y;
                mC = radius;
                mFrom = centre;
                made++;
            }
            return mShader;
        }
    }

    @NonNull private final KeptGradient mSurfaceLight = new KeptGradient();
    @NonNull private final KeptGradient mSpecular = new KeptGradient();
    @NonNull private final KeptGradient mChipLight = new KeptGradient();

    /** How many gradients the palette has made: a redraw that moved and recoloured nothing makes none. */
    @androidx.annotation.VisibleForTesting
    int gradientsMadeForTest() {
        return mSurfaceLight.made + mSpecular.made + mChipLight.made;
    }

    private void drawSurface(@NonNull Canvas canvas) {
        drawDropShadow(canvas);
        // Glass base at its source's tint alpha (the dock's own, or Global's at the sheets' floor
        // under Trmx), then the vertical light model over it.
        mFill.setShader(null);
        mFill.setColor(ColorUtils.setAlphaComponent(mGlassBase, mGlassAlpha));
        canvas.drawRoundRect(mFrame, mRadius, mRadius, mFill);

        mFill.setShader(mSurfaceLight.vertical(mFrame.top, mFrame.bottom,
            ColorUtils.setAlphaComponent(GlassTokens.HIGHLIGHT, 20),
            ColorUtils.setAlphaComponent(GlassTokens.SHADE, 46)));
        canvas.drawRoundRect(mFrame, mRadius, mRadius, mFill);
        mFill.setShader(null);

        int save = canvas.save();
        clipToFrame(canvas);
        float specularAlpha = 0.35f + 0.5f * mProgress;
        int specular = ColorUtils.setAlphaComponent(GlassTokens.HIGHLIGHT, Math.round(33f * specularAlpha));
        // The paint's alpha modulates the shader: set here, not inherited from the fills above.
        mFill.setColor(ColorUtils.setAlphaComponent(mGlassBase, mGlassAlpha));
        mFill.setShader(mSpecular.specular(mFrame.left + mFrame.width() * 0.62f,
            mFrame.top + mFrame.height() * 0.18f, dp(SPECULAR_RADIUS), specular));
        canvas.drawRect(mFrame, mFill);
        mFill.setShader(null);
        canvas.restoreToCount(save);
    }

    /**
     * Accent-tinted rim: the palette rim is primary, unlike the keycaps' white hairline. Drawn
     * after the body, not as part of the surface — the rim belongs to the surface, so it has to
     * survive the body's fills. Stroked before them, the bottom fade and the last row's focus wash
     * painted over its bottom segment, which is what made the edge read as a band rather than a rim.
     */
    private void drawRim(@NonNull Canvas canvas) {
        mStroke.setColor(ColorUtils.setAlphaComponent(mPrimary, 150));
        float inset = mStroke.getStrokeWidth() / 2f;
        mRect.set(mFrame.left + inset, mFrame.top + inset,
            mFrame.right - inset, mFrame.bottom - inset);
        canvas.drawRoundRect(mRect, mRadius, mRadius, mStroke);
    }

    private void clipToFrame(@NonNull Canvas canvas) {
        canvas.clipPath(framePath());
    }

    /**
     * minSdk is 26 and Canvas has no clipRoundRect, so clipPath is the only option. A
     * uniform-radius addRoundRect is recognised by Skia as an rrect and clipped analytically, so
     * this costs about what the existing clipOutPath in the shadow pass does. Hardware rrect clips
     * are not always antialiased, which can leave the focus wash's corner marginally jaggy —
     * invisible at its alpha of 28.
     */
    @NonNull
    private Path framePath() {
        if (mFramePathDirty) {
            mFramePath.rewind();
            mFramePath.addRoundRect(mFrame, mRadius, mRadius, Path.Direction.CW);
            mFramePathDirty = false;
        }
        return mFramePath;
    }

    /**
     * Soft shadow around the palette, clipped out of the frame itself so it darkens only what the
     * glass floats over. Spread and drop scale with the sprout, so the panel lifts off the
     * terminal as it opens.
     */
    private void drawDropShadow(@NonNull Canvas canvas) {
        if (mProgress <= 0.02f) return;
        int save = canvas.save();
        mShadowClip.rewind();
        mShadowClip.addRoundRect(mFrame, mRadius, mRadius, Path.Direction.CW);
        canvas.clipOutPath(mShadowClip);
        mFill.setShader(null);
        mFill.setColor(ColorUtils.setAlphaComponent(GlassTokens.SHADE,
            Math.max(1, Math.round(SHADOW_RING_ALPHA * mProgress))));
        for (int ring = SHADOW_RINGS; ring >= 1; ring--) {
            float scale = ring / (float) SHADOW_RINGS;
            float spread = dp(SHADOW_SPREAD) * scale * mProgress;
            float drop = dp(SHADOW_DROP) * scale * mProgress;
            mRect.set(mFrame.left - spread, mFrame.top - spread + drop,
                mFrame.right + spread, mFrame.bottom + spread + drop);
            canvas.drawRoundRect(mRect, mRadius + spread, mRadius + spread, mFill);
        }
        canvas.restoreToCount(save);
    }

    private void drawBody(@NonNull Canvas canvas) {
        int alpha = Math.round(255f * mBodyAlpha);
        RetroCase worn = mCase;
        RetroCaseSkin skin = worn == null ? null : mCaseSkin;
        // The case's pieces are drawn whole: with their words they fade as one, while the card opens or shuts.
        int save = skin != null && alpha < 255
            ? canvas.saveLayerAlpha(mFrame.left, mFrame.top, mFrame.right, mFrame.bottom, alpha) : canvas.save();
        if (skin != null) alpha = 255;
        clipToFrame(canvas);
        // The query line is the system sans.
        TextPaint t = mSans;

        // One surface, no title bar: the filter row is the bottom edge, beside the keyboard, with
        // the crumb and result meta right-aligned inside it instead of on a row of their own. The
        // results stand on it, the best match first.
        float filterTop = filterTop();
        if (skin != null) drawDisplayLines(canvas, skin, filterTop);
        else drawHairline(canvas, filterTop, ColorUtils.setAlphaComponent(GlassTokens.HIGHLIGHT, 26), alpha);
        int lineInk = skin != null ? mDisplayInk : mOnSurface;
        int lineMeta = skin != null ? mDisplayMeta : mMeta;
        int lineAccent = skin != null ? mDisplayInk : mPrimary;
        t.setTextSize(sp(SIZE_FILTER));
        t.setLetterSpacing(0f);
        t.setColor(withBodyAlpha(lineAccent, alpha));
        float promptBaseline = baseline(filterTop, dp(FILTER_ROW_H) - lineLift(), t);
        canvas.drawText("❯", lineLeft(), promptBaseline, t);
        float queryStart = lineLeft() + t.measureText("❯ ");

        t.setTextSize(sp(SIZE_META));
        t.setColor(withBodyAlpha(lineMeta, alpha));
        float metaWidth = t.measureText(mMetaText);
        if (metaWidth > 0f) {
            // The count reads as a small chip at the line's end; on a display it is a word like the others.
            float chipPad = skin == null ? dp(8f) : 0f;
            float chipH = lineHeightOf(t) + dp(6f);
            float chipRight = lineRight();
            float chipMid = filterTop + dp(FILTER_ROW_H) / 2f;
            mRect.set(chipRight - metaWidth - 2f * chipPad, chipMid - chipH / 2f, chipRight,
                chipMid + chipH / 2f);
            if (skin == null) {
                mFill.setShader(null);
                mFill.setColor(withBodyAlpha(mChipTint, alpha));
                canvas.drawRoundRect(mRect, chipH / 2f, chipH / 2f, mFill);
            }
            canvas.drawText(mMetaText, mRect.left + chipPad, promptBaseline, t);
            metaWidth += 2f * chipPad;
        } else {
            canvas.drawText(mMetaText, lineRight() - metaWidth, promptBaseline, t);
        }
        float queryEnd = lineRight()
            - (metaWidth > 0f ? metaWidth + dp(8f) : 0f);

        if (!mCrumb.isEmpty()) {
            t.setTextSize(sp(SIZE_CRUMB));
            t.setColor(withBodyAlpha(skin != null ? mDisplayMeta : mOnSurfaceVariant, alpha));
            String crumb = ellipsize(t, "/ " + mCrumb, (queryEnd - queryStart) * 0.5f);
            float crumbWidth = t.measureText(crumb);
            canvas.drawText(crumb, queryEnd - crumbWidth, promptBaseline, t);
            queryEnd -= crumbWidth + dp(8f);
        }

        boolean showPlaceholder = mQuery.isEmpty();
        // An empty line still takes input: the caret sits where the first character will land
        // and the placeholder reads after it, so the blink says "type here" before anything is.
        float textStart = showPlaceholder ? queryStart + dp(CARET_W) + dp(5f) : queryStart;
        if (showPlaceholder) {
            // The hint reads from its start, so it shortens at its end; typed text keeps its end.
            t.setTextSize(placeholderTextSize(t, textStart - mFrame.left,
                metaWidth > 0f ? metaWidth + dp(8f) : 0f));
            t.setColor(withBodyAlpha(lineMeta, alpha));
            canvas.drawText(ellipsize(t, mQueryPlaceholder, queryEnd - textStart),
                textStart, promptBaseline, t);
            t.setTextSize(sp(SIZE_FILTER));
        } else {
            t.setTextSize(sp(SIZE_FILTER));
            t.setColor(withBodyAlpha(lineInk, alpha));
            canvas.drawText(ellipsizeStart(t, mQuery, queryEnd - textStart),
                textStart, promptBaseline, t);
        }
        drawCaret(canvas, showPlaceholder ? queryStart
            : queryStart + Math.min(measureToCursor(t, mQuery), queryEnd - queryStart),
            promptBaseline, t, lineAccent, alpha);

        if (mGlance != null) drawGlance(canvas, mGlance, mFrame.top, alpha);
        drawList(canvas, listTop(), listBottom(), alpha);
        if (mArgumentMode) drawArgumentRow(canvas, argumentTop(), alpha);
        canvas.restoreToCount(save);
    }

    /**
     * The search hint's type size: the query's own when the hint fits the open field, otherwise
     * shrunk to fit, down to {@link #SIZE_PLACEHOLDER_MIN}; past that the draw ellipsizes it.
     * Fitted once per hint and open width, against the meta beside it at the time (the idle one,
     * since a show starts idle), so the hint does not change size when the meta later reads a
     * longer result count; the ellipsis takes up that slack instead.
     *
     * @param lead     frame edge to where the hint starts
     * @param trailing room the meta text takes at the right, gap included
     */
    private float placeholderTextSize(@NonNull TextPaint paint, float lead, float trailing) {
        float frameWidth = mOpenFrameWidth > 0f ? mOpenFrameWidth : mFrame.width();
        if (frameWidth == mPlaceholderFitWidth && mQueryPlaceholder.equals(mPlaceholderFitText))
            return mPlaceholderSize;
        float available = frameWidth - lead - (mFrame.right - lineRight()) - trailing;
        float full = sp(SIZE_FILTER);
        paint.setTextSize(full);
        float natural = paint.measureText(mQueryPlaceholder);
        mPlaceholderSize = natural <= available || available <= 0f ? full
            : Math.max(sp(SIZE_PLACEHOLDER_MIN), full * available / natural);
        mPlaceholderFitWidth = frameWidth;
        mPlaceholderFitText = mQueryPlaceholder;
        return mPlaceholderSize;
    }

    /** The list starts under the Glance line, or on the card's top edge without one. */
    private float listTop() {
        return mFrame.top + (mGlance != null ? dp(GLANCE_H) : 0f);
    }

    /** The argument row stands on the card's bottom edge while an action asks for one. */
    private float argumentTop() {
        return mFrame.bottom - dp(ARG_ROW_H);
    }

    /** The filter row stands on the card's bottom edge, over the argument row when there is one. */
    private float filterTop() {
        return (mArgumentMode ? argumentTop() : mFrame.bottom) - dp(FILTER_ROW_H);
    }

    /**
     * The Glance line: the date, then the sky's glyph and the temperature, at the start; the one
     * item with its glyph at the end, or the offer to hide the line. The date and the weather
     * keep their room and the item's words give way.
     */
    private void drawGlance(@NonNull Canvas canvas, @NonNull GlanceReading.Line line, float top,
                            int alpha) {
        TextPaint t = mSans;
        float height = dp(GLANCE_H);
        t.setLetterSpacing(0f);
        t.setTextSize(sp(SIZE_ROW));
        float baseline = baseline(top, height, t);
        float x = mFrame.left + dp(ROW_PAD_LEFT);
        t.setColor(withBodyAlpha(mGlanceInk, alpha));
        canvas.drawText(line.date, x, baseline, t);
        x += t.measureText(line.date);
        ensureGlanceIcons(line);
        if (line.hasWeather()) {
            x += dp(GLANCE_GAP);
            x += drawGlanceIcon(canvas, mGlanceSky, x, top, height, alpha);
            canvas.drawText(line.temp, x, baseline, t);
            x += t.measureText(line.temp);
        }
        float right = mFrame.right - dp(ROW_PAD_RIGHT);
        float room = right - x - dp(GLANCE_GAP);
        mGlanceEndRect.setEmpty();
        if (mGlanceOffer) {
            // The offer is a chip, so it reads as the one thing on the line to press.
            t.setTextSize(sp(SIZE_META));
            float pad = dp(10f);
            float chipH = lineHeightOf(t) + dp(10f);
            String label = ellipsize(t, mGlanceHideLabel, Math.max(0f, room - 2f * pad));
            float width = t.measureText(label) + 2f * pad;
            float mid = top + height / 2f;
            mGlanceEndRect.set(right - width, mid - chipH / 2f, right, mid + chipH / 2f);
            mFill.setShader(null);
            // Material's selected pair, opaque: the one thing on the line to press has to read.
            mFill.setColor(withBodyAlpha(mSelectedFill, alpha));
            canvas.drawRoundRect(mGlanceEndRect, chipH / 2f, chipH / 2f, mFill);
            t.setColor(withBodyAlpha(mSelectedInk, alpha));
            canvas.drawText(label, mGlanceEndRect.left + pad, baseline(top, height, t), t);
            return;
        }
        if (!line.hasItem()) return;
        // The item is what the line is for, so it wears the names' ink, a size under them.
        float iconWidth = mGlanceItemIcon == null ? 0f : dp(GLANCE_ICON + GLANCE_ICON_GAP);
        float wordsRoom = room - iconWidth;
        if (wordsRoom < dp(GLANCE_ITEM_MIN)) return;
        t.setTextSize(sp(SIZE_META + 2f));
        String words = ellipsize(t, line.item, wordsRoom);
        float wordsWidth = t.measureText(words);
        float start = right - wordsWidth - iconWidth;
        drawGlanceIcon(canvas, mGlanceItemIcon, start, top, height, alpha);
        t.setColor(withBodyAlpha(line.itemCaution ? mWarm : mGlanceInk, alpha));
        canvas.drawText(words, right - wordsWidth, baseline(top, height, t), t);
        mGlanceEndRect.set(start, top, right, top + height);
    }

    /**
     * Draws a Glance icon in its square at {@code x}, centred in the line, and returns the width
     * it and its gap took; 0 with no icon.
     */
    private float drawGlanceIcon(@NonNull Canvas canvas, @Nullable Drawable icon, float x,
                                 float top, float height, int alpha) {
        if (icon == null) return 0f;
        float side = dp(GLANCE_ICON);
        float iconTop = top + (height - side) / 2f;
        icon.setBounds(Math.round(x), Math.round(iconTop), Math.round(x + side),
            Math.round(iconTop + side));
        icon.setAlpha(alpha);
        icon.draw(canvas);
        return side + dp(GLANCE_ICON_GAP);
    }

    /** The row ends on the filter row. */
    private float listBottom() {
        return filterTop();
    }

    /** How far the results scroll: what of them stands above the card's room. */
    private float maxScroll() {
        ensureTiles();
        return Math.max(0f, dp(mTileContentDp) - (listBottom() - listTop()));
    }

    /** The current scroll offset, for tests. */
    float scrollOffset() {
        return mScrollOffset;
    }

    private void drawList(@NonNull Canvas canvas, float top, float bottom, int alpha) {
        if (mRows.isEmpty()) return;
        int save = canvas.save();
        canvas.clipRect(mFrame.left, top, mFrame.right, bottom);
        mActionRects.clear();
        updateScrollOffset(bottom - top);
        for (int i = 0; i < mRows.size(); i++) {
            RectF place = tileRect(i);
            if (place.bottom < top || place.top > bottom) continue;
            if (mTileEntry[i]) drawTile(canvas, mRows.get(i), i, alpha);
            else drawLabel(canvas, mRows.get(i), i, alpha);
        }
        canvas.restoreToCount(save);
    }

    /**
     * Starts at the best match, and scrolls only as far as the selected tile needs to show whole,
     * with the next line peeking past it.
     */
    private void updateScrollOffset(float viewportHeight) {
        float max = maxScroll();
        if (mUserScrolled || mFocusIndex < 0 || mFocusIndex >= mRows.size()) {
            // The finger owns the viewport; only re-clamp in case the content shrank under it.
            mScrollOffset = Math.max(0f, Math.min(mScrollOffset, max));
            return;
        }
        mScrollOffset = CommandPaletteTiles.scrollToShow(mScrollOffset, dp(mTileUpDp[mFocusIndex]),
            dp(mTileHeightDp[mFocusIndex]), dp(mTileContentDp), viewportHeight, dp(VIEWPORT_SLACK));
    }

    /**
     * One result as a tile: its icon or a contact's circle, then its name with its quiet chord
     * under it when it has one, over a faint wash and hairline; the selected tile wears the
     * accent's tint and outline. A name on two lines takes the chord's place. A contact's call
     * glyph sits at the tile's end. The words give way before the icon and the glyph do.
     */
    private void drawTile(@NonNull Canvas canvas, @NonNull Row row, int index, int alpha) {
        RectF tile = tileRect(index);
        boolean focused = index == mFocusIndex;
        int rowAlpha = row.enabled ? alpha : alpha / 2;
        // Concentric with the card the tiles stand in.
        float radius = CommandPaletteTiles.tileRadiusPx(mRadius, 0f, tile.height(), dp(1f));
        RetroCaseSkin skin = mCase == null ? null : mCaseSkin;
        boolean lit = focused && skin != null;
        if (skin != null) {
            mKeyRect.set(tile);
            mKeyRadius = skin.cornerPx(radius);
            skin.drawPiece(canvas, mKeyRect, RetroCaseSkin.Piece.CHIP, focused, false, mKeyShape);
            // What is printed stands on the key's face, over its foot.
            tile.offset(0f, skin.printShiftPx(RetroCaseSkin.Piece.CHIP, false));
        } else {
            mFill.setShader(null);
            mFill.setColor(withBodyAlpha(focused ? mTileFocusFill : mTileFill, alpha));
            canvas.drawRoundRect(tile, radius, radius, mFill);
            mStroke.setColor(withBodyAlpha(focused ? mTileFocusBorder : mTileBorder, alpha));
            float inset = mStroke.getStrokeWidth() / 2f;
            mRect.set(tile.left + inset, tile.top + inset, tile.right - inset, tile.bottom - inset);
            canvas.drawRoundRect(mRect, radius - inset, radius - inset, mStroke);
        }
        float tileLeft = tile.left;
        float right = tile.right;
        float tileTop = tile.top;
        float tileBottom = tile.bottom;

        float pad = dp(CommandPaletteTiles.TILE_PAD_DP);
        float textLeft = tileLeft + pad;
        if (row.icon != null) {
            float size = dp(CommandPaletteTiles.ICON_DP);
            float iconTop = tileTop + (tileBottom - tileTop - size) / 2f;
            Drawable icon = row.icon;
            if (row.glyph) icon.setTint(lit ? mSelectedInk : row.enabled ? mOnSurface : mMeta);
            int previous = icon.getAlpha();
            icon.setBounds(Math.round(textLeft), Math.round(iconTop),
                Math.round(textLeft + size), Math.round(iconTop + size));
            icon.setAlpha(rowAlpha);
            icon.draw(canvas);
            icon.setAlpha(previous);
            textLeft += size + dp(CommandPaletteTiles.ICON_GAP_DP);
        } else if (!row.initials.isEmpty()) {
            float size = dp(CommandPaletteTiles.ICON_DP);
            drawInitials(canvas, row.initials, textLeft + size / 2f, (tileTop + tileBottom) / 2f,
                size / 2f, rowAlpha);
            textLeft += size + dp(CommandPaletteTiles.ICON_GAP_DP);
        }
        if (row.action != null) {
            RectF chip = actionChipRect(tile);
            mActionRects.put(index, chip);
        }
        float height = tileBottom - tileTop;
        mSans.setTextSize(sp(SIZE_ROW));
        float nameHeight = lineHeightOf(mSans);
        String second = mTileSecond[index];
        boolean detail = second == null && !row.detail.isEmpty();
        mSans.setTextSize(sp(SIZE_META));
        float detailHeight = second != null ? nameHeight : detail ? lineHeightOf(mSans) : 0f;
        // The name and what stands under it are one block in the tile's middle.
        float blockTop = tileTop + (height - nameHeight - detailHeight) / 2f;
        mSans.setTextSize(sp(SIZE_ROW));
        mSans.setColor(withBodyAlpha(lit ? mSelectedInk : row.enabled ? mOnSurface : mMeta, rowAlpha));
        float room = nameRoom(row);
        float firstBaseline = baseline(blockTop, nameHeight, mSans);
        if (second != null) {
            canvas.drawText(row.primary, 0, firstLineEnd(row.primary, second), textLeft,
                firstBaseline, mSans);
            canvas.drawText(ellipsize(mSans, second, room), textLeft, firstBaseline + nameHeight, mSans);
        } else {
            canvas.drawText(ellipsize(mSans, row.primary, room), textLeft, firstBaseline, mSans);
        }
        if (detail) {
            mSans.setTextSize(sp(SIZE_META));
            mSans.setColor(withBodyAlpha(lit ? mSelectedMeta : focused ? mOnSurfaceVariant : mMeta, rowAlpha));
            canvas.drawText(ellipsize(mSans, row.detail, room), textLeft,
                baseline(blockTop + nameHeight, detailHeight, mSans), mSans);
        }
        if (row.action != null)
            drawActionChip(canvas, row.action, mActionRects.get(index), alpha);
    }

    /** A contact's circle, {@code radius} about the point, with its letters. */
    private void drawInitials(@NonNull Canvas canvas, @NonNull String initials, float x, float y,
                              float radius, int alpha) {
        mFill.setShader(null);
        mFill.setColor(withBodyAlpha(mInitialsFill, alpha));
        canvas.drawCircle(x, y, radius, mFill);
        // Sized by the circle, not the type scale: the letters stay inside it.
        mInitials.setTextSize(radius * INITIALS_SIZE);
        mInitials.setColor(withBodyAlpha(mInitialsInk, alpha));
        canvas.drawText(initials, x, baseline(y - radius, 2f * radius, mInitials), mInitials);
    }

    /** The call chip's round at the end of {@code tile}, centred on its height. */
    @NonNull
    private RectF actionChipRect(@NonNull RectF tile) {
        float chip = dp(CommandPaletteTiles.ACTION_DP);
        float right = tile.right - dp(CommandPaletteTiles.TILE_PAD_DP);
        float top = tile.top + (tile.height() - chip) / 2f;
        return new RectF(right - chip, top, right, top + chip);
    }

    /**
     * A label on a line of its own: a category's name in the primary, small and spaced, over the
     * tiles it heads; a notice in the quieter ink. No wash: it reads as words, not as a target.
     */
    private void drawLabel(@NonNull Canvas canvas, @NonNull Row row, int index, int alpha) {
        RectF band = tileRect(index);
        TextPaint paint = labelPaint(row);
        paint.setColor(withBodyAlpha(row.kind == KIND_NOTICE ? mOnSurfaceVariant : mPrimary,
            alpha));
        float pad = dp(CommandPaletteTiles.TILE_PAD_DP);
        float room = band.width() - 2f * pad;
        String second = mTileSecond[index];
        if (second != null) {
            float line = lineHeightOf(paint);
            float first = baseline(band.centerY() - line, line, paint);
            canvas.drawText(row.primary, 0, firstLineEnd(row.primary, second), band.left + pad, first, paint);
            canvas.drawText(ellipsize(paint, second, room), band.left + pad, first + line, paint);
        } else {
            canvas.drawText(ellipsize(paint, row.primary, room), band.left + pad,
                baseline(band.top, band.height(), paint), paint);
        }
        paint.setLetterSpacing(0f);
    }

    /**
     * Draws a row's trailing chip: a round in the keycap's fill,
     * ramp and hairline, with the row's own icon centred inside
     * it. A contact's call button is a button, not a word.
     */
    private void drawActionChip(@NonNull Canvas canvas, @NonNull Row.Action action,
                                @Nullable RectF chip, int alpha) {
        if (chip == null) return;
        float radius = chip.height() / 2f;
        mFill.setShader(null);
        mFill.setColor(withBodyAlpha(mChipFill, alpha));
        canvas.drawRoundRect(chip, radius, radius, mFill);
        // Every chip shares one gradient, its height's: drawn on the canvas moved to the chip's top.
        mFill.setShader(mChipLight.vertical(0f, chip.height(),
            ColorUtils.setAlphaComponent(GlassTokens.HIGHLIGHT, 26),
            ColorUtils.setAlphaComponent(GlassTokens.SHADE, 56)));
        int moved = canvas.save();
        canvas.translate(0f, chip.top);
        canvas.drawRoundRect(chip.left, 0f, chip.right, chip.height(), radius, radius, mFill);
        canvas.restoreToCount(moved);
        mFill.setShader(null);
        mStroke.setColor(withBodyAlpha(
            ColorUtils.setAlphaComponent(GlassTokens.HIGHLIGHT, 88), alpha));
        float inset = mStroke.getStrokeWidth() / 2f;
        mRect.set(chip.left + inset, chip.top + inset, chip.right - inset, chip.bottom - inset);
        canvas.drawRoundRect(mRect, radius, radius, mStroke);

        // The phone, centred in the round. Bounds are set per frame
        // and the alpha restored, like the row icons: one shared
        // instance is painted for every contact row at once.
        Drawable icon = action.icon;
        if (mActionInked != icon) {
            icon.setTint(mActionInk);
            mActionInked = icon;
        }
        float iconSize = dp(ACTION_ICON_DP);
        float iconLeft = chip.centerX() - iconSize / 2f;
        float iconTop = chip.centerY() - iconSize / 2f;
        int previous = icon.getAlpha();
        icon.setBounds(Math.round(iconLeft), Math.round(iconTop),
            Math.round(iconLeft + iconSize), Math.round(iconTop + iconSize));
        icon.setAlpha(alpha);
        icon.draw(canvas);
        icon.setAlpha(previous);
    }

    private void drawArgumentRow(@NonNull Canvas canvas, float top, int alpha) {
        boolean onDisplay = mCase != null;
        int accent = onDisplay ? mDisplayInk : mPrimary;
        if (!onDisplay) {
            mFill.setShader(null);
            mFill.setColor(withBodyAlpha(ColorUtils.setAlphaComponent(mPrimary, 26), alpha));
            canvas.drawRect(mFrame.left, top, mFrame.right, mFrame.bottom, mFill);
            drawHairline(canvas, top, ColorUtils.setAlphaComponent(mPrimary, 56), alpha);
        }

        mMono.setTextSize(sp(SIZE_FILTER));
        mMono.setLetterSpacing(0f);
        // As far from the display's foot as the query is from its top.
        float argBaseline = baseline(top - 2f * lineLift(), dp(ARG_ROW_H), mMono);
        mMono.setColor(withBodyAlpha(accent, alpha));
        canvas.drawText(mArgumentPrompt, lineLeft(), argBaseline, mMono);
        float valueStart = lineLeft() + mMono.measureText(mArgumentPrompt + " ");
        boolean empty = mArgumentValue.isEmpty();
        mMono.setColor(withBodyAlpha(onDisplay ? (empty ? mDisplayMeta : mDisplayInk) : empty ? mMeta : mOnSurface, alpha));
        float enterWidth = mMono.measureText("⏎") + dp(8f);
        float valueWidth = lineRight() - enterWidth - valueStart;
        canvas.drawText(ellipsizeStart(mMono, empty ? mArgumentPlaceholder : mArgumentValue,
            valueWidth), valueStart, argBaseline, mMono);
        if (!empty) {
            drawCaret(canvas, valueStart
                + Math.min(measureToCursor(mMono, mArgumentValue), valueWidth), argBaseline, mMono,
                accent, alpha);
        }
        mMono.setColor(withBodyAlpha(accent, alpha));
        canvas.drawText("⏎", lineRight() - mMono.measureText("⏎"),
            argBaseline, mMono);
    }


    private void drawHairline(@NonNull Canvas canvas, float y, @ColorInt int color, int alpha) {
        mFill.setShader(null);
        mFill.setColor(withBodyAlpha(color, alpha));
        canvas.drawRect(mFrame.left, y - mDensity, mFrame.right, y, mFill);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Once collapsed to a confirmation line the overlay stops being modal, so taps fall
        // through to the terminal underneath.
        if (mProgress <= 0.01f || mCallbacks == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!isModalAt(event.getX(), event.getY())) return false;
                abortFling();
                mDragging = false;
                mPullingDown = false;
                mMovedOnCard = false;
                mDownX = event.getX();
                mDownY = event.getY();
                mLastTouchY = mDownY;
                if (mVelocity != null) mVelocity.clear();
                else mVelocity = VelocityTracker.obtain();
                mVelocity.addMovement(event);
                mLongPressFired = false;
                scheduleLongPress(mDownX, mDownY);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (mVelocity != null) mVelocity.addMovement(event);
                float x = event.getX();
                float y = event.getY();
                noteMove(x, y);
                // Back above where it was pressed, the finger may scroll the results after all.
                if (y <= mDownY) mPullingDown = false;
                notePullDown(x, y);
                if (!mDragging && !mPullingDown && Math.abs(y - mDownY) > mTouchSlop
                    && Math.abs(y - mDownY) > Math.abs(x - mDownX)
                    && maxScroll() > 0f && inList(mDownX, mDownY))
                    mDragging = true;
                if (mDragging) {
                    // Pulled down, the lines above the best match come into view.
                    scrollByPx(y - mLastTouchY);
                    mLastTouchY = y;
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                cancelPendingLongPress();
                if (mDragging) {
                    startFling();
                    return true;
                }
                // A quick flick can be let go far off with no move told in between.
                noteMove(event.getX(), event.getY());
                notePullDown(event.getX(), event.getY());
                if (mPullingDown) {
                    mPullingDown = false;
                    if (isSwipedDown(event.getY() - mDownY)) mCallbacks.onSwipedDown();
                    return true;
                }
                releaseVelocity();
                // The long press already acted, and a drag that did not scroll was no tap: neither
                // release launches the tile under it.
                if (!mLongPressFired && !mMovedOnCard) handleTap(event.getX(), event.getY());
                mMovedOnCard = false;
                mLongPressFired = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                cancelPendingLongPress();
                mLongPressFired = false;
                mDragging = false;
                mPullingDown = false;
                releaseVelocity();
                return true;
            default:
                return true;
        }
    }

    /** The finger is at this point: past the slop it is no press any more. */
    private void noteMove(float x, float y) {
        if (Math.hypot(x - mDownX, y - mDownY) <= mTouchSlop) return;
        cancelPendingLongPress();
        if (isOnCard(mDownX, mDownY)) mMovedOnCard = true;
    }

    /**
     * Whether the finger now at this point pulls the card down: from a press on it, more down than
     * sideways. On the results that waits until they stand at their end, since a pull down brings
     * in the lines above; the date and the search line have nothing to scroll.
     */
    private void notePullDown(float x, float y) {
        if (mPullingDown || mDragging || mLongPressFired || !isOnCard(mDownX, mDownY)) return;
        float down = y - mDownY;
        if (down <= mTouchSlop || down <= Math.abs(x - mDownX)) return;
        mPullingDown = !inList(mDownX, mDownY) || mScrollOffset >= maxScroll() - 1f;
    }

    /** Whether a pull let go {@code dy} px down puts the card away, by the rule of Home's own swipe. */
    private boolean isSwipedDown(float dy) {
        float velocityY = 0f;
        if (mVelocity != null) {
            mVelocity.computeCurrentVelocity(1000);
            velocityY = mVelocity.getYVelocity();
        }
        releaseVelocity();
        return HomeSwipePolicy.release(dy, velocityY, dp(BorderDrag.KEYBOARD_COMMIT_DP),
            dp(BorderDrag.KEYBOARD_FLING_DP_PER_SEC)) > 0;
    }

    /**
     * Long press on a row is the palette's one secondary gesture. Posted rather than measured on UP
     * so it fires while the finger is still down, and cancelled by a drag, an UP or a CANCEL so a
     * scroll never turns into one.
     */
    private void scheduleLongPress(float x, float y) {
        cancelPendingLongPress();
        if (inGlance(x, y)) {
            mLongPress = () -> {
                mLongPress = null;
                mLongPressFired = true;
                if (mCallbacks != null) mCallbacks.onGlanceLongPressed();
            };
            postDelayed(mLongPress, ViewConfiguration.getLongPressTimeout());
            return;
        }
        if (!inList(x, y)) return;
        final int index = rowIndexAt(x, y);
        if (index < 0 || !mRows.get(index).isSelectable()) return;
        mLongPress = () -> {
            mLongPress = null;
            mLongPressFired = true;
            if (mCallbacks != null) mCallbacks.onRowLongPressed(index);
        };
        postDelayed(mLongPress, ViewConfiguration.getLongPressTimeout());
    }

    private void cancelPendingLongPress() {
        if (mLongPress != null) removeCallbacks(mLongPress);
        mLongPress = null;
    }

    /** Whether the palette owns this point, or it belongs to whatever is underneath. */
    private boolean isModalAt(float x, float y) {
        float[] passThrough = mPassThrough != null ? mPassThrough.passThroughRects() : null;
        return CommandPaletteTouchPolicy.classify(x, y, isOnCard(x, y),
            mModalBounds.isEmpty() ? null : mModalQuad, passThrough)
            != CommandPaletteTouchPolicy.Target.PASS_THROUGH;
    }

    /** Whether this point is on the glass. */
    private boolean isOnCard(float x, float y) {
        return mFrame.contains(x, y);
    }

    private boolean inList(float x, float y) {
        return mFrame.contains(x, y) && y >= listTop() && y <= listBottom();
    }

    private boolean inGlance(float x, float y) {
        return mGlance != null && mFrame.contains(x, y) && y < listTop();
    }

    private void handleTap(float x, float y) {
        if (mCallbacks == null) return;
        // A swipe from above can end on the card: the tile it ends on was never pressed.
        if (!isOnCard(mDownX, mDownY)) {
            mCallbacks.onOutsideTapped();
            return;
        }
        if (inGlance(x, y)) {
            // The item's own rect, widened to the band's height by how it is drawn; the offer's
            // chip takes the same reach, since a chip alone is small for a thumb.
            boolean onEnd = !mGlanceEndRect.isEmpty() && x >= mGlanceEndRect.left - dp(GLANCE_GAP);
            if (mGlanceOffer) {
                if (onEnd) mCallbacks.onGlanceHideTapped();
                else mCallbacks.onGlanceTapped(false);
            } else {
                mCallbacks.onGlanceTapped(onEnd);
            }
            return;
        }
        // A chip owns its own tap before the row it sits on: the call
        // button opens the dialer, the row opens the contact.
        int chipRow = actionRowAt(x, y);
        if (chipRow >= 0) {
            mCallbacks.onRowActionTapped(chipRow);
            return;
        }
        int index = rowIndexAt(x, y);
        if (index >= 0 && mRows.get(index).isSelectable()) mCallbacks.onRowTapped(index);
    }

    /**
     * The row whose call chip a tap lands on, or -1. The slop reaches past
     * the drawn round, further than the gap to the next chip's, so the
     * nearest one wins; it stays inside the frame and the list viewport,
     * where the chips are drawn.
     */
    private int actionRowAt(float x, float y) {
        if (!mFrame.contains(x, y) || y < listTop() || y > listBottom()) return -1;
        float slop = dp(ACTION_TAP_SLOP_DP);
        int nearest = -1;
        float nearestDistance = Float.MAX_VALUE;
        for (int i = 0; i < mActionRects.size(); i++) {
            RectF chip = mActionRects.valueAt(i);
            if (x < chip.left - slop || x > chip.right + slop
                || y < chip.top - slop || y > chip.bottom + slop) continue;
            float distance = (float) Math.hypot(x - chip.centerX(), y - chip.centerY());
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = mActionRects.keyAt(i);
            }
        }
        return nearest;
    }

    /** Row under the point in the scrolled results, or -1 when it is outside them or between tiles. */
    private int rowIndexAt(float x, float y) {
        if (y < listTop() || y > listBottom() || !mFrame.contains(x, y)) return -1;
        for (int i = 0; i < mRows.size(); i++) {
            RectF tile = tileRect(i);
            if (x >= tile.left && x <= tile.right && y >= tile.top && y <= tile.bottom) return i;
        }
        return -1;
    }

    /** @return true when the offset actually moved, so a fling knows it has not hit an edge. */
    private boolean scrollByPx(float dy) {
        float max = maxScroll();
        float next = Math.max(0f, Math.min(mScrollOffset + dy, max));
        mUserScrolled = true;
        if (next == mScrollOffset) return false;
        mScrollOffset = next;
        invalidate();
        return true;
    }

    private void startFling() {
        mDragging = false;
        float velocityY = 0f;
        if (mVelocity != null) {
            mVelocity.computeCurrentVelocity(1000);
            velocityY = mVelocity.getYVelocity();
        }
        releaseVelocity();
        // A flick down brings in the lines above, so the offset grows.
        mFlingVelocity = velocityY;
        if (Math.abs(mFlingVelocity) < dp(FLING_MIN_START_DP)) {
            mFlingVelocity = 0f;
            return;
        }
        postOnAnimation(mFlingStep);
    }

    private void stepFling() {
        if (mFlingVelocity == 0f) return;
        boolean moved = scrollByPx(mFlingVelocity / 60f);
        mFlingVelocity *= FLING_DECAY;
        if (moved && Math.abs(mFlingVelocity) > dp(FLING_MIN_KEEP_DP)) postOnAnimation(mFlingStep);
        else mFlingVelocity = 0f;
    }

    private void abortFling() {
        mFlingVelocity = 0f;
        removeCallbacks(mFlingStep);
    }

    /** One half-blink, and the next one behind it. Nothing else keeps this Runnable alive. */
    private final Runnable mCaretBlink = new Runnable() {
        @Override
        public void run() {
            if (!mCaretBlinking) return;
            mCaretOn = !mCaretOn;
            postDelayed(this, CARET_BLINK_MS);
            invalidate();
        }
    };

    /**
     * Start or stop the caret blinking. The palette turns this on as it opens and off as it
     * closes, so a closed palette posts nothing at all. With animations turned off the caret is
     * shown steady instead of blinking — it still says the line is taking input, without motion
     * nobody asked for.
     */
    public void setCaretBlinking(boolean blinking) {
        removeCallbacks(mCaretBlink);
        mCaretBlinking = blinking && FocusOutlineRenderer.animationsEnabled(getContext());
        // Steady and visible whenever it is not mid-blink: closed, or motion turned off.
        mCaretOn = true;
        if (mCaretBlinking) postDelayed(mCaretBlink, CARET_BLINK_MS);
        invalidate();
    }

    /** Whether the caret is mid-blink. Steady — and false — while closed or while motion is off. */
    boolean isCaretBlinking() {
        return mCaretBlinking;
    }

    /**
     * The caret at {@code caretX} on a text row: a 2dp bar the height of the line, in the accent
     * the palette states focus with, drawn only in the on half of a blink. {@code line} is the
     * paint that row's text is drawn with, so the bar takes that text's height rather than
     * whatever size a shared paint last held (a section header's, a quarter of the query's).
     */
    private void drawCaret(@NonNull Canvas canvas, float caretX, float baseline,
                           @NonNull Paint line, @ColorInt int ink, int alpha) {
        if (!mCaretOn) return;
        mFill.setShader(null);
        mFill.setColor(withBodyAlpha(ink, alpha));
        canvas.drawRect(caretX + dp(1f), baseline - lineHeightOf(line) * 0.78f,
            caretX + dp(1f) + dp(CARET_W), baseline + dp(2f), mFill);
    }

    private void releaseVelocity() {
        if (mVelocity == null) return;
        mVelocity.recycle();
        mVelocity = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        abortFling();
        setCaretBlinking(false);
        releaseVelocity();
    }

    private float baseline(float top, float height, @NonNull Paint paint) {
        Paint.FontMetrics metrics = paint.getFontMetrics();
        return top + (height - (metrics.descent - metrics.ascent)) / 2f - metrics.ascent;
    }

    private static float lineHeightOf(@NonNull Paint paint) {
        Paint.FontMetrics metrics = paint.getFontMetrics();
        return metrics.descent - metrics.ascent;
    }

    @NonNull
    private String ellipsize(@NonNull TextPaint paint, @NonNull String text, float width) {
        if (width <= 0f) return "";
        return mCuts.cut(paint, text, width, TextUtils.TruncateAt.END);
    }

    /** Keeps the tail of a typed value visible once it outgrows its field. */
    @NonNull
    private String ellipsizeStart(@NonNull TextPaint paint, @NonNull String text, float width) {
        if (width <= 0f) return "";
        return mCuts.cut(paint, text, width, TextUtils.TruncateAt.START);
    }

    /** Every row's words as {@link TextUtils#ellipsize} cut them, kept: the caret's blink cuts none again. */
    @NonNull private final com.termux.app.controlbar.FittedWords.Ellipsized mCuts =
        new com.termux.app.controlbar.FittedWords.Ellipsized(48);

    /** How many cuts the palette has made: a redraw that moved and changed nothing makes none. */
    @androidx.annotation.VisibleForTesting
    int cutsMadeForTest() {
        return mCuts.made();
    }

    private static int withBodyAlpha(@ColorInt int color, int alpha) {
        return ColorUtils.setAlphaComponent(color, Color.alpha(color) * alpha / 255);
    }

    /** Font-scale-aware px for a size in sp. */
    private float sp(float value) {
        return android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, value,
            getResources().getDisplayMetrics());
    }

    private float dp(float value) {
        return value * mDensity;
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : (value > 1f ? 1f : value);
    }

    // ------------------------------------------------------------------ accessibility

    private static final int A11Y_FIELD = 0;
    private static final int A11Y_ARGUMENT = 1;
    private static final int A11Y_GLANCE = 2;
    private static final int A11Y_ROW_BASE = 1000;
    private static final int A11Y_CHIP_BASE = 1_000_000;

    /** Whether the palette is up and so has anything for a screen reader. */
    private boolean a11yOpen() {
        return mCallbacks != null && mProgress > 0.01f && !mFrame.isEmpty();
    }

    /** Whether row {@code index} draws a call chip. */
    private boolean hasChip(int index) {
        return mRows.get(index).action != null && true;
    }

    /** Row {@code index}'s call chip as drawn, for hit-testing and the screen reader. */
    @NonNull
    private RectF a11yChipRect(int index) {
        return actionChipRect(tileRect(index));
    }

    private static void roundOut(@NonNull RectF in, @NonNull Rect out) {
        out.set((int) Math.floor(in.left), (int) Math.floor(in.top),
            (int) Math.ceil(in.right), (int) Math.ceil(in.bottom));
        if (out.width() < 1) out.right = out.left + 1;
        if (out.height() < 1) out.bottom = out.top + 1;
    }

    /** One node per control and result: the search field, each row and call chip. */
    private final class PaletteAccessibility extends ExploreByTouchHelper {
        private final RectF mTemp = new RectF();

        PaletteAccessibility(@NonNull View host) {
            super(host);
        }

        @Override
        protected int getVirtualViewAt(float x, float y) {
            if (!a11yOpen()) return HOST_ID;
            if (!mFrame.contains(x, y)) return HOST_ID;
            if (inGlance(x, y)) return A11Y_GLANCE;
            if (mArgumentMode && y >= argumentTop()) return A11Y_ARGUMENT;
            if (y >= filterTop()) return A11Y_FIELD;
            int row = rowIndexAt(x, y);
            if (row < 0) return HOST_ID;
            if (hasChip(row)) {
                RectF chip = a11yChipRect(row);
                if (chip.contains(x, y)) return A11Y_CHIP_BASE + row;
            }
            return A11Y_ROW_BASE + row;
        }

        @Override
        protected void getVisibleVirtualViews(List<Integer> ids) {
            if (!a11yOpen()) return;
            ids.add(A11Y_FIELD);
            if (mGlance != null) ids.add(A11Y_GLANCE);
            if (mArgumentMode) ids.add(A11Y_ARGUMENT);
            for (int i = 0; i < mRows.size(); i++) {
                ids.add(A11Y_ROW_BASE + i);
                if (hasChip(i)) ids.add(A11Y_CHIP_BASE + i);
            }
        }

        /** Whether {@code id} is a row or call chip that the list lost since the reader last saw it. */
        private boolean isGone(int id) {
            if (id >= A11Y_CHIP_BASE) {
                int row = id - A11Y_CHIP_BASE;
                return row >= mRows.size() || !hasChip(row);
            }
            return id >= A11Y_ROW_BASE && id - A11Y_ROW_BASE >= mRows.size();
        }

        @Override
        protected void onPopulateNodeForVirtualView(int id,
                                                    @NonNull AccessibilityNodeInfoCompat node) {
            Rect bounds = new Rect();
            if (isGone(id)) {
                // The helper throws on a node with no text or no bounds.
                node.setContentDescription("");
                bounds.set(0, 0, 1, 1);
            } else if (id == A11Y_GLANCE) {
                GlanceReading.Line line = mGlance;
                mTemp.set(glanceBand());
                roundOut(mTemp, bounds);
                node.setClassName("android.widget.Button");
                node.setContentDescription(mGlanceOffer || line == null ? mGlanceHideLabel
                    : line.spoken);
                node.setFocusable(true);
                node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
                if (!mGlanceOffer) node.addAction(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK);
            } else if (id == A11Y_FIELD) {
                mTemp.set(filterBand());
                roundOut(mTemp, bounds);
                node.setClassName("android.widget.EditText");
                node.setEditable(false);
                node.setText(mQuery);
                node.setHintText(mQueryPlaceholder);
                node.setContentDescription(getContext().getString(R.string.palette_a11y_search));
                node.setFocusable(true);
            } else if (id == A11Y_ARGUMENT) {
                mTemp.set(mFrame.left, argumentTop(), mFrame.right, mFrame.bottom);
                roundOut(mTemp, bounds);
                node.setClassName("android.widget.EditText");
                node.setEditable(false);
                node.setText(mArgumentValue);
                node.setHintText(mArgumentPlaceholder);
                node.setContentDescription(getContext().getString(R.string.palette_a11y_argument));
                node.setFocusable(true);
            } else if (id >= A11Y_CHIP_BASE) {
                int row = id - A11Y_CHIP_BASE;
                RectF chip = a11yChipRect(row);
                roundOut(chip, bounds);
                node.setClassName("android.widget.Button");
                node.setText(getContext().getString(R.string.palette_a11y_call));
                node.setContentDescription(getContext().getString(R.string.palette_a11y_call)
                    + ", " + mRows.get(row).primary);
                node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
                node.setClickable(true);
            } else if (id >= A11Y_ROW_BASE) {
                int index = id - A11Y_ROW_BASE;
                Row row = mRows.get(index);
                RectF own = new RectF(tileRect(index));
                mTemp.set(own);
                RectF viewport = new RectF(mFrame.left, listTop(), mFrame.right, listBottom());
                // A tile scrolled out of view keeps its own bounds; the helper marks it hidden.
                if (!mTemp.intersect(viewport)) mTemp.set(own);
                roundOut(mTemp, bounds);
                node.setText(row.primary);
                if (row.isSelectable()) {
                    node.setClassName("android.widget.Button");
                    node.setEnabled(row.enabled);
                    node.setSelected(index == mFocusIndex);
                    node.setClickable(true);
                    node.setLongClickable(true);
                    node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
                    node.addAction(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK);
                    StringBuilder spoken = new StringBuilder(row.primary);
                    if (row.description != null && !row.description.isEmpty())
                        spoken.append(", ").append(row.description);
                    if (!row.shortcut.isEmpty()) spoken.append(", ").append(row.shortcut);
                    node.setContentDescription(spoken);
                } else {
                    node.setClassName("android.widget.TextView");
                    if (row.kind == KIND_CATEGORY) node.setHeading(true);
                }
            }
            node.setBoundsInParent(bounds);
        }

        @Override
        protected boolean onPerformActionForVirtualView(int id, int action,
                                                        @Nullable Bundle args) {
            if (mCallbacks == null) return false;
            if (id == A11Y_GLANCE) {
                GlanceReading.Line line = mGlance;
                if (line == null) return false;
                if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) {
                    if (mGlanceOffer) mCallbacks.onGlanceHideTapped();
                    else mCallbacks.onGlanceTapped(line.hasItem());
                    return true;
                }
                if (action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK && !mGlanceOffer) {
                    mCallbacks.onGlanceLongPressed();
                    return true;
                }
                return false;
            }
            if (id >= A11Y_CHIP_BASE) {
                if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false;
                mCallbacks.onRowActionTapped(id - A11Y_CHIP_BASE);
                return true;
            }
            if (id >= A11Y_ROW_BASE) {
                int index = id - A11Y_ROW_BASE;
                if (index >= mRows.size() || !mRows.get(index).isSelectable()) return false;
                if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) {
                    mCallbacks.onRowTapped(index);
                    return true;
                }
                if (action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK) {
                    mCallbacks.onRowLongPressed(index);
                    return true;
                }
                return false;
            }
            return false;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(@NonNull View host,
                                                      @NonNull AccessibilityNodeInfoCompat info) {
            super.onInitializeAccessibilityNodeInfo(host, info);
            info.setPaneTitle(getContext().getString(R.string.palette_a11y_pane));
            if (a11yOpen() && maxScroll() > 0f) {
                info.setScrollable(true);
                if (mScrollOffset > 0f) info.addAction(
                    AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SCROLL_BACKWARD);
                if (mScrollOffset < maxScroll()) info.addAction(
                    AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SCROLL_FORWARD);
            }
        }

        @Override
        public boolean performAccessibilityAction(@NonNull View host, int action,
                                                  @Nullable Bundle args) {
            if (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD
                || action == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD) {
                float page = Math.max(dp(CommandPaletteTiles.TILE_H_DP), listBottom() - listTop());
                boolean moved = scrollByPx(
                    action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD ? page : -page);
                if (moved) {
                    invalidate();
                    invalidateRoot();
                }
                return moved;
            }
            return super.performAccessibilityAction(host, action, args);
        }
    }
}
