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
import android.widget.TextView;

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
     * The theme's inks the popup's text and monochrome glyphs are drawn in (the surface's and its
     * variant's, and any {@link #alsoInk}), and what each is worn as where the popup stands now.
     */
    @NonNull private int[] mThemeInks;
    @NonNull private int[] mInks;
    @NonNull private int[] mNextInks;
    /** Another view whose text stands on this glass, beside the slab ({@link #inkOver}). */
    @Nullable private View mInkRoot;
    @Nullable private Runnable mOnInk;
    @NonNull private final int[] mInkAt = new int[2];
    @NonNull private final android.graphics.Rect mInkRect = new android.graphics.Rect();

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
        mThemeInks = new int[] {M3.onSurface(context), M3.onSurfaceVariant(context)};
        mInks = mThemeInks.clone();
        mNextInks = new int[mThemeInks.length];
    }

    /**
     * {@code themeInk} as the popup's text wears it where the popup stands: itself where it reads on
     * the face the glass shows, else the nearest tone that does ({@link
     * com.termux.app.glass.GlassService.InkSource}). Its own alpha kept.
     */
    public int ink(int themeInk) {
        for (int i = 0; i < mThemeInks.length; i++) {
            if (sameRgb(mThemeInks[i], themeInk)) return withAlphaOf(mInks[i], themeInk);
        }
        return themeInk;
    }

    /** Told when {@link #ink} changes its answer (the popup was placed, or its picture came or went). */
    public void setOnInkChanged(@Nullable Runnable onInk) {
        mOnInk = onInk;
    }

    /** {@code themeInk} too is the theme's ink here (a widget's own tones), re-inked as the others. */
    public void alsoInk(int themeInk) {
        if (indexOfRgb(themeInk) >= 0) return;
        int n = mThemeInks.length;
        mThemeInks = java.util.Arrays.copyOf(mThemeInks, n + 1);
        mThemeInks[n] = themeInk;
        mInks = java.util.Arrays.copyOf(mInks, n + 1);
        mInks[n] = themeInk;
        mNextInks = new int[n + 1];
    }

    /** {@code root}'s text stands on this glass too, though it is not in the slab (a card's content). */
    public void inkOver(@Nullable View root) {
        mInkRoot = root;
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
        reink();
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
        if (opacity != mOpacity) {
            mOpacity = opacity;
            refill();
        }
        reink();
    }

    /**
     * Learns the inks where the slab stands, on the face its fill shows, and re-inks the text and
     * monochrome glyphs drawn in the theme's inks: colours only, so nothing asks for a layout.
     * Run when the slab is placed and when its picture comes or goes, never per frame.
     */
    private void reink() {
        if (!mRoot.isAttachedToWindow() || mRoot.getWidth() <= 0 || mRoot.getHeight() <= 0) return;
        com.termux.app.glass.GlassService glass = com.termux.app.glass.GlassService.of(mRoot);
        com.termux.app.glass.GlassService.InkSource source = glass == null ? null : glass.inkSource();
        // The solid card is the theme's own surface: its inks read there as they are.
        boolean showsThrough = mLive || mClear;
        if (source != null && showsThrough) {
            mRoot.getLocationOnScreen(mInkAt);
            mInkRect.set(mInkAt[0], mInkAt[1], mInkAt[0] + mRoot.getWidth(), mInkAt[1] + mRoot.getHeight());
        }
        boolean adapted = false;
        for (int i = 0; i < mThemeInks.length; i++) {
            int theme = mThemeInks[i];
            mNextInks[i] = source == null || !showsThrough ? theme : withAlphaOf(source.inkAt(mInkRect,
                mOpacity / 100f, mLook.tintRgb, theme | 0xFF000000), theme);
            adapted |= mNextInks[i] != theme;
        }
        boolean changed = !java.util.Arrays.equals(mNextInks, mInks);
        // Text added since keeps the theme's inks until the next pass, which these cover.
        if (!changed && !adapted) return;
        System.arraycopy(mNextInks, 0, mInks, 0, mInks.length);
        for (int i = mRoot.mLayers; i < mRoot.getChildCount(); i++) reinkTree(mRoot.getChildAt(i));
        if (mInkRoot != null) reinkTree(mInkRoot);
        if (changed && mOnInk != null) mOnInk.run();
    }

    /** A view's colours as its owner set them, before this glass re-inked them. */
    private static final class Original {
        @Nullable ColorStateList text;
        @Nullable ColorStateList hint;
        @Nullable ColorStateList image;
        /** What this glass last set, to tell the owner's own later change from it. */
        @Nullable ColorStateList textSet;
        @Nullable ColorStateList hintSet;
        @Nullable ColorStateList imageSet;
        boolean compoundSet;
    }

    private void reinkTree(@NonNull View view) {
        if (view == mRoot) {
            for (int i = mRoot.mLayers; i < mRoot.getChildCount(); i++) reinkTree(mRoot.getChildAt(i));
            return;
        }
        if (view instanceof TextView) reinkText((TextView) view);
        else if (view instanceof ImageView) reinkImage((ImageView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) reinkTree(group.getChildAt(i));
        }
    }

    @NonNull
    private static Original originalOf(@NonNull View view) {
        Object tag = view.getTag(com.termux.R.id.popup_ink_original);
        if (tag instanceof Original) return (Original) tag;
        Original original = new Original();
        view.setTag(com.termux.R.id.popup_ink_original, original);
        return original;
    }

    private void reinkText(@NonNull TextView text) {
        ColorStateList now = text.getTextColors();
        Object tag = text.getTag(com.termux.R.id.popup_ink_original);
        Original original = tag instanceof Original ? (Original) tag : null;
        if (original == null && indexOfRgb(now.getDefaultColor()) < 0) return;
        if (original == null) original = originalOf(text);
        // The owner set a colour of its own since: that is the original now.
        if (now != original.textSet) original.text = now;
        ColorStateList want = worn(original.text);
        if (want != original.text) {
            text.setTextColor(want);
            original.textSet = text.getTextColors();
        } else if (original.textSet != null) {
            text.setTextColor(original.text);
            original.textSet = null;
        }
        // Monochrome glyphs beside the text (a menu row's icon, its check) wear its ink.
        // Their tint can't be read back, so a glyph re-inked returns to the text's own ink.
        if (hasCompound(text)) {
            if (original.textSet != null) {
                text.setCompoundDrawableTintList(original.textSet);
                original.compoundSet = true;
            } else if (original.compoundSet) {
                text.setCompoundDrawableTintList(original.text);
                original.compoundSet = false;
            }
        }
        ColorStateList hint = text.getHintTextColors();
        if (hint == null) return;
        if (hint != original.hintSet) original.hint = hint;
        ColorStateList wantHint = worn(original.hint);
        if (wantHint != original.hint) {
            text.setHintTextColor(wantHint);
            original.hintSet = text.getHintTextColors();
        } else if (original.hintSet != null) {
            text.setHintTextColor(original.hint);
            original.hintSet = null;
        }
    }

    private void reinkImage(@NonNull ImageView image) {
        ColorStateList now = image.getImageTintList();
        Object tag = image.getTag(com.termux.R.id.popup_ink_original);
        Original original = tag instanceof Original ? (Original) tag : null;
        if (original == null && (now == null || indexOfRgb(now.getDefaultColor()) < 0)) return;
        if (original == null) original = originalOf(image);
        if (now != original.imageSet) original.image = now;
        ColorStateList want = worn(original.image);
        if (want != original.image) {
            image.setImageTintList(want);
            original.imageSet = want;
        } else if (original.imageSet != null) {
            image.setImageTintList(original.image);
            original.imageSet = null;
        }
    }

    /** {@code colors} as worn here: itself unless its colour is a theme's ink this glass re-inks. */
    @Nullable
    private ColorStateList worn(@Nullable ColorStateList colors) {
        if (colors == null) return null;
        int from = colors.getDefaultColor();
        int to = ink(from);
        return to == from ? colors : ColorStateList.valueOf(to);
    }

    private static boolean hasCompound(@NonNull TextView text) {
        for (android.graphics.drawable.Drawable d : text.getCompoundDrawablesRelative()) {
            if (d != null) return true;
        }
        return false;
    }

    private int indexOfRgb(int color) {
        for (int i = 0; i < mThemeInks.length; i++) {
            if (sameRgb(mThemeInks[i], color)) return i;
        }
        return -1;
    }

    private static boolean sameRgb(int a, int b) {
        return (a & 0x00FFFFFF) == (b & 0x00FFFFFF);
    }

    private static int withAlphaOf(int color, int alphaFrom) {
        return (alphaFrom & 0xFF000000) | (color & 0x00FFFFFF);
    }

    @NonNull
    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
