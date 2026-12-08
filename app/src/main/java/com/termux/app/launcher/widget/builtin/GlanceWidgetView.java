package com.termux.app.launcher.widget.builtin;

import android.app.AlarmManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.text.format.DateFormat;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.statusbar.WeatherController;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The first look of the day (glossary: Glance), at 4×1 and 2×1: the date and the weather now on
 * the first line, and on the second the one item that matters most — an event within two hours,
 * a low battery, an alarm within twelve hours, or the next event today — hidden when there is
 * none. It never shows the time. Always drawn Bare ({@link #asksBare}): no card, its ink straight
 * on the wallpaper, measured there. The view only draws its plan ({@link GlanceLayoutPlanner}),
 * from the one reading everything that shows Glance shares ({@link GlanceReading}). A tap opens
 * what line two is about, or the calendar.
 */
public class GlanceWidgetView extends BuiltinWidgetView {
    @NonNull private final GlanceReading reading;
    /** What the plan on screen was drawn from, so an unchanged minute redraws nothing. */
    @NonNull private String shownSignature = "";
    /** The item line two shows, for a tap; null when it shows none. */
    @Nullable private GlanceLayoutPlanner.Item shownItem;

    public GlanceWidgetView(@NonNull Context context, @NonNull BuiltinWidgetServices services,
                            @NonNull BuiltinWidgetStyle style) {
        super(context, BuiltinWidgetKind.GLANCE, services, style);
        reading = new GlanceReading(context, services);
    }

    /** Glance has no card: it is always Bare. */
    @Override protected boolean asksBare() { return true; }

    /** The plan is laid out at the card's own size, so the card is never zoomed to fill. */
    @Override protected boolean zoomsToFill(@NonNull BuiltinWidgetSpan span) { return false; }

    // ----- lifecycle ------------------------------------------------------------------------

    @Override protected void onStart() {
        reading.start(this::refresh);
        refresh();
    }

    @Override protected void onStop() {
        reading.stop();
    }

    @Override protected void onTap() {
        if (isPreview()) return;
        reading.open(shownItem);
    }

    // ----- layouts --------------------------------------------------------------------------

    @Override protected void onBuild(@NonNull FrameLayout frame, @NonNull BuiltinWidgetSpan span,
                                     @NonNull BuiltinWidgetUi ui) {
        render(frame, span, glance());
    }

    /** Draws the plan again when what it says has moved. */
    private void refresh() {
        if (!isStarted()) return;
        GlanceLayoutPlanner.Content next = glance();
        if (signature(next).equals(shownSignature)) return;
        FrameLayout frame = content();
        frame.removeAllViews();
        render(frame, span(), next);
    }

    private void render(@NonNull FrameLayout frame, @NonNull BuiltinWidgetSpan span,
                        @NonNull GlanceLayoutPlanner.Content shown) {
        shownSignature = signature(shown);
        shownItem = shown.item;
        setContentDescription(reading.describe(shown));
        float fontScale = WidgetTokens.typeScale(getResources());
        frame.addView(new WidgetPlanView(getContext(), style(), (widthDp, heightDp, measure) ->
            GlanceLayoutPlanner.plan(span, widthDp, heightDp, fontScale, shown, measure)),
            new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
    }

    /** What the widget has to say now; sample content on a picker card. */
    @NonNull private GlanceLayoutPlanner.Content glance() {
        if (!isPreview()) return reading.content();
        ZonedDateTime now = ZonedDateTime.now();
        GlanceLayoutPlanner.Words words = reading.words();
        WeatherWidgetModel sample = WeatherWidgetModel.sample();
        long soon = now.toInstant().toEpochMilli() + 40L * 60_000L;
        GlanceLayoutPlanner.Item item = new GlanceLayoutPlanner.Item(
            GlanceLayoutPlanner.Kind.EVENT_SOON,
            words.eventSoon(getContext().getString(R.string.bw_glance_sample_event),
                words.time(soon), 40L),
            GlanceLayoutPlanner.GLYPH_EVENT, WidgetLayoutPlan.Ink.STRONG, null);
        return new GlanceLayoutPlanner.Content(ClockWidgetSupport.date("EEEMMMd", now),
            sample.temp, sample.glyph, GlanceReading.skyInk(sample.tone), item);
    }

    /** What a plan was drawn from: the same signature draws the same plan. */
    @NonNull private static String signature(@NonNull GlanceLayoutPlanner.Content content) {
        GlanceLayoutPlanner.Item item = content.item;
        return content.date + '\u0000' + content.temp + '\u0000' + content.weatherGlyph
            + '\u0000' + content.weatherInk + '\u0000'
            + (item == null ? "" : item.kind + "\u0000" + item.text);
    }
}
