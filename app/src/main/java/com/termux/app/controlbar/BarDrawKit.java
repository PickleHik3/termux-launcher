package com.termux.app.controlbar;

import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * What the control bar's drawers share: the size they draw at, the two paints and scratch objects (allocated
 * once, never per frame), and the ink, accent and form the view sets. The view owns the values; a
 * drawer only reads them.
 */
final class BarDrawKit {
    /** The screen's density. */
    final float screenDensity;
    /** The density everything here is drawn at: the screen's, times the side Dock's size on a rail ({@link #setScale}). */
    float density;
    /** The user's font scale, as the bar's type was sized with. */
    float fontScale = 1f;
    @NonNull final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Every width taken on {@link #text}, kept with what it came from: a redraw that changed no words measures none. */
    @NonNull final FittedWords.Measure measure = new FittedWords.Measure(text);
    @NonNull final Rect iconBounds = new Rect();
    @NonNull final RectF scratch = new RectF();
    /** The capsule glass every capsule is drawn with. */
    @NonNull final CapsuleGlass capsule;
    /** The card the plates stand in: a plate in its corner runs with its arc. */
    @NonNull final DockCard card;
    /** The faces of the bar's type ({@link BarType}), made once. */
    @NonNull final Typeface labelFace = face(BarType.LABEL_WEIGHT);
    @NonNull final Typeface readingFace = face(BarType.READING_WEIGHT);
    @NonNull final Typeface segmentFace = face(BarType.SEGMENT_WEIGHT);
    int ink = 0xFFE6E1E5;
    int accent = 0xFFA8C7FA;
    /** The scheme's tertiary and secondary, which the memory and battery glyph fills wear (#491). */
    int tertiary = 0xFFD0BCFF;
    int secondary = 0xFFA8D5C0;
    /** The capsules' backing for the ink ({@link ReadingPill#backingColor}), worked out as the ink changes. */
    int capsuleBacking = ReadingPill.backingColor(0xFFE6E1E5);
    @NonNull ControlBarForm form = ControlBarForm.TWO_ROWS;
    /** The equipment the bar is dressed as while a screen effect is on; null for a bar without one. */
    @Nullable private com.termux.app.chrome.RetroCaseSkin mSkin;

    void setSkin(@Nullable com.termux.app.chrome.RetroCaseSkin skin) {
        mSkin = skin;
        capsule.setSkin(skin);
    }

    /** Whether the bar is dressed as equipment wherever a Workspace shows, now or once it does. */
    boolean dressed() {
        return mSkin != null && mSkin.worn() != null;
    }

    /** The skin while its plastic shows, else null: the bar's marks are drawn as pieces of it. */
    @Nullable
    com.termux.app.chrome.RetroCaseSkin plastic() {
        com.termux.app.chrome.RetroCaseSkin skin = mSkin;
        return skin != null && skin.share() > 0f ? skin : null;
    }

    /** {@code view} draws pieces of the case, on or not yet: it is drawn again as that comes in. */
    void follow(@NonNull android.view.View view) {
        if (mSkin != null) mSkin.follow(view);
    }

    /** The ink and accent the bar was told, chosen on its glass: what it wears where it is no equipment. */
    int ownInk = ink;
    int ownAccent = accent;

    /** {@link #ink} and {@link #accent} for this frame: the bar's own, turning into the case's print and lamp as the plastic comes in. */
    void followCase() {
        com.termux.app.chrome.RetroCaseSkin skin = plastic();
        ink = skin == null ? ownInk : ColorUtils.blendARGB(ownInk, skin.worn().ink, skin.share());
        accent = skin == null ? ownAccent : ColorUtils.blendARGB(ownAccent, skin.worn().lit, skin.share());
    }

    /** {@code glassInk} for what is kept drawn and not made again per frame: it changes over once, midway. */
    int keptInk(int glassInk) {
        return mSkin == null ? glassInk : mSkin.inkOn(glassInk);
    }

    /** {@code colour}, a fill of the bar's glass, as much of it as is left while the case comes in ({@link CapsuleGlass#glassLeft}). */
    int onGlass(int colour) {
        return ColorUtils.setAlphaComponent(colour, Math.round((colour >>> 24) * capsule.glassLeft()));
    }

    /** The place of what is in front: the accent's fill on glass, turning into the case's mark as that comes in. */
    void drawMark(@NonNull android.graphics.Canvas canvas, @NonNull RectF at, float radius) {
        com.termux.app.chrome.RetroCaseSkin skin = plastic();
        if (skin == null || !skin.hides()) {
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(onGlass(ownAccent));
            canvas.drawRoundRect(at, radius, radius, fill);
        }
        if (skin != null) skin.drawMark(canvas, at, radius);
    }

    /** What is printed on {@link #drawMark}, given what reads on the accent. */
    int markInk(int onAccent) {
        com.termux.app.chrome.RetroCaseSkin skin = plastic();
        return skin == null ? onAccent : skin.markInk(onAccent);
    }

    /** What a mark's halo is made of, so it stands off what it lies on: the capsules' backing, or the case. */
    int haloBacking() {
        com.termux.app.chrome.RetroCase front = mSkin == null ? null : mSkin.inFront();
        return ColorUtils.setAlphaComponent(front == null ? capsuleBacking : front.bed, 255);
    }

    /** The accent for what {@link #keptInk} inks; on a display, the display's. */
    int keptAccent() {
        if (mOnDisplay) return accent;
        return mSkin == null ? ownAccent : mSkin.lampOn(ownAccent);
    }

    /** Whether what is drawn now stands on a display ({@link #beginDisplay}). */
    private boolean mOnDisplay;

    /** The inks the bar goes back to after {@link #beginDisplay}. */
    private int mInkOutside;
    private int mAccentOutside;
    private int mTertiaryOutside;
    private int mSecondaryOutside;

    /** The colour of the display being drawn on, for what is drawn whole and never blended; 0 off a display. */
    int glow;

    /** What is drawn until {@link #endDisplay} glows on a display's glass, all of it in the display's one colour. */
    void beginDisplay(@NonNull com.termux.app.chrome.RetroCaseSkin skin) {
        mOnDisplay = true;
        mInkOutside = ink;
        mAccentOutside = accent;
        mTertiaryOutside = tertiary;
        mSecondaryOutside = secondary;
        int lamp = skin.worn().displayInk;
        glow = skin.inFront() == null ? 0 : lamp;
        ink = ColorUtils.blendARGB(ink, lamp, skin.share());
        // The glyphs' fills are kept drawings, made again per colour: they change over once, midway.
        accent = glow == 0 ? ownAccent : lamp;
        if (glow != 0) tertiary = secondary = lamp;
    }

    void endDisplay() {
        glow = 0;
        mOnDisplay = false;
        ink = mInkOutside;
        accent = mAccentOutside;
        tertiary = mTertiaryOutside;
        secondary = mSecondaryOutside;
    }

    BarDrawKit(float density) {
        screenDensity = density;
        this.density = density;
        capsule = new CapsuleGlass(density);
        card = new DockCard(density);
    }

    /** Draws everything at {@code scale} of its size from now on; whether that changed it. */
    boolean setScale(float scale) {
        float scaled = screenDensity * scale;
        if (scaled == density) return false;
        density = scaled;
        capsule.setDensity(scaled);
        card.setDensity(scaled);
        return true;
    }

    /** {@link #pageLight} and {@link #litInk}, and what they were worked out from. */
    private int mPageLight;
    private int mLitInk;
    private int mPageLightAccent;
    private boolean mPageLightDark;

    /** The page in front's light ({@link PageLight}), worked out again only as the accent or the ink's side changes. */
    int pageLight() {
        syncLights();
        return mPageLight;
    }

    /** The ink of a lit tool or key: the accent, or its light where the accent would not read ({@link PageLight#legible}). */
    int litInk() {
        syncLights();
        return mLitInk;
    }

    private void syncLights() {
        boolean dark = ColorUtils.calculateLuminance(ink) > 0.5d;
        if (mPageLight == 0 || mPageLightAccent != accent || mPageLightDark != dark) {
            mPageLightAccent = accent;
            mPageLightDark = dark;
            mPageLight = PageLight.of(accent, dark);
            mLitInk = PageLight.legible(accent, dark);
        }
    }

    float dp(float value) {
        return value * density;
    }

    /** {@code sp} in pixels at the bar's density and font scale. */
    float sp(float sp) {
        return BarType.px(sp, fontScale, density);
    }

    float textHeight() {
        Paint.FontMetrics metrics = text.getFontMetrics();
        return metrics.descent - metrics.ascent;
    }

    /** The system face at {@code weight}; before Android 9 the nearest of regular and bold. */
    @NonNull
    private static Typeface face(int weight) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Typeface.create(Typeface.DEFAULT, weight, false);
        }
        return Typeface.create(Typeface.DEFAULT, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
    }
}
