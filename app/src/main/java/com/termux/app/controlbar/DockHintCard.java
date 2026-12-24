package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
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
 * The card a held Dock button raises over itself ({@link DockHintText}): its name, what it does, in
 * words and for some in pictures ({@link DockPreview}), and one row. The pictures play once as the card
 * comes and again at a tap; that runs nothing the button does. The finger that raised it is still the Dock's, so the Dock hands its moves here: on the
 * row (or anywhere on the card, when the row holds the button) the row lights. Lifted elsewhere,
 * the card stays a while for a tap; a press outside it takes it down.
 *
 * <p>A screen reader asks for the same card with no finger on the Dock ({@code gone} given): it is
 * read out, stays until its row, Back or a press outside takes it down, and then says so.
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
    /** Room over and under the words inside a screen reader's outline. */
    private static final float AIR_DP = 4f;
    private static final float ROW_DP = 44f;
    private static final float GAP_DP = 10f;
    private static final float EDGE_DP = 12f;
    /** The play again button and its icon. */
    private static final float REPLAY_DP = 40f;
    private static final float REPLAY_ICON_DP = 20f;

    @NonNull private final View mOwner;
    @NonNull private final Listener mListener;
    @NonNull private final Runnable mExpire = this::dismiss;
    @NonNull private final Rect mHit = new Rect();
    @NonNull private final int[] mAt = new int[2];
    @Nullable private PopupWindow mPopup;
    @Nullable private DockHintText mHint;
    @Nullable private View mCard;
    @Nullable private TextView mRow;
    @Nullable private DockPreviewView mPictures;
    /** The finger is on the pictures: lifted there, they play again. */
    private boolean mOnPictures;
    /** The finger has held the button from here: its lift takes the card down. */
    private boolean mHeld;
    /** Told once a card that was asked for is down; null for a finger's. */
    @Nullable private Runnable mGone;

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

    @VisibleForTesting
    @Nullable
    DockPreviewView pictures() {
        return mPictures;
    }

    /**
     * Shows {@code hint} clear of {@code cell} (on screen): over it, under it for a bar at the top of
     * the screen, beside it down a rail. {@code gone}: a screen reader asked, and this runs once the
     * card is down; null for a finger's. False when it could not be shown.
     */
    boolean show(@NonNull DockHintText hint, @NonNull Rect cell, boolean rail, @Nullable Runnable gone) {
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
        int air = Math.round(AIR_DP * density);

        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, pad - air, 0, pad / 2);
        DockPreviewView pictures = hint.preview == null ? null : new DockPreviewView(context, hint.preview);
        // One node for the words, so that a screen reader's outline goes round all that it reads.
        LinearLayout said = new LinearLayout(context);
        said.setOrientation(LinearLayout.VERTICAL);
        said.setPadding(0, air, 0, air);
        said.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        body.addView(said);
        TextView title = words(context, hint.title, M3.onSurface(context), 15f, true, pad);
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        said.addView(title);
        StringBuilder spoken = new StringBuilder(hint.title);
        for (CharSequence line : new CharSequence[] {hint.line, hint.up}) {
            if (line == null || line.length() == 0) continue;
            TextView words = words(context, line, M3.onSurfaceVariant(context), 13f, false, pad);
            words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            spoken.append(". ").append(line);
            said.addView(words);
        }
        said.setContentDescription(spoken);
        if (pictures != null) {
            LinearLayout.LayoutParams picturesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            picturesParams.setMargins(pad, pad - air, pad, 0);
            body.addView(pictures, picturesParams);
            pictures.setOnClickListener(v -> replay());
        }
        TextView row = words(context, hint.row, MaterialColors.getColor(mOwner,
            androidx.appcompat.R.attr.colorPrimary, M3.onSurface(context)), 14f, true, pad / 2);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(PhysicalSurfaceViews.rowStateLayer(context,
            PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED)));
        // A repeat needs the finger that raised the card; the others take a tap once it has lifted.
        if (!hint.holds || hint.locks) row.setOnClickListener(v -> choose());
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.round(ROW_DP * density));
        rowParams.setMargins(pad / 2, pad / 2 - (pictures == null ? air : 0), pad / 2, 0);
        body.addView(row, rowParams);

        Rect over = new Rect(cell);
        if (host != null) {
            // A layer popup places in the window's coordinates, a window popup on the screen's.
            mOwner.getLocationOnScreen(mAt);
            int screenX = mAt[0];
            int screenY = mAt[1];
            mOwner.getLocationInWindow(mAt);
            over.offset(mAt[0] - screenX, mAt[1] - screenY);
        }
        int widest = Math.max(1, Math.min(Math.round(WIDTH_DP * density), viewport.width() - 2 * edge));
        ImageView replay = pictures == null || !pictures.moves() ? null : replayButton(context, density);
        int replaySize = Math.round(REPLAY_DP * density);
        // The title ends short of the button in the card's corner.
        if (replay != null) title.setPaddingRelative(pad, 0, replaySize, 0);
        measure(body, widest, pictures != null);
        if (pictures != null && body.getMeasuredHeight() > room(over, viewport, edge, gap, rail)) {
            // A short screen with the keyboard up: the words alone, clear of the finger.
            body.removeView(pictures);
            title.setPaddingRelative(pad, 0, pad, 0);
            rowParams.topMargin -= air;
            pictures = null;
            replay = null;
            measure(body, widest, false);
        }
        int width = body.getMeasuredWidth();
        int height = body.getMeasuredHeight();

        PopupGlass.Look trmx = PopupGlass.trmxLook(context, surface);
        PopupGlass.Look look = trmx == null ? new PopupGlass.Look(100, 0, 0, 20f * density, surface) : trmx;
        PopupGlass glass = new PopupGlass(context, mOwner, look, PopupGlassPolicy.kind(layered, look.blurDp));
        FrameLayout slab = glass.root();
        slab.addView(body, new FrameLayout.LayoutParams(width, height));
        if (replay != null) {
            // Level with the title, its icon ending where the words do; over the body, so that all of it takes a touch.
            FrameLayout.LayoutParams replayParams = new FrameLayout.LayoutParams(replaySize, replaySize,
                Gravity.TOP | Gravity.END);
            replayParams.topMargin = Math.max(0, pad + (title.getMeasuredHeight() - replaySize) / 2);
            replayParams.setMarginEnd(pad - replay.getPaddingRight());
            slab.addView(replay, replayParams);
        }
        PopupWindow popup = layered ? new LayerPopupWindow(mOwner, slab, width, height)
            : new PopupWindow(slab, width, height, false);
        if (layered) popup.setBackgroundDrawable(null);
        // Not focusable under a finger: the keyboard and the terminal under it keep what they have.
        // Asked for, it takes Back, and gives the focus back as it goes.
        popup.setFocusable(gone != null);
        if (gone != null) androidx.core.view.ViewCompat.setAccessibilityPaneTitle(slab, hint.title);
        row.setFocusable(gone != null);
        popup.setOutsideTouchable(true);
        popup.setOnDismissListener(() -> {
            if (mPopup == popup) forget();
        });

        mPopup = popup;
        mHint = hint;
        mCard = slab;
        mRow = row;
        mPictures = pictures;
        mOnPictures = false;
        mHeld = false;
        mGone = gone;
        int[] at = place(width, height, over, viewport, edge, gap, rail);
        popup.showAtLocation(mOwner, Gravity.TOP | Gravity.LEFT, at[0], at[1]);
        if (gone == null) slab.announceForAccessibility(spoken);
        else said.post(() -> said.performAccessibilityAction(
            android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null));
        if (pictures != null) pictures.play();
        return true;
    }

    /** As wide as its words need, {@code widest} at most; with pictures, that wide. */
    private static void measure(@NonNull View body, int widest, boolean pictures) {
        body.measure(View.MeasureSpec.makeMeasureSpec(widest,
                pictures ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    }

    /** The most a card can be tall and still stand clear of {@code cell} ({@link #place}). */
    @VisibleForTesting
    static int room(@NonNull Rect cell, @NonNull Rect viewport, int edge, int gap, boolean rail) {
        if (rail) return viewport.height() - 2 * edge;
        return Math.max(cell.top - gap - viewport.top, viewport.bottom - cell.bottom - gap) - edge;
    }

    @NonNull
    private ImageView replayButton(@NonNull Context context, float density) {
        ImageView replay = new ImageView(context);
        replay.setImageResource(com.termux.R.drawable.ic_ms_restart_alt);
        replay.setImageTintList(android.content.res.ColorStateList.valueOf(M3.onSurfaceVariant(context)));
        int inner = Math.round((REPLAY_DP - REPLAY_ICON_DP) / 2f * density);
        replay.setPadding(inner, inner, inner, inner);
        replay.setContentDescription(context.getString(com.termux.R.string.dock_hint_replay));
        replay.setBackground(PhysicalSurfaceViews.rowStateLayer(context,
            PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED)));
        replay.setOnClickListener(v -> replay());
        return replay;
    }

    /** The pictures play again, and the card stays for them. */
    private void replay() {
        DockPreviewView pictures = mPictures;
        if (!isShowing() || pictures == null) return;
        pictures.play();
        mOwner.removeCallbacks(mExpire);
        if (mGone == null) mOwner.postDelayed(mExpire, stayMs());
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
        boolean on = under(hint.holds ? card : row, rawX, rawY);
        if (on && hint.holds) mHeld = true;
        row.setPressed(on || mHeld);
        mOnPictures = mPictures != null && under(mPictures, rawX, rawY);
        return on || mOnPictures;
    }

    private boolean under(@NonNull View zone, float rawX, float rawY) {
        zone.getLocationOnScreen(mAt);
        mHit.set(mAt[0], mAt[1], mAt[0] + zone.getWidth(), mAt[1] + zone.getHeight());
        return mHit.contains((int) rawX, (int) rawY);
    }

    /**
     * The finger lifted: a row under it is chosen, pictures under it play again, a held button's card
     * goes, else the card stays a while.
     */
    void lift() {
        DockHintText hint = mHint;
        TextView row = mRow;
        if (!isShowing() || hint == null || row == null) return;
        if (mHeld) {
            dismiss();
        } else if (row.isPressed()) {
            choose();
        } else if (mOnPictures) {
            mOnPictures = false;
            replay();
        } else {
            mOwner.postDelayed(mExpire, stayMs());
        }
    }

    /** {@link #STAY_MS}, or what the user's accessibility settings ask for, once the pictures have played. */
    private long stayMs() {
        return wordsStayMs() + (mPictures == null ? 0L : mPictures.playMs());
    }

    private long wordsStayMs() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return STAY_MS;
        android.view.accessibility.AccessibilityManager access =
            mOwner.getContext().getSystemService(android.view.accessibility.AccessibilityManager.class);
        return access == null ? STAY_MS : access.getRecommendedTimeoutMillis((int) STAY_MS,
            android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT
                | android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS);
    }

    private void choose() {
        DockHintText hint = mHint;
        // Edit Dock takes the screen reader with it.
        if (hint != null && !hint.locks) leave();
        else dismiss();
        if (hint != null) mListener.onRow(hint);
    }

    void dismiss() {
        PopupWindow popup = mPopup;
        forget();
        if (popup != null && popup.isShowing()) popup.dismiss();
    }

    /** Down, for something else the screen reader went on to: it is not taken back to the button. */
    void leave() {
        mGone = null;
        dismiss();
    }

    private void forget() {
        mOwner.removeCallbacks(mExpire);
        mPopup = null;
        mHint = null;
        mCard = null;
        mRow = null;
        mPictures = null;
        mOnPictures = false;
        mHeld = false;
        Runnable gone = mGone;
        mGone = null;
        if (gone != null) mOwner.post(gone);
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
