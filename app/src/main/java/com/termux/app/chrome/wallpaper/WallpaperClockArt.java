package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredStore;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetSpan;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;
import com.termux.app.launcher.widget.builtin.ClockFace;
import com.termux.app.launcher.widget.builtin.ClockFaceDrawer;
import com.termux.app.launcher.widget.builtin.ClockWidgetSettings;
import com.termux.app.wall.WallpaperClockPolicy;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.Locale;

/**
 * Draws a Layered photo's wallpaper clock into the boxes {@link WallpaperClockPolicy} places: one
 * of the Home Clock widget's eight faces through the widget's own drawing seam
 * ({@link ClockFaceDrawer}), so the two cannot drift, and an optional date line under it. One per
 * drawer and per thread: the wallpaper's own view, glass's composer on the blur worker, the shader
 * front view, the making screen's preview.
 *
 * <p>The face is the widget's, centred as on a 1×1, Minimal at the widget's default weight, with
 * no seconds and no animation: it changes in place on the minute. It stands on the ground measured
 * from the photo under it ({@link WallpaperClockPolicy#groundFor}); the Flip's tiles are filled
 * with that ground. Everything a draw needs is prepared when the clock, the minute or the boxes
 * change; {@link #draw} allocates nothing.</p>
 */
public final class WallpaperClockArt {

    /** The faces the wallpaper clock offers, in the order the Clock widget lists them. */
    public static final ClockFace[] FACES = ClockFace.values();

    /** The faces edit mode's clock card offers: all eight, the light, bold and mono ones first. */
    public static final ClockFace[] CARD_FACES = {ClockFace.MINIMAL, ClockFace.SLAB, ClockFace.LCD,
        ClockFace.FLIP, ClockFace.LED, ClockFace.TAPE, ClockFace.ANALOG, ClockFace.NUMERALS};

    /** The face a saved key names; Minimal, the default, for any this build does not know. */
    @NonNull
    public static ClockFace faceOf(@Nullable String key) {
        ClockFace face = ClockFace.fromKey(key);
        return face == null ? ClockFace.MINIMAL : face;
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
    /** The Flip's tiles' corner as a share of the box's height. */
    private static final float TILE_RADIUS_SHARE = 0.12f;

    @NonNull private final Context mContext;
    @Nullable private ClockFaceDrawer mDrawer;
    @NonNull private final Paint mDatePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    @NonNull private final RectF mClockBox = new RectF();
    @NonNull private final RectF mDateBox = new RectF();
    @NonNull private ClockFace mFace = ClockFace.MINIMAL;
    @ColorInt private int mInk;
    @ColorInt private int mGround;
    private boolean mIs24 = true;
    private boolean mDate;
    private boolean mConfigured;
    private long mMinute = Long.MIN_VALUE;
    private long mWallMs;
    @NonNull private String mDateText = "";
    private float mDateBaseline;
    @Nullable private Locale mDateLocale;
    @Nullable private SimpleDateFormat mDateFormat;

    public WallpaperClockArt(@NonNull Context context) {
        mContext = context;
        mDatePaint.setTextAlign(Paint.Align.CENTER);
        mDatePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    /**
     * What the clock is: its face, its ink, the ground it stands on, the date line, the hour
     * format. Returns true when the drawing changed.
     */
    public boolean configure(@NonNull LayeredStore.Clock clock, @ColorInt int ink,
                             @ColorInt int ground, boolean is24) {
        ClockFace face = faceOf(clock.face);
        int opaque = ink | 0xFF000000;
        int under = ground | 0xFF000000;
        if (mConfigured && face == mFace && opaque == mInk && under == mGround && is24 == mIs24
            && clock.date == mDate) {
            return false;
        }
        boolean redraw = !mConfigured || face != mFace || opaque != mInk || under != mGround
            || is24 != mIs24;
        mConfigured = true;
        mFace = face;
        mInk = opaque;
        mGround = under;
        mIs24 = is24;
        mDate = clock.date;
        mDatePaint.setColor(opaque);
        if (redraw) makeDrawer();
        layoutDate();
        return true;
    }

    /** A drawer for the face in the ink on the ground; on change only, never in a draw. */
    private void makeDrawer() {
        ClockFaceDrawer drawer = new ClockFaceDrawer(mContext,
            BuiltinWidgetStyle.onPhoto(mContext, mInk, mGround));
        drawer.setSpan(BuiltinWidgetSpan.TWO_BY_ONE);
        drawer.setFitCeiling(com.termux.app.terminal.ClockFaceRenderer.WALLPAPER_FIT_MAX_SCALE);
        drawer.configure(mFace, ClockWidgetSettings.medium(Bundle.EMPTY), false, mIs24, true, true,
            timeAt(mMinute == Long.MIN_VALUE ? System.currentTimeMillis() : mWallMs));
        drawer.setGround(mGround);
        drawer.setTilesOwnGround(mClockBox.height() * TILE_RADIUS_SHARE);
        drawer.sizeChanged(Math.round(mClockBox.width()), Math.round(mClockBox.height()));
        mDrawer = drawer;
    }

    @NonNull
    private static ZonedDateTime timeAt(long wallMs) {
        return ZonedDateTime.ofInstant(Instant.ofEpochMilli(wallMs), ZoneId.systemDefault());
    }

    /** The time to show; returns true when the minute (and so the drawing) changed. */
    public boolean setTime(long wallMs) {
        long minute = Math.floorDiv(wallMs, 60_000L);
        if (minute == mMinute) return false;
        mMinute = minute;
        mWallMs = wallMs;
        ClockFaceDrawer drawer = mDrawer;
        if (drawer != null) drawer.setTime(timeAt(wallMs), 0L);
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
        boolean resized = Math.round(mClockBox.width()) != Math.round(right - left)
            || Math.round(mClockBox.height()) != Math.round(bottom - top);
        mClockBox.set(left, top, right, bottom);
        mDateBox.set(dateLeft, dateTop, dateRight, dateBottom);
        // The tiles' corner follows the box's height: the drawer is made again for a new size.
        if (resized && mConfigured) makeDrawer();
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

    /** The face drawn now. */
    @NonNull
    public ClockFace face() {
        return mFace;
    }

    /** The date line's text, empty before the first {@link #setTime}. */
    @NonNull
    public String dateLine() {
        return mDateText;
    }

    /** True once a face, a time and a box are set: {@link #draw} paints something. */
    public boolean ready() {
        return mConfigured && mDrawer != null && mMinute != Long.MIN_VALUE
            && Math.round(mClockBox.width()) > 0 && Math.round(mClockBox.height()) > 0;
    }

    /** Paints the clock and its date line. Allocates nothing. */
    public void draw(@NonNull Canvas canvas) {
        if (!ready()) return;
        ClockFaceDrawer drawer = mDrawer;
        int width = Math.round(mClockBox.width());
        int height = Math.round(mClockBox.height());
        int save = canvas.save();
        canvas.translate(mClockBox.left, mClockBox.top);
        drawer.draw(canvas, width, height, 0L);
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
