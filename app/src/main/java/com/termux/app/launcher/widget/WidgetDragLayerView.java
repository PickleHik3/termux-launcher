package com.termux.app.launcher.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The one widget a finger is carrying between pages, drawn over the pane as a picture of its cell.
 *
 * <p>A page flip re-lays the grid under the finger, and the widget being dragged is on neither the
 * page it left nor the page it has not landed on yet. Rather than move a live
 * {@code AppWidgetHostView} between pages — which reloads the provider and drops the gesture — the
 * cell is photographed once and the photograph rides the finger, so the user sees the widget where
 * their thumb is for the whole crossing. The picture is let go the moment the widget lands.
 *
 * <p>It also draws the drop ghost for a widget carried out of the picker. A widget already on the
 * page has the edit chrome to show its snap target in; one that is still on its way to the page has
 * no chrome and no frame, so the surface carrying the picture draws the target under it instead.
 *
 * <p>While a drag is on the last page and may still make a new one, it also marks the trailing
 * edge where resting makes that page ({@link #setNewPageCue}): an empty page's outline with a plus,
 * filled in while the finger rests there.
 *
 * <p>Never a touch target: the stream belongs to whatever started the drag.
 */
public final class WidgetDragLayerView extends View {

    @Nullable private Bitmap picture;
    /**
     * An app icon carried in from the drawer, drawn straight from the drawer's own drawable at
     * {@link #iconPx} in the middle of {@link #bounds}: no photograph, since there is no cell yet.
     */
    @Nullable private Drawable icon;
    private int iconPx;
    /**
     * Nothing is carried here: the picture travels above the window ({@link LiftOverlay}), and this
     * layer only outlines the cell it would land in.
     */
    private boolean ghostOnly;
    private final Rect iconBoundsScratch = new Rect();
    private final Rect bounds = new Rect();
    private final Rect settleFrom = new Rect();
    private final Rect settleTo = new Rect();
    @Nullable private ValueAnimator settle;
    @Nullable private Rect ghost;
    private boolean ghostValid = true;
    private final Paint ghostStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ghostFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blockedStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blockedFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cueArmedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cueRect = new RectF();
    /** The edge marked for a new page: +1 the trailing one, 0 none. */
    private int newPageSide;
    /** The finger rests on that edge: the page is about to be made. */
    private boolean newPageArmed;
    /** The carried picture is drawn elsewhere for now ({@link LiftOverlay}); the cue still shows. */
    private boolean pictureHidden;
    /**
     * A multi-pick ({@link HomeMultiPick}): up to two of the other picked items fanned behind the
     * picture, the second picked nearest, and how many the stack holds, badged on the picture
     * once it is more than one.
     */
    private final Bitmap[] fan = new Bitmap[2];
    private int stackCount = 1;
    /** The newest fanned item flies in from its cell: where it set off, and how far it is. */
    private final Rect flyFrom = new Rect();
    private int flyingSlot = -1;
    private float flyFraction = 1f;
    @Nullable private ValueAnimator fly;
    private final Rect fanScratch = new Rect();
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public WidgetDragLayerView(@NonNull Context context) {
        super(context);
        // The same ghost the edit chrome draws, in both its colours, so a widget arriving from the
        // picker and a widget being moved around the page say the same thing about where they land.
        ghostStrokePaint.setStyle(Paint.Style.STROKE);
        ghostStrokePaint.setStrokeWidth(dp(1.5f));
        ghostStrokePaint.setColor(0xB3FFFFFF);
        ghostFillPaint.setStyle(Paint.Style.FILL);
        ghostFillPaint.setColor(0x1AFFFFFF);
        blockedStrokePaint.setStyle(Paint.Style.STROKE);
        blockedStrokePaint.setStrokeWidth(dp(1.5f));
        blockedStrokePaint.setColor(0xCCFF6B6B);
        blockedFillPaint.setStyle(Paint.Style.FILL);
        blockedFillPaint.setColor(0x33FF6B6B);
        cueArmedPaint.setStyle(Paint.Style.FILL);
        cueArmedPaint.setColor(0x40FFFFFF);
        badgePaint.setStyle(Paint.Style.FILL);
        badgePaint.setColor(0xFFFFFFFF);
        badgeTextPaint.setColor(0xFF000000);
        badgeTextPaint.setTextAlign(Paint.Align.CENTER);
        badgeTextPaint.setTextSize(dp(11f));
        badgeTextPaint.setFakeBoldText(true);
        setVisibility(GONE);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * Photographs {@code cell} and shows the picture at {@code at}, in this view's coordinates.
     * False when there is nothing to photograph yet — a cell with no size — and the caller then
     * leaves the widget where it is.
     */
    public boolean lift(@NonNull View cell, @NonNull Rect at) {
        if (cell.getWidth() <= 0 || cell.getHeight() <= 0) return false;
        Bitmap next;
        try {
            next = Bitmap.createBitmap(cell.getWidth(), cell.getHeight(), Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError failure) {
            return false;
        }
        cell.draw(new Canvas(next));
        cancelSettle();
        icon = null;
        picture = next;
        bounds.set(at);
        setVisibility(VISIBLE);
        invalidate();
        return true;
    }

    /**
     * Shows {@code drawable} at {@code sizePx} in the middle of {@code at}, in this view's
     * coordinates: an app icon carried onto Home from outside the page. The drawable is the
     * caller's and is only borrowed for drawing; its own bounds are put back after every draw.
     */
    public void liftIcon(@NonNull Drawable drawable, int sizePx, @NonNull Rect at) {
        cancelSettle();
        picture = null;
        icon = drawable;
        iconPx = Math.max(1, sizePx);
        bounds.set(at);
        setVisibility(VISIBLE);
        invalidate();
    }

    /**
     * Shows only the cell an icon carried above the window would land in ({@link #setGhost}); the
     * icon itself is not drawn here, since this layer is clipped to the page.
     */
    public void carryGhostOnly() {
        cancelSettle();
        picture = null;
        icon = null;
        ghostOnly = true;
        setVisibility(VISIBLE);
        invalidate();
    }

    /**
     * The cell the carried widget would land on, or null while there is none. {@code valid} false
     * is the page saying it has no room: the target turns red and the drop will be refused.
     */
    public void setGhost(@Nullable Rect bounds, boolean valid) {
        if (bounds == null && ghost == null && ghostValid == valid) return;
        ghost = bounds == null ? null : new Rect(bounds);
        ghostValid = valid;
        invalidate();
    }

    /** The drop target being shown, or null while none is. */
    @Nullable public Rect ghostBounds() { return ghost == null ? null : new Rect(ghost); }

    /** Whether the target on screen is the refusing one. */
    public boolean ghostBlocked() { return ghost != null && !ghostValid; }

    /** Whether a widget is in the air. */
    public boolean isLifted() { return picture != null || icon != null || ghostOnly; }

    /**
     * Marks the edge where resting makes a new page: {@code side} +1 the trailing edge, 0 none;
     * {@code armed} while the finger rests there. The layer stays up for it with nothing carried.
     */
    public void setNewPageCue(int side, boolean armed) {
        int next = side > 0 ? 1 : 0;
        boolean nextArmed = next != 0 && armed;
        if (next == newPageSide && nextArmed == newPageArmed) return;
        newPageSide = next;
        newPageArmed = nextArmed;
        if (next != 0) setVisibility(VISIBLE);
        else if (!isLifted()) setVisibility(GONE);
        invalidate();
    }

    /** The edge marked for a new page: +1 the trailing one, 0 none. */
    public int newPageCue() { return newPageSide; }

    /** Whether the cue says the finger rests on it. */
    public boolean newPageCueArmed() { return newPageArmed; }

    /**
     * Leaves the carried picture undrawn while {@code hidden}: the window's overlay carries it over
     * the page's edge meanwhile, and one picture is drawn, not two.
     */
    public void setPictureHidden(boolean hidden) {
        if (pictureHidden == hidden) return;
        pictureHidden = hidden;
        invalidate();
    }

    /**
     * The stack a multi-pick carries: {@code count} items in all, {@code first} and
     * {@code second} the pictures fanned behind the carried one (null for none). With
     * {@code arrivingFrom} the newest of them flies in from there, in this view's coordinates.
     */
    public void setStack(int count, @Nullable Bitmap first, @Nullable Bitmap second,
                         @Nullable Rect arrivingFrom, boolean animate) {
        stackCount = Math.max(1, count);
        fan[0] = first;
        fan[1] = second;
        cancelFly();
        int slot = second != null ? 1 : first != null ? 0 : -1;
        if (arrivingFrom != null && animate && slot >= 0) {
            flyFrom.set(arrivingFrom);
            flyingSlot = slot;
            flyFraction = 0f;
            ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(200);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(animation -> {
                flyFraction = (float) animation.getAnimatedValue();
                invalidate();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(@NonNull Animator animation) {
                    if (fly == animation) {
                        fly = null;
                        flyingSlot = -1;
                        flyFraction = 1f;
                    }
                }
            });
            fly = animator;
            animator.start();
        }
        invalidate();
    }

    /** How many items the carried stack holds; 1 for an ordinary carry. */
    public int stackCount() { return stackCount; }

    /** How many pictures are fanned behind the carried one. */
    public int fanCount() { return (fan[0] != null ? 1 : 0) + (fan[1] != null ? 1 : 0); }

    /**
     * Photographs {@code cell} for the fan; null when it has no size yet or there is no memory
     * for it.
     */
    @Nullable
    public static Bitmap photograph(@NonNull View cell) {
        if (cell.getWidth() <= 0 || cell.getHeight() <= 0) return null;
        try {
            Bitmap shot = Bitmap.createBitmap(cell.getWidth(), cell.getHeight(),
                Bitmap.Config.ARGB_8888);
            cell.draw(new Canvas(shot));
            return shot;
        } catch (RuntimeException | OutOfMemoryError failure) {
            return null;
        }
    }

    private void cancelFly() {
        ValueAnimator animator = fly;
        fly = null;
        flyingSlot = -1;
        flyFraction = 1f;
        if (animator != null) animator.cancel();
    }

    private void clearStack() {
        cancelFly();
        fan[0] = null;
        fan[1] = null;
        stackCount = 1;
    }

    /** Where the picture is now, in this view's coordinates. */
    @NonNull public Rect pictureBounds() { return new Rect(bounds); }

    public void moveTo(@NonNull Rect at) {
        if (!isLifted() || bounds.equals(at)) return;
        bounds.set(at);
        invalidate();
    }

    /** How long a let-go picture takes to settle onto its place: a drop's, and a fly back's. */
    static final long RETURN_MS = 160L;

    /**
     * Lets the picture go. With a {@code home} the picture settles onto it first, which is the
     * drag's own spring-back for a widget that could not land where it was taken; without one, or
     * with motion turned down, it simply goes.
     */
    public void drop(@Nullable Rect home, boolean animate) {
        drop(home, 0, animate);
    }

    /**
     * {@link #drop(Rect, boolean)}, with a carried app icon also easing from the size it was
     * carried at to {@code homeIconPx} as it settles, so it lands at the size the page draws it.
     * {@code homeIconPx} 0 keeps the size it has.
     */
    public void drop(@Nullable Rect home, int homeIconPx, boolean animate) {
        if (!isLifted()) return;
        if (ghostOnly) {
            // Nothing of the icon is drawn here to settle: the carrier lets its own picture go.
            release();
            return;
        }
        int fromIconPx = iconPx;
        int toIconPx = icon != null && homeIconPx > 0 ? homeIconPx : iconPx;
        if (home == null || !animate || (bounds.equals(home) && fromIconPx == toIconPx)) {
            release();
            return;
        }
        cancelSettle();
        settleFrom.set(bounds);
        settleTo.set(home);
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(RETURN_MS);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            float fraction = (float) animation.getAnimatedValue();
            bounds.set(lerp(settleFrom.left, settleTo.left, fraction),
                lerp(settleFrom.top, settleTo.top, fraction),
                lerp(settleFrom.right, settleTo.right, fraction),
                lerp(settleFrom.bottom, settleTo.bottom, fraction));
            iconPx = Math.max(1, lerp(fromIconPx, toIconPx, fraction));
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator animation) { release(); }
        });
        settle = animator;
        animator.start();
    }

    private void cancelSettle() {
        ValueAnimator animator = settle;
        settle = null;
        if (animator != null) animator.cancel();
    }

    private void release() {
        settle = null;
        clearStack();
        picture = null;
        icon = null;
        ghostOnly = false;
        ghost = null;
        ghostValid = true;
        setVisibility(newPageSide != 0 ? VISIBLE : GONE);
        invalidate();
    }

    private static int lerp(int from, int to, float fraction) {
        return Math.round(from + (to - from) * fraction);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        if (newPageSide != 0) drawNewPageCue(canvas);
        Rect target = ghost;
        if (target != null) {
            RectF rect = new RectF(target);
            float radius = dp(14f);
            canvas.drawRoundRect(rect, radius, radius,
                ghostValid ? ghostFillPaint : blockedFillPaint);
            canvas.drawRoundRect(rect, radius, radius,
                ghostValid ? ghostStrokePaint : blockedStrokePaint);
        }
        if (pictureHidden) return;
        Drawable carried = icon;
        if (carried != null) {
            int half = iconPx / 2;
            iconBoundsScratch.set(carried.getBounds());
            carried.setBounds(bounds.centerX() - half, bounds.centerY() - half,
                bounds.centerX() - half + iconPx, bounds.centerY() - half + iconPx);
            carried.draw(canvas);
            carried.setBounds(iconBoundsScratch);
            return;
        }
        Bitmap drawn = picture;
        if (drawn == null || drawn.isRecycled()) return;
        // The fan behind, farthest first: each one a step down and to the side, turned a little.
        for (int slot = fan.length - 1; slot >= 0; slot--) {
            Bitmap behind = fan[slot];
            if (behind == null || behind.isRecycled()) continue;
            fanSlotBounds(slot, fanScratch);
            float angle = slot == 0 ? 6f : -6f;
            if (slot == flyingSlot && flyFraction < 1f) {
                fanScratch.set(lerp(flyFrom.left, fanScratch.left, flyFraction),
                    lerp(flyFrom.top, fanScratch.top, flyFraction),
                    lerp(flyFrom.right, fanScratch.right, flyFraction),
                    lerp(flyFrom.bottom, fanScratch.bottom, flyFraction));
                angle *= flyFraction;
            }
            int save = canvas.save();
            canvas.rotate(angle, fanScratch.exactCenterX(), fanScratch.exactCenterY());
            canvas.drawBitmap(behind, null, fanScratch, null);
            canvas.restoreToCount(save);
        }
        canvas.drawBitmap(drawn, null, bounds, null);
        if (stackCount > 1) drawBadge(canvas);
    }

    /** Fan slot {@code slot}'s place: the picture's own size, a step down and to one side. */
    private void fanSlotBounds(int slot, @NonNull Rect out) {
        int step = Math.round(dp(6f)) * (slot + 1);
        out.set(bounds);
        out.offset(slot == 0 ? step : -step, step);
    }

    /** The stack's count in a small round badge on the picture's top end corner. */
    private void drawBadge(@NonNull Canvas canvas) {
        float radius = dp(10f);
        float cx = bounds.right - radius * 0.6f;
        float cy = bounds.top + radius * 0.6f;
        canvas.drawCircle(cx, cy, radius, badgePaint);
        String label = stackCount > 99 ? "99+" : Integer.toString(stackCount);
        float baseline = cy - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f;
        canvas.drawText(label, cx, baseline, badgeTextPaint);
    }

    /**
     * The new page's edge: a page-shaped outline standing in the trailing edge band
     * ({@link WidgetPaneController#EDGE_BAND_DP}), half the pane's height, with a plus in it.
     */
    private void drawNewPageCue(@NonNull Canvas canvas) {
        float band = dp(WidgetPaneController.EDGE_BAND_DP);
        float inset = dp(4f);
        float right = getWidth() - inset;
        cueRect.set(right - (band - inset), getHeight() * 0.25f, right, getHeight() * 0.75f);
        float radius = dp(8f);
        canvas.drawRoundRect(cueRect, radius, radius, newPageArmed ? cueArmedPaint : ghostFillPaint);
        canvas.drawRoundRect(cueRect, radius, radius, ghostStrokePaint);
        float arm = Math.min(cueRect.width(), cueRect.height()) * 0.3f;
        float cx = cueRect.centerX();
        float cy = cueRect.centerY();
        canvas.drawLine(cx - arm, cy, cx + arm, cy, ghostStrokePaint);
        canvas.drawLine(cx, cy - arm, cx, cy + arm, ghostStrokePaint);
    }

    @Override protected void onDetachedFromWindow() {
        cancelSettle();
        clearStack();
        picture = null;
        icon = null;
        ghostOnly = false;
        ghost = null;
        super.onDetachedFromWindow();
    }
}
