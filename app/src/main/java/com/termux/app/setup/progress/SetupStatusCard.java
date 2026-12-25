package com.termux.app.setup.progress;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.tips.TipCardView;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

/**
 * What setup still has going, as one small pill with a ×: over the Dock on Home, and in the free
 * room of the top bar in a Workspace, so no line of a terminal is covered. A tap opens the progress.
 * It draws once per status and stands still between; {@link SetupProgress} says when it changes.
 */
public final class SetupStatusCard extends FrameLayout {

    private static final float GAP_DP = 8f;
    private static final float PAD_DP = 12f;
    private static final float GLYPH_DP = 18f;
    private static final float CLOSE_ICON_DP = 16f;
    private static final float HOME_HEIGHT_DP = 44f;
    private static final float MAX_WIDTH_DP = 420f;
    /** The most height the pill takes in the top bar. */
    private static final float TOP_BAR_HEIGHT_DP = 32f;

    /** What the card needs of the screen it stands on. */
    public interface Place {
        /** The Dock, or the rail in landscape. */
        @NonNull View bar();
        boolean homeInFront();
        /** Whether the place in front has no room for it: full screen, the AI page, search or edit mode over Home. */
        boolean away();
        /** The widest free room in the top bar, in window px; false when no top bar shows. */
        boolean topRoom(@NonNull Rect out);
        /** How strongly the top bar is drawn: less than 1 on its way in or out, 0 where there is none. */
        float topAlpha();
        /** Whether the top bar is on its way out. */
        boolean topLeaving();
    }

    @NonNull private final TipCardView.Style mStyle;
    @NonNull private final Place mPlace;
    @NonNull private final LinearLayout mCard;
    @NonNull private final ImageView mGlyph;
    @NonNull private final TextView mText;
    @NonNull private final ImageView mClose;
    private final float mDensity;
    @Nullable private SetupStatus mStatus;
    @Nullable private ViewGroup mHost;
    @Nullable private View mBar;
    /** Whether the pill stands in the top bar, which it comes and goes with. */
    private boolean mInTopBar;
    private final int[] mAt = new int[2];
    private final Rect mRoom = new Rect();
    private final Runnable mPlaceAgain = this::place;
    private final OnLayoutChangeListener mFollow = (v, l, t, r, b, ol, ot, or, ob) -> {
        if (l != ol || t != ot || r != or || b != ob) placeSoon();
    };

    public SetupStatusCard(@NonNull Context context, @NonNull TipCardView.Style style, @NonNull Place place,
                           @NonNull java.util.function.Consumer<SetupStatus> onOpen,
                           @NonNull java.util.function.Consumer<SetupStatus> onDismiss) {
        super(context);
        mStyle = style;
        mPlace = place;
        mDensity = context.getResources().getDisplayMetrics().density;
        mCard = new LinearLayout(context);
        mCard.setOrientation(LinearLayout.HORIZONTAL);
        mCard.setGravity(Gravity.CENTER_VERTICAL);
        mCard.setPadding(dp(PAD_DP), 0, 0, 0);
        mCard.setClickable(true);
        mCard.setOnClickListener(v -> { if (mStatus != null) onOpen.accept(mStatus); });
        mGlyph = new ImageView(context);
        mCard.addView(mGlyph, new LinearLayout.LayoutParams(dp(GLYPH_DP), dp(GLYPH_DP)));
        mText = new TextView(context);
        mText.setSingleLine(true);
        mText.setEllipsize(TextUtils.TruncateAt.END);
        mText.setPadding(dp(GAP_DP), 0, 0, 0);
        mCard.addView(mText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mClose = new ImageView(context);
        mClose.setImageDrawable(tinted(R.drawable.ic_assistant_close));
        mClose.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mClose.setContentDescription(context.getString(R.string.setup_progress_dismiss));
        mClose.setOnClickListener(v -> { if (mStatus != null) onDismiss.accept(mStatus); });
        mCard.addView(mClose, new LinearLayout.LayoutParams(dp(HOME_HEIGHT_DP), ViewGroup.LayoutParams.MATCH_PARENT));
        addView(mCard, new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        mCard.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) com.termux.app.window.FirstLayout.beforeNextDraw(v, this::dress);
            else if (l != ol || t != ot) v.post(this::ink);
        });
        // Only the pill takes a touch.
        setClickable(false);
    }

    /** Shows {@code status}, or goes away for null. */
    public void show(@Nullable SetupStatus status) {
        mStatus = status;
        if (status == null) {
            close();
            return;
        }
        mCard.setContentDescription(SetupProgress.text(getContext(), status));
        mGlyph.setImageDrawable(tinted(status.kind == SetupStatus.Kind.ATTENTION
            ? R.drawable.ic_rl_warning : status.kind == SetupStatus.Kind.READY
            ? R.drawable.ic_symbol_check : R.drawable.ic_rl_download));
        if (getParent() == null && !open()) return;
        ink();
        place();
    }

    /** The place in front, the bar or its items changed: stand where they leave room now. */
    public void placeSoon() {
        if (mStatus == null) return;
        if (getParent() == null) {
            show(mStatus);
            return;
        }
        removeCallbacks(mPlaceAgain);
        post(mPlaceAgain);
    }

    /** The top bar drew a step of its fade, or has gone. */
    public void topBarFades() {
        if (!mInTopBar) return;
        float alpha = mPlace.topAlpha();
        if (alpha > 0f) mCard.setAlpha(alpha);
        else place();
    }

    /** Whether there is a status to show, on screen now or making way: its place is taken. */
    public boolean hasStatus() {
        return mStatus != null;
    }

    private boolean open() {
        View bar = mPlace.bar();
        ViewGroup host = WindowLayers.host(id -> bar.getRootView().findViewById(id), WindowLayer.CHROME);
        if (host == null) return false;
        mHost = host;
        mBar = bar;
        host.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        bar.addOnLayoutChangeListener(mFollow);
        host.addOnLayoutChangeListener(mFollow);
        return true;
    }

    /** Takes the pill off the screen, and lets its glass go. */
    public void close() {
        removeCallbacks(mPlaceAgain);
        if (mBar != null) mBar.removeOnLayoutChangeListener(mFollow);
        if (mHost != null) mHost.removeOnLayoutChangeListener(mFollow);
        mBar = null;
        mHost = null;
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        mCard.setBackground(null);
    }

    private void place() {
        ViewGroup host = mHost;
        View bar = mBar;
        if (host == null || bar == null || mStatus == null || host.getWidth() <= 0) return;
        boolean home = mPlace.homeInFront();
        // It goes with the top bar it stands in.
        if (mInTopBar && !home && mPlace.topLeaving()) return;
        mInTopBar = false;
        mCard.setAlpha(1f);
        if (mPlace.away()) {
            mCard.setVisibility(GONE);
            return;
        }
        host.getLocationInWindow(mAt);
        int hostLeft = mAt[0];
        int hostTop = mAt[1];
        int gap = dp(GAP_DP);
        mText.setTextSize(home ? 15f : 13f);
        int close = dp(home ? HOME_HEIGHT_DP : TOP_BAR_HEIGHT_DP);
        int bare = dp(PAD_DP) + dp(GLYPH_DP) + close;
        boolean inRoom = !home && mPlace.topRoom(mRoom);
        // What it is about, wherever that fits; the top bar's short words where it does not.
        String text = SetupProgress.text(getContext(), mStatus);
        if (!home && (!inRoom || widthOf(text, bare) > mRoom.width() - 2 * gap))
            text = SetupProgress.shortText(getContext(), mStatus);
        if (!TextUtils.equals(mText.getText(), text)) mText.setText(text);
        int full = widthOf(text, bare);
        int width;
        int height;
        int left;
        int top;
        if (home) {
            Rect rest = TipCardView.restIn(host, bar);
            int barLeft = rest.left;
            int barTop = rest.top;
            boolean rail = bar.getHeight() > bar.getWidth();
            height = Math.max(dp(HOME_HEIGHT_DP), mText.getLineHeight() + gap);
            width = Math.min(full, host.getWidth() - 2 * gap);
            if (rail) {
                boolean right = barLeft + bar.getWidth() / 2 > host.getWidth() / 2;
                width = Math.min(width, (right ? barLeft : host.getWidth() - barLeft - bar.getWidth()) - 2 * gap);
                left = right ? barLeft - gap - width : barLeft + bar.getWidth() + gap;
                top = barTop + bar.getHeight() - height;
            } else {
                left = Math.max(gap, Math.min(host.getWidth() - width - gap, barLeft + (bar.getWidth() - width) / 2));
                top = barTop - gap - height;
            }
        } else if (inRoom && mRoom.width() - 2 * gap
                >= (mStatus.kind == SetupStatus.Kind.READY ? full : bare)) {
            // In the top bar's free room: the words where they fit, the sign alone where not. Good
            // news is its words: a tick on its own says nothing, so it waits for Home.
            mInTopBar = true;
            mCard.setAlpha(mPlace.topAlpha());
            width = full <= mRoom.width() - 2 * gap ? full : bare;
            height = Math.min(mRoom.height(), dp(TOP_BAR_HEIGHT_DP));
            left = mRoom.centerX() - width / 2 - hostLeft;
            top = mRoom.centerY() - height / 2 - hostTop;
        } else {
            // Only a terminal's own lines are left to stand on: Home and Settings say it.
            mCard.setVisibility(GONE);
            return;
        }
        mText.setVisibility(width > bare ? VISIBLE : GONE);
        LinearLayout.LayoutParams closeAt = (LinearLayout.LayoutParams) mClose.getLayoutParams();
        LayoutParams at = (LayoutParams) mCard.getLayoutParams();
        mCard.setVisibility(VISIBLE);
        if (at.width == width && at.height == height && at.leftMargin == left && at.topMargin == top
            && closeAt.width == close) return;
        closeAt.width = close;
        int inset = Math.max(0, (close - dp(CLOSE_ICON_DP)) / 2);
        mClose.setPadding(inset, 0, inset, 0);
        at.width = width;
        at.height = height;
        at.leftMargin = left;
        at.topMargin = top;
        mCard.requestLayout();
    }

    /** The pill's width with {@code text} beside its {@code bare} sign and ×. */
    private int widthOf(@NonNull String text, int bare) {
        return Math.min(dp(MAX_WIDTH_DP),
            bare + mText.getPaddingLeft() + (int) Math.ceil(mText.getPaint().measureText(text)) + 1);
    }

    /** The size the glass was last cut for. */
    private int mDressedWidth, mDressedHeight;

    /** The glass is cut for the pill's size, never from inside the layout pass. */
    private void dress() {
        if (mCard.getWidth() <= 0 || mCard.getHeight() <= 0 || getParent() == null) return;
        if (mCard.getBackground() != null && mDressedWidth == mCard.getWidth()
            && mDressedHeight == mCard.getHeight()) return;
        mDressedWidth = mCard.getWidth();
        mDressedHeight = mCard.getHeight();
        float radius = mCard.getHeight() / 2f;
        Drawable glass = mStyle.glass(radius, mCard);
        if (glass == null) {
            GradientDrawable plain = new GradientDrawable();
            plain.setCornerRadius(radius);
            plain.setColor(ColorUtils.setAlphaComponent(0xFF1B1B1F, 0xE6));
            glass = plain;
        }
        mCard.setBackground(glass);
        mCard.setClipToOutline(true);
        mCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        ink();
    }

    /** The words and signs take the ink that reads where the pill stands. */
    private void ink() {
        int ink = mCard.getWidth() > 0 ? mStyle.inkAt(mCard) : mStyle.ink();
        mText.setTextColor(ink);
        mGlyph.setColorFilter(ink);
        mClose.setColorFilter(ColorUtils.setAlphaComponent(ink, 220));
    }

    @Nullable
    private Drawable tinted(int res) {
        Drawable drawable = ContextCompat.getDrawable(getContext(), res);
        return drawable == null ? null : drawable.mutate();
    }

    private int dp(float value) {
        return Math.round(value * mDensity);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Laid out and about to be drawn: the words never show a frame before their glass.
        com.termux.app.window.FirstLayout.beforeNextDraw(mCard, this::dress);
    }
}
