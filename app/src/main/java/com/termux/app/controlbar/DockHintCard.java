package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.google.android.material.color.MaterialColors;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.launcher.popup.ConfirmCard;
import com.termux.app.launcher.popup.LayerPopupWindow;
import com.termux.app.launcher.popup.PopupGlass;
import com.termux.app.launcher.popup.PopupGlassPolicy;
import com.termux.app.material.M3;
import com.termux.app.window.WindowLayers;

/**
 * The card a held Dock button raises over itself ({@link DockHintText}): its name, what it does and
 * one row. The finger that raised it is still the Dock's, so the Dock hands its moves here: on the
 * row (or anywhere on the card, when the row holds the button) the row lights. Lifted elsewhere,
 * the card stays a while for a tap; a press outside it takes it down.
 */
final class DockHintCard {

    /** What the row does. */
    interface Listener {
        void onRow(@NonNull DockHintText hint);
    }

    /** How long the card stays once the finger has lifted, in ms. */
    static final long STAY_MS = 4000L;
    private static final float WIDTH_DP = 264f;
    private static final float PAD_DP = 14f;
    private static final float ROW_DP = 44f;
    private static final float GAP_DP = 10f;
    private static final float EDGE_DP = 12f;

    @NonNull private final View mOwner;
    @NonNull private final Listener mListener;
    @NonNull private final Runnable mExpire = this::dismiss;
    @NonNull private final Rect mHit = new Rect();
    @NonNull private final int[] mAt = new int[2];
    @Nullable private PopupWindow mPopup;
    @Nullable private DockHintText mHint;
    @Nullable private View mCard;
    @Nullable private TextView mRow;
    /** The finger has held the button from here: its lift takes the card down. */
    private boolean mHeld;

    DockHintCard(@NonNull View owner, @NonNull Listener listener) {
        mOwner = owner;
        mListener = listener;
    }

    boolean isShowing() {
        return mPopup != null && mPopup.isShowing();
    }

    @VisibleForTesting
    @Nullable
    DockHintText hint() {
        return isShowing() ? mHint : null;
    }

    /**
     * Shows {@code hint} clear of {@code cell} (on screen): over it, under it for a bar at the top of
     * the screen, beside it down a rail. False when it could not be shown.
     */
    boolean show(@NonNull DockHintText hint, @NonNull Rect cell, boolean rail) {
        dismiss();
        if (!mOwner.isAttachedToWindow()) return false;
        Context context = mOwner.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int surface = MaterialColors.getColor(mOwner,
            com.google.android.material.R.attr.colorSurfaceContainerHigh, android.graphics.Color.DKGRAY);
        boolean layered = PopupGlassPolicy.hostedInLayer(WindowLayers.layerOf(mOwner));
        ViewGroup host = layered
            ? WindowLayers.host(mOwner.getRootView()::findViewById, PopupGlassPolicy.LAYER) : null;
        Rect viewport = ConfirmCard.viewport(mOwner, host);
        int edge = Math.round(EDGE_DP * density);
        int gap = Math.round(GAP_DP * density);
        int pad = Math.round(PAD_DP * density);

        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, pad, 0, pad / 2);
        body.addView(words(context, hint.title, M3.onSurface(context), 15f, true, pad));
        if (hint.line.length() > 0) body.addView(words(context, hint.line, M3.onSurfaceVariant(context), 13f, false, pad));
        if (hint.up != null) body.addView(words(context, hint.up, M3.onSurfaceVariant(context), 13f, false, pad));
        TextView row = words(context, hint.row, MaterialColors.getColor(mOwner,
            androidx.appcompat.R.attr.colorPrimary, M3.onSurface(context)), 14f, true, pad / 2);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(PhysicalSurfaceViews.rowStateLayer(context,
            PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED)));
        // A repeat needs the finger that raised the card; the others take a tap once it has lifted.
        if (!hint.holds || hint.locks) row.setOnClickListener(v -> choose());
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.round(ROW_DP * density));
        rowParams.setMargins(pad / 2, pad / 2, pad / 2, 0);
        body.addView(row, rowParams);

        int widest = Math.max(1, Math.min(Math.round(WIDTH_DP * density), viewport.width() - 2 * edge));
        body.measure(View.MeasureSpec.makeMeasureSpec(widest, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int width = body.getMeasuredWidth();
        int height = body.getMeasuredHeight();

        PopupGlass.Look trmx = PopupGlass.trmxLook(context, surface);
        PopupGlass.Look look = trmx == null ? new PopupGlass.Look(100, 0, 0, 20f * density, surface) : trmx;
        PopupGlass glass = new PopupGlass(context, mOwner, look, PopupGlassPolicy.kind(layered, look.blurDp));
        FrameLayout slab = glass.root();
        slab.addView(body, new FrameLayout.LayoutParams(width, height));
        PopupWindow popup = layered ? new LayerPopupWindow(mOwner, slab, width, height)
            : new PopupWindow(slab, width, height, false);
        if (layered) popup.setBackgroundDrawable(null);
        // Never focusable: the keyboard and the terminal under it keep what they have.
        popup.setFocusable(false);
        popup.setOutsideTouchable(true);
        popup.setOnDismissListener(() -> {
            if (mPopup == popup) forget();
        });

        Rect over = new Rect(cell);
        if (host != null) {
            // A layer popup places in the window's coordinates, a window popup on the screen's.
            mOwner.getLocationOnScreen(mAt);
            int screenX = mAt[0];
            int screenY = mAt[1];
            mOwner.getLocationInWindow(mAt);
            over.offset(mAt[0] - screenX, mAt[1] - screenY);
        }
        mPopup = popup;
        mHint = hint;
        mCard = slab;
        mRow = row;
        mHeld = false;
        int[] at = place(width, height, over, viewport, edge, gap, rail);
        popup.showAtLocation(mOwner, Gravity.TOP | Gravity.LEFT, at[0], at[1]);
        slab.announceForAccessibility(hint.title + ". " + hint.line);
        return true;
    }

    /**
     * Where a card {@code width} by {@code height} stands clear of {@code cell}: over it, or under
     * it where there is no room over; {@code rail}: on the side with more room. Kept {@code edge}
     * inside {@code viewport}. {x, y}.
     */
    @VisibleForTesting
    @NonNull
    static int[] place(int width, int height, @NonNull Rect cell, @NonNull Rect viewport, int edge, int gap,
                       boolean rail) {
        int x;
        int y;
        if (rail) {
            boolean left = cell.centerX() > viewport.centerX();
            x = left ? cell.left - gap - width : cell.right + gap;
            y = cell.centerY() - height / 2;
        } else {
            x = cell.centerX() - width / 2;
            y = cell.top - gap - height;
            if (y < viewport.top + edge) y = cell.bottom + gap;
        }
        x = Math.max(viewport.left + edge, Math.min(x, viewport.right - edge - width));
        y = Math.max(viewport.top + edge, Math.min(y, viewport.bottom - edge - height));
        return new int[] {x, y};
    }

    /** The finger is at ({@code rawX}, {@code rawY}): lights the row under it; whether it is there. */
    boolean move(float rawX, float rawY) {
        DockHintText hint = mHint;
        TextView row = mRow;
        View card = mCard;
        if (!isShowing() || hint == null || row == null || card == null) return false;
        View zone = hint.holds ? card : row;
        zone.getLocationOnScreen(mAt);
        mHit.set(mAt[0], mAt[1], mAt[0] + zone.getWidth(), mAt[1] + zone.getHeight());
        boolean on = mHit.contains((int) rawX, (int) rawY);
        if (on && hint.holds) mHeld = true;
        row.setPressed(on || mHeld);
        return on;
    }

    /** The finger lifted: a row under it is chosen, a held button's card goes, else the card stays a while. */
    void lift() {
        DockHintText hint = mHint;
        TextView row = mRow;
        if (!isShowing() || hint == null || row == null) return;
        if (mHeld) {
            dismiss();
        } else if (row.isPressed()) {
            choose();
        } else {
            mOwner.postDelayed(mExpire, stayMs());
        }
    }

    private long stayMs() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return STAY_MS;
        android.view.accessibility.AccessibilityManager access =
            mOwner.getContext().getSystemService(android.view.accessibility.AccessibilityManager.class);
        return access == null ? STAY_MS : access.getRecommendedTimeoutMillis((int) STAY_MS,
            android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT
                | android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS);
    }

    private void choose() {
        DockHintText hint = mHint;
        dismiss();
        if (hint != null) mListener.onRow(hint);
    }

    void dismiss() {
        PopupWindow popup = mPopup;
        forget();
        if (popup != null && popup.isShowing()) popup.dismiss();
    }

    private void forget() {
        mOwner.removeCallbacks(mExpire);
        mPopup = null;
        mHint = null;
        mCard = null;
        mRow = null;
        mHeld = false;
    }

    @NonNull
    private static TextView words(@NonNull Context context, @NonNull CharSequence text, int color, float sp,
                                  boolean strong, int sidePx) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (strong) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setPadding(sidePx, 0, sidePx, 0);
        return view;
    }
}
