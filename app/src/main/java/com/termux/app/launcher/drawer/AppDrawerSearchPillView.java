package com.termux.app.launcher.drawer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;

import com.termux.R;

/**
 * The drawer's query field — which is not a field at all.
 *
 * <p>It is a plain {@link View} that paints a hint, a query and a caret, and it never takes focus.
 * That is the whole design decision: the terminal owns the window's {@code InputConnection}, the
 * in-app keyboard is not an IME, and an {@code EditText} here would either steal that connection or
 * drag in {@code beginExternalTextInput()} — which calls {@code requestAccessoryGeometrySync()},
 * exactly the path the drawer transition freezes. The palette's filter row solved the same problem
 * the same way; this is the second instance of one pattern, not a new one.
 *
 * <p>So the pill displays state and reports two taps. Everything typed arrives at
 * {@link AppDrawerSearchController} through the keyboard's own interceptor, hardware key events or
 * committed IME text, and comes back here as {@link #setQuery}.
 *
 * <p>The corner radius is supplied by the caller and clamped to a capsule
 * ({@code min(surfaceRadiusPx, height / 2)}). There is deliberately no radius constant in this file:
 * the drawer's radius is a user preference the plane already resolves, and a literal here would put
 * a second, disagreeing corner inside the first one.
 */
public final class AppDrawerSearchPillView extends View {

    /** The pill's two taps. Both are display-surface reports; the pill changes nothing itself. */
    public interface Callbacks {

        /** The clear affordance was tapped while a query was showing. */
        void onSearchPillClear();

        /** The pill itself was tapped — a request for somewhere to type. */
        void onSearchPillTapped();
    }

    /** Pill height, in dp. The caller lays it out; this is only the default it starts from. */
    public static final float HEIGHT_DP = 46f;

    private static final float PAD_H_DP = 16f;
    private static final float TEXT_SP = 16f;
    /** Leading search glyph, drawn in the quieter ink before the query/hint. */
    private static final String SEARCH_GLYPH = "⌕";
    /**
     * Larger than the text it leads, because this glyph's ink is barely half its point size — at the
     * hint's own 16sp it measured 7dp tall against 15dp of text and read as a speck. 22sp brings its
     * ink up to the hint's cap height.
     */
    private static final float SEARCH_GLYPH_SP = 22f;
    private static final float GLYPH_TO_TEXT_DP = 8f;
    /** Width of the tap target at the trailing edge, which is larger than the glyph drawn in it. */
    private static final float CLEAR_TOUCH_DP = 44f;
    private static final float CLEAR_GLYPH_SP = 15f;
    private static final String CLEAR_GLYPH = "✕";
    /** Fill of the pill against the glass: a wash of the surface colour, not a second surface. */
    private static final int FILL_ALPHA = 15;
    private static final int STROKE_ALPHA = 33;
    /** The hint and the two glyphs: half the ink, or as much as reads. */
    private static final int QUIET_ALPHA = 0x80;
    /**
     * The hint is fully faded by this fold fraction, well before the capsule is too narrow; Trmx's
     * capsule's switch is gone by then too, and its folded pill's short hint fades in over the
     * same span at the fold's end.
     */
    static final float HINT_FADE_END_FOLD = 0.4f;

    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Every width the pill takes, kept with what it came from: a fold's or a caret's redraw measures little. */
    private final com.termux.app.controlbar.FittedWords.Measure mMeasure =
        new com.termux.app.controlbar.FittedWords.Measure(mText);
    private final com.termux.app.controlbar.FittedWords mHintFit = new com.termux.app.controlbar.FittedWords();
    private final com.termux.app.controlbar.FittedWords mQueryFit = new com.termux.app.controlbar.FittedWords();
    private final RectF mBounds = new RectF();
    private final float mDensity;
    private final float mScaledDensity;

    @Nullable private Callbacks mCallbacks;
    @NonNull private String mQuery = "";
    @NonNull private String mHint = "";
    /** Trmx's folded pill's hint, shorter than the bar's. */
    @NonNull private final String mFoldedHint;
    private int mCaret;
    /** The fold fraction and drawn edges {@link #applyMorph} last set; 0 is the full bar. */
    private float mFold;
    private float mDrawnLeft;
    private float mDrawnRight;
    /** The solved inks ({@link #setSolvedInk}); transparent means the scheme's. */
    @ColorInt private int mInk = Color.TRANSPARENT;
    @ColorInt private int mAccent = Color.TRANSPARENT;
    @ColorInt private int mVeil = Color.TRANSPARENT;
    @ColorInt private int mGround = Color.TRANSPARENT;
    /** What the quieter words are held to, at the user's legibility level. */
    private double mTarget = com.termux.app.chrome.OnGlass.TARGET_BODY_TEXT;
    private final AppDrawerQuietInk mQuiet = new AppDrawerQuietInk(QUIET_ALPHA);
    /** Whether the glass slab laid under this view is drawing the capsule's body. */
    private boolean mGlassShown;
    /** True while a DOWN that landed on the clear affordance is still live. */
    private boolean mClearPressed;
    /**
     * Trmx's one capsule: the switch or the round clear button (views of their own) stand at the
     * right end, so the text keeps {@link #mTrailingReservePx} clear and the pill draws no clear
     * glyph and takes no clear tap of its own.
     */
    private boolean mCapsule;
    private float mSheetCornerPx = -1f;
    private float mTrailingReservePx;
    /**
     * Trmx's capsule folds with its switch kept at the right end: the reserve stays through the
     * fold and no short hint comes in (the folded pill is the magnifier and the switch).
     */
    private boolean mFoldKeepsSwitch;
    /** The field has the keyboard: the accent outline (the capsule's only). */
    private boolean mFieldFocused;

    public AppDrawerSearchPillView(@NonNull Context context) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mScaledDensity = context.getResources().getDisplayMetrics().scaledDensity;
        // Never focusable, in any mode: a focus change here is a focus change away from the
        // terminal, and the terminal is what the keyboard is typing into.
        setFocusable(false);
        setFocusableInTouchMode(false);
        setClickable(true);
        setWillNotDraw(false);
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(Math.max(1f, mDensity));
        // Weight 500 per the mock's query text.
        mText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mHint = context.getString(R.string.app_drawer_search_hint);
        mFoldedHint = context.getString(R.string.app_drawer_search_folded_hint);
        // The same name for the full bar and the round button it folds into.
        setContentDescription(mHint);
    }

    public void setCallbacks(@Nullable Callbacks callbacks) {
        mCallbacks = callbacks;
    }

    /** The query and the caret offset into it, both straight off {@link AppDrawerSearchModel}. */
    public void setQuery(@NonNull String query, int caret) {
        if (mQuery.equals(query) && mCaret == caret) return;
        mQuery = query;
        mCaret = caret;
        invalidate();
    }

    public boolean hasQuery() {
        return !mQuery.isEmpty();
    }

    /**
     * {@link #setCapsule(boolean, float)}, with {@code foldKeepsSwitch}: the folded pill keeps the
     * switch at its right end ({@link AppDrawerCapsuleLayout.Result#foldKeepsSwitch}).
     */
    public void setCapsule(boolean capsule, float trailingReservePx, boolean foldKeepsSwitch) {
        float reserve = capsule ? Math.max(0f, trailingReservePx) : 0f;
        boolean keeps = capsule && foldKeepsSwitch;
        if (mCapsule == capsule && mTrailingReservePx == reserve && mFoldKeepsSwitch == keeps) {
            return;
        }
        mCapsule = capsule;
        mTrailingReservePx = reserve;
        mFoldKeepsSwitch = keeps;
        invalidate();
    }

    /**
     * Trmx's folded pill's magnifier and the padding before it, at the current font scale: where
     * the switch starts (after the capsule's gap) when the folded pill keeps it. Read where the
     * chrome is solved, never per frame.
     */
    public int foldedLeadPx() {
        mText.setTextSize(SEARCH_GLYPH_SP * mScaledDensity);
        float glyph = mText.measureText(SEARCH_GLYPH);
        return (int) Math.ceil(PAD_H_DP * mDensity + glyph);
    }

    /**
     * Trmx's folded pill's content width: the padding at both ends, the magnifier and the short
     * hint, at the current font scale. Read where the chrome is solved, never per frame.
     */
    public int foldedWidthPx() {
        float padH = PAD_H_DP * mDensity;
        mText.setTextSize(SEARCH_GLYPH_SP * mScaledDensity);
        float glyph = mText.measureText(SEARCH_GLYPH);
        mText.setTextSize(TEXT_SP * mScaledDensity);
        float hint = mText.measureText(mFoldedHint);
        return (int) Math.ceil(2f * padH + glyph + GLYPH_TO_TEXT_DP * mDensity + hint);
    }

    /** The search glyph takes the accent while the field has the keyboard; the capsule has no ring. */
    public void setFieldFocused(boolean shown) {
        if (mFieldFocused == shown) return;
        mFieldFocused = shown;
        invalidate();
    }

    public boolean isFieldFocused() {
        return mFieldFocused;
    }

    /** The ink the capsule's text is drawn in: solved on the glass, else the scheme's. */
    public int inkColor() {
        if (mGlassShown && Color.alpha(mInk) != 0) return mInk;
        return MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface,
            ContextCompat.getColor(getContext(), R.color.termux_on_surface));
    }

    /** The accent the caret, the focused magnifier and the switch's lit segment wear. */
    public int accentColor() {
        if (mGlassShown && Color.alpha(mAccent) != 0) return mAccent;
        return MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary,
            ContextCompat.getColor(getContext(), R.color.termux_primary));
    }

    /** What the capsule's text stands on, opaque: solved on the glass, else the solid body. */
    @ColorInt
    public int ground() {
        if (mGlassShown && Color.alpha(mGround) != 0) return mGround;
        return ColorUtils.compositeColors(ColorUtils.setAlphaComponent(inkColor(), FILL_ALPHA), solidBody());
    }

    /** The ink of "Search apps" and the magnifier, as it is drawn on {@link #ground}. */
    @ColorInt
    public int quietInk() {
        return mQuiet.on(ground(), inkColor(), mTarget);
    }

    /** The contrast the capsule's quieter words are held to. */
    public double target() {
        return mTarget;
    }

    /** The card's own surface, which the capsule draws itself in without glass. */
    @ColorInt
    private int solidBody() {
        return com.termux.app.chrome.OnGlass.opaque(MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorSurface,
            ContextCompat.getColor(getContext(), R.color.termux_surface_panel)));
    }

    /**
     * Applies one fold fraction (0 the full bar, 1 the round button): the view is moved by a
     * draw-time translation and draws its capsule between the morph's drawn edges, so nothing is
     * laid out per frame. The hint fades out first and the glyph ends centred in the circle.
     */
    public void applyMorph(float fraction, @NonNull AppDrawerChromeLayout.Morph morph) {
        boolean changed = mFold != fraction || mDrawnLeft != morph.drawnLeft
            || mDrawnRight != morph.drawnRight;
        mFold = fraction;
        mDrawnLeft = morph.drawnLeft;
        mDrawnRight = morph.drawnRight;
        if (getTranslationX() != morph.translationX) setTranslationX(morph.translationX);
        if (getTranslationY() != morph.translationY) setTranslationY(morph.translationY);
        if (changed) invalidate();
    }

    /**
     * Whether glass (Live or the wallpaper's frost) is laid under this view and draws the body.
     * Without it the capsule draws its own solid body, the card's surface colour, so the rows
     * beneath never show through the text; with it the body is the glass alone.
     */
    public void setGlassShown(boolean shown) {
        if (mGlassShown == shown) return;
        mGlassShown = shown;
        invalidate();
    }

    /**
     * The inks solved on what the capsule stands on, as Home's page bar pill's are: the text and
     * glyph ink, the caret's accent and the veil laid over the glass under the ink (transparent for
     * none), on the {@code ground} they were solved on. Transparent {@code ink} puts the scheme's own ink back.
     * Dress passes only.
     *
     * @param target the contrast the quieter words are held to, at the user's legibility level already
     */
    public void setSolvedInk(@ColorInt int ink, @ColorInt int accent, @ColorInt int veil, @ColorInt int ground,
                             double target) {
        if (mInk == ink && mAccent == accent && mVeil == veil && mGround == ground && mTarget == target) return;
        mGround = ground;
        mTarget = target;
        mInk = ink;
        mAccent = accent;
        mVeil = veil;
        invalidate();
    }

    /** The capsule's left edge in the view's own coordinates (the glass slab's outline). */
    public float capsuleLeftPx() {
        return drawnLeft();
    }

    /** The capsule's right edge in the view's own coordinates. */
    public float capsuleRightPx() {
        return drawnRight();
    }

    /** The capsule actually drawn, in the parent's coordinates: what a touch or a hold sees. */
    public void getDrawnRect(@NonNull RectF out) {
        float originX = getLeft() + getTranslationX();
        float originY = getTop() + getTranslationY();
        out.set(originX + drawnLeft(), originY, originX + drawnRight(), originY + getHeight());
    }

    /** The capsule's edges in the view's own coordinates: the whole view while the bar is full. */
    private float drawnLeft() {
        return mFold <= 0f ? 0f : mDrawnLeft;
    }

    private float drawnRight() {
        return mFold <= 0f ? getWidth() : mDrawnRight;
    }

    /**
     * The sheet's corner the capsule is concentric with, set when the drawer is dressed;
     * negative: a full pill.
     */
    public void setSheetCornerPx(float sheetCornerPx) {
        float next = sheetCornerPx < 0f ? -1f : sheetCornerPx;
        if (mSheetCornerPx == next) return;
        mSheetCornerPx = next;
        invalidate();
    }

    /** The radius painted: the sheet's corner less the edge gap, up to a full pill. */
    public float resolveRadiusPx() {
        return mSheetCornerPx < 0f ? getHeight() * 0.5f
            : AppDrawerCapsuleLayout.capsuleRadiusPx(mSheetCornerPx, getHeight(), mDensity);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) return;
        // On glass the ink is the one solved on the ground; without it, the scheme's.
        int onSurface = inkColor();
        int accent = accentColor();
        float radius = resolveRadiusPx();
        float inset = mStroke.getStrokeWidth() * 0.5f;
        float left = drawnLeft();
        float right = drawnRight();
        float fold = Math.max(0f, Math.min(1f, mFold));
        mBounds.set(left + inset, inset, right - inset, height - inset);
        if (mGlassShown && Color.alpha(mVeil) != 0) {
            mFill.setColor(mVeil);
            canvas.drawRoundRect(mBounds, radius, radius, mFill);
        }
        if (!mGlassShown) {
            // No glass: the card's own surface, solid, under the wash.
            mFill.setColor(solidBody());
            canvas.drawRoundRect(mBounds, radius, radius, mFill);
            mFill.setColor(ColorUtils.setAlphaComponent(onSurface, FILL_ALPHA));
            canvas.drawRoundRect(mBounds, radius, radius, mFill);
        }
        mStroke.setColor(ColorUtils.setAlphaComponent(onSurface, STROKE_ALPHA));
        canvas.drawRoundRect(mBounds, radius, radius, mStroke);

        float padH = PAD_H_DP * mDensity;
        mText.setTextSize(TEXT_SP * mScaledDensity);
        Paint.FontMetrics metrics = mText.getFontMetrics();
        float baseline = (height * 0.5f) - ((metrics.ascent + metrics.descent) * 0.5f);
        // Leading search glyph in the quieter ink, then the query/hint after a small gap.
        int quiet = quietInk();
        mText.setTextSize(SEARCH_GLYPH_SP * mScaledDensity);
        mText.setColor(mFieldFocused ? accent : quiet);
        float glyphWidth = mMeasure.width(SEARCH_GLYPH, mText.getTextSize(), mText.getTypeface());
        // The glyph rides from the leading edge to the middle of the capsule as it folds; in
        // Trmx's capsule it keeps the narrowing leading edge, the short hint beside it.
        float glyphX = mCapsule ? left + padH
            : left + padH + fold * (((right - left) - glyphWidth) * 0.5f - padH);
        canvas.drawText(SEARCH_GLYPH, glyphX, baseline, mText);
        float glyphAdvance = glyphWidth + GLYPH_TO_TEXT_DP * mDensity;
        mText.setTextSize(TEXT_SP * mScaledDensity);
        float textLeft = glyphX + glyphAdvance;
        // Folding, the capsule's switch fades away and its reserve with it; a switch the folded
        // pill keeps rides in with the right edge, its reserve with it.
        float reserveFold = mFoldKeepsSwitch ? 0f : fold;
        float textRight = mCapsule
            ? right - (padH + (1f - reserveFold) * Math.max(0f, mTrailingReservePx - padH))
            : right - padH - (hasQuery() ? clearWidthPx() : 0f);
        float available = Math.max(0f, textRight - textLeft);

        if (!hasQuery() && mCapsule && fold > 0f) {
            // The bar's hint fades out and the folded pill's short one in, each cut by a clip (no
            // string is made per frame).
            float out = 1f - Math.min(1f, fold / HINT_FADE_END_FOLD);
            float in = mFoldKeepsSwitch ? 0f
                : Math.max(0f, (fold - (1f - HINT_FADE_END_FOLD)) / HINT_FADE_END_FOLD);
            int save = canvas.save();
            canvas.clipRect(textLeft, 0f, Math.max(textLeft, textRight), height);
            if (out > 0f) {
                mText.setColor(faded(quiet, out));
                canvas.drawText(mHint, textLeft, baseline, mText);
            }
            if (in > 0f) {
                mText.setColor(faded(quiet, Math.min(1f, in)));
                canvas.drawText(mFoldedHint, textLeft, baseline, mText);
            }
            canvas.restoreToCount(save);
            return;
        }

        if (!hasQuery()) {
            // Gone before the capsule is too narrow for it.
            float hintFade = 1f - Math.min(1f, fold / HINT_FADE_END_FOLD);
            if (hintFade <= 0f) return;
            mText.setColor(faded(quiet, hintFade));
            canvas.drawText(ellipsizeEnd(mHint, available), textLeft, baseline, mText);
            return;
        }

        mText.setColor(onSurface);
        String shown = ellipsizeStart(mQuery, available);
        canvas.drawText(shown, textLeft, baseline, mText);

        // Caret: the same one-pixel rule the palette draws, at the same fraction of the line.
        int caret = Math.max(0, Math.min(mCaret, mQuery.length()));
        float caretX = textLeft + Math.min(mMeasure.width(mQuery, caret, mText.getTextSize(), mText.getTypeface(), null),
            available);
        mFill.setColor(accent);
        canvas.drawRect(caretX, baseline + metrics.ascent * 0.86f, caretX + Math.max(1f, mDensity),
            baseline + (metrics.descent * 0.6f), mFill);

        // The capsule's clear button is a view of its own, with its own spoken label.
        if (mCapsule) return;
        mText.setColor(quiet);
        mText.setTextSize(CLEAR_GLYPH_SP * mScaledDensity);
        float clearWidth = mMeasure.width(CLEAR_GLYPH, mText.getTextSize(), mText.getTypeface());
        canvas.drawText(CLEAR_GLYPH, right - padH - clearWidth, baseline, mText);
    }

    /** {@code ink} at {@code share} of its own alpha. */
    @ColorInt
    private static int faded(@ColorInt int ink, float share) {
        return ColorUtils.setAlphaComponent(ink, Math.round(Color.alpha(ink) * share));
    }

    /** How many widths the pill has measured: a redraw that changed nothing measures none. */
    @androidx.annotation.VisibleForTesting
    int measuresForTest() {
        return mMeasure.count();
    }

    private float clearWidthPx() {
        return CLEAR_TOUCH_DP * mDensity;
    }

    /** Cuts an over-long hint at its end, where a cut reads as one; kept until the hint or its room changes. */
    @NonNull
    private String ellipsizeEnd(@NonNull String text, float available) {
        if (available <= 0f || text.isEmpty()) return "";
        float size = mText.getTextSize();
        return mHintFit.fit(mMeasure, text, available, size, size, mText.getTypeface(),
            com.termux.app.controlbar.FittedWords.Cut.END).shown();
    }

    /** Keeps the tail of an over-long query visible: what was typed last is what is being read. */
    @NonNull
    private String ellipsizeStart(@NonNull String text, float available) {
        if (available <= 0f || text.isEmpty()) return "";
        float size = mText.getTextSize();
        return mQueryFit.fit(mMeasure, text, available, size, size, mText.getTypeface(),
            com.termux.app.controlbar.FittedWords.Cut.START).shown();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Folded, the view still stands where the full bar was; only the circle answers.
                if (!AppDrawerFloatingList.capsuleContains(event.getX(), event.getY(), drawnLeft(),
                    drawnRight(), getHeight())) return false;
                mClearPressed = hasQuery() && isOverClear(event.getX());
                return true;
            case MotionEvent.ACTION_UP: {
                boolean clear = mClearPressed && hasQuery() && isOverClear(event.getX());
                mClearPressed = false;
                if (mCallbacks == null) return true;
                if (clear) {
                    mCallbacks.onSearchPillClear();
                } else {
                    mCallbacks.onSearchPillTapped();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mClearPressed = false;
                return true;
            default:
                return true;
        }
    }

    private boolean isOverClear(float x) {
        if (mCapsule) return false;
        return x >= drawnRight() - clearWidthPx();
    }

    @Override
    public void setFocusable(int focusable) {
        // The one way this view could ever take focus is a caller asking it to. Refused at the
        // setter rather than trusted at the constructor: focus here is focus away from the terminal,
        // which owns the window's InputConnection.
        super.setFocusable(NOT_FOCUSABLE);
    }

    @Override
    public boolean onCheckIsTextEditor() {
        // Belt and braces against a system IME that walks the tree looking for an editor: this view
        // has no InputConnection to give and must never be offered one.
        return false;
    }
}
