package com.termux.app.launcher.popup;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.google.android.material.shape.MaterialShapeDrawable;
import com.termux.app.chrome.ChromeShade;
import com.termux.app.chrome.GlassLook;
import com.termux.app.chrome.PanelBackdrop;
import com.termux.app.chrome.PanelBackdropPolicy;
import com.termux.app.chrome.SheetLook;
import com.termux.app.material.M3;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * A popup's glass slab under Trmx: what is beneath it, blurred and Live
 * ({@link PanelBackdrop}, registered with the window's glass service like every panel), the Tint
 * fill at the Look's opacity over it, the grain and the rim, clipped to the Look's corners. Where
 * there is no Live picture (the slab is not in the launcher's window layers, the service grants no
 * slot, there is no blur, or a policy event takes the picture away) the fill is solid
 * ({@link PopupGlassPolicy#fillAlpha}), never the stored wallpaper frame.
 *
 * <p>The caller adds its content to {@link #root()} after the slab's own layers. The picture is
 * taken when the slab is attached and given back, with its glass entry, when it is detached, so a
 * popup gone from the screen holds no recording.</p>
 */
public final class PopupGlass {

    /** What the slab wears: the sheets' glass of the Trmx Look. */
    public static final class Look {
        public final int opacityPercent;
        public final int blurDp;
        public final int grainPercent;
        /** The corners, px. */
        public final float cornerRadiusPx;
        /** The Tint's colour (its alpha ignored). */
        public final int tintRgb;

        public Look(int opacityPercent, int blurDp, int grainPercent, float cornerRadiusPx,
                    int tintRgb) {
            this.opacityPercent = opacityPercent;
            this.blurDp = blurDp;
            this.grainPercent = grainPercent;
            this.cornerRadiusPx = cornerRadiusPx;
            this.tintRgb = tintRgb;
        }
    }

    /**
     * The glass of every popup that stands a layer above what is on screen (a menu, a capsule of
     * pills, a pane's title bar buttons, a card off the status bar) for a popup whose own surface
     * colour is {@code tintBase} (what Auto keeps): the sheets' raised glass of the Trmx Look
     * ({@link SheetLook#sheets}), which blurs what is beneath in every Look, so a terminal under it
     * reads as colour; Thicker glass lifts it to the sheets' floor. Null when the preferences are
     * missing or the sheets carry no corners.
     */
    @Nullable
    public static Look trmxLook(@NonNull Context context, int tintBase) {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context, false);
        if (preferences == null) return null;
        SheetLook.Look sheets = SheetLook.sheets(preferences);
        if (sheets.cornersDp == null) return null;
        float density = context.getResources().getDisplayMetrics().density;
        int tint = sheets.tinted(context, GlassLook.of(preferences), tintBase,
            com.google.android.material.color.MaterialColors.getColor(context,
                androidx.appcompat.R.attr.colorPrimary, tintBase));
        return new Look(sheets.opacityPercent, sheets.blurDp, sheets.grainPercent,
            sheets.cornersDp * density, tint);
    }

    /**
     * The slab's view: a dim laid behind the popup ({@link LayerPopupWindow#setDimBehind}) veils
     * its picture too, which never holds what is drawn beside it.
     */
    @android.annotation.SuppressLint("ViewConstructor")
    public static final class Slab extends FrameLayout {
        @Nullable private PanelBackdrop mBackdrop;
        /** How many of the first children are the slab's own layers (picture, fill, grain). */
        int mLayers;
        /** Told each time the slab is laid out, so its fill follows what is under it. */
        @Nullable Runnable mOnPlaced;

        Slab(@NonNull Context context) {
            super(context);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (mOnPlaced != null) mOnPlaced.run();
        }

        /**
         * A slab left to wrap takes the size of what the caller put in, never of its own layers:
         * the Live picture is a whole window's, and would stretch a wrapping card to it.
         */
        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            boolean exact = MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY
                && MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY;
            if (exact || mLayers >= getChildCount()) {
                super.onMeasure(widthSpec, heightSpec);
                return;
            }
            int width = 0;
            int height = 0;
            for (int i = mLayers; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                measureChildWithMargins(child, widthSpec, 0, heightSpec, 0);
                LayoutParams lp = (LayoutParams) child.getLayoutParams();
                width = Math.max(width, child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin);
                height = Math.max(height, child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin);
            }
            width += getPaddingLeft() + getPaddingRight();
            height += getPaddingTop() + getPaddingBottom();
            super.onMeasure(exactly(widthSpec, width), exactly(heightSpec, height));
        }

        private static int exactly(int spec, int size) {
            return MeasureSpec.getMode(spec) == MeasureSpec.EXACTLY ? spec
                : MeasureSpec.makeMeasureSpec(resolveSize(size, spec), MeasureSpec.EXACTLY);
        }

        /** Lays {@code color} over the picture (transparent: none). */
        public void setVeil(int color) {
            if (mBackdrop != null) mBackdrop.setVeil(color);
        }
    }

    @NonNull private final Slab mRoot;
    @Nullable private final PanelBackdrop mBackdrop;
    @NonNull private final ColorDrawable mFill;
    @NonNull private final Look mLook;
    /** The layer the popup was opened from: a sheet's popup always stands on its glass. */
    @Nullable private final com.termux.app.window.WindowLayer mAnchorLayer;
    /** The fill's opacity, percent: the Look's, floored where the popup stands on glass. */
    private int mOpacity;
    private boolean mLive;
    /** Whether the fill stands over what is really beneath with no picture ({@link PopupGlassPolicy.Kind#CLEAR}). */
    private final boolean mClear;

    /**
     * @param anchor   a view in the launcher's window, through which the slab finds the recorder
     * @param asksLive whether the slab asks for a Live picture at all ({@link PopupGlassPolicy#asksLive});
     *                 false makes it the solid card from the start
     */
    public PopupGlass(@NonNull Context context, @NonNull View anchor, @NonNull Look look,
                      boolean asksLive) {
        this(context, anchor, look, asksLive ? PopupGlassPolicy.Kind.LIVE : PopupGlassPolicy.Kind.SOLID);
    }

    /**
     * @param kind what the slab is made of ({@link PopupGlassPolicy#kind}): a Live picture asked
     *             for, the Look's fill over what is beneath, or the solid card
     */
    public PopupGlass(@NonNull Context context, @NonNull View anchor, @NonNull Look look,
                      @NonNull PopupGlassPolicy.Kind kind) {
        boolean asksLive = kind == PopupGlassPolicy.Kind.LIVE;
        mClear = kind == PopupGlassPolicy.Kind.CLEAR;
        mLook = look;
        mAnchorLayer = com.termux.app.window.WindowLayers.layerOf(anchor);
        mOpacity = PopupGlassPolicy.fillFloorPercent(
            PopupGlassPolicy.standsOnGlass(mAnchorLayer, false), look.opacityPercent);
        mRoot = new Slab(context);
        mRoot.mOnPlaced = this::placed;
        final float corner = Math.max(0f, look.cornerRadiusPx);
        mRoot.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner);
            }
        });
        mRoot.setClipToOutline(true);
        if (asksLive) {
            ImageView surface = new ImageView(context);
            surface.setScaleType(ImageView.ScaleType.FIT_XY);
            surface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            mRoot.addView(surface, match());
            PanelBackdrop backdrop = new PanelBackdrop(surface, anchor,
                "popup@" + Integer.toHexString(System.identityHashCode(surface)));
            final float radiusPx = look.blurDp * context.getResources().getDisplayMetrics().density;
            backdrop.setKindListener(granted -> setLive(granted == PanelBackdropPolicy.Kind.LIVE));
            // Taken each time the popup shows, given back however it goes.
            surface.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(@NonNull View v) {
                    boolean live = backdrop.open(radiusPx)
                        && backdrop.kind() == PanelBackdropPolicy.Kind.LIVE;
                    if (!live) backdrop.close();
                    setLive(live);
                }

                @Override public void onViewDetachedFromWindow(@NonNull View v) {
                    backdrop.close();
                    setLive(false);
                }
            });
            mBackdrop = backdrop;
            mRoot.mBackdrop = backdrop;
        } else {
            mBackdrop = null;
        }
        mFill = new ColorDrawable(PopupGlassPolicy.fillColor(look.tintRgb, mClear, mOpacity));
        View fill = new View(context);
        fill.setBackground(mFill);
        mRoot.addView(fill, match());
        if (look.grainPercent > 0) {
            View grain = new View(context);
            grain.setBackground(com.termux.app.DockGlassRendering.createGrainLayer(
                context.getResources(), look.grainPercent));
            mRoot.addView(grain, match());
        }
        // The rim over everything, as the menu plate's stroke.
        MaterialShapeDrawable rim = M3.surface(context,
            com.google.android.material.R.attr.shapeAppearanceCornerMedium, Color.TRANSPARENT);
        rim.setShapeAppearanceModel(rim.getShapeAppearanceModel().withCornerSize(corner));
        rim.setStroke(context.getResources().getDimension(
                com.google.android.material.R.dimen.m3_comp_outlined_card_outline_width),
            ColorStateList.valueOf(ChromeShade.rim(M3.stateLayer(M3.onSurface(context),
                M3.STATE_DRAGGED))));
        mRoot.setForeground(rim);
        mRoot.mLayers = mRoot.getChildCount();
    }

    /** The slab: the caller's content goes in after its layers. */
    @NonNull
    public FrameLayout root() {
        return mRoot;
    }

    /** Whether the slab shows a Live picture now (else it is the solid card). */
    public boolean isLive() {
        return mLive;
    }

    /** The fill's colour now, for tests. */
    @VisibleForTesting
    int fillColorForTest() {
        return mFill.getColor();
    }

    @VisibleForTesting
    void setLiveForTest(boolean live) {
        setLive(live);
    }

    private void setLive(boolean live) {
        mLive = live;
        refill();
    }

    private void refill() {
        int color = PopupGlassPolicy.fillColor(mLook.tintRgb, mLive || mClear, mOpacity);
        if (mFill.getColor() != color) mFill.setColor(color);
    }

    /**
     * The slab is placed: what lies under its middle decides whether it stands on glass
     * ({@link PopupGlassPolicy#standsOnGlass}), before it is first drawn.
     */
    private void placed() {
        if (!mRoot.isAttachedToWindow() || mRoot.getWidth() <= 0) return;
        com.termux.app.glass.GlassService glass = com.termux.app.glass.GlassService.of(mRoot);
        boolean under = false;
        if (glass != null) {
            int[] at = new int[2];
            mRoot.getLocationInWindow(at);
            under = glass.holdsGlassAt(at[0] + mRoot.getWidth() / 2, at[1] + mRoot.getHeight() / 2, mRoot);
        }
        int opacity = PopupGlassPolicy.fillFloorPercent(
            PopupGlassPolicy.standsOnGlass(mAnchorLayer, under), mLook.opacityPercent);
        if (opacity == mOpacity) return;
        mOpacity = opacity;
        refill();
    }

    @NonNull
    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
