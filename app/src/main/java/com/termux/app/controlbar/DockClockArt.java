package com.termux.app.controlbar;

import android.app.AlarmManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetSpan;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;
import com.termux.app.launcher.widget.builtin.ClockFace;
import com.termux.app.launcher.widget.builtin.ClockFaceDrawer;
import com.termux.app.launcher.widget.builtin.ClockWidgetSettings;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.Locale;

/**
 * The Dock clock's larger forms (spec dock-items-by-size-2026-12-09): the face picked in its card,
 * drawn by the Clock widget's own {@link ClockFaceDrawer} so the two cannot drift, the date, and
 * the next alarm. Not a view: the bar that holds the clock draws it into the item's box.
 *
 * <p>The drawer is made again only when the face, the ink or the 24-hour setting changes; the
 * words only when the minute does. A draw allocates nothing. Digits change in place (the drawer's
 * lazy mode), so the Dock runs no animation for its clock.</p>
 */
final class DockClockArt {
    private static final long MINUTE_MS = 60_000L;
    private static final long DAY_MS = 24L * 60L * MINUTE_MS;
    /** The Flip face's tiles round at this share of the box's height, as the wallpaper clock's. */
    private static final float TILE_RADIUS_SHARE = 0.12f;

    @NonNull private final Context mContext;
    @Nullable private ClockFaceDrawer mDrawer;
    @NonNull private ClockFace mFace = ClockWidgetSettings.FALLBACK_FACE;
    /** The bar's ink at rest ({@link #setInk}); a crossing's blended frames never reach it. */
    @ColorInt private int mInk = 0xFFFFFFFF;
    @Nullable private ClockFace mDrawnFace;
    @ColorInt private int mDrawnInk;
    private boolean mDrawnIs24;
    private int mBoxWidth = -1;
    private int mBoxHeight = -1;

    private long mMinute = Long.MIN_VALUE;
    private boolean mIs24 = true;
    @NonNull private String mDate = "";
    @NonNull private String mAlarm = "";
    /** The date, then the alarm when there is one: the three-line form's words. */
    @NonNull private String mDateAndAlarm = "";
    /** Whether a form that shows the next alarm is placed: only then is the alarm asked for. */
    private boolean mWantsAlarm;

    DockClockArt(@NonNull Context context) {
        mContext = context;
    }

    /**
     * The bar's ink at rest, which the face is drawn in. Told by the bar's resting ink only, never a
     * page crossing's blend, so the drawer is remade once per landing, not on every frame. True
     * when it changed.
     */
    boolean setInk(@ColorInt int ink) {
        if (ink == mInk) return false;
        mInk = ink;
        return true;
    }

    /** The face's key as {@code dock.clock_face} stores it; an unknown key keeps the default. */
    void setFace(@Nullable String key) {
        // Only the faces the Dock offers: a key it no longer does (Numerals, Tape) wears the default.
        ClockFace face = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
            .TRMX_DOCK_CLOCK_FACES.contains(key) ? ClockFace.fromKey(key) : null;
        mFace = face == null ? ClockWidgetSettings.FALLBACK_FACE : face;
    }

    /**
     * The face's box, its width over its height: the dial is round, the written faces are a line
     * of digits. The Dock gives the face a box of this shape so it scales as one piece.
     */
    float widthOverHeight() {
        return mFace == ClockFace.ANALOG ? 1f : DIGITS_WIDTH_OVER_HEIGHT;
    }

    /** A written face's box: wide enough for "12:34" at the height its digits stand. */
    private static final float DIGITS_WIDTH_OVER_HEIGHT = 2.4f;

    @NonNull
    ClockFace face() {
        return mFace;
    }

    /** "Wed 9 Dec" as the phone writes it, for the minute last read. */
    @NonNull
    String date() {
        return mDate;
    }

    /** "Alarm 07:30", or empty with no alarm set or none asked for. */
    @NonNull
    String alarm() {
        return mAlarm;
    }

    /** "Wed 9 Dec · Alarm 07:30", or the date alone with no alarm. */
    @NonNull
    String dateAndAlarm() {
        return mDateAndAlarm;
    }

    /**
     * The time now: the words are worked out again when the minute changed, or when the alarm is
     * newly wanted. Cheap when nothing changed, so a draw may call it.
     */
    void setTime(long wallMs, boolean wantsAlarm) {
        long minute = Math.floorDiv(wallMs, MINUTE_MS);
        if (minute == mMinute && wantsAlarm == mWantsAlarm) return;
        mMinute = minute;
        mWantsAlarm = wantsAlarm;
        mIs24 = android.text.format.DateFormat.is24HourFormat(mContext);
        Date now = new Date(minute * MINUTE_MS);
        mDate = format("EEEMMMd", now);
        mAlarm = wantsAlarm ? alarmWords(wallMs) : "";
        mDateAndAlarm = mAlarm.isEmpty() ? mDate : mDate + " \u00b7 " + mAlarm;
        ClockFaceDrawer drawer = mDrawer;
        if (drawer != null) drawer.setTime(timeAt(minute * MINUTE_MS), 0L);
    }

    /** The drawer the last face was painted with, for a test; null before the first. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    ClockFaceDrawer drawerForTest() {
        return mDrawer;
    }

    /** Paints the face into {@code box} in the ink at rest. */
    void drawFace(@NonNull Canvas canvas, @NonNull RectF box) {
        int ink = mInk;
        int width = Math.round(box.width());
        int height = Math.round(box.height());
        if (width <= 0 || height <= 0) return;
        ClockFaceDrawer drawer = drawerFor(ink);
        if (width != mBoxWidth || height != mBoxHeight) {
            mBoxWidth = width;
            mBoxHeight = height;
            drawer.setTilesOwnGround(height * TILE_RADIUS_SHARE);
            drawer.sizeChanged(width, height);
        }
        int saved = canvas.save();
        canvas.translate(box.left, box.top);
        drawer.draw(canvas, width, height, 0L);
        canvas.restoreToCount(saved);
    }

    /** The drawer for the face in {@code ink}: made again only when the face, the ink or the hour format moved. */
    @NonNull
    private ClockFaceDrawer drawerFor(@ColorInt int ink) {
        ClockFaceDrawer drawer = mDrawer;
        if (drawer != null && mDrawnFace == mFace && mDrawnInk == ink && mDrawnIs24 == mIs24) return drawer;
        int opaque = ink | 0xFF000000;
        int ground = groundUnder(opaque);
        drawer = new ClockFaceDrawer(mContext, BuiltinWidgetStyle.onPhoto(mContext, opaque, ground));
        drawer.setSpan(BuiltinWidgetSpan.TWO_BY_ONE);
        long wall = mMinute == Long.MIN_VALUE ? System.currentTimeMillis() : mMinute * MINUTE_MS;
        // Centred in its box, as the wallpaper clock is: the Dock's boxes are any shape.
        drawer.configure(mFace, false, false, mIs24, true, true, timeAt(wall));
        drawer.setGround(ground);
        mDrawer = drawer;
        mDrawnFace = mFace;
        mDrawnInk = ink;
        mDrawnIs24 = mIs24;
        mBoxWidth = -1;
        mBoxHeight = -1;
        return drawer;
    }

    /**
     * The opaque colour the face is toned against. The Dock is glass, so there is no one colour
     * under it: the side of the ink's opposite stands in, as the bar's own glyphs assume.
     */
    @ColorInt
    static int groundUnder(@ColorInt int ink) {
        return ColorUtils.calculateLuminance(ink) > 0.5 ? 0xFF1C1C1E : 0xFFF2F2F2;
    }

    @NonNull
    private String alarmWords(long wallMs) {
        AlarmManager alarms = (AlarmManager) mContext.getSystemService(Context.ALARM_SERVICE);
        AlarmManager.AlarmClockInfo next = alarms == null ? null : alarms.getNextAlarmClock();
        if (next == null) return "";
        long at = next.getTriggerTime();
        Date when = new Date(at);
        String time = android.text.format.DateFormat.getTimeFormat(mContext).format(when);
        // Beyond a day the weekday says which one.
        String shown = at - wallMs > DAY_MS ? format("EEE", when) + " " + time : time;
        return mContext.getString(R.string.dock_clock_next_alarm, shown);
    }

    @NonNull
    private static String format(@NonNull String skeleton, @NonNull Date date) {
        String pattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton);
        return new java.text.SimpleDateFormat(pattern, Locale.getDefault()).format(date);
    }

    @NonNull
    private static ZonedDateTime timeAt(long wallMs) {
        return ZonedDateTime.ofInstant(Instant.ofEpochMilli(wallMs), ZoneId.systemDefault());
    }
}
