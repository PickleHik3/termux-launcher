package com.termux.app.launcher.popup;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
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
import com.termux.app.window.WindowLayers;

/**
 * A question asked before something goes (closing a window that is still running): a card a
 * layer above what is on screen, on the glass every popup wears ({@link PopupGlass#trmxLook}),
 * with a title, one line and two actions. It stands over what it is about (the window that would
 * close) or, with nothing given, in the middle of the screen; nothing else is covered or dimmed.
 * A tap outside it or Back is the cancel.
 */
public final class ConfirmCard {

    /** The card's widest, its padding, its gap from the screen's sides, in dp. */
    static final float MAX_WIDTH_DP = 320f;
    static final float PAD_DP = 20f;
    static final float EDGE_DP = 16f;
    /** An action's height and its sides' padding, in dp. */
    private static final float ACTION_H_DP = 40f;
    private static final float ACTION_PAD_DP = 16f;

    /** The ink for the card's words where its card stands on screen; the theme's without one. */
    public interface Ink {
        int at(@NonNull View card);
    }

    @NonNull private final View mOwner;
    @Nullable private final Ink mInk;
    @Nullable private PopupWindow mPopup;
    private final int[] mAt = new int[2];

    public ConfirmCard(@NonNull View owner) {
        this(owner, null);
    }

    /**
     * A card whose words take {@code ink}'s answer once it stands somewhere: its glass is clear,
     * so they follow what shows through.
     */
    public ConfirmCard(@NonNull View owner, @Nullable Ink ink) {
        mOwner = owner;
        mInk = ink;
    }

    /** The open card's popup, for tests; null while shut. */
    @VisibleForTesting
    @Nullable
    PopupWindow popup() {
        return mPopup;
    }

    public boolean isShowing() {
        return mPopup != null && mPopup.isShowing();
    }

    public void dismiss() {
        PopupWindow popup = mPopup;
        mPopup = null;
        if (popup != null) popup.dismiss();
    }

    /**
     * Asks {@code title} and {@code message}: {@code cancel} runs {@code onCancel}, which leaving the
     * card any other way does not, and {@code confirm} runs {@code onConfirm}, both once the card has
     * gone. The card stands over {@code over}, a rect on screen (null: the screen's middle).
     */
    public void show(@NonNull CharSequence title, @NonNull CharSequence message,
                     @NonNull CharSequence cancel, @NonNull Runnable onCancel,
                     @NonNull CharSequence confirm, @Nullable Rect over, @NonNull Runnable onConfirm) {
        dismiss();
        Context context = mOwner.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int ink = MaterialColors.getColor(mOwner, com.google.android.material.R.attr.colorOnSurface, Color.WHITE);
        int accent = MaterialColors.getColor(mOwner, androidx.appcompat.R.attr.colorPrimary, ink);
        int surface = MaterialColors.getColor(mOwner,
            com.google.android.material.R.attr.colorSurfaceContainerHigh, Color.DKGRAY);

        // Where it stands: the layer host of the launcher's window (its coordinates), else the screen.
        boolean layered = PopupGlassPolicy.hostedInLayer(WindowLayers.layerOf(mOwner));
        ViewGroup host = layered
            ? WindowLayers.host(mOwner.getRootView()::findViewById, PopupGlassPolicy.LAYER) : null;
        Rect viewport = viewport(mOwner, host);

        int edge = Math.round(EDGE_DP * density);
        int width = Math.min(Math.round(MAX_WIDTH_DP * density), Math.max(0, viewport.width() - 2 * edge));
        int pad = Math.round(PAD_DP * density);

        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, pad, pad, Math.round(pad * 0.6f));
        TextView heading = text(context, title, ink, 17f, true);
        body.addView(heading);
        TextView line = text(context, message, (ink & 0x00FFFFFF) | 0xC0000000, 14f, false);
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lineParams.topMargin = Math.round(6f * density);
        if (message.length() > 0) body.addView(line, lineParams);
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsParams.topMargin = Math.round(14f * density);
        body.addView(actions, actionsParams);
        TextView cancelAction = action(context, cancel, ink, density, () -> {
            dismiss();
            onCancel.run();
        });
        actions.addView(cancelAction);
        actions.addView(action(context, confirm, accent, density, () -> {
            dismiss();
            onConfirm.run();
        }));

        body.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = body.getMeasuredHeight();

        PopupGlass.Look trmx = PopupGlass.trmxLook(context, surface);
        float corner = 24f * density;
        PopupGlass.Look look = trmx == null ? new PopupGlass.Look(100, 0, 0, corner, surface) : trmx;
        PopupGlass glass = new PopupGlass(context, mOwner, look, PopupGlassPolicy.kind(layered, look.blurDp));
        FrameLayout slab = glass.root();
        slab.addView(body, new FrameLayout.LayoutParams(width, height));
        // TalkBack names the card by its question, not as a bare pop-up.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            slab.setAccessibilityPaneTitle(title);
        }

        PopupWindow popup = layered ? new LayerPopupWindow(mOwner, slab, width, height)
            : new PopupWindow(slab, width, height, true);
        if (layered) popup.setBackgroundDrawable(null);
        popup.setFocusable(true);
        popup.setOutsideTouchable(true);
        popup.setOnDismissListener(() -> {
            if (mPopup == popup) mPopup = null;
        });
        mPopup = popup;

        Rect target = null;
        if (over != null) {
            target = new Rect(over);
            // A layer popup places in the window's coordinates, a window popup on the screen's.
            if (host != null) {
                mOwner.getLocationOnScreen(mAt);
                int[] inWindow = new int[2];
                mOwner.getLocationInWindow(inWindow);
                target.offset(inWindow[0] - mAt[0], inWindow[1] - mAt[1]);
            }
        }
        int[] at = place(width, height, target, viewport, edge);
        if (popup instanceof LayerPopupWindow) {
            // The phone's keyboard rising or going while the card is up: it stands again against
            // the frame the keyboard leaves, back over its window once the keyboard has gone.
            final Rect over0 = target;
            ((LayerPopupWindow) popup).setOnImeMoved(() -> {
                if (mPopup != popup) return;
                int[] again = place(width, height, over0, viewport(mOwner, host), edge);
                popup.update(again[0], again[1], -1, -1);
            });
        }
        popup.showAtLocation(mOwner, Gravity.TOP | Gravity.LEFT, at[0], at[1]);
        Ink inkAt = mInk;
        if (inkAt != null) {
            // Placed: the words take the ink that reads where the card stands (colours only).
            slab.post(() -> {
                if (mPopup != popup || slab.getWidth() <= 0) return;
                int placed = inkAt.at(slab);
                if (placed == ink) return;
                heading.setTextColor(placed);
                line.setTextColor((placed & 0x00FFFFFF) | 0xC0000000);
                cancelAction.setTextColor(placed);
            });
        }
    }

    /**
     * The room a card has: {@code host} (the popups' layer, window coordinates) or the screen,
     * less the system bars and, in the layer, the phone's keyboard, which covers the window
     * without shrinking it.
     */
    @NonNull
    public static Rect viewport(@NonNull View owner, @Nullable ViewGroup host) {
        View frame = host != null ? host : owner.getRootView();
        Rect viewport = new Rect();
        int[] origin = new int[2];
        if (host != null) host.getLocationInWindow(origin);
        else frame.getLocationOnScreen(origin);
        viewport.set(origin[0], origin[1], origin[0] + frame.getWidth(), origin[1] + frame.getHeight());
        if (viewport.isEmpty()) {
            viewport.set(0, 0, owner.getResources().getDisplayMetrics().widthPixels,
                owner.getResources().getDisplayMetrics().heightPixels);
        }
        WindowInsets insets = owner.getRootWindowInsets();
        if (insets != null) {
            viewport.top = Math.max(viewport.top, insets.getStableInsetTop());
            viewport.bottom = Math.min(viewport.bottom,
                Math.max(viewport.top, viewport.bottom - insets.getStableInsetBottom()));
        }
        if (host != null) {
            int imeTop = LayerPopups.imeTopInWindow(owner);
            if (imeTop != Integer.MAX_VALUE) {
                viewport.bottom = Math.max(viewport.top, Math.min(viewport.bottom, imeTop));
            }
        }
        return viewport;
    }

    /**
     * Where a card {@code width} by {@code height} stands: centred on {@code over} (the middle of
     * {@code viewport} without it), kept {@code edge} inside the viewport. {x, y}.
     */
    @VisibleForTesting
    @NonNull
    static int[] place(int width, int height, @Nullable Rect over, @NonNull Rect viewport, int edge) {
        int cx = over != null && !over.isEmpty() ? over.centerX() : viewport.centerX();
        int cy = over != null && !over.isEmpty() ? over.centerY() : viewport.centerY();
        int x = clamp(cx - width / 2, viewport.left + edge, viewport.right - edge - width);
        int y = clamp(cy - height / 2, viewport.top + edge, viewport.bottom - edge - height);
        return new int[] {x, y};
    }

    /** {@code value} inside {@code low..high}; {@code low} wins when they cross. */
    private static int clamp(int value, int low, int high) {
        return Math.max(low, Math.min(value, high));
    }

    @NonNull
    private static TextView text(@NonNull Context context, @NonNull CharSequence words, int color,
                                 float sp, boolean bold) {
        TextView view = new TextView(context);
        view.setText(words);
        view.setTextColor(color);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setMaxLines(bold ? 2 : 4);
        return view;
    }

    @NonNull
    private static TextView action(@NonNull Context context, @NonNull CharSequence words, int color,
                                   float density, @NonNull Runnable onTap) {
        TextView view = text(context, words, color, 14f, true);
        view.setMaxLines(1);
        view.setGravity(Gravity.CENTER);
        int side = Math.round(ACTION_PAD_DP * density);
        view.setPadding(side, 0, side, 0);
        view.setMinHeight(Math.round(ACTION_H_DP * density));
        view.setBackground(PhysicalSurfaceViews.rowStateLayer(context,
            PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED)));
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnClickListener(v -> onTap.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(ACTION_H_DP * density));
        params.leftMargin = Math.round(4f * density);
        view.setLayoutParams(params);
        return view;
    }
}
