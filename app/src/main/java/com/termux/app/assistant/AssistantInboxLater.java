package com.termux.app.assistant;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** When a row that waits may come back: in an hour, this evening while that is still ahead, tomorrow morning. */
final class AssistantInboxLater {
    private static final int EVENING = 20, MORNING = 8;
    private static final long HOUR_MS = 3_600_000L;

    @StringRes final int name;
    @DrawableRes final int icon;
    final long atMs;

    private AssistantInboxLater(@StringRes int name, @DrawableRes int icon, long atMs) {
        this.name = name;
        this.icon = icon;
        this.atMs = atMs;
    }

    @NonNull
    static List<AssistantInboxLater> from(long nowMs, @NonNull TimeZone zone) {
        List<AssistantInboxLater> times = new ArrayList<>();
        times.add(new AssistantInboxLater(R.string.assistant_inbox_hour, R.drawable.ic_ms_schedule, nowMs + HOUR_MS));
        long evening = at(nowMs, zone, 0, EVENING);
        if (evening > nowMs + HOUR_MS) times.add(new AssistantInboxLater(R.string.assistant_inbox_tonight, R.drawable.ic_ms_bedtime, evening));
        times.add(new AssistantInboxLater(R.string.assistant_inbox_tomorrow, R.drawable.ic_rl_sun, at(nowMs, zone, 1, MORNING)));
        return times;
    }

    private static long at(long nowMs, TimeZone zone, int days, int hour) {
        Calendar day = Calendar.getInstance(zone);
        day.setTimeInMillis(nowMs);
        day.add(Calendar.DAY_OF_YEAR, days);
        day.set(Calendar.HOUR_OF_DAY, hour);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        return day.getTimeInMillis();
    }
}
