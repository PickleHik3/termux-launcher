package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.tiling.PaneKind;

import java.util.Map;

import static com.termux.app.controlbar.ControlBarView.BADGE_ICON_DP;
import static com.termux.app.controlbar.ControlBarView.BADGE_LABEL_GAP_DP;

/** Draws the place badge: Home's pill or a Workspace's chip, on a row or down the rail. */
final class PlaceDrawer {
    /** The longest a badge's label runs, in dp, before it is cut with an ellipsis. */
    static final float BADGE_LABEL_MAX_DP = 112f;
    /** The rows {@link #mBadgeLabel} was cut for, so a draw allocates nothing. */
    @Nullable private ControlBarRows mBadgeLabelRows;
    @Nullable private String mBadgeLabel;
    @NonNull private final Context mContext;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mFill;
    @NonNull private final Paint mText;
    @NonNull private final RectF mScratch;
    @NonNull private final RectF mBadge;
    /** Whether the badge draws its label: decided at layout by {@link #fitBadge}. */
    private boolean mLabelShown = true;
    @Nullable private final Drawable mHomeIcon;
    @NonNull private final Map<PaneKind, Drawable> mKindIcons;
    @NonNull private final ToolDrawer mTools;
    /** The badge's corner, px; negative for a pill. */
    private float mCornerPx = -1f;

    PlaceDrawer(@NonNull Context context, @NonNull BarDrawKit kit, @NonNull RectF badge,
                @Nullable Drawable homeIcon, @NonNull Map<PaneKind, Drawable> kindIcons,
                @NonNull ToolDrawer tools) {
        mContext = context;
        mKit = kit;
        mFill = kit.fill;
        mText = kit.text;
        mScratch = kit.scratch;
        mBadge = badge;
        mHomeIcon = homeIcon;
        mKindIcons = kindIcons;
        mTools = tools;
    }

    private float dp(float value) {
        return mKit.dp(value);
    }

    private float textHeight() {
        return mKit.textHeight();
    }

    /**
     * The badge's width in a row: its icon, on a Workspace its number, and in two rows the place's
     * label ("Home", or the Workspace's own name) after them, as the prototype's pill reads.
     */
    float fullWidth(@NonNull ControlBarRows rows) {
        return rowWidth(rows, true);
    }

    /** The badge's width without its label: the icon (and a Workspace's number) alone. */
    float iconOnlyWidth(@NonNull ControlBarRows rows) {
        return rowWidth(rows, false);
    }

    /**
     * The badge's width in a span giving it {@code room}: the label stays only when the whole
     * label fits, otherwise the badge is its icon alone, never a clipped label. The badge never
     * leaves its span: with less room than the icon it is the room.
     */
    float badgeWidthWithin(@NonNull ControlBarRows rows, float room) {
        float full = fullWidth(rows);
        return fits(full, room) ? full : Math.min(room, iconOnlyWidth(rows));
    }

    /**
     * Whether a width fits a room read back from a laid-out rect: half a pixel of slack, so a span
     * sized to the full width never loses the label to float rounding.
     */
    private static boolean fits(float width, float room) {
        return width <= room + FIT_SLACK_PX;
    }

    private static final float FIT_SLACK_PX = 0.5f;

    /**
     * Settles the badge in {@link #mBadge}, whose width is the room its span gives: shortens it to
     * what {@link #badgeWidthWithin} answers and records whether the label is drawn, so the draw
     * only reads the answer. Every layout that sets the horizontal badge calls it next to the set.
     */
    void fitBadge(@NonNull ControlBarRows rows) {
        float room = mBadge.width();
        if (room <= 0f) {
            clearBadge();
            return;
        }
        mBadge.right = mBadge.left + badgeWidthWithin(rows, room);
        mLabelShown = fits(fullWidth(rows), room);
    }

    /** Empties the badge (nothing drawn, nothing to hit) and forgets the label decision. */
    void clearBadge() {
        mBadge.setEmpty();
        mLabelShown = true;
    }

    /** A badge set by a layout that does not fit it (a capsule, the rail): its label is as it reads. */
    void unfitBadge() {
        mLabelShown = true;
    }

    private float rowWidth(@NonNull ControlBarRows rows, boolean withLabel) {
        float badgeWidth = dp(8f) + dp(BADGE_ICON_DP) + dp(10f);
        if (!rows.home && rows.shownNumber() > 0) {
            badgeWidth += dp(6f) + mKit.measure.width(String.valueOf(rows.shownNumber()), mKit.text.getTextSize(), mKit.text.getTypeface());
            if (rows.badgeKind == null) badgeWidth -= dp(BADGE_ICON_DP) + dp(6f);
        }
        String label = withLabel ? badgeLabel(rows) : null;
        if (label != null) badgeWidth += dp(BADGE_LABEL_GAP_DP) + mKit.measure.width(label, mKit.text.getTextSize(), mKit.text.getTypeface()) + dp(4f);
        return badgeWidth;
    }

    String badgeLabel(@NonNull ControlBarRows rows) {
        if (mKit.form != ControlBarForm.TWO_ROWS) return null;
        if (rows == mBadgeLabelRows) return mBadgeLabel;
        String label = rows.home ? mContext.getString(R.string.page_switch_home) : rows.placeName;
        if (label != null) {
            float max = dp(BADGE_LABEL_MAX_DP);
            if (mKit.measure.width(label, mText.getTextSize(), mText.getTypeface()) > max) {
                int keep = label.length();
                while (keep > 1 && mKit.measure.width(label, keep, mText.getTextSize(), mText.getTypeface(), null) + mKit.measure.width("…", mText.getTextSize(), mText.getTypeface()) > max) keep--;
                label = label.substring(0, keep).trim() + "…";
            }
        }
        mBadgeLabelRows = rows;
        mBadgeLabel = label;
        return label;
    }

    @NonNull private final com.termux.app.chrome.RetroCaseSkin.Shape mKeyShape = this::drawBadgeShape;

    private void drawBadgeShape(@NonNull Canvas canvas, @NonNull Paint paint) {
        float corner = badgeCornerPx();
        canvas.drawRoundRect(mBadge, corner, corner, paint);
    }

    /** The badge's corner, px; negative for a pill (the rail's). */
    void setCornerPx(float cornerPx) {
        mCornerPx = cornerPx;
    }

    /**
     * The place badge: its number, icon and name in the bar's ink, on a backing away from the ink
     * ({@link PlacePill}) under the accent's tint, so they read whatever the pill stands on (pong
     * round 4: the bar's ink, chosen on the shared measurement, was 1.45:1 on Home 2's pale end).
     */
    /** The place badge's corner as it is drawn: the bar's corner, half its smaller side at most. */
    float badgeCornerPx() {
        float half = Math.min(mBadge.width(), mBadge.height()) / 2f;
        return mCornerPx < 0f ? half : Math.min(mCornerPx, half);
    }

    void drawBadge(@NonNull Canvas canvas, @NonNull ControlBarRows rows, int placeBacking) {
        if (mBadge.isEmpty()) return;
        float corner = badgeCornerPx();
        com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
        if (plastic == null || !plastic.hides()) {
            mKit.capsule.drawFill(canvas, mBadge, corner, placeBacking);
            mFill.setColor(mKit.onGlass(ColorUtils.setAlphaComponent(mKit.accent, PlacePill.TINT_ALPHA)));
            canvas.drawRoundRect(mBadge, corner, corner, mFill);
            mKit.capsule.drawFinish(canvas, mBadge, corner, mKit.ink, CapsuleLook.Role.PLACE);
        }
        if (plastic != null) plastic.drawPiece(canvas, mBadge, com.termux.app.chrome.RetroCaseSkin.Piece.BADGE, false, false,
            mKeyShape);
        float iconSize = dp(BADGE_ICON_DP);
        float x = mBadge.left + dp(8f);
        Drawable icon = rows.home ? mHomeIcon : rows.badgeKind == null ? null : mKindIcons.get(rows.badgeKind);
        if (mKit.form.isRail()) {
            drawRailBadge(canvas, rows, icon, iconSize);
            return;
        }
        if (!rows.home && rows.shownNumber() > 0) {
            String number = String.valueOf(rows.shownNumber());
            mText.setColor(mKit.ink);
            Paint.FontMetrics metrics = mText.getFontMetrics();
            float baseline = mBadge.centerY() - (metrics.ascent + metrics.descent) / 2f;
            canvas.drawText(number, x, baseline, mText);
            x += mKit.measure.width(number, mText.getTextSize(), mText.getTypeface()) + dp(6f);
        }
        if (icon != null) {
            mScratch.set(x, mBadge.centerY() - iconSize / 2f, x + iconSize, mBadge.centerY() + iconSize / 2f);
            mTools.drawIcon(canvas, icon, mScratch, iconSize, mKit.ink);
            x += iconSize;
        }
        String label = badgeLabel(rows);
        if (label != null && mLabelShown) {
            mText.setColor(mKit.ink);
            Paint.FontMetrics metrics = mText.getFontMetrics();
            canvas.drawText(label, x + dp(BADGE_LABEL_GAP_DP),
                mBadge.centerY() - (metrics.ascent + metrics.descent) / 2f, mText);
        }
    }

    /** The rail's badge: the Workspace's number above its icon, each centred. */
    private void drawRailBadge(@NonNull Canvas canvas, @NonNull ControlBarRows rows,
                               @Nullable Drawable icon, float iconSize) {
        float cx = mBadge.centerX();
        if (rows.home || rows.badgeKind == null) {
            if (!rows.home) {
                String number = String.valueOf(rows.shownNumber());
                mText.setColor(mKit.ink);
                Paint.FontMetrics metrics = mText.getFontMetrics();
                canvas.drawText(number, cx - mKit.measure.width(number, mText.getTextSize(), mText.getTypeface()) / 2f,
                    mBadge.centerY() - (metrics.ascent + metrics.descent) / 2f, mText);
            } else if (icon != null) {
                mScratch.set(cx - iconSize / 2f, mBadge.centerY() - iconSize / 2f, cx + iconSize / 2f,
                    mBadge.centerY() + iconSize / 2f);
                mTools.drawIcon(canvas, icon, mScratch, iconSize, mKit.ink);
            }
            return;
        }
        // The Display place has no number: its glyph alone, as Home's.
        String number = rows.shownNumber() > 0 ? String.valueOf(rows.shownNumber()) : "";
        mText.setColor(mKit.ink);
        Paint.FontMetrics metrics = mText.getFontMetrics();
        float top = mBadge.top + dp(6f);
        canvas.drawText(number, cx - mKit.measure.width(number, mText.getTextSize(), mText.getTypeface()) / 2f, top - metrics.ascent, mText);
        float iconTop = top + textHeight() + dp(4f);
        mScratch.set(cx - iconSize / 2f, iconTop, cx + iconSize / 2f, iconTop + iconSize);
        if (icon != null) mTools.drawIcon(canvas, icon, mScratch, iconSize, mKit.ink);
    }
}
