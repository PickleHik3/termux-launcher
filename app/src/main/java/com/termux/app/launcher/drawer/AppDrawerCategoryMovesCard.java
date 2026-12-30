package com.termux.app.launcher.drawer;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.launcher.data.LauncherCategoryProposal;
import com.termux.app.launcher.popup.ConfirmCard;
import com.termux.app.launcher.popup.LayerPopupWindow;
import com.termux.app.launcher.popup.PopupGlass;
import com.termux.app.launcher.popup.PopupGlassPolicy;
import com.termux.app.material.M3;
import com.termux.app.window.WindowLayers;

/**
 * The drawer's card of proposed moves: {@link AppDrawerCategoryMovesView} on the glass every popup wears,
 * at the foot of the screen where the thumbs are. A tap outside it or Back leaves the question for later.
 */
final class AppDrawerCategoryMovesCard {

    /** Its gaps from the screen's sides and foot: just inside the drawer, over the search field there. */
    private static final float SIDE_DP = 12f, FOOT_DP = 4f, WIDEST_DP = 440f;
    /** The most of the room's height it takes, unless that is less than {@link #LEAST_DP}. */
    private static final float TALLEST = 0.8f, LEAST_DP = 440f;

    @NonNull private final View owner;
    @Nullable private PopupWindow popup;
    @Nullable private AppDrawerCategoryMovesView content;

    /** @param owner a view of the drawer */
    AppDrawerCategoryMovesCard(@NonNull View owner) {
        this.owner = owner;
    }

    @VisibleForTesting
    @Nullable
    AppDrawerCategoryMovesView content() {
        return popup == null ? null : content;
    }

    void dismiss() {
        if (popup != null) popup.dismiss();
    }

    /** {@code gone} runs once the card has closed, however; an answer's own work after it. */
    void show(@NonNull AppDrawerCategoryList current, @NonNull LauncherCategoryProposal proposal,
              @NonNull boolean[] ticked, @NonNull Runnable gone, @NonNull Runnable onMove, @NonNull Runnable onDiscard) {
        dismiss();
        Context context = owner.getContext();
        boolean layered = PopupGlassPolicy.hostedInLayer(WindowLayers.layerOf(owner));
        int surface = M3.surfaceContainerHigh(context);
        PopupGlass.Look look = PopupGlass.trmxLook(context, surface);
        if (look == null) look = new PopupGlass.Look(100, 0, 0, dp(24f), surface);
        PopupGlass glass = new PopupGlass(context, owner, look, PopupGlassPolicy.kind(layered, look.blurDp));
        FrameLayout slab = glass.root();
        AppDrawerCategoryMovesView view = new AppDrawerCategoryMovesView(context, current, proposal, ticked,
            look.cornerRadiusPx, new AppDrawerCategoryMovesView.Answers() {
                @Override public void move() {
                    dismiss();
                    onMove.run();
                }

                @Override public void discard() {
                    dismiss();
                    onDiscard.run();
                }

                @Override public void later() {
                    dismiss();
                }
            });
        view.setOnRow(glass::inkAdded);
        content = view;
        slab.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) slab.setAccessibilityPaneTitle(
            AppDrawerCategoryMovesView.title(context, proposal.with(current), proposal));

        Rect at = place(layered);
        PopupWindow card = layered ? new LayerPopupWindow(owner, slab, at.width(), at.height())
            : new PopupWindow(slab, at.width(), at.height(), true);
        if (layered) card.setBackgroundDrawable(null);
        card.setFocusable(true);
        card.setOutsideTouchable(true);
        card.setOnDismissListener(() -> {
            if (popup == card) popup = null;
            gone.run();
        });
        if (card instanceof LayerPopupWindow) ((LayerPopupWindow) card).setOnImeMoved(() -> {
            if (popup != card) return;
            Rect again = place(true);
            card.update(again.left, again.top, again.width(), again.height());
        });
        popup = card;
        card.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, at.left, at.top);
    }

    /** As wide and as high as its rows ask for, within the room there is, on the room's foot. */
    @NonNull
    private Rect place(boolean layered) {
        ViewGroup host = layered ? WindowLayers.host(owner.getRootView()::findViewById, PopupGlassPolicy.LAYER) : null;
        Rect room = ConfirmCard.viewport(owner, host);
        room.inset(dp(SIDE_DP), 0);
        room.top += dp(SIDE_DP);
        room.bottom = Math.max(room.top, room.bottom - dp(FOOT_DP));
        int width = Math.min(dp(WIDEST_DP), Math.max(0, room.width()));
        int most = Math.min(Math.max(0, room.height()), Math.max(dp(LEAST_DP), Math.round(room.height() * TALLEST)));
        int height = most;
        if (content != null) {
            content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(most, View.MeasureSpec.AT_MOST));
            height = content.getMeasuredHeight();
        }
        int left = room.centerX() - width / 2;
        return new Rect(left, room.bottom - height, left + width, room.bottom);
    }

    private int dp(float dp) {
        return Math.round(dp * owner.getResources().getDisplayMetrics().density);
    }
}
