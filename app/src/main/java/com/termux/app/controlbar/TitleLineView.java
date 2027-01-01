package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * A bare window's title line (spec bare-single-window 2026-12-16) in the chrome layer, behind the
 * top row: it wears the row's glass, cut as {@link TitleLine} places it, and draws what the
 * window's own title bar holds (its name or tabs and the pane pill) where the window stands. It
 * takes no touch: a press falls through to the pane, whose bar stands right under it.
 */
final class TitleLineView extends View
        implements com.termux.app.chrome.GroundStripView.GlassSpan, com.termux.app.chrome.LivePicture.Reach {

    /** The glow's strength over the glass when the window wants the user. */
    static final int GLOW_ALPHA = 0x48;

    @NonNull private final List<TitleLine.Content> mContents = new ArrayList<>();
    @NonNull private final Paint mPaint = new Paint();
    @NonNull private final Path mOutlinePath = new Path();
    @NonNull private final Path mRoomPath = new Path();
    @NonNull private final float[] mRadii = new float[8];
    @Nullable private TitleLine.Place mPlace;
    @Nullable private TopSpot.GlassSource mGlassSource;
    private boolean mGlassWorn;
    private int mInk = 0xFFE6E1E5;
    /** How much of its height shows, from the bar it joins (a swipe toward a split window). */
    private float mShare = 1f;
    @NonNull private final android.graphics.Rect mClip = new android.graphics.Rect();
    @NonNull private final FadingView mShown = new FadingView(this, () -> { }, this::letGlassGo);

    TitleLineView(@NonNull Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(GONE);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                TitleLine.Place place = mPlace;
                float r = place == null ? 0f : place.cornerPx;
                int shown = shownPx();
                float top = place != null && place.squareBottom ? view.getHeight() - shown : 0f;
                if (place != null && shown < r && JoinedCorner.CUTS) {
                    JoinedCorner.cardPart(mOutlinePath, mRoomPath, view.getWidth(), top, top + shown,
                        top - (place.squareTop ? 2f * r : 0f), top + shown + (place.squareBottom ? 2f * r : 0f), r);
                    outline.setPath(mOutlinePath);
                    return;
                }
                java.util.Arrays.fill(mRadii, r);
                if (place == null || place.squareTop) java.util.Arrays.fill(mRadii, 0, 4, 0f);
                if (place != null && place.squareBottom) java.util.Arrays.fill(mRadii, 4, 8, 0f);
                mOutlinePath.reset();
                mOutlinePath.addRoundRect(0, top, view.getWidth(), top + shown, mRadii, Path.Direction.CW);
                outline.setConvexPath(mOutlinePath);
            }
        });
    }

    void setGlassSource(@Nullable TopSpot.GlassSource source) {
        if (source == mGlassSource) return;
        letGlassGo();
        mGlassSource = source;
        dressGlass();
    }

    /** The windows the line shows, the one in front first; drawn again only when they changed. */
    void setContents(@NonNull List<? extends TitleLine.Content> contents) {
        if (mContents.equals(contents)) return;
        for (TitleLine.Content c : mContents) if (!contents.contains(c)) c.watchLine(null);
        mContents.clear();
        mContents.addAll(contents);
        for (TitleLine.Content c : mContents) c.watchLine(this);
        invalidate();
    }

    /** The row's ink: the line's parts and its hairline wear it. */
    void setInk(int ink) {
        if (ink == mInk) return;
        mInk = ink;
        invalidate();
    }

    /** Where the line stands and its shape; true when it changed. */
    boolean setPlace(@Nullable TitleLine.Place place) {
        if (place == null ? mPlace == null : place.equals(mPlace)) return false;
        boolean reshaped = mPlace == null || place == null || mPlace.cornerPx != place.cornerPx
            || mPlace.squareTop != place.squareTop || mPlace.squareBottom != place.squareBottom;
        mPlace = place;
        if (reshaped) {
            invalidateOutline();
            dressGlass();
            cut();
        }
        invalidate();
        return true;
    }

    @Nullable
    TitleLine.Place place() {
        return mPlace;
    }

    /**
     * Shows {@code share} of the line's height, drawn in towards the bar it joins (its top, or on
     * the Dock its bottom), its round edge and rim with it: nothing is laid out, no glass made.
     */
    void setShare(float share) {
        float now = Math.max(0f, Math.min(1f, share));
        if (now == mShare) return;
        mShare = now;
        cut();
    }

    /** How much of the line's height shows, px. */
    int shownPx() {
        return Math.round(getHeight() * mShare);
    }

    @Override public int glassFromPx() {
        return -1;
    }

    @Override public int glassToPx() {
        return -1;
    }

    /** It is the end of the card it makes with the bar it joins: its shape goes on past both corners there. */
    @Override public int glassTopPx() {
        TitleLine.Place place = mPlace;
        return place == null ? 0 : place.squareBottom ? getHeight() - shownPx()
            : place.joined ? -Math.round(2f * place.cornerPx) : 0;
    }

    @Override public int glassPastPx() {
        TitleLine.Place place = mPlace;
        return place != null && place.joined && place.squareBottom ? Math.round(2f * place.cornerPx) : 0;
    }

    @Override public int liveReachPx() {
        return 0;
    }

    /** Lower than its corner, its round edge bends in what lies as far under the bar as the arc runs on. */
    @Override public int liveReachTopPx() {
        TitleLine.Place place = mPlace;
        return JoinedCorner.CUTS && place != null && place.joined && place.squareTop ? Math.round(place.cornerPx) : 0;
    }

    @Override public int liveReachBottomPx() {
        TitleLine.Place place = mPlace;
        return JoinedCorner.CUTS && place != null && place.joined && place.squareBottom ? Math.round(place.cornerPx) : 0;
    }

    private void cut() {
        int h = getHeight();
        int shown = shownPx();
        TitleLine.Place place = mPlace;
        boolean up = place != null && place.squareBottom;
        if (getBackground() instanceof FlushGlass && place != null) {
            // Never shorter than its two corners, or they shrink: it reaches further past the joined edge.
            int past = Math.max(0, Math.round(place.cornerPx) - shown);
            ((FlushGlass) getBackground()).cut(up ? h - shown : -past, up ? -past : h - shown);
        }
        invalidateOutline();
        if (mShare >= 1f || h <= 0) {
            if (getClipBounds() != null) setClipBounds(null);
            return;
        }
        if (up) mClip.set(0, h - shown, getWidth(), h);
        else mClip.set(0, 0, getWidth(), shown);
        setClipBounds(mClip);
    }

    /**
     * Fades the line in or out, as the bar it joins does, or {@code atOnce}; its glass goes with the
     * last of it.
     */
    void show(boolean shown, boolean atOnce) {
        if (mShown.show(shown, atOnce) && shown) dressGlass();
    }

    /** Whether the line only draws on, sent away: it stays where it stood. */
    boolean leaving() {
        return mShown.leaving();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        dressGlass();
        cut();
    }

    /**
     * Wears the bar's glass, at the line's corner; laid past each square edge, so the glass's own
     * round corners fall outside and the outline cuts it straight.
     */
    private void dressGlass() {
        TopSpot.GlassSource source = mGlassSource;
        TitleLine.Place place = mPlace;
        if (source == null || place == null || getVisibility() != VISIBLE || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        Drawable glass = source.glass(place.cornerPx, this);
        mGlassWorn = glass != null;
        int extra = Math.round(place.cornerPx) + 1;
        setBackground(glass == null ? null
            : new FlushGlass(glass, 0, place.squareTop ? extra : 0, 0, place.squareBottom ? extra : 0));
        cut();
    }

    /** The look changed: the line is dressed again, as the bar it is joined to is. */
    void restyle() {
        dressGlass();
    }

    private void letGlassGo() {
        TopSpot.GlassSource source = mGlassSource;
        if (source != null && mGlassWorn) source.letGo(this);
        mGlassWorn = false;
        FadingView.wearNothing(this);
    }

    /** Its glass, its hairline and what stands on it go as one where its window's bar fades. */
    @Override
    public void draw(@NonNull Canvas canvas) {
        float fade = mContents.isEmpty() ? 1f : mContents.get(0).lineFade();
        if (fade <= 0f) return;
        int saved = fade >= 1f ? canvas.save() : canvas.saveLayerAlpha(null, Math.round(255f * fade));
        super.draw(canvas);
        canvas.restoreToCount(saved);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        TitleLine.Place place = mPlace;
        if (place == null) return;
        int band = place.bandTop - place.top;
        if (!mContents.isEmpty() && mContents.get(0).wantsAttention()) {
            mPaint.setColor(ColorUtils.setAlphaComponent(com.termux.app.tiling.PaneMarkLook.ATTENTION_FILL,
                GLOW_ALPHA));
            canvas.drawRect(0f, band, getWidth(), getHeight(), mPaint);
        }
        for (int i = 0; i < mContents.size(); i++) mContents.get(i).drawLine(canvas, this, band, mInk);
        if (place.joined) {
            // The hairline where the line meets its bar, as Docked's sheet draws its seams.
            mPaint.setColor(ColorUtils.setAlphaComponent(mInk, CapsuleLook.borderAlpha()));
            float y = place.squareBottom ? getHeight() - 1f : 0f;
            canvas.drawRect(0f, y, getWidth(), y + 1f, mPaint);
        }
    }
}
