package com.termux.app.tiling.desktop;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.launcher.popup.LayerPopupWindow;
import com.termux.app.launcher.popup.PopupGlass;
import com.termux.app.launcher.popup.PopupGlassPolicy;
import com.termux.app.window.WindowLayers;

/**
 * What floats off a pane's titlebar (spec {@code terl-title-bar-2026-12-02.md}, decisions 6 and 7):
 * the pill's buttons (settings for an app that has them, minimise, maximise, float, close) or a
 * tab's Close pill. Real popup glass held legible in every Look
 * ({@link PopupGlass#trmxLook}): Live in the {@link PopupGlassPolicy#LAYER} host of the launcher's window,
 * the solid Tint card where there is no Live picture. One slab carries every button, so it takes
 * one Live slot. It goes on a tap anywhere else, Back, {@link #IDLE_MS} without a touch, or once a
 * button is used.
 */
final class PaneButtons {

    /** How long the buttons stay without a touch, in ms. */
    static final long IDLE_MS = 3000L;
    /** A button's glyph, in dp. */
    static final float GLYPH_DP = 16f;
    /** How far a lit button's circle stands inside the pill's edge. */
    static final float LIT_INSET_DP = 3f;

    /** What a button press asks for. */
    interface Press {
        void onPress(@NonNull TilingTabStrip.Button button);
    }

    /**
     * A drag that starts on a Move button: it begins once, at the finger's screen position, and
     * every event of the touch (moves, the lift or cancel) is passed on, for the carry that follows.
     */
    interface Drag {
        void begin(float rawX, float rawY);

        void touch(@NonNull MotionEvent ev);
    }

    /** The grow out of the pill and the shrink back into it, in ms. */
    static final long GROW_MS = 150L;

    @NonNull private final View mOwner;
    @Nullable private PopupWindow mPopup;
    /** The open popup's Move handle, so a dismiss mid-drag can end its carry. */
    @Nullable private MoveTouch mMove;
    @NonNull private final Runnable mIdle = this::dismissAnimated;
    private final int[] mAt = new int[2];
    private final int[] mBounds = new int[2];
    @Nullable private View mSlab;
    @Nullable private View mRow;
    @Nullable private float[] mGrow;
    private boolean mClosing;

    /**
     * The slab's x is the owner's physical left plus the box's, so it is anchored to the physical left:
     * START would mirror it under a right-to-left layout.
     */
    static final int POPUP_GRAVITY = Gravity.TOP | Gravity.LEFT;

    PaneButtons(@NonNull View owner) {
        mOwner = owner;
    }

    /** Whether the slab, row or grow numbers are still held, for tests. */
    boolean holdsContent() {
        return mSlab != null || mRow != null || mGrow != null;
    }

    boolean isShowing() {
        return mPopup != null && mPopup.isShowing();
    }

    /**
     * Shows {@code buttons} at {@code box} (the owner's coordinates, px), grown out of {@code from}
     * (the pill's box) in one short ease; {@code maximised} names Maximise as Restore, and
     * {@code swipesToProgram} lights Swipes. A press goes to {@code press} after the buttons go; a
     * Move button in {@code buttons} carries by {@code drag} (it does nothing when tapped).
     */
    void show(@NonNull TitleBar.Box box, @NonNull TitleBar.Box from, @NonNull TilingTabStrip.Button[] buttons,
              boolean maximised, boolean swipesToProgram, @NonNull Press press, @Nullable Drag drag) {
        dismiss();
        Context context = mOwner.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int size = Math.round(TitleBar.BUTTON_DP * density);
        int gap = Math.round(TitleBar.BUTTON_GAP_DP * density);
        int width = rowWidthPx(density, buttons.length);
        int height = Math.round(box.height());
        int ink = com.google.android.material.color.MaterialColors.getColor(mOwner,
            com.google.android.material.R.attr.colorOnSurface, Color.WHITE);
        int surface = com.google.android.material.color.MaterialColors.getColor(mOwner,
            com.google.android.material.R.attr.colorSurfaceContainerHigh, Color.DKGRAY);
        boolean layered = PopupGlassPolicy.hostedInLayer(WindowLayers.layerOf(mOwner));
        PopupGlass.Look trmxLook = PopupGlass.trmxLook(context, surface);
        // A capsule: the slab's corner is half its height whatever the sheets' corner is.
        PopupGlass.Look look = trmxLook == null
            ? new PopupGlass.Look(100, 0, 0, size / 2f, surface)
            : new PopupGlass.Look(trmxLook.opacityPercent, trmxLook.blurDp, trmxLook.grainPercent,
                size / 2f, trmxLook.tintRgb);
        PopupGlass glass = new PopupGlass(context, mOwner, look,
            PopupGlassPolicy.kind(layered, look.blurDp));
        LinearLayout row = new LinearLayout(context) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                // A touch on the buttons keeps them: the idle wait starts again.
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) restartIdle();
                return super.dispatchTouchEvent(ev);
            }
        };
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < buttons.length; i++) {
            TilingTabStrip.Button button = buttons[i];
            ImageView glyph = new ImageView(context);
            glyph.setImageResource(glyphOf(button));
            glyph.setImageTintList(ColorStateList.valueOf(ink));
            glyph.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            glyph.setContentDescription(context.getString(nameOf(button, maximised, swipesToProgram)));
            glyph.setBackground(com.termux.app.chrome.surface.PhysicalSurfaceViews.rowStateLayer(context,
                com.termux.app.chrome.surface.PhysicalSurfaceViews.spec(context,
                    com.termux.app.chrome.surface.PhysicalSurface.Level.RAISED)));
            if (button == TilingTabStrip.Button.SWIPES && swipesToProgram) {
                // On, it is lit as a card's parts are, clear of the pill's rim.
                int accent = com.termux.app.wall.BorderGrabber.accent(context);
                android.graphics.drawable.GradientDrawable lit = new android.graphics.drawable.GradientDrawable();
                lit.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                lit.setColor(accent);
                glyph.setBackground(new android.graphics.drawable.InsetDrawable(lit,
                    Math.round(LIT_INSET_DP * density)));
                glyph.setImageTintList(ColorStateList.valueOf(com.termux.app.controlbar.WindowPips.onAccent(accent)));
            }
            // After the background: an inset one brings its own padding.
            int pad = Math.max(0, Math.round((TitleBar.BUTTON_DP - GLYPH_DP) * density / 2f));
            glyph.setPadding(pad, pad, pad, pad);
            if (button == TilingTabStrip.Button.MOVE) {
                MoveTouch move = new MoveTouch(drag, ViewConfiguration.get(context).getScaledTouchSlop());
                mMove = move;
                glyph.setOnTouchListener(move);
            } else {
                glyph.setOnClickListener(v -> {
                    dismiss();
                    press.onPress(button);
                });
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
            if (i > 0) params.leftMargin = gap;
            row.addView(glyph, params);
        }
        FrameLayout slab = glass.root();
        slab.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        PopupWindow popup = layered ? new LayerPopupWindow(mOwner, slab, width, height)
            : new PopupWindow(slab, width, height, true);
        // Only the rounded glass draws: a layer popup takes the theme's popup background, a square behind it.
        if (layered) popup.setBackgroundDrawable(null);
        popup.setFocusable(true);
        popup.setOutsideTouchable(true);
        popup.setOnDismissListener(() -> {
            mOwner.removeCallbacks(mIdle);
            // A dismiss mid-drag (Back, a touch outside, the strip let go) sends the handle no UP:
            // the carry it holds is cancelled here, or the desktop stays mid-carry.
            MoveTouch move = mMove;
            mMove = null;
            if (move != null) move.abandon();
            if (mPopup == popup) {
                // Dismissed from outside (Back, a tap elsewhere): the slab and its row go with it.
                if (mSlab != null) mSlab.animate().cancel();
                if (mRow != null) mRow.animate().cancel();
                mSlab = null;
                mRow = null;
                mGrow = null;
                mClosing = false;
                mPopup = null;
            }
            // However it went (a tap elsewhere, Back, idle, a press): the pill is drawn again, dim.
            mOwner.invalidate();
        });
        mPopup = popup;
        mSlab = slab;
        mRow = row;
        mClosing = false;
        // The slab stays inside the host that places it: the layer host (window coordinates) for a
        // layer popup, else the pane on the screen (a plain popup places in screen coordinates).
        ViewGroup host = layered
            ? WindowLayers.host(mOwner.getRootView()::findViewById, PopupGlassPolicy.LAYER) : null;
        int viewportLeft;
        int viewport;
        if (host != null) {
            mOwner.getLocationInWindow(mAt);
            host.getLocationInWindow(mBounds);
            viewportLeft = mBounds[0];
            viewport = host.getWidth();
        } else {
            mOwner.getLocationOnScreen(mAt);
            mOwner.getRootView().getLocationOnScreen(mBounds);
            viewportLeft = mBounds[0];
            viewport = mOwner.getRootView().getWidth();
        }
        if (viewport <= 0) {
            viewportLeft = 0;
            viewport = context.getResources().getDisplayMetrics().widthPixels;
        }
        int x = fitLeft(mAt[0] + Math.round(box.left), width, viewportLeft, viewport);
        // Grow and shrink run between the pill and the box the slab really fills.
        float left = x - mAt[0];
        mGrow = TitleBar.growFrom(from, new TitleBar.Box(left, box.top, left + width, box.top + height));
        popup.showAtLocation(mOwner, POPUP_GRAVITY, x, mAt[1] + Math.round(box.top));
        grow();
        restartIdle();
    }

    /**
     * The row's width, px: the buttons and gaps as the row rounds them one by one, so the popup
     * never comes up short of what its children need at a fractional density.
     */
    static int rowWidthPx(float density, int count) {
        int n = Math.max(1, count);
        int size = Math.round(TitleBar.BUTTON_DP * density);
        int gap = Math.round(TitleBar.BUTTON_GAP_DP * density);
        return n * size + (n - 1) * gap;
    }

    /**
     * {@code left} of a slab {@code width} wide moved inside the viewport that starts at
     * {@code viewportLeft} and is {@code viewportWidth} wide (the viewport's left wins when the slab is too wide).
     */
    static int fitLeft(int left, int width, int viewportLeft, int viewportWidth) {
        return Math.max(viewportLeft, Math.min(left, viewportLeft + viewportWidth - width));
    }

    /** One short ease from the pill's box to the slab (its outline and bounds), the glyphs fading in after. */
    private void grow() {
        View slab = mSlab;
        View row = mRow;
        float[] g = mGrow;
        if (slab == null || row == null || g == null) return;
        slab.setPivotX(0f);
        slab.setPivotY(0f);
        slab.setScaleX(g[0]);
        slab.setScaleY(g[1]);
        slab.setTranslationX(g[2]);
        slab.setTranslationY(g[3]);
        row.setAlpha(0f);
        slab.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f).setDuration(GROW_MS)
            .setInterpolator(new DecelerateInterpolator()).start();
        row.animate().alpha(1f).setStartDelay(GROW_MS / 2).setDuration(GROW_MS / 2).start();
    }

    /**
     * A touch on Move: a drag past the slop carries at once; the buttons hide while it does and go at
     * its end. It follows the pointer that went down alone: another finger neither steers nor lifts
     * the drop, and the first finger leaving while others stay ends the carry as a cancel (nothing
     * is dropped).
     */
    final class MoveTouch implements View.OnTouchListener {
        @Nullable private final Drag mDrag;
        private final int mSlop;
        private float mDownX;
        private float mDownY;
        private int mPointerId = -1;
        private float mLastRawX;
        private float mLastRawY;
        private boolean mDragging;

        MoveTouch(@Nullable Drag drag, int slop) {
            mDrag = drag;
            mSlop = slop;
        }

        @Override
        public boolean onTouch(View v, MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                mDownX = ev.getRawX();
                mDownY = ev.getRawY();
                mPointerId = ev.getPointerId(0);
                mDragging = false;
                v.setPressed(true);
                return true;
            }
            if (mPointerId < 0) return true;
            if (action == MotionEvent.ACTION_POINTER_DOWN) return true;
            if (action == MotionEvent.ACTION_POINTER_UP) {
                // Another finger lifting changes nothing; the first one leaving ends the touch as a cancel.
                if (ev.getPointerId(ev.getActionIndex()) != mPointerId) return true;
                finish(v, true);
                return true;
            }
            // Only the first finger's events steer: the tracked pointer is pointer 0 while it is down.
            if (ev.getPointerId(0) != mPointerId) return true;
            if (mDrag == null) {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) finish(v, false);
                return true;
            }
            if (!mDragging && action == MotionEvent.ACTION_MOVE) {
                float dx = ev.getRawX() - mDownX;
                float dy = ev.getRawY() - mDownY;
                if (dx * dx + dy * dy <= (float) mSlop * mSlop) return true;
                mDragging = true;
                v.setPressed(false);
                // The idle wait must not take the buttons from under a carry; they hide until it ends.
                mOwner.removeCallbacks(mIdle);
                if (mSlab != null) mSlab.setAlpha(0f);
                mDrag.begin(ev.getRawX(), ev.getRawY());
            }
            if (mDragging) {
                mLastRawX = ev.getRawX();
                mLastRawY = ev.getRawY();
                mDrag.touch(ev);
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) finish(v, false);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                finish(v, false);
            }
            return true;
        }

        /** The popup went without an UP: a carry in hand is cancelled and the touch forgotten. */
        void abandon() {
            if (mPointerId < 0) return;
            if (mDragging && mDrag != null) {
                MotionEvent end = MotionEvent.obtain(0L, android.os.SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_CANCEL, mLastRawX, mLastRawY, 0);
                try {
                    mDrag.touch(end);
                } finally {
                    end.recycle();
                }
            }
            mPointerId = -1;
            mDragging = false;
        }

        /** The touch is over: a carry in hand is cancelled when {@code cancel}; the tracked pointer is forgotten. */
        private void finish(View v, boolean cancel) {
            v.setPressed(false);
            if (cancel && mDragging && mDrag != null) {
                MotionEvent end = MotionEvent.obtain(0L, android.os.SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_CANCEL, mLastRawX, mLastRawY, 0);
                try {
                    mDrag.touch(end);
                } finally {
                    end.recycle();
                }
            }
            boolean wasDragging = mDragging;
            mPointerId = -1;
            mDragging = false;
            if (wasDragging) dismiss();
        }
    }

    private void restartIdle() {
        mOwner.removeCallbacks(mIdle);
        mOwner.postDelayed(mIdle, IDLE_MS);
    }

    /** The buttons shrink back into the pill, then go. */
    void dismissAnimated() {
        View slab = mSlab;
        View row = mRow;
        float[] g = mGrow;
        if (!isShowing() || slab == null || row == null || g == null) {
            dismiss();
            return;
        }
        if (mClosing) return;
        mClosing = true;
        mOwner.removeCallbacks(mIdle);
        row.animate().cancel();
        row.animate().alpha(0f).setStartDelay(0L).setDuration(GROW_MS / 2).start();
        slab.animate().cancel();
        slab.animate().scaleX(g[0]).scaleY(g[1]).translationX(g[2]).translationY(g[3]).setDuration(GROW_MS)
            .setInterpolator(new AccelerateInterpolator()).withEndAction(this::dismiss).start();
    }

    void dismiss() {
        mOwner.removeCallbacks(mIdle);
        if (mSlab != null) mSlab.animate().cancel();
        if (mRow != null) mRow.animate().cancel();
        mSlab = null;
        mRow = null;
        mGrow = null;
        mClosing = false;
        PopupWindow popup = mPopup;
        mPopup = null;
        if (popup != null && popup.isShowing()) popup.dismiss();
    }

    @DrawableRes
    static int glyphOf(@NonNull TilingTabStrip.Button button) {
        switch (button) {
            case SETTINGS: return R.drawable.ic_rl_settings;
            case SWIPES: return R.drawable.ic_ms_swipe;
            case MINIMISE: return R.drawable.ic_rl_minimise;
            case MAXIMISE: return R.drawable.ic_rl_maximise;
            case FLOAT: return R.drawable.ic_rl_float_window;
            case TILE: return R.drawable.ic_rl_layout;
            case MOVE: return R.drawable.ic_drag_indicator_24;
            case RENAME: return R.drawable.ic_rl_edit;
            case CLOSE:
            case CLOSE_TAB:
            default: return R.drawable.ic_rl_close;
        }
    }

    @StringRes
    static int nameOf(@NonNull TilingTabStrip.Button button, boolean maximised, boolean swipesToProgram) {
        switch (button) {
            case SETTINGS: return R.string.tiling_header_settings;
            case SWIPES: return swipesToProgram ? R.string.window_card_swipes_to_windows_description
                : R.string.window_card_swipes_to_program_description;
            case MINIMISE: return R.string.tiling_header_minimise;
            case MAXIMISE: return maximised ? R.string.tiling_header_restore : R.string.tiling_header_maximise;
            case FLOAT: return R.string.tiling_header_float;
            case TILE: return R.string.tiling_header_tile;
            case MOVE: return R.string.tiling_header_move;
            case RENAME: return R.string.tiling_header_rename;
            case CLOSE_TAB: return R.string.tiling_header_close_tab;
            case CLOSE:
            default: return R.string.tiling_header_close;
        }
    }
}
