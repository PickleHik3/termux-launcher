package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;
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
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Every tiled window's header (spec "Adaptive glass terminal tabs", decisions 2026-11-29): its
 * tabs as capsules (one for a single window), the dot grip in the free space, and the window
 * buttons or the ⋯ that folds them, drawn by the frame inside its own glass, outline and rim, so
 * the window is one shape. The geometry is {@link TabStripLayout}'s, the labels
 * {@link TabLabels}'; both are asked again only when the width, the corner, the tabs or the shown
 * one change. A tap shows a tab or presses a button; a sideways swipe scrolls an overflowing strip
 * or steps one tab ({@link TabSwipe}); a hold on a tab lifts that tab, a hold on the grip the
 * whole window. Nothing draws per frame: the frame draws it with itself.
 */
final class TilingTabStrip {

    /** A window button in the header. */
    enum Button { MINIMISE, MAXIMISE, CLOSE, MORE }

    /** What a tap, a swipe or a hold on the header asks for. */
    interface Listener {
        /** A tap on a tab, or a swipe that landed on it: its window shows. */
        void onTabPressed(long windowId);

        /** A hold on a tab: that window alone is lifted, the finger at ({@code rawX}, {@code rawY}) on screen. */
        void onTabHeld(long windowId, float rawX, float rawY);

        /** A hold on the grip: the whole window ({@code shownId}'s group, every tab) is lifted. */
        void onGripHeld(long shownId, float rawX, float rawY);

        /** A tap on a window button of {@code shownId}'s header; {@code anchor} is the button on screen. */
        void onButton(long shownId, @NonNull Button button, @NonNull Rect anchor);

        /** A screen reader asked to move {@code windowId} one tab {@code step} (-1 left, 1 right) in its group. */
        void onTabMove(long windowId, int step);

        /** A screen reader asked to take {@code windowId} out of its group into a window of its own. */
        void onTabDetach(long windowId);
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
    static final float ICON_DP = 16f;
    /** A button's glyph inside its 48dp target, in dp. */
    static final float BUTTON_ICON_DP = 18f;
    /** The room between a glyph and its label, in dp. */
    static final float LABEL_GAP_DP = 6f;
    /** The room a label keeps from its capsule's sides, in dp. */
    static final float LABEL_PAD_DP = 10f;
    /** The shown tab's underline, in dp, and how far above the capsule's foot it stands. */
    static final float UNDERLINE_DP = 2f;
    static final float UNDERLINE_LIFT_DP = 4f;
    /** The insertion marker's width, in dp. */
    static final float MARKER_DP = 2f;
    /** The grip's dots stand in rows of this many ({@link TabStripLayout} places their columns). */
    static final int DOT_ROWS = 3;
    /**
     * Every capsule's ground: the scheme's raised surface tone at this alpha, so a capsule reads on
     * dark and bright wallpapers alike (spec section 03), in light and dark schemes.
     */
    static final int CAPSULE_SURFACE_ALPHA = 0xB8;
    /** The shown capsule's accent tint over that ground. */
    static final int SELECTED_ALPHA = 0x66;
    /** The capsules' 1dp edge: the ink for the others, the accent for the shown one, at these alphas. */
    static final int INACTIVE_EDGE_ALPHA = 0x40;
    static final int SELECTED_EDGE_ALPHA = 0xCC;
    /** The capsules' edge width, in dp. */
    static final float EDGE_DP = 1f;
    /** The pressed overlay, an alpha of the ink. */
    static final int PRESSED_ALPHA = 0x1F;
    /** Another tab's label and the buttons' glyphs, as alphas of the ink. */
    static final int QUIET_INK_ALPHA = 0xB3;
    /** The grip's dots at rest and while a drag is on, as alphas of the ink. */
    static final int DOTS_ALPHA = 0x5C;
    static final int DOTS_DRAG_ALPHA = 0xE6;
    /** The rule under the header, an alpha of the ink. */
    static final int RULE_ALPHA = 0x1A;
    /** The settle of a swiped strip back to rest, in ms (the spec's short, non-bouncy transition). */
    static final long SETTLE_MS = 180L;

    /** What a touch went down on ({@link TabStripLayout#hit}). */
    private static final int ON_NOTHING = TabStripLayout.ON_NOTHING;
    private static final int ON_TAB = TabStripLayout.ON_TAB;
    private static final int ON_GRIP = TabStripLayout.ON_GRIP;
    private static final int ON_BUTTON = TabStripLayout.ON_CONTROL;

    @NonNull private final View mHost;
    @NonNull private final Listener mListener;
    private final float mDensity;
    private final float mFontScale;
    private final int mInk;
    private final int mAccent;
    private final int mSurface;
    @NonNull private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mCell = new RectF();
    @NonNull private final TabLabels.Measure mMeasure;
    @NonNull private final int[] mOnScreen = new int[2];
    @NonNull private final int[] mHit = new int[2];
    private final float mBaselineOffset;

    @NonNull private final List<Tab> mTabs = new ArrayList<>();
    @NonNull private final List<Drawable> mIcons = new ArrayList<>();
    @NonNull private final Drawable[] mButtonIcons = new Drawable[Button.values().length];
    private long mShown = Long.MIN_VALUE;
    private int mShownIndex;
    private boolean mMaximised;
    /** Whether Maximize stands among the buttons: it would change the window's bounds, or it is maximised (Restore). */
    private boolean mMaximiseShown = true;

    // Laid out for one width and corner; again when either, the tabs or the shown one change.
    private int mLaidWidth = -1;
    private float mLaidRadius = -1f;
    /** The capsules' corner, concentric with the window's ({@link TabStripLayout#capsuleRadiusPx}). */
    private float mCapRadius;
    @Nullable private TabStripLayout.Header mFit;
    /** Each tab's text (its fitted label, or its ordinal when compact) and that text's width. */
    @NonNull private String[] mTexts = new String[0];
    @NonNull private float[] mTextWidths = new float[0];
    /** The tabs' scroll in their room, px; kept so the shown tab stays whole. */
    private float mScroll;
    private boolean mScrollToShown = true;

    // A carried tab over this header: where it would go, and what letting go does.
    private int mDropSlot = -1;
    @Nullable private String mDropText;
    private boolean mDragging;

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
    @Nullable private VelocityTracker mVelocity;
    @Nullable private ValueAnimator mSettle;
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
        // A monospace label (spec: paths read best in it), following the font scale with the header.
        mText.setTypeface(Typeface.MONOSPACE);
        mText.setTextSize(TabStripLayout.TEXT_SP * TabStripLayout.textScale(mFontScale) * mDensity);
        mMeasure = mText::measureText;
        Paint.FontMetrics fm = mText.getFontMetrics();
        mBaselineOffset = -(fm.ascent + fm.descent) / 2f;
        int[] glyphs = {R.drawable.ic_titlebar_minimise, R.drawable.ic_titlebar_maximise,
            R.drawable.ic_titlebar_close, R.drawable.ic_ms_more_horiz};
        int quiet = ColorUtils.setAlphaComponent(mInk, QUIET_INK_ALPHA);
        for (int i = 0; i < glyphs.length; i++) {
            Drawable d = ContextCompat.getDrawable(context, glyphs[i]);
            if (d != null) {
                d = d.mutate();
                d.setTint(quiet);
            }
            mButtonIcons[i] = d;
        }
    }

    /** The header's height, in px: the same for every window at one font scale. */
    float heightPx() {
        return TabStripLayout.heightPx(mDensity, mFontScale);
    }

    /**
     * Shows {@code tabs} with {@code shown}'s marked; {@code maximised} wears Maximize as Restore,
     * and Maximize stands only while {@code maximisable} (it would change the window's bounds) or
     * the window is maximised. True when anything drawn changed.
     */
    boolean set(@NonNull List<Tab> tabs, long shown, boolean maximised, boolean maximisable) {
        boolean tabsChanged = !tabs.equals(mTabs);
        boolean maximiseShown = maximised || maximisable;
        if (!tabsChanged && shown == mShown && maximised == mMaximised && maximiseShown == mMaximiseShown)
            return false;
        mMaximised = maximised;
        mMaximiseShown = maximiseShown;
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
        // The glyphs' inks follow the selection: tinted here, once, never as they are drawn.
        for (int i = 0; i < mTabs.size(); i++) {
            Drawable icon = mIcons.get(i);
            if (icon != null && mTabs.get(i).icon == null) icon.setTint(inkOf(i == mShownIndex));
        }
        mLaidWidth = -1;
        return true;
    }

    private int inkOf(boolean lit) {
        return lit ? mInk : ColorUtils.setAlphaComponent(mInk, QUIET_INK_ALPHA);
    }

    /** The capsules' top, in px from the frame's top. */
    private float capsuleTop() {
        return (heightPx() - TabStripLayout.capsulePx(mDensity, mFontScale)) / 2f;
    }

    private void layOut(int width, float radius) {
        mLaidWidth = width;
        mLaidRadius = radius;
        int n = mTabs.size();
        // Concentric with the window's corner, the capsules keep the inset all round it.
        mCapRadius = TabStripLayout.capsuleRadiusPx(radius, mDensity, mFontScale);
        TabStripLayout.Header fit = TabStripLayout.header(width, n, mShownIndex,
            mMaximiseShown ? TabStripLayout.BUTTONS : TabStripLayout.BUTTONS - 1, mDensity, mFontScale);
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
            String text = Integer.toString(i + 1);
            if (fit.tabs.expanded[i]) {
                float room = fit.tabs.widths[i] - 2f * LABEL_PAD_DP * mDensity - icon - gap;
                text = room <= 0f ? "" : TabLabels.fit(mTabs.get(i).name, keeps[i], room, mMeasure);
            }
            float w = mText.measureText(text);
            // A compact tab too narrow for its ordinal beside the glyph shows the glyph alone.
            if (text.isEmpty() || icon + gap + w > fit.tabs.widths[i]) {
                text = null;
                w = 0f;
            }
            mTexts[i] = text;
            mTextWidths[i] = w;
        }
        float viewport = fit.tabsRight - fit.tabsLeft;
        mScroll = mScrollToShown ? TabStripLayout.scrollToShow(fit.tabs, mShownIndex, viewport, mScroll)
            : TabStripLayout.clampScroll(fit.tabs, viewport, mScroll);
        mScrollToShown = false;
    }

    private void ensureLaidOut() {
        int width = mHost.getWidth();
        if (mFit == null || width != mLaidWidth) layOut(width, mLaidRadius < 0f ? 0f : mLaidRadius);
    }

    /**
     * Draws the header along the top of a frame {@code width} wide whose corner is {@code radius},
     * its rule under it across {@code ruleWidth} (the frame as shown: a gap drag's box carries it).
     */
    void draw(@NonNull Canvas canvas, int width, float ruleWidth, float radius) {
        if (mTabs.isEmpty()) return;
        if (width != mLaidWidth || radius != mLaidRadius || mFit == null) layOut(width, radius);
        TabStripLayout.Header fit = mFit;
        if (fit == null) return;
        float h = heightPx();
        float top = capsuleTop();
        float bottom = h - top;
        float capRadius = mCapRadius;
        float room = fit.tabsRight - fit.tabsLeft;
        float from = mScroll - mSwipeDx;
        float edge = EDGE_DP * mDensity;
        canvas.save();
        // The tabs, clipped to their room and moved by its scroll (and a swipe's follow).
        canvas.save();
        canvas.clipRect(fit.tabsLeft, 0f, fit.tabsRight, h);
        canvas.translate(fit.tabsLeft - from, 0f);
        for (int i = 0; i < mTabs.size(); i++) {
            float left = fit.tabs.lefts[i];
            float right = left + fit.tabs.widths[i];
            if (right < from || left > from + room) continue;
            boolean lit = i == mShownIndex;
            mCell.set(left, top, right, bottom);
            mFill.setColor(ColorUtils.setAlphaComponent(mSurface, CAPSULE_SURFACE_ALPHA));
            canvas.drawRoundRect(mCell, capRadius, capRadius, mFill);
            if (lit) {
                mFill.setColor(ColorUtils.setAlphaComponent(mAccent, SELECTED_ALPHA));
                canvas.drawRoundRect(mCell, capRadius, capRadius, mFill);
            }
            // The edge, inside the capsule, so its outline is the capsule's.
            mFill.setStyle(Paint.Style.STROKE);
            mFill.setStrokeWidth(edge);
            mFill.setColor(lit ? ColorUtils.setAlphaComponent(mAccent, SELECTED_EDGE_ALPHA)
                : ColorUtils.setAlphaComponent(mInk, INACTIVE_EDGE_ALPHA));
            float e2 = edge / 2f;
            canvas.drawRoundRect(left + e2, top + e2, right - e2, bottom - e2,
                Math.max(0f, capRadius - e2), Math.max(0f, capRadius - e2), mFill);
            mFill.setStyle(Paint.Style.FILL);
            if (mDownOn == ON_TAB && mDownIndex == i && !mMoved && !mHeld) {
                mFill.setColor(ColorUtils.setAlphaComponent(mInk, PRESSED_ALPHA));
                canvas.drawRoundRect(mCell, capRadius, capRadius, mFill);
            }
            drawTab(canvas, i, lit);
        }
        if (mDropSlot >= 0) {
            float half = TabStripLayout.GAP_DP * mDensity / 2f;
            float x = mDropSlot >= mTabs.size() ? fit.tabs.content + half : fit.tabs.lefts[mDropSlot] - half;
            x = Math.max(from + half, Math.min(from + room - half, x));
            float w = MARKER_DP * mDensity;
            mFill.setColor(mAccent);
            canvas.drawRoundRect(x - w / 2f, top, x + w / 2f, bottom, w / 2f, w / 2f, mFill);
        }
        canvas.restore();
        if (mDropText != null) drawDropText(canvas, fit, top, bottom);
        else if (fit.hasGrip()) drawGrip(canvas, fit, h);
        drawControls(canvas, fit, h);
        canvas.restore();
        // The rule under the header, as under every window's top bar.
        mFill.setColor(ColorUtils.setAlphaComponent(mInk, RULE_ALPHA));
        canvas.drawRect(0f, h - 1f, ruleWidth, h, mFill);
    }

    /** Tab {@code i}'s glyph and label (or ordinal), centred in {@link #mCell}; the shown one underlined. */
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
        if (lit) {
            float half = Math.min(content, mCell.width() - 2f * mCapRadius) / 2f;
            if (half <= 0f) return;
            float y = mCell.bottom - UNDERLINE_LIFT_DP * mDensity;
            float u = UNDERLINE_DP * mDensity;
            mFill.setColor(mAccent);
            canvas.drawRoundRect(mCell.centerX() - half, y - u, mCell.centerX() + half, y, u / 2f, u / 2f, mFill);
        }
    }

    /** The grip: a faint matrix of dots across the free space, brighter while a drag is on. */
    private void drawGrip(@NonNull Canvas canvas, @NonNull TabStripLayout.Header fit, float h) {
        float pitch = TabStripLayout.DOT_PITCH_DP * mDensity;
        float r = TabStripLayout.DOT_RADIUS_DP * mDensity;
        int cols = fit.dotColumns;
        if (cols < 1) return;
        float left = fit.firstDot;
        float top = h / 2f - (DOT_ROWS - 1) * pitch / 2f;
        mFill.setColor(ColorUtils.setAlphaComponent(mInk, mDragging ? DOTS_DRAG_ALPHA : DOTS_ALPHA));
        for (int row = 0; row < DOT_ROWS; row++) {
            for (int col = 0; col < cols; col++) canvas.drawCircle(left + col * pitch, top + row * pitch, r, mFill);
        }
    }

    /** "Release to group" or "Release to reorder" in the free space, while a carried tab is over this header. */
    private void drawDropText(@NonNull Canvas canvas, @NonNull TabStripLayout.Header fit, float top, float bottom) {
        String text = mDropText;
        float g = TabStripLayout.GAP_DP * mDensity;
        float room = fit.controlsLeft - fit.tabsRight - 2f * g;
        if (text == null || room <= 0f) return;
        String shown = mText.measureText(text) <= room ? text : TabLabels.end(text, room, mMeasure);
        if (shown.equals(TabLabels.ELLIPSIS)) return;
        mText.setColor(mAccent);
        canvas.drawText(shown, fit.tabsRight + g, (top + bottom) / 2f + mBaselineOffset, mText);
    }

    /** The buttons (Minimize, Maximize, Close) or the ⋯, right-aligned 48dp targets. */
    private void drawControls(@NonNull Canvas canvas, @NonNull TabStripLayout.Header fit, float h) {
        int count = fit.controls();
        float size = BUTTON_ICON_DP * mDensity;
        for (int k = 0; k < count; k++) {
            Button button = buttonAt(fit, k);
            float cx = fit.controlsLeft + fit.target * (k + 0.5f);
            if (mDownOn == ON_BUTTON && mDownIndex == k && !mMoved) {
                mFill.setColor(ColorUtils.setAlphaComponent(mInk, PRESSED_ALPHA));
                canvas.drawCircle(cx, h / 2f, fit.target / 2f - TabStripLayout.GAP_DP * mDensity, mFill);
            }
            Drawable icon = mButtonIcons[button.ordinal()];
            if (icon == null) continue;
            int s = Math.round(size);
            int l = Math.round(cx - s / 2f);
            int t = Math.round(h / 2f - s / 2f);
            icon.setBounds(l, t, l + s, t + s);
            icon.draw(canvas);
        }
    }

    @NonNull
    private static Button buttonAt(@NonNull TabStripLayout.Header fit, int k) {
        if (!fit.buttons) return Button.MORE;
        if (k == 0) return Button.MINIMISE;
        return k == fit.buttonCount - 1 ? Button.CLOSE : Button.MAXIMISE;
    }

    // ---- a carried tab over this header ------------------------------------------------------------

    /** The insertion slot (0..tabs) for frame x, or -1 when x is over the controls. */
    int insertionAt(float frameX) {
        ensureLaidOut();
        TabStripLayout.Header fit = mFit;
        if (fit == null) return -1;
        float x = frameX;
        if (x >= fit.controlsLeft) return -1;
        return TabStripLayout.insertionAt(fit.tabs, x - fit.tabsLeft + mScroll);
    }

    /** Shows the insertion marker before {@code slot} and {@code text} (-1 and null clear them); true when it changed. */
    boolean setDropHint(int slot, @Nullable String text) {
        if (slot == mDropSlot && Objects.equals(text, mDropText)) return false;
        mDropSlot = slot;
        mDropText = text;
        return true;
    }

    /** A drag is on somewhere on the desktop: the grip's dots brighten. True when it changed. */
    boolean setDragging(boolean dragging) {
        if (dragging == mDragging) return false;
        mDragging = dragging;
        return true;
    }

    // ---- tap, swipe and hold ---------------------------------------------------------------------

    /** What frame x lies on, as it is drawn: sets {@link #mDownOn} and {@link #mDownIndex}. */
    private void hit(float frameX) {
        mDownOn = ON_NOTHING;
        mDownIndex = -1;
        TabStripLayout.Header fit = mFit;
        if (fit == null) return;
        TabStripLayout.hit(fit, frameX, mScroll, mHit);
        mDownOn = mHit[0];
        mDownIndex = mHit[1];
    }

    private void onHold() {
        if (mSwiping || mScrolling || mHeld || mMoved) return;
        if (mDownOn == ON_TAB && mDownIndex >= 0 && mDownIndex < mTabs.size()) {
            mHeld = true;
            mHost.invalidate();
            mListener.onTabHeld(mTabs.get(mDownIndex).windowId, mDownRawX, mDownRawY);
        } else if (mDownOn == ON_GRIP) {
            mHeld = true;
            mHost.invalidate();
            mListener.onGripHeld(mShown, mDownRawX, mDownRawY);
        }
    }

    /** A touch that went down on the header, in the frame's coordinates; the header takes the whole touch. */
    boolean onTouch(@NonNull MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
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
                stopSettle();
                mSwipeDx = 0f;
                hit(mDownX);
                mHost.removeCallbacks(mHold);
                if (mDownOn == ON_TAB || mDownOn == ON_GRIP) mHost.postDelayed(mHold, mHoldMs);
                if (mVelocity == null) mVelocity = VelocityTracker.obtain();
                else mVelocity.clear();
                mVelocity.addMovement(ev);
                mHost.invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                // Lifted: the desktop carries it now.
                if (mHeld) return true;
                if (mVelocity != null) mVelocity.addMovement(ev);
                float dx = ev.getX() - mDownX;
                float dy = ev.getY() - mDownY;
                if (!mSwiping && !mScrolling && Math.abs(dx) <= mSlop && Math.abs(dy) <= mSlop) return true;
                if (!mMoved) {
                    mMoved = true;
                    mHost.removeCallbacks(mHold);
                    mHost.invalidate();
                }
                TabStripLayout.Header fit = mFit;
                if (!mSwiping && !mScrolling && Math.abs(dx) > Math.abs(dy) && mDownOn != ON_BUTTON && fit != null) {
                    if (fit.tabs.scrolls) mScrolling = true;
                    else if (mTabs.size() > 1) mSwiping = true;
                    if ((mScrolling || mSwiping) && mHost.getParent() != null)
                        mHost.getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (mScrolling && fit != null) {
                    // The strip follows the finger by its scroll alone; nothing is laid out.
                    mScroll = TabStripLayout.clampScroll(fit.tabs, fit.tabsRight - fit.tabsLeft, mDownScroll - dx);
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
                    settle();
                    if (result != TabSwipe.Result.STAY) {
                        mListener.onTabPressed(mTabs.get(TabSwipe.target(mShownIndex, result)).windowId);
                    }
                    return true;
                }
                if (!up || mMoved) return true;
                if (on == ON_TAB && index >= 0 && index < mTabs.size()) {
                    mListener.onTabPressed(mTabs.get(index).windowId);
                } else if (on == ON_GRIP) {
                    mListener.onTabPressed(mShown);
                } else if (on == ON_BUTTON && mFit != null) {
                    press(buttonAt(mFit, index), index);
                }
                return true;
            }
            default:
                return true;
        }
    }

    /** Presses control {@code k}, which is {@code button}. */
    void press(@NonNull Button button, int k) {
        Rect anchor = new Rect();
        controlBounds(k, anchor);
        mHost.getLocationOnScreen(mOnScreen);
        anchor.offset(mOnScreen[0], mOnScreen[1]);
        mListener.onButton(mShown, button, anchor);
    }

    /** A small, quick settle back to rest, at the animation scale; the tab commits at once. */
    private void settle() {
        stopSettle();
        if (mSwipeDx == 0f) return;
        ValueAnimator settle = ValueAnimator.ofFloat(mSwipeDx, 0f);
        settle.setDuration(SETTLE_MS);
        settle.addUpdateListener(a -> {
            mSwipeDx = (float) a.getAnimatedValue();
            mHost.invalidate();
        });
        mSettle = settle;
        settle.start();
    }

    private void stopSettle() {
        if (mSettle != null) {
            mSettle.cancel();
            mSettle = null;
        }
    }

    /** The header leaves its frame: no hold or settle outlives it. */
    void release() {
        mHost.removeCallbacks(mHold);
        stopSettle();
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

    /** Whether window {@code windowId} is one of this header's tabs. */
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

    /** How many controls stand at the right now: the three buttons, or the ⋯. */
    int controlCount() {
        ensureLaidOut();
        return mFit == null ? 0 : mFit.controls();
    }

    @NonNull
    Button control(int k) {
        ensureLaidOut();
        return mFit == null ? Button.MORE : buttonAt(mFit, k);
    }

    /** Tab {@code i}'s target in the frame, clipped to the tabs' room; empty when scrolled out. */
    void tabBounds(int i, @NonNull Rect out) {
        ensureLaidOut();
        TabStripLayout.Header fit = mFit;
        out.setEmpty();
        if (fit == null || i < 0 || i >= mTabs.size()) return;
        float left = Math.max(fit.tabsLeft, fit.tabsLeft + fit.tabs.lefts[i] - mScroll);
        float right = Math.min(fit.tabsRight, fit.tabsLeft + fit.tabs.lefts[i] + fit.tabs.widths[i] - mScroll);
        if (right <= left) return;
        float top = (heightPx() - fit.target) / 2f;
        out.set(Math.round(left), Math.round(top), Math.round(right), Math.round(top + fit.target));
    }

    /** Control {@code k}'s target in the frame. */
    void controlBounds(int k, @NonNull Rect out) {
        ensureLaidOut();
        TabStripLayout.Header fit = mFit;
        out.setEmpty();
        if (fit == null) return;
        float left = fit.controlsLeft + k * fit.target;
        float top = (heightPx() - fit.target) / 2f;
        out.set(Math.round(left), Math.round(top), Math.round(left + fit.target), Math.round(top + fit.target));
    }

    /** Shows tab {@code i} whole in the strip (a screen reader's focus moved to it); true when it scrolled. */
    boolean scrollToTab(int i) {
        ensureLaidOut();
        TabStripLayout.Header fit = mFit;
        if (fit == null || i < 0 || i >= mTabs.size()) return false;
        float s = TabStripLayout.scrollToShow(fit.tabs, i, fit.tabsRight - fit.tabsLeft, mScroll);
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
