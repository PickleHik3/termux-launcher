package com.termux.app.tiling.desktop;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A Trmx pane's titlebar (spec {@code terl-title-bar-2026-12-02.md}): one thin glass bar flush
 * with the pane's top edge (or its bottom), geometry from {@link TitleBar}. On its left a sole
 * pane's name, or a tab group's tabs ({@link TabStripLayout}); on its right the pane pill.
 *
 * <p>A swipe on the bar moves the screen ({@link Listener#screenDrag}). A finger that rests on it first
 * ({@link TitleBarIntent}) picks up: the pill (or a sole pane's name, or a group's free bar) carries
 * the pane, a group whole; a tab slides along the row, holding to the row's line, to reorder, and
 * pulled further across the row tears away into a carry. A tap on the pill floats its buttons off the
 * bar ({@link PaneButtons}). A tap on another tab shows it, a tap on the shown tab floats its Close
 * pill; a long press on a name renames it as the finger lets go. Nothing draws per frame: the frame draws the bar with itself.
 */
final class TilingTabStrip {

    /** What the bar asks of its pane: the pill's buttons, a tab's Close, and Rename. */
    enum Button { SETTINGS, SWIPES, MINIMISE, MAXIMISE, FLOAT, TILE, CLOSE, CLOSE_TAB, RENAME, MOVE }

    /** What a tap, a drag or a hold on the bar asks for. */
    interface Listener {
        /** A tap on a tab: its pane shows. */
        void onTabPressed(long paneId);

        /** A tab pulled off its row: that pane alone is carried, the finger at ({@code rawX}, {@code rawY}) on screen. */
        void onTabHeld(long paneId, float rawX, float rawY);

        /**
         * The finger of a carry that began from the shown tab's Move button, which lives in a popup
         * pane: its moves, lift or cancel, for the desktop to carry on with ({@link #onTabHeld}).
         */
        default void onCarryTouch(@NonNull MotionEvent ev) {}

        /** The screen a swipe on the bar moves; null where a drag on the bar picks up at once instead. */
        @Nullable
        default com.termux.app.tiling.ScreenDrag screenDrag() {
            return null;
        }

        /** A drag on the pill or the bar: the whole pane ({@code shownId}'s group, every tab) is carried. */
        void onGripHeld(long shownId, float rawX, float rawY);

        /** A button of the bar was used on {@code paneId}; {@code anchor} is the pill (or the tab) on screen. */
        void onButton(long paneId, @NonNull Button button, @NonNull Rect anchor);

        /** A screen reader asked to move {@code paneId} one tab {@code step} (-1 left, 1 right) in its group. */
        void onTabMove(long paneId, int step);

        /** A tab slid along its row: {@code paneId} goes beside {@code besideId}, before it or after it. */
        default void onTabSlid(long paneId, long besideId, boolean before) {}

        /** A screen reader asked to take {@code paneId} out of its group into a pane of its own. */
        void onTabDetach(long paneId);

        /**
         * Whether {@code paneId}'s program gets its sideways swipes ({@link TilingDesktop#swipesToProgram});
         * null while there is nothing to choose, and the pill then has no button for it.
         */
        @Nullable
        default Boolean swipesToProgram(long paneId) {
            return null;
        }

        /** The moves a screen reader offers for {@code paneId} ({@link TilingDesktop#paneMoves}). */
        @NonNull
        default List<PaneMove> paneMoves(long paneId) {
            return java.util.Collections.emptyList();
        }

        /** A screen reader ran {@code move} on {@code paneId}; true when it acted. */
        default boolean onPaneMove(long paneId, @NonNull PaneMove move) {
            return false;
        }
    }

    /** One tab: its pane, kind, label, full path (a terminal's folder; null otherwise) and own icon. */
    static final class Tab {
        final long paneId;
        @NonNull final PaneKind kind;
        /** What the tab says: a program's title, a folder ({@code ~/src}) or an app's name. */
        @NonNull final String name;
        /** The full folder, for a screen reader; null when unknown or not a terminal. */
        @Nullable final String path;
        @Nullable final Bitmap icon;

        Tab(long paneId, @NonNull PaneKind kind, @NonNull String name, @Nullable String path,
            @Nullable Bitmap icon) {
            this.paneId = paneId;
            this.kind = kind;
            this.name = name;
            this.path = path;
            this.icon = icon;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Tab)) return false;
            Tab other = (Tab) o;
            return paneId == other.paneId && kind == other.kind && name.equals(other.name)
                && Objects.equals(path, other.path) && icon == other.icon;
        }

        @Override
        public int hashCode() {
            return Objects.hash(paneId, kind, name, path, System.identityHashCode(icon));
        }
    }

    /** The buttons the pill grows into, left to right. */
    static final Button[] PILL_BUTTONS = {Button.MINIMISE, Button.MAXIMISE, Button.FLOAT, Button.CLOSE};
    /** A Workspace Float's: no Maximise (a Float is not maximised); its Float is "back to tiles". */
    private static final Button[] FLOAT_BUTTONS = {Button.MINIMISE, Button.TILE, Button.CLOSE};
    /** A Home float's: it cannot be tiled or maximised either. */
    private static final Button[] HOME_FLOAT_BUTTONS = {Button.MINIMISE, Button.CLOSE};

    /** The same, led by Settings, for a pane whose app has a settings page ({@link #hasSettings}). */
    private static final Button[] PILL_SETTINGS_BUTTONS = led(Button.SETTINGS, PILL_BUTTONS);
    private static final Button[] FLOAT_SETTINGS_BUTTONS = led(Button.SETTINGS, FLOAT_BUTTONS);
    private static final Button[] HOME_FLOAT_SETTINGS_BUTTONS = led(Button.SETTINGS, HOME_FLOAT_BUTTONS);
    /** A tile's, led by who gets its swipes, while its program reads the mouse ({@link Listener#swipesToProgram}). */
    private static final Button[] PILL_SWIPES_BUTTONS = led(Button.SWIPES, PILL_BUTTONS);

    /** The buttons a pane's pill offers: only those that run ({@link TilingStack}'s rules). */
    @NonNull
    static Button[] actionsFor(boolean floating, boolean home) {
        return actionsFor(floating, home, false);
    }

    /** As above; {@code settings} leads them with Settings. */
    @NonNull
    static Button[] actionsFor(boolean floating, boolean home, boolean settings) {
        if (!floating) return settings ? PILL_SETTINGS_BUTTONS : PILL_BUTTONS;
        if (home) return settings ? HOME_FLOAT_SETTINGS_BUTTONS : HOME_FLOAT_BUTTONS;
        return settings ? FLOAT_SETTINGS_BUTTONS : FLOAT_BUTTONS;
    }

    /** Whether a pane of {@code kind} has a settings page: a Linux app (its own) and the Display. */
    static boolean hasSettings(@Nullable PaneKind kind) {
        return kind == PaneKind.LINUX_APP || kind == PaneKind.DISPLAY;
    }

    @NonNull
    private static Button[] led(@NonNull Button first, @NonNull Button[] buttons) {
        Button[] out = new Button[buttons.length + 1];
        out[0] = first;
        System.arraycopy(buttons, 0, out, 1, buttons.length);
        return out;
    }
    /** The shown tab's controls, left to right: Move (drag it out of the group), Rename and Close. */
    private static final Button[] TAB_BUTTONS = {Button.MOVE, Button.RENAME, Button.CLOSE_TAB};

    /** The pin mark after a pinned Float's name, in dp. */
    static final float PIN_DP = 10f;
    /** A tab's glyph, in dp. */
    static final float ICON_DP = 12f;
    /** The room between a glyph and its label, in dp. */
    static final float LABEL_GAP_DP = 4f;
    /** The room a label keeps from its tab's sides, in dp. */
    static final float LABEL_PAD_DP = 6f;
    /** A label's size, in sp before the bar's font-scale cap. */
    static final float TEXT_SP = 11f;
    /** The insertion marker's width, in dp. */
    static final float MARKER_DP = 2f;
    /** How much more tint the bar wears than its pane's ground, an alpha step (0..255). */
    static final int BAR_TINT_STEP = 0x40;
    /** Another tab's label, as an alpha of the ink. */
    static final int QUIET_INK_ALPHA = 0xB3;
    /** The resting pill's glass: an alpha of the accent on the focused pane, of the ink on the others. */
    static final int PILL_GLASS_ALPHA = 0x4D;
    static final int DIM_PILL_GLASS_ALPHA = 0x33;

    /**
     * On a dark ground a colour darker than this doesn't show (a light theme's own is at 0.11), nor on
     * a light one a colour lighter than {@link #TOO_LIGHT} (a dark theme's is at 0.57).
     */
    private static final double TOO_DARK = 0.14;
    private static final double TOO_LIGHT = 0.45;

    /**
     * Whether {@code colour} shows on the ground {@code ink} is read on: a line on glass much darker
     * or lighter than the theme takes the glass's ink, and the theme's colours may be lost there.
     */
    static boolean showsUnder(int ink, int colour) {
        double of = ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(colour, 0xFF));
        return ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(ink, 0xFF)) > TOO_DARK
            ? of > TOO_DARK : of < TOO_LIGHT;
    }

    /**
     * The resting pill's glass, which the shown tab wears too: the accent on the focused pane, the
     * bar's ink (light or dark for a worn row) on the others, and where the accent would not show.
     */
    static int restingGlass(boolean focused, int accent, int ink) {
        if (focused && !showsUnder(ink, accent)) return ColorUtils.setAlphaComponent(ink, PILL_GLASS_ALPHA);
        return focused ? ColorUtils.setAlphaComponent(accent, PILL_GLASS_ALPHA)
            : ColorUtils.setAlphaComponent(ink, DIM_PILL_GLASS_ALPHA);
    }

    /**
     * The resting pill's glass: its own colour {@code hue} whatever it stands on, as the pane's pill
     * above the Dock wears it, else {@link #restingGlass}.
     */
    static int restingPill(int hue, boolean focused, int accent, int ink) {
        return hue == NO_HUE ? restingGlass(focused, accent, ink)
            : ColorUtils.setAlphaComponent(hue, focused ? HUE_ALPHA : DIM_HUE_ALPHA);
    }

    /** The bar's alpha for a pane glass of {@code panesOpacityPercent}: a step more than the pane's own. */
    static int barAlpha(int panesOpacityPercent) {
        return Math.min(255, PaneLook.glassAlpha(panesOpacityPercent) + BAR_TINT_STEP);
    }

    private static final int ON_NOTHING = TabStripLayout.ON_NOTHING;
    private static final int ON_TAB = TabStripLayout.ON_TAB;
    private static final int ON_GRIP = TabStripLayout.ON_GRIP;
    /** Down on the pill: a drag carries, a tap shows the buttons. */
    private static final int ON_PILL = 3;

    @NonNull private final View mHost;

    /**
     * The room a Float stands in, read when its buttons float off the bar: {@code out} takes its
     * top and bottom in the frame's coordinates. A tiled pane's bar has none.
     */
    interface OutsideRoom {
        /** Fills {@code out} with the room's top and bottom, px; false when there is none now. */
        boolean read(@NonNull float[] out);
    }

    @Nullable private OutsideRoom mOutsideRoom;
    private final float[] mRoomRead = new float[2];

    /** A Float's room: its buttons stand outside it where the room has space ({@link TitleBar#outsideWhereRoom}). */
    void setOutsideRoom(@Nullable OutsideRoom room) {
        mOutsideRoom = room;
    }

    /** {@code inside} moved outside the frame where the Float's room has space for it. */
    @NonNull
    private TitleBar.Box placed(@NonNull TitleBar.Box inside) {
        OutsideRoom room = mOutsideRoom;
        if (room == null || !room.read(mRoomRead)) return inside;
        return TitleBar.outsideWhereRoom(inside, mBar, mDensity, mAtBottom, mRoomRead[0], mRoomRead[1]);
    }
    @NonNull private final Listener mListener;
    private final float mDensity;
    private final float mFontScale;
    /** The ink today's bar wears; {@link #mInk} differs only while the bar wears a terminal's row. */
    private int mDefaultInk;
    private int mInk;
    private final int mAccent;
    @NonNull private final PhysicalSurface.Spec mPillSpec;
    @NonNull private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final TabLabels.Measure mMeasure;
    private final float mBaselineOffset;
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final int[] mOnScreen = new int[2];

    @NonNull private final List<Tab> mTabs = new ArrayList<>();
    @NonNull private final List<Drawable> mIcons = new ArrayList<>();
    private long mShown = Long.MIN_VALUE;
    private int mShownIndex;
    private boolean mMaximised;
    /** Whether the pane wearing this has focus: the pill takes the focus colour. */
    private boolean mFocused;
    /** Whether this pane's card is open: the pill wears the accent. */
    private boolean mCardOpen;
    /** Whether the bar lies along the pane's bottom edge. */
    private boolean mAtBottom;
    /** What the pill offers: a tile's four by default, fewer for a Float. */
    @NonNull private Button[] mActions = PILL_BUTTONS;
    /** What {@link #setActions} was last told: the pane is a Float, of Home. */
    private boolean mFloating;
    private boolean mHome;
    /** Whether the pane is a pinned Float: a small pin follows its name. */
    private boolean mPinned;
    @Nullable private Drawable mPinMark;
    private float mNameWidth;
    @NonNull private TitleBar.Box mPinBox = new TitleBar.Box(0f, 0f, 0f, 0f);
    private boolean mPinShown;

    // The look: the pane's corner, px, and the bar's tint with its alpha.
    private float mCornerPx;
    private int mBarColour = ColorUtils.setAlphaComponent(0xFF202124, barAlpha(100));
    /** The bar's tint at the pane's opacity: {@link #mBarColour} unless it wears the row facing it. */
    private int mTintColour = mBarColour;
    /** The colour of the content row facing the bar when it is one solid colour, else 0 ({@link #setTopRow}). */
    private int mTopRow;
    /** The pane's Linux Opacity, percent: a worn Linux row is drawn at it ({@link #setLinuxOpacity}). */
    private int mLinuxOpacity = 100;
    /** The pane the row in {@link #mTopRow} was read from, so a row never outlives it. */
    private long mTopRowPane = -1;
    @Nullable private PaneKind mTopRowKind;
    /** Whether the tint eases out into the body ({@link TitleBarJoin#fades}). */
    private boolean mFades = true;
    // The tint's ease into the body (layOutSeam): its band, the colour it was built for, its paint.
    @NonNull private TitleBar.Box mSeamBox = new TitleBar.Box(0f, 0f, 0f, 0f);
    private int mSeamColour;
    private int mSeamGround;
    /** The body's ground beside the bar ({@link #setGround}), 0 for none. */
    private int mGround;
    @Nullable private Shader mSeamFade;
    @NonNull private final Paint mSeamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Laid out for one size; again when it, the look, the tabs or the shown one change.
    private int mLaidWidth = -1;
    private int mLaidHeight = -1;
    @NonNull private TitleBar.Box mBar = new TitleBar.Box(0f, 0f, 0f, 0f);
    @NonNull private TitleBar.Box mPill = mBar;
    @NonNull private TitleBar.Box mPillTouch = mBar;
    private float mLead;
    private float mRoom;
    @Nullable private TabStripLayout.Tabs mFit;
    /** A sole pane's name as the bar shows it; null when there is no room for a letter. */
    @Nullable private String mName;
    /** Each tab's label (null for an icon alone) and that label's width. */
    @NonNull private String[] mTexts = new String[0];
    @NonNull private float[] mTextWidths = new float[0];
    /** The tabs' scroll in their room, px; kept so the shown tab stays whole. */
    private float mScroll;
    private boolean mScrollToShown = true;

    // A carried tab over this bar: where it would go, and what letting go does.
    private int mDropSlot = -1;
    @Nullable private String mDropText;

    // The touch.
    private final int mSlop;
    private final int mHoldMs;
    private float mDownX;
    private float mDownY;
    private int mDownOn = ON_NOTHING;
    private int mDownIndex = -1;
    /** A tab sliding along its row: its offset along it and across it, px. */
    private boolean mSliding;
    private float mSlideDx;
    private float mSlideDy;
    /** The pane the touch went down on, so a change of the tabs under the finger finds it again. */
    private long mDownPane = TilingStack.NO_PANE;
    /** The row's scroll as the touch went down, and the finger's frame x now: a scrolled row carries the tab. */
    private float mDownScroll;
    private float mFingerX;
    private boolean mHeld;
    /** The finger has rested through a long press ({@link #onHold}) and has not moved since. */
    private boolean mLongPressed;
    private boolean mMoved;
    private final Runnable mHold = this::onHold;
    @Nullable private PaneButtons mButtons;

    TilingTabStrip(@NonNull View host, @NonNull Listener listener, int ink, int accent) {
        mHost = host;
        mListener = listener;
        Context context = host.getContext();
        mDensity = context.getResources().getDisplayMetrics().density;
        float scaled = context.getResources().getDisplayMetrics().scaledDensity;
        mFontScale = mDensity > 0f ? scaled / mDensity : 1f;
        mDefaultInk = ink;
        mInk = ink;
        mAccent = accent;
        mPillSpec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mScreenFinger = new com.termux.app.tiling.ScreenDragFinger(host);
        mHoldMs = ViewConfiguration.getLongPressTimeout();
        mText.setTypeface(Typeface.MONOSPACE);
        mText.setTextSize(TEXT_SP * TitleBar.textScale(mFontScale) * mDensity);
        mMeasure = mText::measureText;
        Paint.FontMetrics fm = mText.getFontMetrics();
        mBaselineOffset = -(fm.ascent + fm.descent) / 2f;
    }

    /** Whether this is a sole window's bar (true) or a tab group's. */
    private boolean sole() {
        return mTabs.size() <= 1;
    }

    /** The bar's height, px: the rows it takes from its pane. */
    float heightPx() {
        return TitleBar.barPx(mDensity, mFontScale);
    }

    /** The bar's height in a frame of {@code density} and {@code fontScale}, px. */
    static float heightPx(float density, float fontScale) {
        return TitleBar.barPx(density, fontScale);
    }

    /** How much of the glass under it the bar's own ground covers, 0 to 1. */
    float opacity() {
        return (mBarColour >>> 24) / 255f;
    }

    /** Whether the bar lies along the pane's bottom edge. */
    boolean atBottom() {
        return mAtBottom;
    }

    /** How far down the frame a top bar stands ({@link TitleBar#bar(float, float, float, boolean, float)}). */
    private float mTopOffset;

    /** A top bar stands {@code px} down its frame (a bare pane's reach under the top bar); true when it moved. */
    boolean setTopOffset(float px) {
        float offset = Math.max(0f, px);
        if (offset == mTopOffset) return false;
        mTopOffset = offset;
        mLaidWidth = -1;
        return true;
    }

    /** The camera across the bar in Full screen, from and to across the frame, px; equal for none. */
    private float mGapFrom;
    private float mGapTo;
    /** Where the bar's parts stand across the frame as laid out: its card's sides, less a camera at an end. */
    private float mRowStart;
    private float mRowEnd;
    /** {@link #clearSpan}'s answer. */
    @NonNull private final float[] mSpan = new float[2];

    /**
     * The camera stands across the bar from {@code from} to {@code to} (equal for none): a lone
     * name ends before it, and a tab under it shows its name on its wider side. At an end of the
     * bar (from 0, or to {@link TopClear#END}) the name, the tabs and the pill keep to the rest of
     * it. True when it moved.
     */
    boolean setCameraGap(float from, float to) {
        if (from == mGapFrom && to == mGapTo) return false;
        mGapFrom = from;
        mGapTo = to;
        mLaidWidth = -1;
        return true;
    }

    /**
     * What of a tab from {@code l} to {@code r} is clear of the camera, into {@link #mSpan}: the
     * wider side of it, or all of it where neither side holds an icon. The row's 0 stands at {@code rowAt} across the frame.
     */
    private void clearSpan(float l, float r, float rowAt) {
        mSpan[0] = l;
        mSpan[1] = r;
        float from = mGapFrom - rowAt;
        float to = mGapTo - rowAt;
        if (to <= from || to <= l || from >= r) return;
        if (Math.max(from - l, r - to) < ICON_DP * mDensity) return;
        if (from - l >= r - to) mSpan[1] = from;
        else mSpan[0] = to;
    }

    /** See {@link #setTopOffset}. */
    float topOffset() {
        return mAtBottom ? 0f : mTopOffset;
    }

    /**
     * Whether the bar is a bare window's title line (spec bare-single-window 2026-12-16): the chrome
     * draws it over the bar's glass ({@link #drawLine}), so it lays no tint of its own and wears the
     * line's ink, not the row facing it.
     */
    private boolean mLine;
    /** The line's ink ({@link #setLineInk}); 0 until the line first draws. */
    private int mLineInk;
    /**
     * How far in from the frame's sides the names and the pill stand, px: where a title line's card does
     * (Floating), and clear of a camera the frame's own bar runs under.
     */
    private float mSpanLeft;
    private float mSpanRight;

    /**
     * The bar is a title line or not; {@code left} and {@code right} are how far in from the
     * frame's sides its names and its pill stand. True when it changed.
     */
    boolean setLine(boolean line, float left, float right) {
        float l = Math.max(0f, left);
        float r = Math.max(0f, right);
        if (line == mLine && l == mSpanLeft && r == mSpanRight) return false;
        boolean was = mLine;
        mLine = line;
        mSpanLeft = l;
        mSpanRight = r;
        if (was != line) rejoin();
        mLaidWidth = -1;
        return true;
    }

    /** Whether the bar is a title line ({@link #setLine}). */
    boolean isLine() {
        return mLine;
    }

    /** The ink the line's glass wants; true when it changed (the bar is laid out again). */
    boolean setLineInk(int ink) {
        if (ink == mLineInk) return false;
        mLineInk = ink;
        return mLine && rejoin();
    }

    /** The bar goes to the pane's bottom edge ({@code true}) or its top; true when it moved. */
    boolean setAtBottom(boolean atBottom) {
        if (atBottom == mAtBottom) return false;
        mAtBottom = atBottom;
        mLaidWidth = -1;
        return true;
    }

    /**
     * Shows {@code tabs} with {@code shown}'s marked; {@code maximised} names Maximise as Restore.
     * True when anything drawn changed.
     */
    boolean set(@NonNull List<Tab> tabs, long shown, boolean maximised) {
        boolean tabsChanged = !tabs.equals(mTabs);
        if (!tabsChanged && shown == mShown && maximised == mMaximised) return false;
        mMaximised = maximised;
        if (tabsChanged) {
            // A tab that joined or left: the row scrolls from its start to show its shown tab (as the
            // landing frame's tab shape predicts it, layOutLanding); a reorder keeps its scroll.
            // Only a tab that joined, or a changed shown tab (below), resets it: a tab that left
            // leaves the scroll under the finger to the clamp.
            if (!samePanes(tabs, mTabs) && tabs.size() > mTabs.size()) {
                mScrollToShown = true;
                mScroll = 0f;
            }
            // The landing frame's slot was for the row before; the view plans it again (see below).
            if (mLandIndex >= 0 || mLandFit != null) mLandingCleared = true;
            mLandIndex = -1;
            mLandFit = null;
            followGestureInto(tabs);
            mTabs.clear();
            mTabs.addAll(tabs);
            mIcons.clear();
            for (Tab tab : tabs) mIcons.add(iconOf(tab));
        }
        if (shown != mShown) mScrollToShown = true;
        mShown = shown;
        mShownIndex = 0;
        for (int i = 0; i < mTabs.size(); i++) if (mTabs.get(i).paneId == shown) mShownIndex = i;
        // The row was the previous pane's: it is read again for this one, never worn meanwhile.
        PaneKind kind = shownKind();
        if (mTopRowKind != kind || mTopRowPane != shown) {
            mTopRow = 0;
            mTopRowKind = kind;
            mTopRowPane = shown;
        }
        rejoin();
        tintIcons();
        pickActions();
        mLaidWidth = -1;
        return true;
    }

    /** Whether {@code a} and {@code b} hold the same panes, in any order. */
    private static boolean samePanes(@NonNull List<Tab> a, @NonNull List<Tab> b) {
        if (a.size() != b.size()) return false;
        outer:
        for (Tab tab : a) {
            for (Tab other : b) if (other.paneId == tab.paneId) continue outer;
            return false;
        }
        return true;
    }

    /**
     * The tabs are about to become {@code next} under a finger that went down on a tab: the touch
     * follows its pane to its new index, or ends where the pane left (nothing is carried, slid
     * or pressed for the rest of that touch).
     */
    private void followGestureInto(@NonNull List<Tab> next) {
        if (mDownOn != ON_TAB) return;
        int found = -1;
        for (int i = 0; i < next.size(); i++) if (next.get(i).paneId == mDownPane) found = i;
        if (found >= 0) {
            mDownIndex = found;
            return;
        }
        mHost.removeCallbacks(mHold);
        mSliding = false;
        mSlideDx = 0f;
        mSlideDy = 0f;
        mHeld = true;
        mDownIndex = -1;
        mDownPane = TilingStack.NO_PANE;
    }

    /** The pane is a Float ({@code floating}) of Home or not: its pill offers what runs. True when it changed. */
    boolean setActions(boolean floating, boolean home) {
        mFloating = floating;
        mHome = home;
        return pickActions();
    }

    /** The pill's buttons for the pane and the shown tab's kind; true when they changed. */
    private boolean pickActions() {
        Button[] actions = actionsFor(mFloating, mHome, hasSettings(shownKind()));
        if (actions == mActions) return false;
        mActions = actions;
        return true;
    }

    /** The pill's buttons as they stand now: a program that reads the mouse comes and goes under the bar. */
    @NonNull
    private Button[] actions() {
        return mActions == PILL_BUTTONS && swipesToProgram() != null ? PILL_SWIPES_BUTTONS : mActions;
    }

    /** Whether the shown pane's program gets its sideways swipes; null while there is nothing to choose. */
    @Nullable
    Boolean swipesToProgram() {
        return mTabs.isEmpty() ? null : mListener.swipesToProgram(mShown);
    }

    /** The pane is pinned: a pin mark follows its name; true when that changed. */
    boolean setPinned(boolean pinned) {
        if (pinned == mPinned) return false;
        mPinned = pinned;
        mLaidWidth = -1;
        // Resolved here, when the state changes: the frame only draws it.
        if (pinned) {
            Drawable pin = ContextCompat.getDrawable(mHost.getContext(), R.drawable.ic_ms_push_pin);
            if (pin != null) {
                mPinMark = pin.mutate();
                mPinMark.setTint(mInk);
            }
        } else {
            mPinMark = null;
        }
        return true;
    }

    /** Whether the pin mark is resolved and ready to draw, for tests. */
    boolean pinMarkReady() {
        return mPinMark != null;
    }

    /** The pin mark's box in the frame, px; null when the pane is not pinned or the name leaves no room. */
    @Nullable
    TitleBar.Box pinBox() {
        ensureLaidOut();
        return mPinShown ? mPinBox : null;
    }

    /** The frame gained or lost focus: the pill and the shown tab follow. True when it changed. */
    boolean setFocused(boolean focused) {
        if (focused == mFocused) return false;
        mFocused = focused;
        return true;
    }

    /**
     * The pane's own colour ({@code PaneHues}) its pill wears at rest, the colour of its pill above
     * the Dock while it is minimised; {@link #NO_HUE} for the accent and ink. True when it changed.
     */
    boolean setHue(int colour) {
        if (colour == mHue) return false;
        mHue = colour;
        return true;
    }

    /** No colour of its own: the pill rests in the accent (focused) or the ink. */
    static final int NO_HUE = 0;

    /** How much of its own colour the pill wears at rest, focused or not. */
    static final int HUE_ALPHA = 0xCC;
    static final int DIM_HUE_ALPHA = 0x99;

    private int mHue = NO_HUE;

    /** The pane's card opened or closed: the pill wears the accent while it is open. True when it changed. */
    boolean setCardOpen(boolean open) {
        if (open == mCardOpen) return false;
        mCardOpen = open;
        return true;
    }

    /** Whether the pill wears the accent for an open card. */
    boolean cardOpen() {
        return mCardOpen;
    }

    /**
     * Takes the pane look the bar follows: the pane's corner (px), its Windows Opacity and the
     * colour its glass is tinted with ({@code tint}, alpha ignored). True when anything changed.
     */
    boolean setLook(float paneCornerPx, int panesOpacityPercent, int tint) {
        int colour = ColorUtils.setAlphaComponent(tint, barAlpha(panesOpacityPercent));
        if (mCornerPx == paneCornerPx && mTintColour == colour) return false;
        boolean cornerChanged = mCornerPx != paneCornerPx;
        mCornerPx = paneCornerPx;
        mTintColour = colour;
        boolean drawn = rejoin();
        // The corner is a layout input; the tint alone changes layout only through the join.
        if (cornerChanged) mLaidWidth = -1;
        return drawn || cornerChanged;
    }

    /** The equipment the bar is the front strip of while a screen effect is on; null for the pane's own glass. */
    @Nullable private com.termux.app.chrome.RetroCase mCase;

    /** The bar is a strip of {@code worn}'s plastic, or the pane's glass for null. True when anything drawn changed. */
    boolean setCase(@Nullable com.termux.app.chrome.RetroCase worn) {
        if (java.util.Objects.equals(worn, mCase)) return false;
        mCase = worn;
        rejoin();
        return true;
    }

    /**
     * The Linux Opacity the pane body is drawn at, percent; a worn Linux row takes it
     * ({@link TitleBarJoin#barColour}). True when anything drawn changed.
     */
    boolean setLinuxOpacity(int percent) {
        if (percent == mLinuxOpacity) return false;
        mLinuxOpacity = percent;
        return rejoin();
    }

    /** The kind of the shown pane; a bar with no tabs reads as a shell's. */
    @NonNull
    private PaneKind shownKind() {
        return mShownIndex < mTabs.size() ? mTabs.get(mShownIndex).kind : PaneKind.SHELL;
    }

    /**
     * The content row facing the bar is one solid colour {@code rowColour} (0 when it is not, or the
     * shown pane shows none): the bar of a shell or a Linux window then wears it ({@link TitleBarJoin}).
     * True when anything drawn changed.
     */
    boolean setTopRow(int rowColour) {
        if (rowColour == mTopRow) return false;
        mTopRow = rowColour;
        return rejoin();
    }

    /** The kind of the shown pane, for the frame that finds the row facing the bar. */
    @NonNull
    PaneKind shown() {
        return shownKind();
    }

    /** Whether the bar's tint eases out into the body, for the Float's backing and tests. */
    boolean fades() {
        return mFades;
    }

    /**
     * Takes {@link TitleBarJoin}'s answer for the shown kind, the row and the tint. True (and laid out
     * again) only when the colour, the fade or the ink changed.
     */
    private boolean rejoin() {
        PaneKind kind = shownKind();
        // A title line stands on the bar's glass: no row of the content to wear, the glass's ink.
        // Nor on the equipment's plastic, which ends in a straight edge at the screen under it.
        com.termux.app.chrome.RetroCase plastic = mCase;
        int row = mLine || plastic != null ? 0 : mTopRow;
        int colour = TitleBarJoin.barColour(kind, row, plastic != null ? plastic.bed : mTintColour, mLinuxOpacity);
        boolean fades = plastic == null && TitleBarJoin.fades(kind, row);
        int ink = mLine && mLineInk != 0 ? mLineInk : plastic != null ? plastic.ink
            : TitleBarJoin.ink(kind, row, mDefaultInk);
        if (colour == mBarColour && fades == mFades && ink == mInk) return false;
        mBarColour = colour;
        mFades = fades;
        wearInk(ink);
        mLaidWidth = -1;
        return true;
    }

    private void wearInk(int ink) {
        if (ink == mInk) return;
        mInk = ink;
        if (mPinMark != null) mPinMark.setTint(mInk);
        tintIcons();
    }

    /**
     * The ink the bar wears on its own glass ({@link #mDefaultInk}): a Float's, read where it
     * stands. True (and laid out again) when what the bar wears changed.
     */
    boolean setDefaultInk(int ink) {
        if (ink == mDefaultInk) return false;
        mDefaultInk = ink;
        return rejoin();
    }

    int defaultInk() {
        return mDefaultInk;
    }

    private void tintIcons() {
        for (int i = 0; i < mTabs.size() && i < mIcons.size(); i++) {
            Drawable icon = mIcons.get(i);
            if (icon != null && mTabs.get(i).icon == null) icon.setTint(inkOf(sole() || i == mShownIndex, !sole() && i == mShownIndex));
        }
    }

    /** The colour this bar wears off the content row facing it, 0 while it stands on glass or plastic. */
    int rowColour() {
        return mTopRow == 0 || mLine || mCase != null ? 0 : mBarColour;
    }

    /** The bar's colour now (its tint at a step more than the pane's), for tests. */
    int barColour() {
        return mBarColour;
    }

    /** A name's ink, quiet but for the shown tab's; on its {@code ground} the case's own, which is no part of the bar. */
    private int inkOf(boolean lit, boolean ground) {
        int ink = ground && mCase != null ? mCase.frontTabInk() : mInk;
        return lit ? ink : ColorUtils.setAlphaComponent(ink, QUIET_INK_ALPHA);
    }

    /**
     * Lays the bar out for the host's size now, when its size or an input (tabs, side, look, pin)
     * changed since the last layout. The owner calls it where those change (a size change, a batch of
     * setters); draw and the hit tests only read what it prepared and never fit a label themselves.
     */
    void prepare() {
        int width = mHost.getWidth();
        int height = mHost.getHeight();
        if (width <= 0 || height <= 0) return;
        if (width != mLaidWidth || height != mLaidHeight) layOut(width, height);
    }

    /** Slow-path readers (screen reader, tests, buttons) lay out first if nothing prepared the bar. */
    private void ensureLaidOut() {
        prepare();
    }

    /** How many times the bar has been laid out, for tests. */
    int layoutCount() {
        return mLayoutCount;
    }

    private int mLayoutCount;
    /** The room the last tab of a group keeps for the pill, px (0 for a sole pane). */
    private float mReserve;

    /**
     * The tint's ease into the body: a gradient over {@link TitleBar#seamFade} from the bar's colour
     * to the same colour clear, built here at a layout (a size, side or look change), never in a draw.
     */
    private void layOutSeam() {
        TitleBar.Box fade = TitleBar.seamFade(mBar, mAtBottom, mDensity);
        mSeamBox = fade;
        mSeamColour = mBarColour;
        if (!mFades || !(fade.height() > 0f)) {
            mSeamFade = null;
            return;
        }
        mSeamGround = mGround;
        // Whole tint at the bar's side of the band; at the content's, the body's own ground (a
        // shell's tint lies on its terminal, not under the bar), or clear where the glass carries it.
        int end = (mGround >>> 24) > 0 ? mGround : mBarColour & 0x00FFFFFF;
        float from = mAtBottom ? fade.bottom : fade.top;
        float to = mAtBottom ? fade.top : fade.bottom;
        mSeamFade = new LinearGradient(0f, from, 0f, to, mBarColour, end, Shader.TileMode.CLAMP);
        mSeamPaint.setShader(mSeamFade);
    }

    /**
     * The ground the pane's body lays over its glass beside the bar ({@code colour}, 0 for none):
     * a shell's tint, which its terminal wears below the bar. The bar's fade ends on it, so only the
     * bar's own step of tint eases out and nothing shows through at the seam. True when it changed.
     */
    boolean setGround(int colour) {
        if (colour == mGround) return false;
        mGround = colour;
        mLaidWidth = -1;
        return true;
    }

    /** The band the bar's tint eases out across, for tests. */
    @NonNull
    TitleBar.Box seamBox() {
        ensureLaidOut();
        return mSeamBox;
    }

    private void layOut(int width, int height) {
        mLayoutCount++;
        mLaidWidth = width;
        mLaidHeight = height;
        mBar = TitleBar.bar(width, height, heightPx(), mAtBottom, mTopOffset);
        layOutSeam();
        // A title line's card may stand in from the frame's sides (Floating), and a camera beside the pane
        // is under one: the parts stand clear.
        // A camera at an end of the bar takes that end from them.
        boolean camera = mGapTo > mGapFrom;
        float start = camera && mGapFrom <= 0f ? Math.max(mSpanLeft, mGapTo) : mSpanLeft;
        float end = Math.max(start, width - mSpanRight);
        if (camera && mGapFrom > 0f && mGapTo >= width) end = Math.max(start, Math.min(end, mGapFrom));
        mRowStart = start;
        mRowEnd = end;
        mPill = TitleBar.pill(end, mBar, mCornerPx, mDensity);
        mPillTouch = TitleBar.pillTouch(end, mBar, mPill, mDensity);
        int n = mTabs.size();
        if (n <= 1) {
            mLead = start + TitleBar.leadPx(mBar.height(), mCornerPx, ICON_DP * mDensity, mDensity);
            mRoom = TitleBar.roomPx(mLead, mPillTouch, mDensity);
            if (camera && mGapTo > mLead) mRoom = Math.max(0f, Math.min(mRoom, mGapFrom - mLead));
            mReserve = 0f;
            mFit = null;
            layOutName();
            layOutLanding();
            return;
        }
        mName = null;
        // A group's tabs run the bar's whole width, flush with the pane's sides; the pill sits
        // inside the last tab, which keeps its room.
        mLead = start;
        mRoom = end - start;
        mReserve = TitleBar.pillReservePx(end, mPillTouch, mDensity);
        TabStripLayout.Tabs fit = TabStripLayout.tabs(mRoom, n, mShownIndex, mDensity, mFontScale, mReserve);
        mFit = fit;
        if (mTexts.length != n) {
            mTexts = new String[n];
            mTextWidths = new float[n];
        }
        int[] slots = new int[n];
        for (int i = 0; i < n; i++) slots[i] = i;
        fitLabels(fit, n, slots, mReserve, mLead, mTexts, mTextWidths);
        mScroll = mScrollToShown ? scrollFor(fit, mShownIndex, n, mRoom, mLead, mScroll)
            : TabStripLayout.clampScroll(fit, mRoom, mScroll);
        mScrollToShown = false;
        layOutLanding();
    }

    /**
     * Each of this bar's tabs' label for its place in {@code fit} ({@code slots}: the tab's index in
     * a row of {@code count}, -1 for none), into {@code texts} and {@code widths}; the last tab keeps
     * {@code reserve} for the pill, and one under the camera its clear side ({@code rowAt}: the
     * row's 0 across the frame).
     */
    private void fitLabels(@NonNull TabStripLayout.Tabs fit, int count, @NonNull int[] slots, float reserve,
                           float rowAt, @NonNull String[] texts, @NonNull float[] widths) {
        int n = mTabs.size();
        List<String> names = new ArrayList<>(n);
        for (Tab tab : mTabs) names.add(tab.name);
        int[] keeps = TabLabels.keeps(names);
        float icon = ICON_DP * mDensity;
        float gap = LABEL_GAP_DP * mDensity;
        for (int i = 0; i < n; i++) {
            int j = slots[i];
            String text = null;
            if (j >= 0 && fit.expanded[j]) {
                float r = fit.lefts[j] + fit.widths[j] - (j == count - 1 ? reserve : 0f);
                clearSpan(fit.lefts[j], r, rowAt);
                float labelRoom = mSpan[1] - mSpan[0] - 2f * LABEL_PAD_DP * mDensity - icon - gap;
                text = labelRoom <= 0f ? null : TabLabels.fit(mTabs.get(i).name, keeps[i], labelRoom, mMeasure);
                if (text != null && text.isEmpty()) text = null;
            }
            texts[i] = text;
            widths[i] = text == null ? 0f : mText.measureText(text);
        }
    }

    /**
     * The scroll that keeps tab {@code i} of {@code count} whole and tappable in a row {@code room}
     * wide from {@code lead}: a tab but the last is fitted against the room short of the pill's
     * reach, which covers the row's right end; the last tab owns that room.
     */
    private float scrollFor(@NonNull TabStripLayout.Tabs fit, int i, int count, float room, float lead,
                            float scroll) {
        float reach = i == count - 1 ? room : Math.max(0f, Math.min(room, mPillTouch.left - lead));
        float s = TabStripLayout.scrollToShow(fit, i, reach, scroll);
        return TabStripLayout.clampScroll(fit, room, s);
    }

    /** A sole pane's name: its icon and as much of its name as fits before the pill. */
    private void layOutName() {
        mName = null;
        mPinShown = false;
        if (mTabs.isEmpty()) return;
        String name = mTabs.get(0).name.trim();
        float pin = mPinned ? (PIN_DP + LABEL_GAP_DP) * mDensity : 0f;
        float room = mRoom - ICON_DP * mDensity - LABEL_GAP_DP * mDensity - pin;
        if (name.isEmpty() || room <= 0f) return;
        String shown = mText.measureText(name) <= room ? name : TabLabels.end(name, room, mMeasure);
        if (shown.isEmpty() || shown.equals(TabLabels.ELLIPSIS)) return;
        mName = shown;
        mNameWidth = mText.measureText(shown);
        if (!mPinned) return;
        // The pin follows the name, centred in the bar's height.
        float size = PIN_DP * mDensity;
        float left = mLead + ICON_DP * mDensity + LABEL_GAP_DP * mDensity + mNameWidth
            + LABEL_GAP_DP * mDensity;
        float top = mBar.centerY() - size / 2f;
        mPinBox = new TitleBar.Box(left, top, left + size, top + size);
        mPinShown = true;
    }

    /** What the bar shows by name now, for tests; null for none or for a tab group. */
    @Nullable
    String barName() {
        ensureLaidOut();
        return mName;
    }

    /** The pill, in the frame, px. */
    @NonNull
    TitleBar.Box pillBox() {
        ensureLaidOut();
        return mPill;
    }

    /** The bar, in the frame, px. */
    @NonNull
    TitleBar.Box barBox() {
        ensureLaidOut();
        return mBar;
    }

    // ---- drawing ------------------------------------------------------------------------------------

    /** Draws the bar along the frame's top (or bottom); the frame's outline cuts its outer corners. */
    void draw(@NonNull Canvas canvas) {
        draw(canvas, 0f);
    }

    /**
     * {@link #draw(Canvas)} on a pane shown {@code grownPx} wider than it is laid out, or narrower
     * below 0: the bar runs to the edge shown and its pill stands there, a sole pane's name where it
     * was and a group's tabs sharing the width between them.
     */
    void draw(@NonNull Canvas canvas, float grownPx) {
        draw(canvas, grownPx, 0f, 0f);
    }

    /** How far in from its place here the name stands on a title line {@code inset} in from the frame's left. */
    float lineNameIn(float inset, float lineCornerPx) {
        if (!sole()) return inset;
        float icon = ICON_DP * mDensity;
        return inset + TitleBar.leadPx(barBox().height(), lineCornerPx, icon, mDensity)
            - TitleBar.leadPx(barBox().height(), mCornerPx, icon, mDensity);
    }

    /** {@link #lineNameIn} for the pill, from the frame's right. */
    float linePillIn(float inset, float lineCornerPx) {
        return inset + TitleBar.pillPadPx(barBox().height(), lineCornerPx, mDensity)
            - TitleBar.pillPadPx(barBox().height(), mCornerPx, mDensity);
    }

    /** {@link #draw(Canvas, float)} with the names {@code left} and the pill {@code right} in from their places. */
    void draw(@NonNull Canvas canvas, float grownPx, float left, float right) {
        if (mTabs.isEmpty()) return;
        if (mLine) {
            drawParts(canvas, 0f);
            return;
        }
        TitleBar.Box bar = mBar;
        // The pane's own glass is under it: the bar lays a step more tint over it.
        // Beside the content it eases out (TitleBar.seamFade), so bar and body meet as one slab.
        TitleBar.Box fade = mSeamBox;
        mFill.setColor(mBarColour);
        if (mSeamFade == null || mSeamColour != mBarColour || mSeamGround != mGround) {
            canvas.drawRect(bar.left, bar.top, bar.right + grownPx, bar.bottom, mFill);
        } else {
            if (mAtBottom) canvas.drawRect(bar.left, fade.bottom, bar.right + grownPx, bar.bottom, mFill);
            else canvas.drawRect(bar.left, bar.top, bar.right + grownPx, fade.top, mFill);
            canvas.drawRect(fade.left, fade.top, fade.right + grownPx, fade.bottom, mSeamPaint);
        }
        drawParts(canvas, grownPx, left, right);
    }

    /** {@link #draw(Canvas, float, float, float)} over the title line's glass: in its {@code ink}, on no ground. */
    void drawOnLine(@NonNull Canvas canvas, float grownPx, float left, float right, int ink) {
        int own = mInk;
        wearInk(ink);
        drawParts(canvas, grownPx, left, right);
        wearInk(own);
    }

    private void drawParts(@NonNull Canvas canvas, float grownPx, float left, float right) {
        if (mTabs.isEmpty()) return;
        int saved = canvas.save();
        canvas.translate(left, 0f);
        drawParts(canvas, grownPx - left - right);
        canvas.restoreToCount(saved);
    }

    /** The bar's parts over its ground: the name or the tabs, and the pill, {@code pillDx} off its place. */
    private void drawParts(@NonNull Canvas canvas, float pillDx) {
        int saved = canvas.save();
        // The pill comes in over the names as the pane narrows: they end before it.
        if (pillDx < 0f) canvas.clipRect(mBar.left, mBar.top, Math.max(mBar.left, mPill.left + pillDx), mBar.bottom);
        if (mLandFit != null) drawLandingTabs(canvas);
        else if (sole()) drawName(canvas);
        canvas.restoreToCount(saved);
        // A group's tabs run on under the pill, in the last one's room for it.
        if (mLandFit == null && !sole()) drawTabs(canvas, pillDx);
        canvas.save();
        canvas.translate(pillDx, 0f);
        drawPill(canvas);
        canvas.restoreToCount(saved);
    }

    private void drawName(@NonNull Canvas canvas) {
        float x = mLead;
        float cy = mBar.centerY();
        Drawable icon = mIcons.isEmpty() ? null : mIcons.get(0);
        float size = ICON_DP * mDensity;
        if (icon != null && mRoom >= size) {
            int s = Math.round(size);
            int l = Math.round(x);
            int t = Math.round(cy - s / 2f);
            icon.setBounds(l, t, l + s, t + s);
            icon.draw(canvas);
            x += size + LABEL_GAP_DP * mDensity;
        }
        if (mName != null) {
            mText.setColor(mInk);
            canvas.drawText(mName, x, cy + mBaselineOffset, mText);
        }
        if (mPinShown) {
            if (mPinMark != null) {
                mPinMark.setBounds(Math.round(mPinBox.left), Math.round(mPinBox.top), Math.round(mPinBox.right),
                    Math.round(mPinBox.bottom));
                mPinMark.draw(canvas);
            }
        }
    }

    /**
     * Whether the tabs share a width the row gains or loses alike, as {@link TabStripLayout#tabs}
     * lays them: all named and all in the row, none carried.
     */
    private boolean tabsShareWidth(@NonNull TabStripLayout.Tabs fit) {
        if (mSliding || mDropSlot >= 0 || mDropText != null || Math.abs(fit.content - mRoom) > 0.5f) return false;
        for (boolean expanded : fit.expanded) if (!expanded) return false;
        return true;
    }

    /** The group's tabs, in a row {@code grown} wider than it is laid out (narrower below 0). */
    private void drawTabs(@NonNull Canvas canvas, float grown) {
        TabStripLayout.Tabs fit = mFit;
        if (fit == null) return;
        float room = Math.max(0f, mRoom + grown);
        float share = grown != 0f && tabsShareWidth(fit) ? grown / mTabs.size() : 0f;
        // The lit tab fills the bar's band and takes the pane's own corner, so at the row's ends
        // its corners are the frame's.
        float top = mBar.top;
        float bottom = mBar.bottom;
        float radius = TitleBar.litRadiusPx(mCornerPx, bottom - top);
        float left = mLead;
        float from = mScroll;
        canvas.save();
        // A sliding tab may stand off the row's line by its stickiness: the clip leaves it room.
        float off = TitleBar.tearPx(mDensity) * TitleBar.STICK;
        canvas.clipRect(left, mBar.top - off, left + room, mBar.bottom + off);
        canvas.translate(left - from, 0f);
        int sliding = mSliding ? mDownIndex : -1;
        for (int i = 0; i < mTabs.size(); i++) {
            if (i == sliding) continue;
            drawTab(canvas, fit, i, 0f, 0f, top, bottom, radius, share);
        }
        if (sliding >= 0 && sliding < mTabs.size()) {
            drawTab(canvas, fit, sliding, mSlideDx, TitleBar.held(mSlideDy, TitleBar.tearPx(mDensity)),
                top, bottom, radius, 0f);
        }
        int slot = mSliding ? slideSlot() : mDropSlot;
        if (slot >= 0) {
            float half = TabStripLayout.GAP_DP * mDensity / 2f;
            float x = slot >= mTabs.size() ? fit.content + half : fit.lefts[slot] - half;
            x = Math.max(from + half, Math.min(from + mRoom - half, x));
            float w = MARKER_DP * mDensity;
            mFill.setColor(mAccent);
            canvas.drawRoundRect(x - w / 2f, top, x + w / 2f, bottom, w / 2f, w / 2f, mFill);
        }
        canvas.restore();
        if (mDropText != null) {
            float after = left + Math.min(fit.content, mRoom) + TabStripLayout.GAP_DP * mDensity;
            float textRoom = left + mRoom - after;
            if (textRoom > 0f) {
                String shown = mText.measureText(mDropText) <= textRoom ? mDropText
                    : TabLabels.end(mDropText, textRoom, mMeasure);
                if (!shown.equals(TabLabels.ELLIPSIS)) {
                    mText.setColor(mAccent);
                    canvas.drawText(shown, after, mBar.centerY() + mBaselineOffset, mText);
                }
            }
        }
    }

    /**
     * Tab {@code i}, moved by ({@code dx}, {@code dy}): its lit ground when shown, its glyph and
     * label. It and each before it stand {@code share} wider than laid out.
     */
    private void drawTab(@NonNull Canvas canvas, @NonNull TabStripLayout.Tabs fit, int i, float dx, float dy,
                         float top, float bottom, float radius, float share) {
        float l = fit.lefts[i] + share * i + dx;
        float r = l + Math.max(0f, fit.widths[i] + share);
        if (r < mScroll || l > mScroll + mRoom + Math.max(0f, share * mTabs.size())) return;
        boolean lit = i == mShownIndex;
        // Narrower than its label was fitted to, a tab cuts it off at its own side.
        int saved = share < 0f ? canvas.save() : -1;
        if (saved >= 0) canvas.clipRect(l, top, r, bottom);
        drawTabAt(canvas, i, l, r, top, bottom, radius, dy, lit, lit || dx != 0f || dy != 0f, mTexts[i],
            mTextWidths[i], i == mTabs.size() - 1 ? mReserve : 0f, mLead - mScroll);
        if (saved >= 0) canvas.restoreToCount(saved);
    }

    /**
     * Tab {@code i}'s look between {@code l} and {@code r}, moved down by {@code dy}: its lit ground
     * when {@code ground}, its glyph and {@code text} ({@code textWidth} wide), centred before
     * {@code reserve} (the last tab's room for the pill) and clear of the camera ({@code rowAt}: the
     * row's 0 across the frame).
     */
    private void drawTabAt(@NonNull Canvas canvas, int i, float l, float r, float top, float bottom, float radius,
                           float dy, boolean lit, boolean ground, @Nullable String text, float textWidth,
                           float reserve, float rowAt) {
        if (ground) {
            mFill.setColor(mCase != null ? mCase.frontTab() : restingGlass(mFocused, mAccent, mInk));
            canvas.drawRoundRect(l, top + dy, r, bottom + dy, radius, radius, mFill);
        }
        Drawable icon = mIcons.get(i);
        float size = ICON_DP * mDensity;
        float gap = LABEL_GAP_DP * mDensity;
        float content = (icon == null ? 0f : size)
            + (text == null ? 0f : textWidth + (icon == null ? 0f : gap));
        // The last tab's content is centred before the pill's room.
        clearSpan(l, r - reserve, rowAt);
        float x = Math.max(mSpan[0], (mSpan[0] + mSpan[1]) / 2f - content / 2f);
        float cy = (top + bottom) / 2f + dy;
        if (icon != null) {
            int s = Math.round(size);
            int il = Math.round(x);
            int it = Math.round(cy - s / 2f);
            icon.setBounds(il, it, il + s, it + s);
            icon.draw(canvas);
            x += size + gap;
        }
        if (text != null) {
            mText.setColor(inkOf(lit, ground));
            canvas.drawText(text, x, cy + mBaselineOffset, mText);
        }
    }

    /** Whether the pill is in use: pressed or carried, its buttons out, or its pane's card open. */
    private boolean pillLit() {
        return mDownOn == ON_PILL || mCardOpen || (mButtons != null && mButtons.isShowing());
    }

    /**
     * The pane pill: at rest a capsule of tinted glass (accent-tinted on the focused pane, ink
     * on the others) with its rim and lit top edge; while in use it rises (its contact shadow) in
     * the solid accent.
     */
    private void drawPill(@NonNull Canvas canvas) {
        TitleBar.Box p = mPill;
        boolean lit = pillLit();
        int fill;
        // On plastic the pill is the set's lamp: on in the pane that has the keyboard.
        boolean lamp = mCase != null && (lit || mFocused);
        if (mCase != null) fill = lamp ? mCase.lit : mCase.unlit;
        else fill = lit ? ColorUtils.setAlphaComponent(mAccent, 0xFF) : restingPill(mHue, mFocused, mAccent, mInk);
        PanePill.draw(canvas, p.left, p.top, p.right, p.bottom, fill, lamp ? mCase.litRim : 0, lit, mPillSpec, mDensity, mFill);
    }

    // ---- a carried tab over this bar ---------------------------------------------------------------

    /** The insertion slot (0..tabs) for frame x: a sole window's bar splits it at its middle. */
    int insertionAt(float frameX) {
        TabStripLayout.Tabs fit = mFit;
        if (fit == null) return frameX < mLaidWidth / 2f ? 0 : 1;
        return TabStripLayout.insertionAt(fit, frameX - mLead + mScroll);
    }

    /** Whether the tabs changed under a landing slot since the last ask; the owner plans the landing again. */
    boolean takeLandingCleared() {
        boolean cleared = mLandingCleared;
        mLandingCleared = false;
        return cleared;
    }

    // ---- the landing frame's slot in this row (spec landing-frame, "A tab row") -------------------

    /** Carried tabs landing in this row: {@link #mLandSpan} of them at this index, -1 for none. */
    private int mLandIndex = -1;
    /** {@link #set} cleared a landing slot because the tabs changed; read once by {@link #takeLandingCleared}. */
    private boolean mLandingCleared;
    private int mLandSpan;
    private int mLandCount;
    private int mLandSelected;
    private long mLandCarried = TilingStack.NO_PANE;
    /** The row as the drop will lay it out: its fit and scroll, and each of this row's tabs' place in it. */
    @Nullable private TabStripLayout.Tabs mLandFit;
    private float mLandScroll;
    private float mLandReserve;
    @NonNull private int[] mLandSlotOf = new int[0];
    @NonNull private String[] mLandTexts = new String[0];
    @NonNull private float[] mLandTextWidths = new float[0];

    /**
     * Makes room for the landing frame's tab shape: {@code span} carried tabs go in at {@code index}
     * of a row of {@code count}, tab {@code selected} shown after, and this row's other tabs part
     * for them. {@code carried}, when it is one of this row's tabs (a reorder), leaves its place.
     * True when what is drawn changed. Laid out here, once per change of landing place.
     */
    boolean setLanding(int index, int span, int count, int selected, long carried) {
        if (index == mLandIndex && span == mLandSpan && count == mLandCount && selected == mLandSelected
            && carried == mLandCarried && mLandFit != null) {
            return false;
        }
        mLandIndex = index;
        mLandSpan = span;
        mLandCount = count;
        mLandSelected = selected;
        mLandCarried = carried;
        ensureLaidOut();
        layOutLanding();
        return true;
    }

    /** The row goes back to its own tabs; true when it was making room. */
    boolean clearLanding() {
        if (mLandIndex < 0 && mLandFit == null) return false;
        mLandIndex = -1;
        mLandFit = null;
        return true;
    }

    /**
     * The row after the drop, as {@link #layOut} would lay it: the same fit for that many tabs with
     * the shown one wide, and the scroll the drop gives it (a tab that joined is scrolled to; a
     * reorder keeps the row's scroll), so the shape and the committed tab are one box.
     */
    private void layOutLanding() {
        mLandFit = null;
        int count = mLandCount;
        int n = mTabs.size();
        if (mLandIndex < 0 || mLaidWidth < 0 || count < 1 || mLandSpan < 1 || mLandIndex + mLandSpan > count
            || mLandSelected < 0 || mLandSelected >= count) {
            return;
        }
        if (mLandSlotOf.length != n) {
            mLandSlotOf = new int[n];
            mLandTexts = new String[n];
            mLandTextWidths = new float[n];
        }
        boolean reorder = false;
        int k = 0;
        for (int i = 0; i < n; i++) {
            if (mTabs.get(i).paneId == mLandCarried) {
                mLandSlotOf[i] = -1;
                reorder = true;
                continue;
            }
            int j = k < mLandIndex ? k : k + mLandSpan;
            mLandSlotOf[i] = j < count ? j : -1;
            k++;
        }
        // A group's tabs run the row's whole width, as layOut lays a group out.
        float room = mRowEnd - mRowStart;
        float reserve = TitleBar.pillReservePx(mRowEnd, mPillTouch, mDensity);
        TabStripLayout.Tabs fit = TabStripLayout.tabs(room, count, mLandSelected, mDensity, mFontScale, reserve);
        mLandScroll = reorder && mFit != null ? TabStripLayout.clampScroll(fit, room, mScroll)
            : scrollFor(fit, mLandSelected, count, room, mRowStart, 0f);
        mLandReserve = reserve;
        fitLabels(fit, count, mLandSlotOf, reserve, mRowStart, mLandTexts, mLandTextWidths);
        mLandFit = fit;
    }

    /** The row parted for the landing tabs: this row's tabs at their places after the drop, the landing slot left open. */
    private void drawLandingTabs(@NonNull Canvas canvas) {
        TabStripLayout.Tabs fit = mLandFit;
        if (fit == null) return;
        float top = mBar.top;
        float bottom = mBar.bottom;
        float radius = TitleBar.litRadiusPx(mCornerPx, bottom - top);
        float room = mRowEnd - mRowStart;
        float from = mLandScroll;
        canvas.save();
        canvas.clipRect(mRowStart, top, mRowEnd, bottom);
        canvas.translate(mRowStart - from, 0f);
        for (int i = 0; i < mTabs.size() && i < mLandSlotOf.length; i++) {
            int j = mLandSlotOf[i];
            if (j < 0) continue;
            float l = fit.lefts[j];
            float r = l + fit.widths[j];
            if (r < from || l > from + room) continue;
            boolean lit = j == mLandSelected;
            drawTabAt(canvas, i, l, r, top, bottom, radius, 0f, lit, lit, mLandTexts[i], mLandTextWidths[i],
                j == mLandCount - 1 ? mLandReserve : 0f, mRowStart - from);
        }
        canvas.restore();
    }

    /**
     * The landing frame's tab shape (spec landing-frame): the slot this row opened for the carried
     * tabs ({@link #setLanding}), where the drop lays them out and scrolls the row, cut to the row,
     * into {@code out} in frame coordinates. False when the row makes no room or it is scrolled away.
     */
    boolean tabShape(@NonNull android.graphics.RectF out) {
        TabStripLayout.Tabs fit = mLandFit;
        if (fit == null) return false;
        int last = mLandIndex + mLandSpan - 1;
        float l = Math.max(mRowStart, mRowStart + fit.lefts[mLandIndex] - mLandScroll);
        float r = Math.min(mRowEnd, mRowStart + fit.lefts[last] + fit.widths[last] - mLandScroll);
        if (r <= l) return false;
        out.set(l, mBar.top, r, mBar.bottom);
        return true;
    }

    /** Tab {@code i}'s box as drawn now, frame coordinates, not cut to the row; for tests. */
    void drawnTabBox(int i, @NonNull android.graphics.RectF out) {
        TabStripLayout.Tabs fit = mLandFit;
        if (fit != null) {
            int j = i < mLandSlotOf.length ? mLandSlotOf[i] : -1;
            if (j < 0) {
                out.setEmpty();
                return;
            }
            float l = mRowStart + fit.lefts[j] - mLandScroll;
            out.set(l, mBar.top, l + fit.widths[j], mBar.bottom);
            return;
        }
        ensureLaidOut();
        fit = mFit;
        if (fit == null || i < 0 || i >= mTabs.size()) {
            out.setEmpty();
            return;
        }
        out.set(mLead + fit.lefts[i] - mScroll, mBar.top, mLead + fit.lefts[i] + fit.widths[i] - mScroll, mBar.bottom);
    }

    /** Shows the insertion marker before {@code slot} and {@code text} (-1 and null clear them); true when it changed. */
    boolean setDropHint(int slot, @Nullable String text) {
        if (slot == mDropSlot && Objects.equals(text, mDropText)) return false;
        mDropSlot = slot;
        mDropText = text;
        return true;
    }

    // ---- touch ---------------------------------------------------------------------------------------

    /** Whether a touch going down at frame ({@code x}, {@code y}) is the bar's. */
    boolean takesTouch(float x, float y) {
        if (mTabs.isEmpty()) return false;
        return mBar.contains(x, y);
    }

    /**
     * Writes the rectangle {@link #takesTouch} answers for, in frame coordinates, into {@code out}
     * from {@code at} (left, top, right, bottom); returns how many (0 or 1).
     */
    int touchRects(float width, @NonNull float[] out, int at) {
        if (mTabs.isEmpty()) return 0;
        out[at] = 0f;
        out[at + 1] = mBar.top;
        out[at + 2] = width;
        out[at + 3] = mBar.bottom;
        return 1;
    }

    /** What frame x lies on in the bar: a tab, the pill, or the grip (a name or the free bar). */
    private int partAt(float x, @NonNull int[] index) {
        index[0] = -1;
        if (x >= mPillTouch.left) return ON_PILL;
        TabStripLayout.Tabs fit = mFit;
        // Only the interval the tabs are drawn in: scrolled, one runs under the lead-in blank.
        if (fit != null && x >= mLead && x < mLead + mRoom) {
            int i = TabStripLayout.tabAt(fit, x - mLead, mScroll);
            if (i >= 0) {
                index[0] = i;
                return ON_TAB;
            }
        }
        return ON_GRIP;
    }

    @NonNull private final int[] mCursorHit = new int[1];

    /** What frame x lies on for the Workspace cursor ({@link TabStripLayout#ON_TAB} or {@link TabStripLayout#ON_GRIP}). */
    int partAt(float frameX) {
        int on = partAt(frameX, mCursorHit);
        return on == ON_PILL ? ON_GRIP : on;
    }

    /** The pane a cursor hold at frame x lifts: the tab's, or on the pill or the grip the shown one. */
    long holdTargetAt(float frameX) {
        int on = partAt(frameX, mCursorHit);
        int i = mCursorHit[0];
        if (on == ON_TAB && i >= 0 && i < mTabs.size()) return mTabs.get(i).paneId;
        if (on == ON_GRIP || on == ON_PILL) return mShown;
        return TilingStack.NO_PANE;
    }

    /**
     * A long press: the pill's controls open under the finger; a name (a tab's or a sole pane's) is
     * renamed once the finger lets go. A finger that moves on instead still picks up, so no press is
     * too long to carry a pane from.
     */
    private void onHold() {
        if (mHeld || mMoved) return;
        mLongPressed = true;
        if (mDownOn == ON_PILL) {
            showButtons();
            return;
        }
        com.termux.app.haptics.Haptics.tick(mHost, android.view.HapticFeedbackConstants.LONG_PRESS);
    }

    /** The finger let go of a long press where it landed. */
    private void endHold(int on, int index) {
        long pane = TilingStack.NO_PANE;
        if (on == ON_TAB && index >= 0 && index < mTabs.size()) pane = mTabs.get(index).paneId;
        else if (on == ON_GRIP && sole()) pane = mShown;
        if (pane != TilingStack.NO_PANE) press(pane, Button.RENAME, mPill);
    }

    /** The finger moving the screen from this bar. */
    @NonNull private final com.termux.app.tiling.ScreenDragFinger mScreenFinger;
    /** When the finger landed, by its own event: injected moves each carry a down time of their own. */
    private long mPressedAt;
    /** When the finger left the spot it pressed, by its events; 0 while it rests there. */
    private long mRestEndedAt;
    /** The finger has rested long enough to pick up, and felt it. */
    @NonNull private final Runnable mLiftReady = this::onLiftReady;

    private void onLiftReady() {
        if (mMoved || mHeld || mRestEndedAt != 0L) return;
        com.termux.app.haptics.Haptics.tick(mHost, android.view.HapticFeedbackConstants.CLOCK_TICK);
    }

    /** A drag that began on this bar swipes the screen rather than picking up; {@code null} to pick up. */
    @Nullable
    private com.termux.app.tiling.ScreenDrag swiped(@NonNull MotionEvent ev) {
        boolean mouse = ev.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE;
        // A thumb that rolled as it landed has not rested, but the long press it went on to has.
        return mLongPressed || TitleBarIntent.lifts(mRestEndedAt - mPressedAt, mouse) ? null : mListener.screenDrag();
    }

    /** A touch that went down where {@link #takesTouch} said, in the frame's coordinates; this takes the whole touch. */
    boolean onTouch(@NonNull MotionEvent ev) {
        if (mScreenFinger.dragging()) {
            mScreenFinger.onTouch(ev);
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                mDownOn = ON_NOTHING;
                mHost.invalidate();
            }
            return true;
        }
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) mScreenFinger.down(ev);
        else mScreenFinger.track(ev);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mDownX = ev.getX();
                mDownY = ev.getY();
                mSliding = false;
                mSlideDx = 0f;
                mSlideDy = 0f;
                mHeld = false;
                mMoved = false;
                mLongPressed = false;
                mPressedAt = ev.getEventTime();
                mRestEndedAt = 0L;
                mHost.removeCallbacks(mHold);
                mHost.removeCallbacks(mLiftReady);
                mDownOn = partAt(mDownX, mCursorHit);
                mDownIndex = mCursorHit[0];
                mDownPane = mDownOn == ON_TAB && mDownIndex >= 0 && mDownIndex < mTabs.size()
                    ? mTabs.get(mDownIndex).paneId : TilingStack.NO_PANE;
                mDownScroll = mScroll;
                mFingerX = mDownX;
                if (mDownOn == ON_TAB || mDownOn == ON_PILL || mDownOn == ON_GRIP && sole()) mHost.postDelayed(mHold, mHoldMs);
                if (mListener.screenDrag() != null) mHost.postDelayed(mLiftReady, TitleBarIntent.LIFT_MS);
                // A press lights the pill.
                if (mDownOn == ON_PILL) mHost.invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mHeld) return true;
                float dx = ev.getX() - mDownX;
                float dy = ev.getY() - mDownY;
                if (mRestEndedAt == 0L && !TitleBarIntent.rests(dx, dy, mSlop)) mRestEndedAt = ev.getEventTime();
                if (!mMoved && Math.abs(dx) <= mSlop && Math.abs(dy) <= mSlop) return true;
                if (!mMoved) {
                    com.termux.app.tiling.ScreenDrag screen = swiped(ev);
                    if (screen != null) {
                        mHost.removeCallbacks(mHold);
                        if (!com.termux.app.tiling.ScreenDragPolicy.wayClear(dx, dy, mSlop)) return true;
                        mMoved = true;
                        // The finger is the screen's to its lift, or nobody's where the screen stays.
                        mHeld = true;
                        if (mScreenFinger.claim(screen, Math.abs(dx) >= Math.abs(dy), ev) && mHost.getParent() != null) {
                            mHost.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        mHost.invalidate();
                        return true;
                    }
                    mMoved = true;
                    mHost.removeCallbacks(mHold);
                    // The controls a long press opened go as the pane comes up.
                    if (mLongPressed && mButtons != null) mButtons.dismiss();
                    if (mDownOn != ON_TAB) {
                        // The pill, a sole pane's name or a group's free bar: the pane comes up at once.
                        mHeld = true;
                        mListener.onGripHeld(mShown, ev.getRawX(), ev.getRawY());
                        mHost.invalidate();
                        return true;
                    }
                    mSliding = true;
                    if (mHost.getParent() != null) mHost.getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (mSliding && mDownIndex >= 0 && mDownIndex < mTabs.size()) {
                    if (TitleBar.tears(dy, TitleBar.tearPx(mDensity))) {
                        // Pulled off its row: the tab tears away into a carry.
                        long pane = mTabs.get(mDownIndex).paneId;
                        mSliding = false;
                        mHeld = true;
                        // The slide took the stream from the ancestors; the carry's moves and drop live in the
                        // desktop, so it gets the stream back, as the pill's drag leaves it.
                        if (mHost.getParent() != null) mHost.getParent().requestDisallowInterceptTouchEvent(false);
                        mListener.onTabHeld(pane, ev.getRawX(), ev.getRawY());
                    } else {
                        mFingerX = ev.getX();
                        mSlideDx = dx + (mScroll - mDownScroll);
                        mSlideDy = dy;
                        edgeScrollStep();
                    }
                    mHost.invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                mHost.removeCallbacks(mHold);
                mHost.removeCallbacks(mLiftReady);
                boolean up = ev.getActionMasked() == MotionEvent.ACTION_UP;
                int on = mDownOn;
                int index = mDownIndex;
                boolean sliding = mSliding;
                int slot = sliding ? slideSlot() : -1;
                mDownOn = ON_NOTHING;
                mSliding = false;
                mSlideDx = 0f;
                mSlideDy = 0f;
                mHost.invalidate();
                if (mHeld) return true;
                if (sliding) {
                    if (up) slideTo(index, slot);
                    return true;
                }
                if (!up || mMoved) return true;
                if (mLongPressed) {
                    endHold(on, index);
                    return true;
                }
                if (on == ON_PILL) {
                    showButtons();
                } else if (on == ON_TAB && index >= 0 && index < mTabs.size()) {
                    if (index == mShownIndex) showTabControls(index);
                    else mListener.onTabPressed(mTabs.get(index).paneId);
                }
                return true;
            }
            default:
                return true;
        }
    }

    /** A finger sliding a tab into an end zone of an overflowing row scrolls it, a step per move (deeper is faster); the tab stays under the finger. */
    void edgeScrollStep() {
        TabStripLayout.Tabs fit = mFit;
        if (!mSliding || fit == null) return;
        float step = TitleBar.edgeScrollStepPx(mFingerX, mLead, mLead + mRoom, mDensity);
        float next = TabStripLayout.clampScroll(fit, mRoom, mScroll + step);
        if (step == 0f || next == mScroll) return;
        mScroll = next;
        mSlideDx = (mFingerX - mDownX) + (mScroll - mDownScroll);
        mHost.invalidate();
    }

    /** The row's scroll, px, for tests. */
    float scrollPx() {
        return mScroll;
    }

    /** The insertion slot the sliding tab's middle stands over now. */
    private int slideSlot() {
        TabStripLayout.Tabs fit = mFit;
        if (fit == null || mDownIndex < 0 || mDownIndex >= mTabs.size()) return -1;
        float middle = fit.lefts[mDownIndex] + fit.widths[mDownIndex] / 2f + mSlideDx;
        return TabStripLayout.insertionAt(fit, middle);
    }

    /** A slid tab let go at {@code slot}: it goes beside the tab there. */
    private void slideTo(int from, int slot) {
        int[] beside = TitleBar.reorder(from, slot, mTabs.size());
        if (beside == null) return;
        mListener.onTabSlid(mTabs.get(from).paneId, mTabs.get(beside[0]).paneId, beside[1] == 1);
    }

    /** A tap on the pill (a press of a Float's): its buttons float off the bar. */
    void showButtons() {
        ensureLaidOut();
        if (mTabs.isEmpty()) return;
        final long shown = mShown;
        Button[] actions = actions();
        TitleBar.Box box = placed(TitleBar.buttons(mLaidWidth, mBar, mPill, mDensity, mAtBottom,
            actions.length));
        buttons().show(box, mPill, actions, mMaximised, Boolean.TRUE.equals(swipesToProgram()), button -> {
            mHost.invalidate();
            press(shown, button, mPill);
        }, null);
        mHost.invalidate();
    }

    /** A tap on the shown tab: Move, Rename and Close float under it. */
    private void showTabControls(int index) {
        TabStripLayout.Tabs fit = mFit;
        if (fit == null) return;
        final long pane = mTabs.get(index).paneId;
        float l = mLead + fit.lefts[index] - mScroll;
        TitleBar.Box box = placed(TitleBar.tabControls(l, l + fit.widths[index], mLaidWidth, mBar, mDensity,
            mAtBottom, TAB_BUTTONS.length));
        final TitleBar.Box anchor = new TitleBar.Box(l, mBar.top, l + fit.widths[index], mBar.bottom);
        buttons().show(box, anchor, TAB_BUTTONS, mMaximised, false,
            button -> press(pane, button == Button.CLOSE_TAB ? Button.CLOSE : button, anchor),
            new PaneButtons.Drag() {
                @Override
                public void begin(float rawX, float rawY) {
                    mListener.onTabHeld(pane, rawX, rawY);
                }

                @Override
                public void touch(@NonNull MotionEvent ev) {
                    mListener.onCarryTouch(ev);
                }
            });
    }

    /** A Float's press on its bar at frame x was a tap: the pill shows its buttons. True when it was the pill's. */
    boolean tapAt(float frameX) {
        if (partAt(frameX, mCursorHit) != ON_PILL) return false;
        showButtons();
        return true;
    }

    /** Whether frame x on the bar is the pill's. */
    boolean onPill(float frameX) {
        return partAt(frameX, mCursorHit) == ON_PILL;
    }

    /** A Float's long press on its bar at frame x: on its name, Rename. True when it acted. */
    boolean holdAt(float frameX) {
        if (partAt(frameX, mCursorHit) == ON_PILL || mTabs.isEmpty()) return false;
        press(mShown, Button.RENAME, mPill);
        return true;
    }

    /** The floating buttons go at once (the bar moved or left). */
    void dismissButtons() {
        if (mButtons != null) mButtons.dismiss();
    }

    /** Whether the pill's buttons or a tab's Close pill float off the bar now. */
    boolean buttonsShowing() {
        return mButtons != null && mButtons.isShowing();
    }

    @NonNull
    private PaneButtons buttons() {
        if (mButtons == null) mButtons = new PaneButtons(mHost);
        return mButtons;
    }

    /** Presses {@code button} on {@code pane}, anchored at {@code box} of the frame. */
    private void press(long pane, @NonNull Button button, @NonNull TitleBar.Box box) {
        Rect anchor = new Rect(Math.round(box.left), Math.round(box.top), Math.round(box.right),
            Math.round(box.bottom));
        mHost.getLocationOnScreen(mOnScreen);
        anchor.offset(mOnScreen[0], mOnScreen[1]);
        mListener.onButton(pane, button, anchor);
    }

    /** A screen reader pressed control {@code k}, which is {@code button}, of the shown pane. */
    void press(@NonNull Button button, int k) {
        ensureLaidOut();
        press(mShown, button, mPill);
    }

    /** The bar leaves its frame: no hold, slide or floating button outlives it. */
    void release() {
        mHost.removeCallbacks(mHold);
        mHost.removeCallbacks(mLiftReady);
        mScreenFinger.release();
        if (mButtons != null) mButtons.dismiss();
        mCardOpen = false;
        mSliding = false;
        mSlideDx = 0f;
        mSlideDy = 0f;
        mDownOn = ON_NOTHING;
        mDropSlot = -1;
        mDropText = null;
    }

    // ---- what a screen reader reads (the frame's header accessibility) ---------------------------

    int tabCount() {
        return mTabs.size();
    }

    /** Whether pane {@code paneId} is one of this bar's tabs. */
    boolean holds(long paneId) {
        for (Tab tab : mTabs) if (tab.paneId == paneId) return true;
        return false;
    }

    int shownIndex() {
        return mShownIndex;
    }

    @NonNull
    Tab tab(int i) {
        return mTabs.get(i);
    }

    boolean maximised() {
        return mMaximised;
    }

    long shownId() {
        return mShown;
    }

    @NonNull
    Listener listener() {
        return mListener;
    }

    /** The controls a screen reader finds on the pill: its buttons ({@link #actions}). */
    int controlCount() {
        return actions().length;
    }

    @NonNull
    Button control(int k) {
        Button[] actions = actions();
        return actions[Math.max(0, Math.min(actions.length - 1, k))];
    }

    /** Tab {@code i}'s target in the frame: a sole pane's name, or its tab clipped to the bar. */
    void tabBounds(int i, @NonNull Rect out) {
        ensureLaidOut();
        out.setEmpty();
        if (i < 0 || i >= mTabs.size()) return;
        TabStripLayout.Tabs fit = mFit;
        if (fit == null) {
            out.set(Math.round(mLead), Math.round(mBar.top), Math.round(mPillTouch.left), Math.round(mBar.bottom));
            return;
        }
        float l = Math.max(mLead, mLead + fit.lefts[i] - mScroll);
        // Never through the pill: its reach is the pill's own, whatever tab is drawn behind it.
        float r = Math.min(Math.min(mLead + mRoom, mPillTouch.left), mLead + fit.lefts[i] + fit.widths[i] - mScroll);
        if (r <= l) return;
        out.set(Math.round(l), Math.round(mBar.top), Math.round(r), Math.round(mBar.bottom));
    }

    /** Control {@code k}'s slot in the frame, for a screen reader: a quarter of the pill's reach. */
    void controlBounds(int k, @NonNull Rect out) {
        ensureLaidOut();
        TitleBar.Box box = mPillTouch;
        float slot = box.width() / actions().length;
        float left = box.left + k * slot;
        out.set(Math.round(left), Math.round(box.top), Math.round(left + slot), Math.round(box.bottom));
    }

    /** Shows tab {@code i} whole in the bar (a screen reader's focus moved to it); true when it scrolled. */
    boolean scrollToTab(int i) {
        ensureLaidOut();
        TabStripLayout.Tabs fit = mFit;
        if (fit == null || i < 0 || i >= mTabs.size()) return false;
        float s = scrollFor(fit, i, mTabs.size(), mRoom, mLead, mScroll);
        if (s == mScroll) return false;
        mScroll = s;
        mHost.invalidate();
        return true;
    }

    @Nullable
    private Drawable iconOf(@NonNull Tab tab) {
        if (tab.icon != null) return new BitmapDrawable(mHost.getResources(), tab.icon);
        Drawable d = ContextCompat.getDrawable(mHost.getContext(), kindIcon(tab.kind));
        return d == null ? null : d.mutate();
    }

    @DrawableRes
    static int kindIcon(@NonNull PaneKind kind) {
        switch (kind) {
            case LINUX_APP: return R.drawable.ic_distro_linux;
            case DISPLAY: return R.drawable.ic_ms_desktop_windows;
            case ASSISTANT: return R.drawable.ic_ms_auto_awesome;
            case SHELL:
            default: return R.drawable.ic_ms_terminal;
        }
    }
}
