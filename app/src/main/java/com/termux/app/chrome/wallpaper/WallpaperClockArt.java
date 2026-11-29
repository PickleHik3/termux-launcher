package com.termux.app.chrome.wallpaper;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredStore;
import com.termux.app.launcher.widget.builtin.ClockFace;
import com.termux.app.terminal.ClockFaceRenderer;
import com.termux.app.wall.WallpaperClockPolicy;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Draws a Layered photo's wallpaper clock into the boxes {@link WallpaperClockPolicy} places: the
 * built-in clock's face through the shared {@link ClockFaceRenderer} in its wallpaper variant
 * ({@link ClockFaceRenderer#forWallpaper}), and an optional date line under it. One per drawer and
 * per thread: the wallpaper's own view, glass's composer on the blur worker, the making screen's
 * preview. Everything a draw needs is prepared when the clock, the minute or the boxes change;
 * {@link #draw} allocates nothing.
 *
 * <p>The faces offered are the six the shared renderer draws ({@link #FACES}); the widget's own
 * Analog and Numerals are drawn by the widget's view and are not offered here.</p>
 */
public final class WallpaperClockArt {

    /** The faces the wallpaper clock offers, in the order the making screen lists them. */
    public static final ClockFace[] FACES = {ClockFace.MINIMAL, ClockFace.SLAB, ClockFace.FLIP,
        ClockFace.LCD, ClockFace.LED, ClockFace.TAPE};

    /** The face a saved key names, Minimal for any this build does not offer. */
    @NonNull
    public static ClockFace faceOf(@Nullable String key) {
        ClockFace face = ClockFace.fromKey(key);
        if (face == null) return ClockFace.MINIMAL;
        for (ClockFace offered : FACES) if (offered == face) return face;
        return ClockFace.MINIMAL;
    }

    /**
     * The ink a clock is drawn in: the colour the user picked, else the one measured from the photo
     * ({@code measuredNow}, or the saved measure when that is 0), else near white.
     */
    @ColorInt
    public static int inkOf(@NonNull LayeredStore.Clock clock, @ColorInt int measuredNow) {
        if (!clock.fromPhoto()) return clock.colour;
        if (measuredNow != 0) return measuredNow;
        return clock.measured != 0 ? clock.measured : WallpaperClockPolicy.FALLBACK_INK;
    }

    /** The date line's text height as a share of its line, and the most of the box's width it takes. */
    private static final float DATE_TEXT_SHARE = 0.78f;
    private static final float DATE_WIDTH_SHARE = 0.96f;

    @NonNull private final ClockFaceRenderer mRenderer;
    @NonNull private final Paint mDatePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    @NonNull private final RectF mClockBox = new RectF();
    @NonNull private final RectF mDateBox = new RectF();
    @NonNull private ClockFace mFace = ClockFace.MINIMAL;
    @ColorInt private int mInk;
    private boolean mIs24 = true;
    private boolean mDate;
    private boolean mConfigured;
    private long mMinute = Long.MIN_VALUE;
    private long mWallMs;
    @NonNull private String mDateText = "";
    private float mDateBaseline;
    @Nullable private Locale mDateLocale;
    @Nullable private SimpleDateFormat mDateFormat;

    public WallpaperClockArt(@NonNull Resources resources) {
        mRenderer = ClockFaceRenderer.forWallpaper(resources);
        mRenderer.setAlignment(TermuxPreferenceConstants.TERMUX_APP.TOP_PANE_CLOCK_ALIGNMENT_CENTER);
        mRenderer.setPeriodShown(true);
        mDatePaint.setTextAlign(Paint.Align.CENTER);
        mDatePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    /**
     * What the clock is: its face, its ink, the date line, the hour format. Returns true when the
     * drawing changed.
     */
    public boolean configure(@NonNull LayeredStore.Clock clock, @ColorInt int ink, boolean is24) {
        ClockFace face = faceOf(clock.face);
        int opaque = ink | 0xFF000000;
        if (mConfigured && face == mFace && opaque == mInk && is24 == mIs24 && clock.date == mDate) {
            return false;
        }
        boolean hourFormat = mConfigured && is24 != mIs24;
        mConfigured = true;
        mFace = face;
        mInk = opaque;
        mIs24 = is24;
        mDate = clock.date;
        mRenderer.setStyle(face.rendererStyle(false));
        mRenderer.setUseAmPm(!is24);
        // Ink stands on the side opposite it: the renderer keeps an ink that already reads there.
        int ground = WallpaperClockPolicy.isLightInk(opaque) ? Color.BLACK : Color.WHITE;
        mRenderer.setPalette(new ClockFaceRenderer.Palette(opaque, opaque, opaque, ground, ground,
            ground, ground, ground, opaque));
        mRenderer.setBandInk(ground, opaque);
        mDatePaint.setColor(opaque);
        if (hourFormat && mMinute != Long.MIN_VALUE) mRenderer.updateTime(mWallMs, 0L);
        layoutDate();
        return true;
    }

    /** The time to show; returns true when the minute (and so the drawing) changed. */
    public boolean setTime(long wallMs) {
        long minute = Math.floorDiv(wallMs, 60_000L);
        if (minute == mMinute) return false;
        mMinute = minute;
        mWallMs = wallMs;
        mRenderer.updateTime(wallMs, 0L);
        mDateText = dateText(wallMs);
        layoutDate();
        return true;
    }

    /**
     * Where the clock draws, in the canvas's coordinates: {@link WallpaperClockPolicy#boxesInto}'s
     * answer. Returns true when the boxes changed.
     */
    public boolean setBoxes(@NonNull float[] boxes) {
        float left = boxes[WallpaperClockPolicy.CLOCK_LEFT];
        float top = boxes[WallpaperClockPolicy.CLOCK_TOP];
        float right = boxes[WallpaperClockPolicy.CLOCK_RIGHT];
        float bottom = boxes[WallpaperClockPolicy.CLOCK_BOTTOM];
        float dateLeft = boxes[WallpaperClockPolicy.DATE_LEFT];
        float dateTop = boxes[WallpaperClockPolicy.DATE_TOP];
        float dateRight = boxes[WallpaperClockPolicy.DATE_RIGHT];
        float dateBottom = boxes[WallpaperClockPolicy.DATE_BOTTOM];
        if (mClockBox.left == left && mClockBox.top == top && mClockBox.right == right
            && mClockBox.bottom == bottom && mDateBox.left == dateLeft && mDateBox.top == dateTop
            && mDateBox.right == dateRight && mDateBox.bottom == dateBottom) {
            return false;
        }
        mClockBox.set(left, top, right, bottom);
        mDateBox.set(dateLeft, dateTop, dateRight, dateBottom);
        mRenderer.setFitBudget(Math.round(mClockBox.width()), Math.round(mClockBox.height()), false);
        layoutDate();
        return true;
    }

    /** The clock's box as last set. */
    @NonNull
    public RectF clockBox() {
        return mClockBox;
    }

    /** The ink the clock is drawn in. */
    @ColorInt
    public int ink() {
        return mInk;
    }

    /** The date line's text, empty before the first {@link #setTime}. */
    @NonNull
    public String dateLine() {
        return mDateText;
    }

    /** True once a face, a time and a box are set: {@link #draw} paints something. */
    public boolean ready() {
        return mConfigured && mMinute != Long.MIN_VALUE && mRenderer.hasSnapshot()
            && Math.round(mClockBox.width()) > 0 && Math.round(mClockBox.height()) > 0;
    }

    /** Paints the clock and its date line. Allocates nothing. */
    public void draw(@NonNull Canvas canvas) {
        if (!ready()) return;
        int width = Math.round(mClockBox.width());
        int height = Math.round(mClockBox.height());
        int save = canvas.save();
        canvas.translate(mClockBox.left, mClockBox.top);
        mRenderer.draw(canvas, width, height, 0L);
        canvas.restoreToCount(save);
        if (mDate && !mDateText.isEmpty() && mDateBox.height() > 0f) {
            canvas.drawText(mDateText, mDateBox.centerX(), mDateBaseline, mDatePaint);
        }
    }

    /** Sizes the date line to its box: as tall as the line allows, narrowed to fit its width. */
    private void layoutDate() {
        if (!mDate || mDateText.isEmpty() || mDateBox.height() <= 0f) return;
        float size = mDateBox.height() * DATE_TEXT_SHARE;
        mDatePaint.setTextSize(size);
        float width = mDatePaint.measureText(mDateText);
        float room = mDateBox.width() * DATE_WIDTH_SHARE;
        if (width > room && width > 0f) {
            size *= room / width;
            mDatePaint.setTextSize(size);
        }
        Paint.FontMetrics metrics = mDatePaint.getFontMetrics();
        mDateBaseline = mDateBox.centerY() - (metrics.ascent + metrics.descent) / 2f;
    }

    /** The day as the locale writes it in full: "Sunday 29 November". Once a minute, never in a draw. */
    @NonNull
    private String dateText(long wallMs) {
        Locale locale = Locale.getDefault();
        if (mDateFormat == null || !locale.equals(mDateLocale)) {
            String pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM");
            if (pattern == null || pattern.isEmpty()) pattern = "EEEE d MMMM";
            mDateFormat = new SimpleDateFormat(pattern, locale);
            mDateLocale = locale;
        }
        mDateFormat.setTimeZone(java.util.TimeZone.getDefault());
        return mDateFormat.format(new Date(wallMs));
    }
}
