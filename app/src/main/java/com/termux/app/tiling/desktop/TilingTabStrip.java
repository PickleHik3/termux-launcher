package com.termux.app.tiling.desktop;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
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
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What a tiled window wears on its top border (spec "The tiling wall", ADR 0048 §5): a single
 * window its window pill ({@link WindowPill}), a tab group its tab bar ({@link TabStripLayout}).
 * Neither takes a row from the window: both are drawn by the frame over its own top edge.
 *
 * <p>A tap on the pill opens the window's card (#496) under it, and the pill wears the accent while
 * the card is open. Dragging the pill picks the window up. On a tab bar a tap on another tab shows
 * it, a tap on the shown tab opens the card, a sideways swipe scrolls an overflowing bar or steps one tab
 * ({@link TabSwipe}), a hold or a drag down on a tab lifts that tab, and a drag on the bar's free
 * space lifts the whole group. Nothing draws per frame: the frame draws it with itself.
 */
final class TilingTabStrip {

    /** A window control a screen reader finds on the pill; MORE opens the window's card. */
    enum Button { MINIMISE, MAXIMISE, CLOSE, MORE }

    /** What a tap, a swipe, a drag or a hold on the pill or the bar asks for. */
    interface Listener {
        /** A tap on a tab, or a swipe that landed on it: its window shows. */
        void onTabPressed(long windowId);

        /** A hold or a drag on a tab: that window alone is lifted, the finger at ({@code rawX}, {@code rawY}) on screen. */
        void onTabHeld(long windowId, float rawX, float rawY);

        /** A drag on the pill or the bar's free space: the whole window ({@code shownId}'s group, every tab) is lifted. */
        void onGripHeld(long shownId, float rawX, float rawY);

        /** A control of {@code shownId}'s pill was let go on; {@code anchor} is the control on screen. */
        void onButton(long shownId, @NonNull Button button, @NonNull Rect anchor);

        /** A screen reader asked to move {@code windowId} one tab {@code step} (-1 left, 1 right) in its group. */
        void onTabMove(long windowId, int step);

        /** A screen reader asked to take {@code windowId} out of its group into a window of its own. */
        void onTabDetach(long windowId);

        /** The moves a screen reader offers for {@code windowId} ({@link TilingDesktop#windowMoves}). */
        @NonNull
        default List<WindowMove> windowMoves(long windowId) {
            return java.util.Collections.emptyList();
        }

        /** A screen reader ran {@code move} on {@code windowId}; true when it acted. */
        default boolean onWindowMove(long windowId, @NonNull WindowMove move) {
            return false;
        }
    }

    /** One tab: its window, kind, label, full path (a terminal's folder; null otherwise) and own icon. */
    static final class Tab {
        final long windowId;
        @NonNull final WindowKind kind;
        /** What the tab says: a program's title, a folder ({@code ~/src}) or an app's name. */
        @NonNull final String name;
        /** The full folder, for a screen reader; null when unknown or not a terminal. */
        @Nullable final String path;
        @Nullable final Bitmap icon;

        Tab(long windowId, @NonNull WindowKind kind, @NonNull String name, @Nullable String path,
            @Nullable Bitmap icon) {
            this.windowId = windowId;
            this.kind = kind;
            this.name = name;
            this.path = path;
            this.icon = icon;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Tab)) return false;
            Tab other = (Tab) o;
            return windowId == other.windowId && kind == other.kind && name.equals(other.name)
                && Objects.equals(path, other.path) && icon == other.icon;
        }

        @Override
        public int hashCode() {
            return Objects.hash(windowId, kind, name, path, System.identityHashCode(icon));
        }
    }

    /** A tab's glyph, in dp. */
    static final float ICON_DP = 14f;
    /** The room between a glyph and its label, in dp. */
    static final float LABEL_GAP_DP = 5f;
    /** The room a label keeps from its capsule's sides, in dp. */
    static final float LABEL_PAD_DP = 8f;
    /** The insertion marker's width, in dp. */
    static final float MARKER_DP = 2f;
    /** The keyboard fold row's capsule ground (KeyboardFoldRow); the tab capsules follow the look instead. */
    static final int CAPSULE_SURFACE_ALPHA = 0xD9;
    /** The shown tab's accent tint over that ground: with its label's contrast, all that marks it. */
    static final int SELECTED_ALPHA = 0x66;
    /** Every capsule's 1dp edge, an alpha of the ink. */
    static final int EDGE_ALPHA = 0x40;
    /** The edge's share of the old 0xD9 ground: it thins with the ground below that and stops at {@link #EDGE_ALPHA}. */
    private static final float EDGE_OF_GROUND = EDGE_ALPHA / (float) CAPSULE_SURFACE_ALPHA;
    static final float EDGE_DP = 1f;

    /** The edge's alpha over a ground of {@code groundAlpha}: scaled from 0x40 at 0xD9, never above 0x40. */
    static int edgeAlpha(int groundAlpha) {
        return Math.min(EDGE_ALPHA, Math.round(groundAlpha * EDGE_OF_GROUND));
    }
    /** Another tab's label, as an alpha of the ink. */
    static final int QUIET_INK_ALPHA = 0xB3;
    /** The resting pill on a window without focus, an alpha of the ink. */
    static final int DIM_PILL_ALPHA = 0x66;
    /** The settle of a swiped bar back to rest, in ms. */
    static final long SWIPE_SETTLE_MS = 180L;

    private static final int ON_NOTHING = TabStripLayout.ON_NOTHING;
    private static final int ON_TAB = TabStripLayout.ON_TAB;
    private static final int ON_GRIP = TabStripLayout.ON_GRIP;

    @NonNull private final View mHost;
    @NonNull private final Listener mListener;
    private final float mDensity;
    private final float mFontScale;
    private final int mInk;
    private final int mAccent;
    private final int mSurface;
    @NonNull private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    /** The focused window's name in its pill, in the ink that reads on the accent. */
    @NonNull private final TextPaint mNamePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final TabLabels.Measure mNameMeasure;
    private final float mNameBaselineOffset;
    private final float mNameTextHeight;
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mCell = new RectF();
    @NonNull private final TabLabels.Measure mMeasure;
    @NonNull private final int[] mOnScreen = new int[2];
    private final float mBaselineOffset;

    @NonNull private final List<Tab> mTabs = new ArrayList<>();
    @NonNull private final List<Drawable> mIcons = new ArrayList<>();
    private long mShown = Long.MIN_VALUE;
    private int mShownIndex;
    private boolean mMaximised;
    /** Whether the frame wearing this has focus: the resting pill takes the focus colour. */
    private boolean mFocused;

    // Laid out for one width; again when it, the tabs or the shown one change.
    private int mLaidWidth = -1;
    @Nullable private TabStripLayout.Tabs mFit;
    /** The focused single window's name as its pill shows it (null: the plain pill), and its width. */
    @Nullable private String mName;
    private float mNameWidth;
    /** Each tab's label (null for an icon alone) and that label's width. */
    @NonNull private String[] mTexts = new String[0];
    @NonNull private float[] mTextWidths = new float[0];
    /** The tabs' scroll in their room, px; kept so the shown tab stays whole. */
    private float mScroll;
    private boolean mScrollToShown = true;

    /** Whether this window's card is open: the pill wears the accent. */
    private boolean mCardOpen;

    // A carried tab over this bar: where it would go, and what letting go does.
    private int mDropSlot = -1;
    @Nullable private String mDropText;

    // The touch.
    private final int mSlop;
    private final int mHoldMs;
    private float mDownX;
    private float mDownY;
    private float mDownRawX;
    private float mDownRawY;
    private float mDownScroll;
    private int mDownOn = ON_NOTHING;
    private int mDownIndex = -1;
    private boolean mSwiping;
    private boolean mScrolling;
    private boolean mHeld;
    private boolean mMoved;
    private float mSwipeDx;
    /** The window corner, px, and the capsules' ground alpha, from the window look ({@link #setLook}). */
    private float mWindowCornerPx;
    private int mGroundAlpha = HeaderCapsule.groundAlpha(100);
    @Nullable private android.view.VelocityTracker mVelocity;
    @Nullable private android.animation.ValueAnimator mSwipeSettle;
    private final Runnable mHold = this::onHold;

    TilingTabStrip(@NonNull View host, @NonNull Listener listener, int ink, int accent, int surface) {
        mHost = host;
        mListener = listener;
        Context context = host.getContext();
        mDensity = context.getResources().getDisplayMetrics().density;
        float scaled = context.getResources().getDisplayMetrics().scaledDensity;
        mFontScale = mDensity > 0f ? scaled / mDensity : 1f;
        mInk = ink;
        mAccent = accent;
        mSurface = surface;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mHoldMs = ViewConfiguration.getLongPressTimeout();
        mText.setTypeface(Typeface.MONOSPACE);
        mText.setTextSize(TabStripLayout.TEXT_SP * TabStripLayout.textScale(mFontScale) * mDensity);
        mMeasure = mText::measureText;
        Paint.FontMetrics fm = mText.getFontMetrics();
        mBaselineOffset = -(fm.ascent + fm.descent) / 2f;
        mNamePaint.setTextSize(WindowPill.NAME_TEXT_SP * TabStripLayout.textScale(mFontScale) * mDensity);
        mNamePaint.setColor(inkOnAccent(accent));
        mNameMeasure = mNamePaint::measureText;
        Paint.FontMetrics nm = mNamePaint.getFontMetrics();
        mNameBaselineOffset = -(nm.ascent + nm.descent) / 2f;
        mNameTextHeight = nm.descent - nm.ascent;
    }

    /** White or black, whichever reads better on {@code accent}: the name's ink on the focused pill. */
    static int inkOnAccent(int accent) {
        int opaque = ColorUtils.setAlphaComponent(accent, 0xFF);
        return ColorUtils.calculateContrast(android.graphics.Color.WHITE, opaque)
            >= ColorUtils.calculateContrast(android.graphics.Color.BLACK, opaque)
            ? android.graphics.Color.WHITE : android.graphics.Color.BLACK;
    }

    /** Whether this is a single window's pill (true) or a tab group's bar. */
    private boolean pill() {
        return mTabs.size() <= 1;
    }

    /** The band along the frame's top this may draw and take touches in, px. */
    float heightPx() {
        return pill() ? WindowPill.TOUCH_HEIGHT_DP * mDensity / 2f : TabStripLayout.heightPx(mDensity, mFontScale);
    }

    /**
     * Shows {@code tabs} with {@code shown}'s marked; {@code maximised} wears Maximize as Restore.
     * True when anything drawn changed.
     */
    boolean set(@NonNull List<Tab> tabs, long shown, boolean maximised) {
        boolean tabsChanged = !tabs.equals(mTabs);
        if (!tabsChanged && shown == mShown && maximised == mMaximised) return false;
        mMaximised = maximised;
        if (tabsChanged) {
            mTabs.clear();
            mTabs.addAll(tabs);
            mIcons.clear();
            for (Tab tab : tabs) mIcons.add(iconOf(tab));
        }
        if (shown != mShown) mScrollToShown = true;
        mShown = shown;
        mShownIndex = 0;
        for (int i = 0; i < mTabs.size(); i++) if (mTabs.get(i).windowId == shown) mShownIndex = i;
        for (int i = 0; i < mTabs.size(); i++) {
            Drawable icon = mIcons.get(i);
            if (icon != null && mTabs.get(i).icon == null) icon.setTint(inkOf(i == mShownIndex));
        }
        mLaidWidth = -1;
        return true;
    }

    /** The frame gained or lost focus: the resting pill's colour follows. True when it changed. */
    boolean setFocused(boolean focused) {
        if (focused == mFocused) return false;
        mFocused = focused;
        // The focused window's pill holds its name: lay it out again.
        mLaidWidth = -1;
        return true;
    }

    /** The window's card opened or closed: the pill wears the accent while it is open. True when it changed. */
    boolean setCardOpen(boolean open) {
        if (open == mCardOpen) return false;
        mCardOpen = open;
        return true;
    }

    /** Whether the pill wears the accent for an open card. */
    boolean cardOpen() {
        return mCardOpen;
    }

    private int inkOf(boolean lit) {
        return lit ? mInk : ColorUtils.setAlphaComponent(mInk, QUIET_INK_ALPHA);
    }

    private void layOut(int width) {
        mLaidWidth = width;
        int n = mTabs.size();
        if (n <= 1) {
            mFit = null;
            layOutName(width);
            return;
        }
        mName = null;
        mNameWidth = 0f;
        float room = TabStripLayout.tabsRoomPx(width, mDensity);
        TabStripLayout.Tabs fit = TabStripLayout.tabs(room, n, mShownIndex, mDensity, mFontScale);
        mFit = fit;
        if (mTexts.length != n) {
            mTexts = new String[n];
            mTextWidths = new float[n];
        }
        List<String> names = new ArrayList<>(n);
        for (Tab tab : mTabs) names.add(tab.name);
        int[] keeps = TabLabels.keeps(names);
        float icon = ICON_DP * mDensity;
        float gap = LABEL_GAP_DP * mDensity;
        for (int i = 0; i < n; i++) {
            String text = null;
            if (fit.expanded[i]) {
                float labelRoom = fit.widths[i] - 2f * LABEL_PAD_DP * mDensity - icon - gap;
                text = labelRoom <= 0f ? null : TabLabels.fit(mTabs.get(i).name, keeps[i], labelRoom, mMeasure);
                if (text != null && text.isEmpty()) text = null;
            }
            mTexts[i] = text;
            mTextWidths[i] = text == null ? 0f : mText.measureText(text);
        }
        mScroll = mScrollToShown ? TabStripLayout.scrollToShow(fit, mShownIndex, room, mScroll)
            : TabStripLayout.clampScroll(fit, room, mScroll);
        mScrollToShown = false;
    }

    /**
     * The focused window's name in its pill (grill 12-02, the focus cue): plain, cut with an
     * ellipsis where the frame is narrow; none on a window without focus or too narrow for a letter.
     */
    private void layOutName(int width) {
        mName = null;
        mNameWidth = 0f;
        if (!mFocused || mTabs.size() != 1) return;
        String name = mTabs.get(0).name.trim();
        float room = WindowPill.nameRoomPx(width, mDensity);
        if (name.isEmpty() || room <= 0f) return;
        String shown = mNamePaint.measureText(name) <= room ? name : TabLabels.end(name, room, mNameMeasure);
        if (shown.isEmpty() || shown.equals(TabLabels.ELLIPSIS)) return;
        mName = shown;
        mNameWidth = mNamePaint.measureText(shown);
    }

    /** What the pill shows by name now, for tests; null for the plain pill. */
    @Nullable
    String pillName() {
        ensureLaidOut();
        return mName;
    }

    /** The resting pill's touch rectangle: at least as wide as the name pill drawn there. */
    @NonNull
    private WindowPill.Box restingTouch(float width) {
        float drawn = mName == null ? 0f : WindowPill.named(width, mNameWidth, mNameTextHeight, mDensity).width();
        return WindowPill.resting(width, mDensity, drawn);
    }

    private void ensureLaidOut() {
        int width = mHost.getWidth();
        if (width != mLaidWidth) layOut(width);
    }

    private float barTop() {
        return TabStripLayout.BAR_TOP_DP * mDensity;
    }

    /** The capsule row's left: the room the bar keeps from the window's side. */
    private float rowLeft() {
        return TabStripLayout.SIDE_DP * mDensity;
    }

    /** The tabs' left: inside the row, past its padding. */
    private float roomLeft() {
        return rowLeft() + TabStripLayout.ROW_PAD_DP * mDensity;
    }

    /**
     * Where a screen reader finds the pill's controls: a capsule under the bar on a tab group, on
     * the border for a single window. Nothing draws it.
     */
    @NonNull
    private WindowPill.Box capsule(float width) {
        WindowPill.Box box = WindowPill.expanded(width, mDensity);
        if (pill()) return box;
        float dy = TabStripLayout.heightPx(mDensity, mFontScale);
        return new WindowPill.Box(box.left, box.top + dy, box.right, box.bottom + dy);
    }

    /** Draws the pill or the bar along the top of a frame {@code width} wide. */
    void draw(@NonNull Canvas canvas, int width) {
        if (mTabs.isEmpty()) return;
        if (width != mLaidWidth) layOut(width);
        if (pill()) drawRestingPill(canvas, width);
        else drawBar(canvas, width);
    }

    private void drawRestingPill(@NonNull Canvas canvas, int width) {
        String name = mName;
        WindowPill.Box pill = name == null ? WindowPill.rest(width, mDensity)
            : WindowPill.named(width, mNameWidth, mNameTextHeight, mDensity);
        mFill.setColor(mFocused || mCardOpen ? mAccent : ColorUtils.setAlphaComponent(mInk, DIM_PILL_ALPHA));
        float r = pill.height() / 2f;
        canvas.drawRoundRect(pill.left, pill.top, pill.right, pill.bottom, r, r, mFill);
        if (name != null) {
            canvas.drawText(name, pill.centerX() - mNameWidth / 2f, pill.centerY() + mNameBaselineOffset, mNamePaint);
        }
    }

    /**
     * Takes the window look the capsules follow: the window's corner (px) and its Windows
     * Opacity. Returns whether anything changed, so the host redraws only then.
     */
    boolean setLook(float windowCornerPx, int windowsOpacityPercent) {
        int alpha = HeaderCapsule.groundAlpha(windowsOpacityPercent);
        if (mWindowCornerPx == windowCornerPx && mGroundAlpha == alpha) return false;
        mWindowCornerPx = windowCornerPx;
        mGroundAlpha = alpha;
        return true;
    }

    private void drawBar(@NonNull Canvas canvas, int width) {
        TabStripLayout.Tabs fit = mFit;
        if (fit == null) return;
        float rowTop = barTop();
        float rowBottom = rowTop + TabStripLayout.barPx(mDensity, mFontScale);
        float edge = EDGE_DP * mDensity;
        // One capsule behind all the tabs; the tabs stand inside it, a small even padding in.
        float rowLeft = rowLeft();
        float outer = HeaderCapsule.radiusPx(mWindowCornerPx, TabStripLayout.SIDE_DP * mDensity,
            rowBottom - rowTop, mDensity);
        drawCapsule(canvas, rowLeft, rowTop, rowLeft + TabStripLayout.rowPx(fit, width, mDensity), rowBottom,
            outer, edge);
        float pad = TabStripLayout.ROW_PAD_DP * mDensity;
        float top = rowTop + pad;
        float bottom = rowBottom - pad;
        float radius = HeaderCapsule.radiusPx(outer, pad, bottom - top, mDensity);
        float left = roomLeft();
        float room = TabStripLayout.tabsRoomPx(width, mDensity);
        float from = mScroll - mSwipeDx;
        canvas.save();
        canvas.clipRect(left, 0f, left + room, rowBottom + edge);
        canvas.translate(left - from, 0f);
        for (int i = 0; i < mTabs.size(); i++) {
            float l = fit.lefts[i];
            float r = l + fit.widths[i];
            if (r < from || l > from + room) continue;
            boolean lit = i == mShownIndex;
            if (lit) {
                mFill.setColor(ColorUtils.setAlphaComponent(mAccent, SELECTED_ALPHA));
                canvas.drawRoundRect(l, top, r, bottom, radius, radius, mFill);
            }
            mCell.set(l, top, r, bottom);
            drawTab(canvas, i, lit);
        }
        if (mDropSlot >= 0) {
            float half = TabStripLayout.GAP_DP * mDensity / 2f;
            float x = mDropSlot >= mTabs.size() ? fit.content + half : fit.lefts[mDropSlot] - half;
            x = Math.max(from + half, Math.min(from + room - half, x));
            float w = MARKER_DP * mDensity;
            mFill.setColor(mAccent);
            canvas.drawRoundRect(x - w / 2f, top, x + w / 2f, bottom, w / 2f, w / 2f, mFill);
        }
        canvas.restore();
        if (mDropText != null) {
            float after = left + Math.min(fit.content, room) + pad + TabStripLayout.GAP_DP * mDensity;
            float textRoom = left + room + pad - after;
            if (textRoom > 0f) {
                String shown = mText.measureText(mDropText) <= textRoom ? mDropText
                    : TabLabels.end(mDropText, textRoom, mMeasure);
                if (!shown.equals(TabLabels.ELLIPSIS)) {
                    mText.setColor(mAccent);
                    canvas.drawText(shown, after, (top + bottom) / 2f + mBaselineOffset, mText);
                }
            }
        }
    }

    /** A capsule's ground and its 1dp ink edge (inside it, so its outline is the capsule's). */
    private void drawCapsule(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                             float radius, float edge) {
        mFill.setColor(ColorUtils.setAlphaComponent(mSurface, mGroundAlpha));
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, mFill);
        mFill.setStyle(Paint.Style.STROKE);
        mFill.setStrokeWidth(edge);
        mFill.setColor(ColorUtils.setAlphaComponent(mInk, edgeAlpha(mGroundAlpha)));
        float e2 = edge / 2f;
        float r = Math.max(0f, radius - e2);
        canvas.drawRoundRect(left + e2, top + e2, right - e2, bottom - e2, r, r, mFill);
        mFill.setStyle(Paint.Style.FILL);
    }

    /** Tab {@code i}'s glyph and label, centred in {@link #mCell}. */
    private void drawTab(@NonNull Canvas canvas, int i, boolean lit) {
        Drawable icon = mIcons.get(i);
        String text = mTexts[i];
        float size = ICON_DP * mDensity;
        float gap = LABEL_GAP_DP * mDensity;
        float content = (icon == null ? 0f : size)
            + (text == null ? 0f : mTextWidths[i] + (icon == null ? 0f : gap));
        float x = mCell.centerX() - content / 2f;
        float cy = mCell.centerY();
        if (icon != null) {
            int s = Math.round(size);
            int l = Math.round(x);
            int t = Math.round(cy - s / 2f);
            icon.setBounds(l, t, l + s, t + s);
            icon.draw(canvas);
            x += size + gap;
        }
        if (text != null) {
            mText.setColor(inkOf(lit));
            canvas.drawText(text, x, cy + mBaselineOffset, mText);
        }
    }

    // ---- a carried tab over this bar ---------------------------------------------------------------

    /** The insertion slot (0..tabs) for frame x: a single window's pill splits it at its middle. */
    int insertionAt(float frameX) {
        ensureLaidOut();
        TabStripLayout.Tabs fit = mFit;
        if (fit == null) return frameX < mLaidWidth / 2f ? 0 : 1;
        return TabStripLayout.insertionAt(fit, frameX - roomLeft() + mScroll);
    }

    /** Shows the insertion marker before {@code slot} and {@code text} (-1 and null clear them); true when it changed. */
    boolean setDropHint(int slot, @Nullable String text) {
        if (slot == mDropSlot && Objects.equals(text, mDropText)) return false;
        mDropSlot = slot;
        mDropText = text;
        return true;
    }

    // ---- touch ---------------------------------------------------------------------------------------

    /** Whether a touch going down at frame ({@code x}, {@code y}) is this one's. */
    boolean takesTouch(float x, float y) {
        if (mTabs.isEmpty()) return false;
        float width = mHost.getWidth();
        if (pill()) {
            ensureLaidOut();
            return restingTouch(width).contains(x, y);
        }
        return y >= 0f && y < TabStripLayout.heightPx(mDensity, mFontScale);
    }

    /**
     * Writes the rectangles {@link #takesTouch} answers for, in frame coordinates, into {@code out}
     * from {@code at} (left, top, right, bottom each, room for two); returns how many (0 or 1).
     */
    int touchRects(float width, @NonNull float[] out, int at) {
        if (mTabs.isEmpty()) return 0;
        if (pill()) {
            ensureLaidOut();
            WindowPill.Box r = restingTouch(width);
            put(out, at, r.left, r.top, r.right, r.bottom);
        } else {
            put(out, at, 0f, 0f, width, TabStripLayout.heightPx(mDensity, mFontScale));
        }
        return 1;
    }

    private static void put(float[] out, int at, float l, float t, float r, float b) {
        out[at] = l;
        out[at + 1] = t;
        out[at + 2] = r;
        out[at + 3] = b;
    }

    /** What frame x lies on, at the band's height: a tab, the grip (pill or free bar), or nothing. */
    private int partAt(float x, @NonNull int[] index) {
        index[0] = -1;
        float width = mHost.getWidth();
        if (pill()) {
            ensureLaidOut();
            WindowPill.Box r = restingTouch(width);
            return x >= r.left && x < r.right ? ON_GRIP : ON_NOTHING;
        }
        TabStripLayout.Tabs fit = mFit;
        if (fit == null) return ON_NOTHING;
        int i = TabStripLayout.tabAt(fit, x - roomLeft(), mScroll);
        if (i >= 0) {
            index[0] = i;
            return ON_TAB;
        }
        return ON_GRIP;
    }

    @NonNull private final int[] mCursorHit = new int[1];

    /** What frame x lies on for the Workspace cursor ({@link TabStripLayout#ON_TAB} …). */
    int partAt(float frameX) {
        ensureLaidOut();
        return partAt(frameX, mCursorHit);
    }

    /** The window a cursor hold at frame x lifts: the tab's, or on the grip the shown one; NO_WINDOW for neither. */
    long holdTargetAt(float frameX) {
        int on = partAt(frameX);
        int i = mCursorHit[0];
        if (on == ON_TAB && i >= 0 && i < mTabs.size()) return mTabs.get(i).windowId;
        if (on == ON_GRIP) return mShown;
        return TilingStack.NO_WINDOW;
    }

    private void onHold() {
        if (mSwiping || mScrolling || mHeld || mMoved) return;
        lift();
    }

    /** The touch lifts what it went down on: a tab alone, or the whole window. */
    private void lift() {
        if (mDownOn == ON_TAB && mDownIndex >= 0 && mDownIndex < mTabs.size()) {
            mHeld = true;
            mListener.onTabHeld(mTabs.get(mDownIndex).windowId, mDownRawX, mDownRawY);
        } else if (mDownOn == ON_GRIP) {
            mHeld = true;
            mListener.onGripHeld(mShown, mDownRawX, mDownRawY);
        }
        mHost.invalidate();
    }

    /** A touch that went down where {@link #takesTouch} said, in the frame's coordinates; this takes the whole touch. */
    boolean onTouch(@NonNull MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                ensureLaidOut();
                mDownX = ev.getX();
                mDownY = ev.getY();
                mDownRawX = ev.getRawX();
                mDownRawY = ev.getRawY();
                mDownScroll = mScroll;
                mSwiping = false;
                mScrolling = false;
                mHeld = false;
                mMoved = false;
                stopSwipeSettle();
                mSwipeDx = 0f;
                mHost.removeCallbacks(mHold);
                int[] index = new int[1];
                mDownOn = partAt(mDownX, index);
                mDownIndex = index[0];
                if (mDownOn == ON_TAB || mDownOn == ON_GRIP) mHost.postDelayed(mHold, mHoldMs);
                if (mVelocity == null) mVelocity = android.view.VelocityTracker.obtain();
                else mVelocity.clear();
                mVelocity.addMovement(ev);
                mHost.invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mHeld) return true;
                if (mVelocity != null) mVelocity.addMovement(ev);
                float dx = ev.getX() - mDownX;
                float dy = ev.getY() - mDownY;
                if (!mSwiping && !mScrolling && Math.abs(dx) <= mSlop && Math.abs(dy) <= mSlop) return true;
                if (!mMoved) {
                    mMoved = true;
                    mHost.removeCallbacks(mHold);
                    // Dragging the pill, or down off a tab or the bar's free space, picks up.
                    boolean sideways = Math.abs(dx) > Math.abs(dy);
                    if (mDownOn == ON_GRIP && (pill() || !sideways) || mDownOn == ON_TAB && !sideways) {
                        lift();
                        return true;
                    }
                }
                TabStripLayout.Tabs fit = mFit;
                if (!mSwiping && !mScrolling && mDownOn == ON_TAB && fit != null) {
                    if (fit.scrolls) mScrolling = true;
                    else mSwiping = true;
                    if (mHost.getParent() != null) mHost.getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (mScrolling && fit != null) {
                    mScroll = TabStripLayout.clampScroll(fit, TabStripLayout.tabsRoomPx(mHost.getWidth(), mDensity),
                        mDownScroll - dx);
                    mHost.invalidate();
                } else if (mSwiping) {
                    mSwipeDx = TabSwipe.follow(dx, mShownIndex, mTabs.size());
                    mHost.invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                mHost.removeCallbacks(mHold);
                boolean up = ev.getActionMasked() == MotionEvent.ACTION_UP;
                int on = mDownOn;
                int index = mDownIndex;
                mDownOn = ON_NOTHING;
                mDownIndex = -1;
                mHost.invalidate();
                if (mHeld) return true;
                if (mScrolling) {
                    mScrolling = false;
                    return true;
                }
                if (mSwiping) {
                    float vx = 0f;
                    if (mVelocity != null) {
                        mVelocity.computeCurrentVelocity(1000);
                        vx = mVelocity.getXVelocity();
                    }
                    float dx = ev.getX() - mDownX;
                    TabSwipe.Result result = up
                        ? TabSwipe.decide(dx, vx, Math.max(0, mLaidWidth), mDensity, mShownIndex, mTabs.size())
                        : TabSwipe.Result.STAY;
                    mSwiping = false;
                    settleSwipe();
                    if (result != TabSwipe.Result.STAY) {
                        mListener.onTabPressed(mTabs.get(TabSwipe.target(mShownIndex, result)).windowId);
                    }
                    return true;
                }
                if (!up || mMoved) return true;
                // A tap on the pill or on the shown tab opens the window's card.
                if (on == ON_TAB && index >= 0 && index < mTabs.size()) {
                    if (index == mShownIndex) openCard();
                    else mListener.onTabPressed(mTabs.get(index).windowId);
                } else if (on == ON_GRIP && pill()) {
                    openCard();
                }
                return true;
            }
            default:
                return true;
        }
    }

    /** Opens the shown window's card under the pill, or under the shown tab of a tab bar. */
    private void openCard() {
        int more = 0;
        for (int k = 0; k < WindowPill.GLYPHS.length; k++) if (WindowPill.GLYPHS[k] == Button.MORE) more = k;
        press(Button.MORE, more);
    }

    /** Presses control {@code k}, which is {@code button}. */
    void press(@NonNull Button button, int k) {
        Rect anchor = new Rect();
        // The card hangs under the pill (a tab bar's shown tab), not under where a screen reader found the control.
        if (button == Button.MORE) {
            if (pill()) WindowPill.bounds(WindowPill.rest(mHost.getWidth(), mDensity), anchor);
            else tabBounds(mShownIndex, anchor);
        } else {
            controlBounds(k, anchor);
        }
        mHost.getLocationOnScreen(mOnScreen);
        anchor.offset(mOnScreen[0], mOnScreen[1]);
        mListener.onButton(mShown, button, anchor);
    }

    private void settleSwipe() {
        stopSwipeSettle();
        if (mSwipeDx == 0f) return;
        android.animation.ValueAnimator settle = android.animation.ValueAnimator.ofFloat(mSwipeDx, 0f);
        settle.setDuration(SWIPE_SETTLE_MS);
        settle.addUpdateListener(a -> {
            mSwipeDx = (float) a.getAnimatedValue();
            mHost.invalidate();
        });
        mSwipeSettle = settle;
        settle.start();
    }

    private void stopSwipeSettle() {
        if (mSwipeSettle != null) {
            mSwipeSettle.cancel();
            mSwipeSettle = null;
        }
    }

    /** The pill or bar leaves its frame: no hold, settle or open pill outlives it. */
    void release() {
        mHost.removeCallbacks(mHold);
        stopSwipeSettle();
        mCardOpen = false;
        mSwipeDx = 0f;
        mDownOn = ON_NOTHING;
        mDropSlot = -1;
        mDropText = null;
        if (mVelocity != null) {
            mVelocity.recycle();
            mVelocity = null;
        }
    }

    // ---- what a screen reader reads (the frame's header accessibility) ---------------------------

    int tabCount() {
        return mTabs.size();
    }

    /** Whether window {@code windowId} is one of this bar's tabs. */
    boolean holds(long windowId) {
        for (Tab tab : mTabs) if (tab.windowId == windowId) return true;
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

    /** The controls a screen reader finds on the pill: minimize, maximize, close and the card. */
    int controlCount() {
        return WindowPill.GLYPHS.length;
    }

    @NonNull
    Button control(int k) {
        return WindowPill.GLYPHS[Math.max(0, Math.min(WindowPill.GLYPHS.length - 1, k))];
    }

    /** Tab {@code i}'s target in the frame: a single window's pill area, or its tab clipped to the bar. */
    void tabBounds(int i, @NonNull Rect out) {
        ensureLaidOut();
        out.setEmpty();
        if (i < 0 || i >= mTabs.size()) return;
        float width = mHost.getWidth();
        TabStripLayout.Tabs fit = mFit;
        if (fit == null) {
            WindowPill.Box r = restingTouch(width);
            out.set(Math.round(r.left), 0, Math.round(r.right), Math.round(r.bottom));
            return;
        }
        float left = roomLeft();
        float room = TabStripLayout.tabsRoomPx(width, mDensity);
        float l = Math.max(left, left + fit.lefts[i] - mScroll);
        float r = Math.min(left + room, left + fit.lefts[i] + fit.widths[i] - mScroll);
        if (r <= l) return;
        out.set(Math.round(l), 0, Math.round(r), Math.round(TabStripLayout.heightPx(mDensity, mFontScale)));
    }

    /** Control {@code k}'s slot in the frame, for a screen reader. */
    void controlBounds(int k, @NonNull Rect out) {
        WindowPill.Box box = capsule(mHost.getWidth());
        float slot = box.width() / WindowPill.GLYPHS.length;
        float left = box.left + k * slot;
        out.set(Math.round(left), Math.round(box.top), Math.round(left + slot), Math.round(box.bottom));
    }

    /** Shows tab {@code i} whole in the bar (a screen reader's focus moved to it); true when it scrolled. */
    boolean scrollToTab(int i) {
        ensureLaidOut();
        TabStripLayout.Tabs fit = mFit;
        if (fit == null || i < 0 || i >= mTabs.size()) return false;
        float s = TabStripLayout.scrollToShow(fit, i, TabStripLayout.tabsRoomPx(mHost.getWidth(), mDensity), mScroll);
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
    static int kindIcon(@NonNull WindowKind kind) {
        switch (kind) {
            case LINUX_APP: return R.drawable.ic_distro_linux;
            case DISPLAY: return R.drawable.ic_ms_desktop_windows;
            case ASSISTANT: return R.drawable.ic_ms_auto_awesome;
            case SHELL:
            default: return R.drawable.ic_ms_terminal;
        }
    }
}
