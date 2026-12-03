package com.termux.app.controlbar;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.launcher.popup.LayerPopupWindow;
import com.termux.app.launcher.popup.PopupGlass;
import com.termux.app.launcher.popup.PopupGlassPolicy;
import com.termux.app.window.WindowLayers;

/**
 * What floats off the keyboard's handle on a long press ({@link KeyboardHandle#popupActions}):
 * pills in one glass capsule, styled as the window title bar's buttons (real popup glass, Live in
 * the launcher window's layer host, the solid card where there is no Live picture): <b>Close</b>
 * (the keyboard away for now) and the other style, <b>Floating</b> while docked, <b>Docked</b>
 * while floating. It stands above the handle (below it where there is no room above) and goes on a
 * tap anywhere else, Back, or once a pill is used.
 */
public final class KeyboardHandleMenu {

    /** What the pills ask of the keyboard. */
    public interface Host {
        /** Whether the keyboard is floating now: picks the other style's pill. */
        boolean floating();

        /** Whether the drawer's sheet is set on the keyboard now: only Close is offered. */
        default boolean sheetSet() { return false; }

        /** The pill's action; the popup is already gone. */
        void onAction(@NonNull KeyboardHandle.Action action);
    }

    /** A pill's height and the glyph in it, in dp: the title bar's button size. */
    static final float PILL_DP = 30f;
    static final float GLYPH_DP = 16f;
    /** The gap between pills and between the capsule and the handle, in dp. */
    static final float GAP_DP = 2f;
    static final float LABEL_SP = 13f;

    /** Placed by the slab's physical left, so a right-to-left layout does not mirror it. */
    private static final int POPUP_GRAVITY = Gravity.TOP | Gravity.LEFT;

    @NonNull private final Host mHost;
    @Nullable private PopupWindow mPopup;
    private final int[] mAt = new int[2];
    private final int[] mBounds = new int[2];

    public KeyboardHandleMenu(@NonNull Host host) {
        mHost = host;
    }

    public boolean isShowing() {
        return mPopup != null && mPopup.isShowing();
    }

    /** The pill's label. */
    @StringRes
    public static int labelOf(@NonNull KeyboardHandle.Action action) {
        switch (action) {
            case FLOATING: return R.string.keyboard_handle_floating;
            case DOCKED: return R.string.keyboard_handle_docked;
            case CLOSE:
            default: return R.string.keyboard_handle_close;
        }
    }

    @DrawableRes
    static int glyphOf(@NonNull KeyboardHandle.Action action) {
        switch (action) {
            case FLOATING: return R.drawable.ic_ed_kb_floating;
            case DOCKED: return R.drawable.ic_ed_kb_docked;
            case CLOSE:
            default: return R.drawable.ic_rl_close;
        }
    }

    /**
     * Shows the pills over the handle in {@code owner}'s top {@link KeyboardHandle#BAND_DP}, its
     * centre the capsule's. Opens once at a time; a second call replaces the first.
     */
    public void show(@NonNull View owner) {
        show(owner, Math.round(KeyboardHandle.BAND_DP
            * owner.getContext().getResources().getDisplayMetrics().density));
    }

    /** {@link #show(View)} for a handle whose row is {@code bandPx} tall, the row's real height. */
    public void show(@NonNull View owner, int bandPx) {
        dismiss();
        Context context = owner.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        KeyboardHandle.Action[] actions = KeyboardHandle.popupActions(mHost.floating(), mHost.sheetSet());
        int pill = Math.round(PILL_DP * density);
        int gap = Math.round(GAP_DP * density);
        int ink = com.google.android.material.color.MaterialColors.getColor(owner,
            com.google.android.material.R.attr.colorOnSurface, Color.WHITE);
        int surface = com.google.android.material.color.MaterialColors.getColor(owner,
            com.google.android.material.R.attr.colorSurfaceContainerHigh, Color.DKGRAY);
        boolean terl = PopupGlass.terlOn(context);
        boolean layered = PopupGlassPolicy.hostedInLayer(terl, WindowLayers.layerOf(owner));
        PopupGlass.Look terlLook = PopupGlass.terlLook(context, surface);
        // A capsule: the slab's corner is half its height whatever the sheets' corner is.
        PopupGlass.Look look = terlLook == null
            ? new PopupGlass.Look(100, 0, 0, pill / 2f, surface)
            : new PopupGlass.Look(terlLook.opacityPercent, terlLook.blurDp, terlLook.grainPercent,
                pill / 2f, terlLook.tintRgb);
        PopupGlass glass = new PopupGlass(context, owner, look,
            PopupGlassPolicy.asksLive(terl, layered, look.blurDp));
        // The slab stays inside the host that places it: the layer host (window coordinates) for a
        // layer popup, else the window on the screen (a plain popup places in screen coordinates).
        ViewGroup host = layered
            ? WindowLayers.host(owner.getRootView()::findViewById, PopupGlassPolicy.LAYER) : null;
        int viewportLeft;
        int viewportTop;
        int viewportWidth;
        if (host != null) {
            owner.getLocationInWindow(mAt);
            host.getLocationInWindow(mBounds);
            viewportWidth = host.getWidth();
        } else {
            owner.getLocationOnScreen(mAt);
            owner.getRootView().getLocationOnScreen(mBounds);
            viewportWidth = owner.getRootView().getWidth();
        }
        viewportLeft = mBounds[0];
        viewportTop = mBounds[1];
        if (viewportWidth <= 0) {
            viewportLeft = 0;
            viewportWidth = context.getResources().getDisplayMetrics().widthPixels;
        }
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int pad = Math.round((PILL_DP - GLYPH_DP) * density / 2f);
        for (int i = 0; i < actions.length; i++) {
            KeyboardHandle.Action action = actions[i];
            LinearLayout button = new LinearLayout(context);
            button.setOrientation(LinearLayout.HORIZONTAL);
            button.setGravity(Gravity.CENTER_VERTICAL);
            button.setPadding(pad, 0, pad * 2, 0);
            ImageView glyph = new ImageView(context);
            glyph.setImageResource(glyphOf(action));
            glyph.setImageTintList(ColorStateList.valueOf(ink));
            glyph.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            button.addView(glyph, new LinearLayout.LayoutParams(Math.round(GLYPH_DP * density),
                Math.round(GLYPH_DP * density)));
            TextView label = new TextView(context);
            label.setText(labelOf(action));
            label.setTextColor(ink);
            label.setTextSize(LABEL_SP);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelParams.leftMargin = gap * 2;
            button.addView(label, labelParams);
            button.setContentDescription(context.getString(labelOf(action)));
            button.setClickable(true);
            button.setBackground(PhysicalSurfaceViews.rowStateLayer(context,
                PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED)));
            button.setOnClickListener(v -> {
                dismiss();
                mHost.onAction(action);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, pill);
            if (i > 0) params.leftMargin = gap;
            row.addView(button, params);
        }
        int heightSpec = View.MeasureSpec.makeMeasureSpec(pill, View.MeasureSpec.EXACTLY);
        row.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), heightSpec);
        if (row.getMeasuredWidth() > viewportWidth) {
            // Too wide for the window (a narrow window at a large font scale): the labels get an
            // equal share of what is left and ellipsize, so every action stays on screen.
            int budget = labelBudget(viewportWidth, actions.length, gap,
                pad * 3 + Math.round(GLYPH_DP * density) + gap * 2);
            for (int i = 0; i < row.getChildCount(); i++) {
                ((TextView) ((LinearLayout) row.getChildAt(i)).getChildAt(1)).setMaxWidth(budget);
            }
            row.measure(View.MeasureSpec.makeMeasureSpec(viewportWidth, View.MeasureSpec.AT_MOST),
                heightSpec);
        }
        int width = Math.min(row.getMeasuredWidth(), viewportWidth);
        FrameLayout slab = glass.root();
        slab.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        PopupWindow popup = layered ? new LayerPopupWindow(owner, slab, width, pill)
            : new PopupWindow(slab, width, pill, true);
        // Only the rounded glass draws: a layer popup takes the theme's popup background, a square behind it.
        if (layered) popup.setBackgroundDrawable(null);
        popup.setFocusable(true);
        popup.setOutsideTouchable(true);
        popup.setOnDismissListener(() -> {
            if (mPopup == popup) mPopup = null;
        });
        mPopup = popup;
        int x = fitLeft(mAt[0] + owner.getWidth() / 2 - width / 2, width, viewportLeft, viewportWidth);
        int y = yAbove(mAt[1], bandPx, pill, gap, viewportTop);
        popup.showAtLocation(owner, POPUP_GRAVITY, x, y);
    }

    /**
     * The widest a label may be so {@code count} pills (each {@code fixedPx} wide besides its
     * label) and the gaps between them fit {@code viewportPx}; never negative.
     */
    static int labelBudget(int viewportPx, int count, int gapPx, int fixedPx) {
        if (count <= 0) return 0;
        return Math.max(0, (viewportPx - gapPx * (count - 1)) / count - fixedPx);
    }

    /** The capsule's left, moved inside the viewport (its left wins when the capsule is too wide). */
    static int fitLeft(int left, int width, int viewportLeft, int viewportWidth) {
        return Math.max(viewportLeft, Math.min(left, viewportLeft + viewportWidth - width));
    }

    /**
     * The capsule's top: {@code gap} above the handle's band at {@code bandTopPx}, else below the
     * band (the keyboard parked against the top of the screen).
     */
    static int yAbove(int bandTopPx, int bandPx, int heightPx, int gapPx, int viewportTopPx) {
        int above = bandTopPx - heightPx - gapPx;
        return above >= viewportTopPx ? above : bandTopPx + bandPx + gapPx;
    }

    public void dismiss() {
        PopupWindow popup = mPopup;
        mPopup = null;
        if (popup != null && popup.isShowing()) popup.dismiss();
    }
}
