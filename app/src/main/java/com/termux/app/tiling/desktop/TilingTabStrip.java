package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ArrayAdapter;
import android.widget.ListPopupWindow;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.controlbar.MarkStyle;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A tab group's tabs, drawn as its window's top bar (the frame's name strip, grown to hold tabs):
 * inside the window's glass, outline and rim, so the group is one shape. A tab per window with its
 * glyph (a Linux app's own icon where it has one, else its kind's) and its title, the shown one
 * marked as the control bar's lit mark is ({@link MarkStyle}). How the tabs share the width is
 * {@link TabStripLayout}'s, asked again when the width, the corner or the tabs change; the "+N" tab
 * opens the group's tab list. A tap shows a tab, a sideways swipe steps one tab
 * ({@link TabSwipe}), a hold picks the tab's window up. Nothing here draws per frame: the frame
 * draws it with itself, and it is laid out again only on a change.
 */
final class TilingTabStrip {

    /** What a tap, a swipe or a hold on a tab asks for. */
    interface Listener {
        /** A tap on a tab, or a swipe that landed on it: its window shows. */
        void onTabPressed(long windowId);

        /** A hold on a tab: its window is picked up, the finger at ({@code rawX}, {@code rawY}) on screen. */
        void onTabHeld(long windowId, float rawX, float rawY);
    }

    /** One tab: its window, the kind it is, the name it shows and its own icon, if it has one. */
    static final class Tab {
        final long windowId;
        @NonNull final WindowKind kind;
        @NonNull final String name;
        @Nullable final Bitmap icon;

        Tab(long windowId, @NonNull WindowKind kind, @NonNull String name, @Nullable Bitmap icon) {
            this.windowId = windowId;
            this.kind = kind;
            this.name = name;
            this.icon = icon;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Tab)) return false;
            Tab other = (Tab) o;
            return windowId == other.windowId && kind == other.kind && name.equals(other.name)
                && icon == other.icon;
        }

        @Override
        public int hashCode() {
            return Objects.hash(windowId, kind, name, System.identityHashCode(icon));
        }
    }

    /** A tab's glyph, in dp. */
    static final float ICON_DP = 14f;
    /** The room between a glyph and its title, in dp. */
    static final float TITLE_GAP_DP = 4f;
    /** The room a title keeps from its cell's sides, in dp. */
    static final float TITLE_PAD_DP = 6f;
    /** A tab's cell inside the bar: inset this much from the bar's top and from its neighbours, in dp. */
    static final float CELL_INSET_DP = 2f;
    /** The group's tab list, at most this wide, in dp. */
    static final float LIST_WIDTH_DP = 220f;
    /** The settle of a swiped bar back to rest, in ms. */
    static final long SETTLE_MS = 140L;
    /** What a touch went down on: the "+N" tab, or nothing. */
    private static final long MORE = Long.MIN_VALUE + 1;
    private static final long NONE = Long.MIN_VALUE;

    @NonNull private final View mHost;
    @NonNull private final Listener mListener;
    private final float mDensity;
    private final float mFontScale;
    private final int mInk;
    private final int mAccent;
    @NonNull private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mCell = new RectF();
    private final float mBaselineOffset;

    @NonNull private final List<Tab> mTabs = new ArrayList<>();
    @NonNull private final List<Drawable> mIcons = new ArrayList<>();
    private long mShown = NONE;
    private int mShownIndex;

    // Laid out for one width and corner; again when either, the tabs or the shown one change.
    private int mLaidWidth = -1;
    private float mLaidRadius = -1f;
    @Nullable private TabStripLayout.Fit mFit;
    @NonNull private float[] mLefts = new float[0];
    @NonNull private CharSequence[] mTitles = new CharSequence[0];
    @NonNull private float[] mTitleWidths = new float[0];
    @NonNull private String mMoreText = "";
    private float mMoreTextWidth;
    private float mMoreLeft;

    // The touch.
    private final int mSlop;
    private final int mHoldMs;
    private float mDownX;
    private float mDownY;
    private float mDownRawX;
    private float mDownRawY;
    private long mDownTab = NONE;
    private boolean mSwiping;
    private boolean mHeld;
    private boolean mMoved;
    private float mSwipeDx;
    @Nullable private VelocityTracker mVelocity;
    @Nullable private ValueAnimator mSettle;
    @Nullable private ListPopupWindow mList;
    private final Runnable mHold = this::onHold;

    TilingTabStrip(@NonNull View host, @NonNull Listener listener, int ink, int accent) {
        mHost = host;
        mListener = listener;
        Context context = host.getContext();
        mDensity = context.getResources().getDisplayMetrics().density;
        float scaled = context.getResources().getDisplayMetrics().scaledDensity;
        mFontScale = mDensity > 0f ? scaled / mDensity : 1f;
        mInk = ink;
        mAccent = accent;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mHoldMs = ViewConfiguration.getLongPressTimeout();
        // The title follows the font scale up to what the bar's height holds (TabStripLayout.textScale).
        mText.setTextSize(TabStripLayout.TEXT_SP * TabStripLayout.textScale(mFontScale) * mDensity);
        Paint.FontMetrics fm = mText.getFontMetrics();
        mBaselineOffset = -(fm.ascent + fm.descent) / 2f;
    }

    /** The bar's height, in px. */
    float heightPx() {
        return TilingDesktopView.TAB_STRIP_DP * mDensity;
    }

    /** Shows {@code tabs} with {@code shown}'s marked; true when anything drawn changed. */
    boolean set(@NonNull List<Tab> tabs, long shown) {
        boolean tabsChanged = !tabs.equals(mTabs);
        if (!tabsChanged && shown == mShown) return false;
        if (tabsChanged) {
            mTabs.clear();
            mTabs.addAll(tabs);
            mIcons.clear();
            for (Tab tab : tabs) mIcons.add(iconOf(tab));
        }
        mShown = shown;
        mShownIndex = 0;
        for (int i = 0; i < mTabs.size(); i++) if (mTabs.get(i).windowId == shown) mShownIndex = i;
        // The glyphs' inks follow the mark: tinted here, once, never as they are drawn.
        for (int i = 0; i < mTabs.size(); i++) {
            Drawable icon = mIcons.get(i);
            if (icon != null && mTabs.get(i).icon == null) icon.setTint(MarkStyle.ink(i == mShownIndex, mInk, mAccent));
        }
        // The shown tab may keep its title where the others are glyphs: lay out again.
        mLaidWidth = -1;
        dismissList();
        return true;
    }

    private void layOut(int width, float radius) {
        mLaidWidth = width;
        mLaidRadius = radius;
        int n = mTabs.size();
        float inset = CELL_INSET_DP * mDensity;
        // The cells stand clear of the window's top corners.
        float lead = NameStripPolicy.leadPx(radius, inset, inset);
        TabStripLayout.Fit fit = TabStripLayout.of(width - 2f * lead, n, mShownIndex, mDensity, mFontScale);
        mFit = fit;
        if (mLefts.length != n) {
            mLefts = new float[n];
            mTitles = new CharSequence[n];
            mTitleWidths = new float[n];
        }
        float x = lead;
        float icon = ICON_DP * mDensity;
        for (int i = 0; i < n; i++) {
            mLefts[i] = x;
            x += fit.widths[i];
            mTitles[i] = null;
            mTitleWidths[i] = 0f;
            if (fit.modes[i] != TabStripLayout.Mode.FULL) continue;
            float room = fit.widths[i] - 2f * (inset + TITLE_PAD_DP * mDensity) - icon - TITLE_GAP_DP * mDensity;
            CharSequence title = TextUtils.ellipsize(mTabs.get(i).name, mText, Math.max(0f, room),
                TextUtils.TruncateAt.END);
            if (title.length() == 0) continue;
            mTitles[i] = title;
            mTitleWidths[i] = mText.measureText(title, 0, title.length());
        }
        mMoreLeft = x;
        mMoreText = fit.more > 0 ? mHost.getResources().getString(R.string.tiling_tab_more, fit.more) : "";
        mMoreTextWidth = mText.measureText(mMoreText);
    }

    /**
     * Draws the bar along the top of a frame {@code width} wide whose corner is {@code radius}, its
     * rule under it across {@code ruleWidth} (the frame as shown: a gap drag's box carries it).
     */
    void draw(@NonNull Canvas canvas, int width, float ruleWidth, float radius) {
        if (mTabs.isEmpty()) return;
        if (width != mLaidWidth || radius != mLaidRadius || mFit == null) layOut(width, radius);
        TabStripLayout.Fit fit = mFit;
        if (fit == null) return;
        float h = heightPx();
        float inset = CELL_INSET_DP * mDensity;
        canvas.save();
        canvas.translate(mSwipeDx, 0f);
        for (int i = fit.first; i <= fit.last; i++) {
            boolean lit = i == mShownIndex;
            mCell.set(mLefts[i] + inset, inset, mLefts[i] + fit.widths[i] - inset, h);
            if (mCell.width() <= 0f) continue;
            if (lit) MarkStyle.drawCell(canvas, mCell, mAccent, MarkStyle.LIT_FILL_ALPHA, mDensity, mFill);
            MarkStyle.drawFoot(canvas, mCell, lit, mInk, mAccent, mDensity, mFill);
            drawTab(canvas, i, lit);
        }
        if (fit.more > 0) {
            mCell.set(mMoreLeft + inset, inset, mMoreLeft + fit.moreWidth - inset, h);
            if (mCell.width() > 0f) {
                MarkStyle.drawFoot(canvas, mCell, false, mInk, mAccent, mDensity, mFill);
                mText.setColor(MarkStyle.ink(false, mInk, mAccent));
                canvas.drawText(mMoreText, mCell.centerX() - mMoreTextWidth / 2f,
                    MarkStyle.contentCentreY(mCell, mDensity) + mBaselineOffset, mText);
            }
        }
        canvas.restore();
        // The rule under the bar, as under a window's name strip.
        mFill.setColor(ColorUtils.setAlphaComponent(mInk, TilingDesktopView.NAME_RULE_ALPHA));
        canvas.drawRect(0f, h - 1f, ruleWidth, h, mFill);
    }

    /** Tab {@code i}'s glyph and title, centred in {@link #mCell}. */
    private void drawTab(@NonNull Canvas canvas, int i, boolean lit) {
        Drawable icon = mIcons.get(i);
        CharSequence title = mTitles[i];
        float size = Math.min(ICON_DP * mDensity, mCell.width());
        float gap = TITLE_GAP_DP * mDensity;
        float content = (icon == null ? 0f : size)
            + (title == null ? 0f : mTitleWidths[i] + (icon == null ? 0f : gap));
        float x = mCell.centerX() - content / 2f;
        float cy = MarkStyle.contentCentreY(mCell, mDensity);
        if (icon != null) {
            int s = Math.round(size);
            int l = Math.round(x);
            int t = Math.round(cy - s / 2f);
            icon.setBounds(l, t, l + s, t + s);
            icon.draw(canvas);
            x += size + gap;
        }
        if (title != null) {
            mText.setColor(MarkStyle.ink(lit, mInk, mAccent));
            canvas.drawText(title, 0, title.length(), x, cy + mBaselineOffset, mText);
        }
    }

    // ---- tap, swipe and hold ---------------------------------------------------------------------

    /** The tab under bar x, {@link #MORE} for the "+N" tab, else {@link #NONE}. */
    private long tabAt(float x) {
        TabStripLayout.Fit fit = mFit;
        if (fit == null) return NONE;
        for (int i = fit.first; i <= fit.last; i++) {
            if (x >= mLefts[i] && x < mLefts[i] + fit.widths[i]) return mTabs.get(i).windowId;
        }
        if (fit.more > 0 && x >= mMoreLeft && x < mMoreLeft + fit.moreWidth) return MORE;
        return NONE;
    }

    private void onHold() {
        if (mSwiping || mHeld || mDownTab == NONE || mDownTab == MORE) return;
        mHeld = true;
        mListener.onTabHeld(mDownTab, mDownRawX, mDownRawY);
    }

    /** A touch that went down on the bar, in the frame's coordinates; the bar takes the whole touch. */
    boolean onTouch(@NonNull MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = ev.getX();
                mDownY = ev.getY();
                mDownRawX = ev.getRawX();
                mDownRawY = ev.getRawY();
                mSwiping = false;
                mHeld = false;
                mMoved = false;
                stopSettle();
                if (mSwipeDx != 0f) {
                    mSwipeDx = 0f;
                    mHost.invalidate();
                }
                mDownTab = tabAt(mDownX);
                mHost.removeCallbacks(mHold);
                if (mDownTab != NONE && mDownTab != MORE) mHost.postDelayed(mHold, mHoldMs);
                if (mVelocity == null) mVelocity = VelocityTracker.obtain();
                else mVelocity.clear();
                mVelocity.addMovement(ev);
                return true;
            case MotionEvent.ACTION_MOVE: {
                // Picked up: the desktop carries it now.
                if (mHeld) return true;
                if (mVelocity != null) mVelocity.addMovement(ev);
                float dx = ev.getX() - mDownX;
                float dy = ev.getY() - mDownY;
                if (!mSwiping && Math.abs(dx) <= mSlop && Math.abs(dy) <= mSlop) return true;
                mMoved = true;
                mHost.removeCallbacks(mHold);
                if (!mSwiping && mTabs.size() > 1 && Math.abs(dx) > Math.abs(dy)) {
                    mSwiping = true;
                    if (mHost.getParent() != null) mHost.getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (mSwiping) {
                    // The tabs follow the finger by an offset alone; nothing is laid out.
                    mSwipeDx = TabSwipe.follow(dx, mShownIndex, mTabs.size());
                    mHost.invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                mHost.removeCallbacks(mHold);
                boolean up = ev.getActionMasked() == MotionEvent.ACTION_UP;
                if (mHeld) return true;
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
                if (up && !mMoved) {
                    if (mDownTab == MORE) showList();
                    else if (mDownTab != NONE) mListener.onTabPressed(mDownTab);
                }
                return true;
            }
            default:
                return true;
        }
    }

    /** A small, quick settle back to rest; the tab commits at once. */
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

    /** The group's tab list, under the bar beside the "+N" tab: a tap shows that tab. */
    private void showList() {
        dismissList();
        if (mTabs.isEmpty()) return;
        Context context = mHost.getContext();
        List<String> names = new ArrayList<>(mTabs.size());
        for (Tab tab : mTabs) names.add(tab.name);
        ListPopupWindow list = new ListPopupWindow(context);
        list.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, names));
        list.setAnchorView(mHost);
        list.setModal(true);
        int width = Math.min(mHost.getWidth(), Math.round(LIST_WIDTH_DP * mDensity));
        list.setWidth(width);
        // Its right edge under the "+N" tab's, its top on the bar's foot.
        float right = mFit == null ? mHost.getWidth() : mMoreLeft + mFit.moreWidth;
        list.setHorizontalOffset(Math.max(0, Math.round(right) - width));
        list.setVerticalOffset(Math.round(heightPx()) - mHost.getHeight());
        list.setOnItemClickListener((parent, view, position, id) -> {
            list.dismiss();
            if (position >= 0 && position < mTabs.size()) mListener.onTabPressed(mTabs.get(position).windowId);
        });
        list.setOnDismissListener(() -> {
            if (mList == list) mList = null;
        });
        mList = list;
        list.show();
    }

    private void dismissList() {
        ListPopupWindow list = mList;
        mList = null;
        if (list != null && list.isShowing()) list.dismiss();
    }

    /** The bar leaves its frame: no hold, settle or list outlives it. */
    void release() {
        mHost.removeCallbacks(mHold);
        stopSettle();
        mSwipeDx = 0f;
        dismissList();
        if (mVelocity != null) {
            mVelocity.recycle();
            mVelocity = null;
        }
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
