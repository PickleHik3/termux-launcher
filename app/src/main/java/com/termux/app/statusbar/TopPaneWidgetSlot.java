package com.termux.app.statusbar;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.terminal.TerminalClockWidget;

import java.util.List;

/**
 * The widget slot above the status row. It owns the {@code slotMode} state machine: pinned
 * notifications outrank media, media outranks the clock at full size, and the clock compresses
 * through its grid forms rather than the pane ever changing height.
 *
 * <p>Everything is fed by {@link TopPaneFeed}, which is empty unless the notification listener has
 * been granted access — so without that permission the slot simply stays on the full clock.
 */
public final class TopPaneWidgetSlot extends ViewGroup implements TopPaneFeed.Observer {

    /**
     * How far each edge of the bar is drawn out past where it is laid out while a crossing eases
     * its Margin (BarMarginEase): each child nearer an edge is drawn moved with that edge, at its
     * own size. Drawn only, never laid out; 0 at rest, where drawing is untouched.
     */
    private float mEdgeGrowPx;

    /** Sets {@link #mEdgeGrowPx}; a redraw of this row only, and only when it moves. */
    public void setEdgeGrow(float growPx) {
        if (growPx == mEdgeGrowPx) return;
        mEdgeGrowPx = growPx;
        invalidate();
    }

    @Override
    protected boolean drawChild(@NonNull android.graphics.Canvas canvas, @NonNull View child,
                                long drawingTime) {
        float dx = mEdgeGrowPx == 0f ? 0f : com.termux.app.place.BarMarginEase.contentShiftPx(
            child.getLeft(), child.getRight(), getWidth(), mEdgeGrowPx);
        if (dx == 0f) return super.drawChild(canvas, child, drawingTime);
        int save = canvas.save();
        try {
            canvas.translate(dx, 0f);
            return super.drawChild(canvas, child, drawingTime);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private static final float GUTTER_DP = 12f;
    private static final float GAP_DP = 12f;
    /** The least run the media strip or the pinned cards keep beside a compact clock. */
    private static final float SIDE_MIN_DP = 120f;
    /**
     * Air the clock keeps off the slot's top and bottom edge when it fits itself to the slot. The
     * fit grows the face to whatever is left, so this sets the face's size: the docked slot's
     * 65dp leaves 49dp, which holds the 51.5dp Flip column at about 0.95, its size since the fit
     * came in. The cards and media keep their own, smaller air (TopPaneSlotBudget.AIR_DP).
     */
    private static final float CLOCK_AIR_DP = 8f;
    private static final long MEDIA_TRANSITION_MS = 180L;
    private static final long PINNED_TRANSITION_MS = 200L;

    private static final Interpolator INTERPOLATOR = new PathInterpolator(.16f, 1f, .3f, 1f);

    private final Rect mClockBounds = new Rect();
    private final Rect mNotificationBounds = new Rect();
    private final Rect mMediaBounds = new Rect();

    @Nullable private TerminalClockWidget mClock;
    @Nullable private PinnedNotificationsView mNotifications;
    @Nullable private MediaWidgetView mMedia;
    @Nullable private PinnedNotificationIconCache mIcons;
    @Nullable private ViewPropertyAnimator mClockFade;

    private TopPaneSlotMode mMode = TopPaneSlotMode.CLOCK_ONLY;
    /** Whether the clock currently fits itself as a sharer of the slot; flips mid-fade. */
    private boolean mClockShared;
    @Nullable private Runnable mModeListener;
    @Nullable private HomeAnchorListener mHomeAnchorListener;

    /** Where the bar's home place icon belongs: on the clock's time line, at the band's height. */
    public interface HomeAnchorListener {
        void onHomeAnchor(float centerYPx, float sizePx);
    }
    private int mPinnedCount;
    @Nullable private String mClockAlignment;
    /** Whether the media row may claim the slot; off, the slot acts as if nothing played. */
    private boolean mMediaEnabled = true;
    /**
     * Whether the clock shows (the Status bar card's Clock toggle). Hidden, it is GONE and takes
     * no room: whatever shares the slot spans the whole run.
     */
    private boolean mClockShown = true;

    public TopPaneWidgetSlot(Context context) {
        this(context, null);
    }

    public TopPaneWidgetSlot(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setClipChildren(true);
        setClipToPadding(true);
        setWillNotDraw(false);
    }

    private final android.graphics.Paint mRuleExtensionPaint = new android.graphics.Paint();

    /**
     * The clock's own date hairline stops at its view edges, one gutter short of the pane. These
     * two segments carry it to the slot's edges so the line reads as spanning the whole plane.
     */
    @Override
    protected void dispatchDraw(@NonNull android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        TerminalClockWidget clock = mClock;
        if (clock == null || clock.getVisibility() != VISIBLE || clock.getAlpha() <= 0f) return;
        float ruleY = clock.fullRuleCenterYPx();
        if (ruleY < 0f) return;
        float y = clock.getTop() + clock.getTranslationY() + ruleY;
        float half = clock.fullRuleHalfThicknessPx();
        int color = clock.fullRuleColor();
        mRuleExtensionPaint.setColor(color);
        mRuleExtensionPaint.setAlpha(Math.round(android.graphics.Color.alpha(color)
            * clock.getAlpha()));
        float left = clock.getLeft() + clock.getTranslationX();
        float right = left + clock.getWidth();
        if (left > 0f) canvas.drawRect(0f, y - half, left, y + half, mRuleExtensionPaint);
        if (right < getWidth()) {
            canvas.drawRect(right, y - half, getWidth(), y + half, mRuleExtensionPaint);
        }
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mClock = findViewById(R.id.terminal_clock_widget);
        if (mClock != null && !mClockShown) mClock.setVisibility(GONE);
        mNotifications = findViewById(R.id.terminal_pinned_notifications);
        mMedia = findViewById(R.id.terminal_media_widget);
        mIcons = new PinnedNotificationIconCache(getContext(), () -> applyFeed(false));
        if (mNotifications != null) {
            mNotifications.setVisibility(GONE);
            mNotifications.setListener(this::dismissPinned);
            mNotifications.setOpenListener(this::openPinned);
            mNotifications.setMuteListener(this::muteRule);
        }
        if (mMedia != null) mMedia.setVisibility(GONE);
        applyFeed(false);
    }

    /**
     * The clock alignment decides where the clock stands, alone or beside the media row and the
     * pinned cards; {@link TopPaneSlotRow} says where.
     */
    public void setClockAlignment(@Nullable String alignment) {
        if (alignment == null ? mClockAlignment == null : alignment.equals(mClockAlignment)) return;
        mClockAlignment = alignment;
        requestLayout();
    }

    /**
     * The Status bar settings' Media switch. Off, the slot behaves exactly as with nothing
     * playing: the clock alone, or beside the pinned cards.
     */
    public void setMediaEnabled(boolean enabled) {
        if (mMediaEnabled == enabled) return;
        mMediaEnabled = enabled;
        applyFeed(isAttachedToWindow());
    }

    @NonNull
    public TopPaneSlotMode getSlotMode() {
        return mMode;
    }

    /** Told whenever the slot's mode changes: the bar's place icons keep clear of the cards. */
    public void setModeListener(@Nullable Runnable listener) {
        mModeListener = listener;
    }

    /** Told after every layout where the home icon should sit; see {@link HomeAnchorListener}. */
    public void setHomeAnchorListener(@Nullable HomeAnchorListener listener) {
        mHomeAnchorListener = listener;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        TopPaneFeed.addObserver(this);
        applyFeed(false);
        TopPaneFeed.requestMediaResync();
    }

    /**
     * The bar coming back on screen (the launcher started or returned to) has the listener read
     * the media sessions again, so a player whose change was missed shows as soon as the bar does.
     */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) TopPaneFeed.requestMediaResync();
    }

    @Override
    protected void onDetachedFromWindow() {
        TopPaneFeed.removeObserver(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void onTopPaneFeedChanged() {
        applyFeed(true);
    }

    /** A card's dismissal, after its undo ran out: every notification folded into it goes. */
    private void dismissPinned(@NonNull PinnedNotification notification) {
        TopPaneFeed.dismissPinnedAll(notification.keys, notification.clearOnDismiss);
    }

    /** "Mute this rule": the card's rule stops matching, so the rebuild takes the card away. */
    private void muteRule(@NonNull PinnedNotification notification) {
        TopPaneFeed.muteRule(getContext(), notification.matchedRuleId);
    }

    /** Shows or hides the clock; hidden, the media row and the pinned cards take its room. */
    public void setClockShown(boolean shown) {
        if (mClockShown == shown) return;
        mClockShown = shown;
        if (mClock != null) mClock.setVisibility(shown ? VISIBLE : GONE);
        requestLayout();
        invalidate();
    }

    /** Whether the clock shows ({@link #setClockShown}). */
    public boolean isClockShown() {
        return mClockShown;
    }

    private void openPinned(@NonNull PinnedNotification notification) {
        TopPaneFeed.openPinned(notification.key);
    }

    private void applyFeed(boolean animate) {
        if (mClock == null) return;
        // Reduced motion: every mode change lands at once, clock form and cards alike.
        if (animate && com.termux.app.ReducedMotion.isEnabled(getContext())) animate = false;
        List<PinnedNotification> pinned = TopPaneFeed.getPinned();
        TopPaneMediaState media = mMediaEnabled ? TopPaneFeed.getMedia() : null;
        TopPaneSlotMode mode = TopPaneSlotMode.derive(pinned.size(), media != null);
        // Every match is handed over: two fill the slot and the rest are a swipe away, so the
        // count here is what matched, not what fits.
        int pinnedCount = mode.showsNotifications() ? pinned.size() : 0;

        // Content is only refreshed while the view is claiming the slot: a view on its way out keeps
        // its last frame so the fade has something to fade.
        if (mNotifications != null && mode.showsNotifications()) {
            mNotifications.setItems(pinned);
            mNotifications.setCompactCard(mode == TopPaneSlotMode.NOTIFICATIONS_AND_MEDIA
                || pinnedCount >= TopPaneSlotMode.VISIBLE_PINNED);
        } else if (mNotifications != null) {
            // The cards are leaving the slot because nothing is pinned any more: an undo whose
            // notification went meanwhile has nothing left to dismiss, so it is dropped.
            mNotifications.dropPendingMissingFrom(pinned);
        }
        if (mMedia != null && mode.showsMedia() && media != null) {
            mMedia.setForm(mode == TopPaneSlotMode.NOTIFICATIONS_AND_MEDIA
                ? MediaWidgetView.Form.STRIP : MediaWidgetView.Form.FULL);
            mMedia.setState(media, mIcons == null ? null : mIcons.get(media.packageName));
        }

        boolean modeChanged = mode != mMode || pinnedCount != mPinnedCount;
        boolean cardsChanged = (mode == TopPaneSlotMode.CLOCK_ONLY) != (mMode == TopPaneSlotMode.CLOCK_ONLY);
        mMode = mode;
        mPinnedCount = pinnedCount;
        if (cardsChanged && mModeListener != null) mModeListener.run();
        applyClockForm(mode.clockForm(pinnedCount), mode != TopPaneSlotMode.CLOCK_ONLY, animate);
        applyChildVisibility(mNotifications, mode.showsNotifications(), animate,
            PINNED_TRANSITION_MS, 0f, 6f);
        applyChildVisibility(mMedia, mode.showsMedia(), animate, MEDIA_TRANSITION_MS, 8f, 0f);
        if (modeChanged) requestLayout();
    }

    /** Re-resolves the clock's colour roles; the bar calls it whenever it re-inks. */
    public void onThemeChanged() {
        if (mClock != null) mClock.onThemeChanged();
        invalidate();
    }

    private void applyClockForm(@NonNull TopPaneClockForm form, boolean shared, boolean animate) {
        TerminalClockWidget clock = mClock;
        if (clock == null || (clock.getForm() == form && mClockShared == shared)) return;
        if (mClockFade != null) {
            mClockFade.cancel();
            mClockFade = null;
        }
        if (!animate) {
            clock.setAlpha(1f);
            clock.setForm(form);
            mClockShared = shared;
            requestLayout();
            return;
        }
        // The update listeners keep the slot's hairline extensions tracking the clock's alpha.
        mClockFade = clock.animate().alpha(0f).setDuration(MEDIA_TRANSITION_MS / 2)
            .setInterpolator(INTERPOLATOR)
            .setUpdateListener(animation -> invalidate())
            .withEndAction(() -> {
                clock.setForm(form);
                mClockShared = shared;
                requestLayout();
                mClockFade = clock.animate().alpha(1f).setDuration(MEDIA_TRANSITION_MS / 2)
                    .setInterpolator(INTERPOLATOR)
                    .setUpdateListener(animation -> invalidate());
                mClockFade.start();
            });
        mClockFade.start();
    }

    /**
     * Enter and exit keep the leaving view laid out at its last bounds until the fade finishes, so a
     * mode change never snaps content out from under the animation.
     */
    private void applyChildVisibility(@Nullable View view, boolean visible, boolean animate,
                                      long duration, float slideXDp, float slideYDp) {
        if (view == null) return;
        boolean shown = view.getVisibility() == VISIBLE;
        if (visible == shown && (!visible || view.getAlpha() >= 1f)) {
            if (visible) {
                view.setTranslationX(0f);
                view.setTranslationY(0f);
            }
            return;
        }
        view.animate().cancel();
        if (visible) {
            view.setVisibility(VISIBLE);
            if (!animate) {
                view.setAlpha(1f);
                view.setTranslationX(0f);
                view.setTranslationY(0f);
                return;
            }
            view.setAlpha(0f);
            view.setTranslationX(dp(slideXDp));
            view.setTranslationY(dp(slideYDp));
            view.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(duration)
                .setInterpolator(INTERPOLATOR).start();
            return;
        }
        if (!animate) {
            view.setVisibility(GONE);
            view.setAlpha(1f);
            view.setTranslationX(0f);
            view.setTranslationY(0f);
            return;
        }
        view.animate().alpha(0f).translationX(dp(slideXDp)).translationY(dp(slideYDp))
            .setDuration(duration).setInterpolator(INTERPOLATOR)
            .withEndAction(() -> {
                view.setVisibility(GONE);
                view.setAlpha(1f);
                view.setTranslationX(0f);
                view.setTranslationY(0f);
            }).start();
    }

    // ---- Layout -----------------------------------------------------------

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(width, height);
        if (mClock == null) return;

        int gutter = Math.round(dp(GUTTER_DP));
        int gap = Math.round(dp(GAP_DP));
        // No place mark stands beside the clock any more (#90), so its cell is closed up: the
        // clock and everything else start one gutter in, the same air the trailing end keeps.
        int contentStart = Math.max(StatusBarLensView.leadingCellWidthPx(getContext()), gutter);
        int available = Math.max(0, width - gutter - contentStart);

        int clockHeight = height;
        float heightBudget = Math.max(1f, height - 2f * dp(CLOCK_AIR_DP));
        // Where the clock stands, and what is left beside it, follow the alignment in one place.
        TopPaneSlotRow row;
        if (mMode == TopPaneSlotMode.CLOCK_ONLY) {
            row = TopPaneSlotRow.alone(width, contentStart, gutter, mClockAlignment);
            mClock.setFitBudget(row.clockWidth(), heightBudget, mClockShared);
        } else {
            // The clock scales as one entity to the room it is given: the full band minus the
            // air, and the run the strip or cards beside it leave, which is just over half of
            // the pane at the least.
            int sideMin = Math.round(dp(SIDE_MIN_DP));
            int cap = Math.max(Math.round(available * .55f), available - sideMin - gap);
            cap = Math.max(0, cap);
            mClock.setFitBudget(cap, heightBudget, mClockShared);
            int clockWidth = !mClockShown ? 0 : Math.min(cap,
                (int) Math.ceil(mClock.fitWidthPx(cap, heightBudget, mClockShared)));
            row = TopPaneSlotRow.shared(width, contentStart, gutter, mClockShown ? gap : 0,
                clockWidth, mClockAlignment);
        }
        mClock.measure(MeasureSpec.makeMeasureSpec(row.clockWidth(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(clockHeight, MeasureSpec.EXACTLY));
        mClockBounds.set(row.clockStart, (height - clockHeight) / 2,
            row.clockEnd, (height - clockHeight) / 2 + clockHeight);

        mNotificationBounds.setEmpty();
        mMediaBounds.setEmpty();
        if (mMode == TopPaneSlotMode.CLOCK_ONLY) return;

        int contentLeft = row.sideStart;
        int contentRight = row.sideEnd;
        int contentWidth = row.sideWidth();

        // The column keeps its air off the bar's edge and off the row; see TopPaneSlotBudget.
        TopPaneSlotBudget.Column column = TopPaneSlotBudget.layout(mMode, mPinnedCount, height,
            getResources().getDisplayMetrics().density);
        if (column.cardsHeight > 0) {
            mNotificationBounds.set(contentLeft, column.cardsTop, contentRight,
                column.cardsTop + column.cardsHeight);
        }
        if (column.mediaHeight > 0) {
            int mediaTop = column.mediaTop;
            if (mMode == TopPaneSlotMode.MEDIA) {
                // The art and the transport stand on the digits' line beside a full face, not
                // on the slot's centre, which the date row under the digits pulls lower.
                float band = mClock.fullBandCenterYPx(clockHeight);
                mediaTop = TopPaneSlotBudget.anchoredTop(height, column.mediaHeight,
                    band >= 0f ? mClockBounds.top + band : -1f,
                    getResources().getDisplayMetrics().density);
            }
            mMediaBounds.set(contentLeft, mediaTop, contentRight,
                mediaTop + column.mediaHeight);
        }
        if (contentWidth <= 0) {
            mNotificationBounds.setEmpty();
            mMediaBounds.setEmpty();
            return;
        }
        if (mNotifications != null && !mNotificationBounds.isEmpty()) {
            measureExact(mNotifications, mNotificationBounds);
        }
        if (mMedia != null && !mMediaBounds.isEmpty()) {
            // The slot and the lens span the same bar, so this is the media's distance to the
            // neighbour mark peeking past the bar's end.
            mMedia.setBarEndRoomPx(width - mMediaBounds.right);
            measureExact(mMedia, mMediaBounds);
        }
    }

    private void measureExact(@NonNull View view, @NonNull Rect bounds) {
        view.measure(MeasureSpec.makeMeasureSpec(bounds.width(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(bounds.height(), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (mClock != null) {
            mClock.layout(mClockBounds.left, mClockBounds.top, mClockBounds.right, mClockBounds.bottom);
            if (mHomeAnchorListener != null) {
                // On the time's own line at the digits' height while the clock shows its full
                // face; a compact face beside cards has no band, so the icon centres on it.
                float band = mClock.fullBandCenterYPx();
                float bandHeight = mClock.fullBandHeightPx();
                float centerY = band >= 0f ? mClock.getTop() + band : mClockBounds.exactCenterY();
                float size = bandHeight > 0f ? Math.min(bandHeight, dp(36f)) : dp(28f);
                mHomeAnchorListener.onHomeAnchor(centerY, size);
            }
        }
        if (mNotifications != null && !mNotificationBounds.isEmpty()) {
            mNotifications.layout(mNotificationBounds.left, mNotificationBounds.top,
                mNotificationBounds.right, mNotificationBounds.bottom);
        }
        if (mMedia != null && !mMediaBounds.isEmpty()) {
            mMedia.layout(mMediaBounds.left, mMediaBounds.top, mMediaBounds.right, mMediaBounds.bottom);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
