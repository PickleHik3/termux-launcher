package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Part;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * The Calendar (ticket #114, spec #101): one widget in several designs ({@link CalendarDesign}).
 * The weekday, the date and a dot per event of today at 1×1; the next event at 2×1; the week as
 * pills at 4×1; at 2×2 today's events, the month, the month as dots or the date alone; at 4×2
 * five weeks, an almanac's page or the day beside its events. The settings pick the 2×2's and the
 * 4×2's. Without calendar access a tap on the card asks for it, unless the design shows no events.
 * The old {@code agenda} and {@code calendar.month} open as it, on the events and on the month
 * ({@link BuiltinWidgetAliases}).
 *
 * <p>The layout is {@link CalendarLayoutPlanner}'s plan: its text is drawn by the plan view, what
 * the widget draws itself is views laid out under it in their FACE boxes, and its TOUCH boxes get
 * transparent targets over it. Their colours are {@link CalendarInk}'s, for the ground the widget
 * stands on now, and move with it in place. The minute tick redraws only when something the user
 * can see would change; the source redraws on new events and on a new day.</p>
 */
public class CalendarWidgetView extends BuiltinWidgetView {
    /** Today as the big date card draws it, for a picture of one: the weekday over the date. */
    @NonNull public static View stillDate(@NonNull Context context, int text, int accent) {
        java.time.LocalDate today = java.time.LocalDate.now();
        java.util.Locale locale = java.util.Locale.getDefault();
        int pad = Math.round(12 * context.getResources().getDisplayMetrics().density);
        android.widget.LinearLayout still = new android.widget.LinearLayout(context);
        still.setOrientation(android.widget.LinearLayout.VERTICAL);
        still.setPadding(pad, pad, 0, 0);
        android.widget.TextView weekday = new android.widget.TextView(context);
        weekday.setText(CalendarWidgetFormats.heading(
            CalendarWidgetFormats.weekdayLong(today.getDayOfWeek(), locale), locale));
        weekday.setTextSize(13f);
        weekday.setTextColor(text);
        still.addView(weekday);
        CalendarNumberView number = new CalendarNumberView(context, String.valueOf(today.getDayOfMonth()),
            CalendarTypefaces.of(context, CalendarTypefaces.Face.CONDENSED), true, true, null);
        number.dress(accent);
        still.addView(number, new android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return still;
    }

    @Nullable private CalendarEventsSource.Snapshot shown;
    @NonNull private String shownSignature = "";
    /** Whether the last drawing had calendar access, for the tap. */
    private boolean permitted = true;
    @Nullable private CalendarCard card;

    private final CalendarEventsSource.Listener sourceListener = snapshot -> {
        if (isStarted()) populate();
    };
    private final BuiltinWidgetServices.TickListener tick = () -> {
        if (isStarted()) refresh(now());
    };

    public CalendarWidgetView(@NonNull Context context, @NonNull BuiltinWidgetServices services,
                              @NonNull BuiltinWidgetStyle style) {
        super(context, BuiltinWidgetKind.CALENDAR, services, style);
    }

    // ----- settings -------------------------------------------------------------------------

    /**
     * What the 2×2 shows and what the 4×2 shows, the size the widget has now first; each choice
     * drawn as itself where there is room.
     */
    @NonNull @Override public List<ConfigField> configFields() {
        Context context = getContext();
        List<ConfigField.Option> square = new ArrayList<>();
        square.add(new ConfigField.Option(CalendarDesign.SQUARE_EVENTS,
            context.getString(R.string.bw_calendar_view_events)));
        square.add(new ConfigField.Option(CalendarDesign.SQUARE_MONTH,
            context.getString(R.string.bw_calendar_view_month)));
        square.add(new ConfigField.Option(CalendarDesign.SQUARE_DOTS,
            context.getString(R.string.bw_calendar_view_dots)));
        square.add(new ConfigField.Option(CalendarDesign.SQUARE_DATE,
            context.getString(R.string.bw_calendar_view_date)));
        List<ConfigField.Option> wide = new ArrayList<>();
        wide.add(new ConfigField.Option(CalendarDesign.WIDE_WEEKS,
            context.getString(R.string.bw_calendar_wide_weeks)));
        wide.add(new ConfigField.Option(CalendarDesign.WIDE_ALMANAC,
            context.getString(R.string.bw_calendar_wide_almanac)));
        wide.add(new ConfigField.Option(CalendarDesign.WIDE_DAY,
            context.getString(R.string.bw_calendar_wide_day)));
        List<ConfigField> fields = new ArrayList<>();
        fields.add(ConfigField.choice(CalendarDesign.KEY_SQUARE,
            context.getString(R.string.bw_calendar_view), CalendarDesign.SQUARE_EVENTS, square,
            (tile, value) -> picture(tile, BuiltinWidgetSpan.TWO_BY_TWO, CalendarDesign.KEY_SQUARE,
                value)));
        fields.add(ConfigField.choice(CalendarDesign.KEY_WIDE,
            context.getString(R.string.bw_calendar_wide), CalendarDesign.WIDE_WEEKS, wide,
            (tile, value) -> picture(tile, BuiltinWidgetSpan.FOUR_BY_TWO, CalendarDesign.KEY_WIDE,
                value)));
        if (span() == BuiltinWidgetSpan.FOUR_BY_TWO) Collections.reverse(fields);
        return fields;
    }

    /** The sample day in the design {@code value} names, as a picture for the settings sheet. */
    @NonNull private View picture(@NonNull Context context, @NonNull BuiltinWidgetSpan span,
                                  @NonNull String key, @NonNull String value) {
        // As wide as its tile makes it, so that no picture pushes another choice out of sight.
        android.widget.ImageView picture = new android.widget.ImageView(context) {
            @Override protected void onMeasure(int width, int height) {
                setMeasuredDimension(getDefaultSize(0, width), getDefaultSize(0, height));
            }
        };
        picture.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        // On the sheet's own theme and surface, not in the inks measured where the widget stands.
        CalendarWidgetView sample = new CalendarWidgetView(context, services,
            BuiltinWidgetStyle.resolve(context, style().numeralsChoice, false,
                services.host().monoTypeface()));
        Bundle config = new Bundle();
        config.putString(key, value);
        picture.setImageDrawable(BuiltinWidgetHost.picture(sample, span, config,
            Math.round(PICTURE_DP * style().density)));
        return picture;
    }

    /** The longest side of a design's picture in the settings sheet. */
    private static final int PICTURE_DP = 104;

    /** What the widget is set to draw at its size now. */
    @VisibleForTesting @NonNull CalendarDesign design() {
        Bundle config = config();
        return CalendarDesign.of(span(), config.getString(CalendarDesign.KEY_SQUARE),
            config.getString(CalendarDesign.KEY_WIDE));
    }

    // ----- lifecycle ------------------------------------------------------------------------

    /** The plan is laid out at the card's own size, so the card is never zoomed to fill. */
    @Override protected boolean zoomsToFill(@NonNull BuiltinWidgetSpan span) { return false; }

    @Override protected void onBuild(@NonNull FrameLayout frame, @NonNull BuiltinWidgetSpan span,
                                     @NonNull BuiltinWidgetUi ui) {
        populate();
    }

    @Override protected void onStart() {
        CalendarEventsSource source = CalendarEventsSource.of(services);
        source.subscribe(services, sourceListener);
        services.addTickListener(tick);
        // The day may have turned, or an event ended, while the widget was away.
        if (source.snapshot() != shown) populate();
        else refresh(now());
    }

    @Override protected void onStop() {
        CalendarEventsSource.of(services).unsubscribe(sourceListener);
        services.removeTickListener(tick);
    }

    /** The ground moved under the card: the glass, its opacity, or the wallpaper behind it. */
    @Override protected void onCardChanged() {
        if (card != null) card.dress();
    }

    /** A tap on the card asks for calendar access while it is off, else opens the calendar. */
    @Override protected void onTap() {
        if (isPreview()) return;
        if (design().showsEvents()
            && (!permitted || !CalendarEventsSource.hasPermission(getContext()))) {
            services.host().requestCalendarPermission();
            return;
        }
        CalendarWidgetSupport.openCalendarAt(getContext(), System.currentTimeMillis());
    }

    // ----- drawing --------------------------------------------------------------------------

    /** Plans the current span again with the events as they are now. */
    private void populate() { draw(CalendarWidgetSupport.dayFor(this, services, now())); }

    /** Draws again if what the card shows, or says to a screen reader, is another thing at {@code now}. */
    @VisibleForTesting void refresh(long now) {
        CalendarWidgetSupport.Day day = CalendarWidgetSupport.dayFor(this, services, now);
        if (!signature(day).equals(shownSignature)) draw(day);
    }

    private long now() {
        return isPreview() ? CalendarWidgetSupport.previewNow(ZoneId.systemDefault())
            : System.currentTimeMillis();
    }

    /** Draws {@code day}. */
    private void draw(@NonNull CalendarWidgetSupport.Day day) {
        shown = isPreview() ? null : CalendarEventsSource.of(services).snapshot();
        FrameLayout frame = content();
        BuiltinWidgetSpan span = span();
        permitted = day.permitted;
        Drawing drawing = drawing(day);
        frame.removeAllViews();
        float fontScale = WidgetTokens.typeScale(getResources());
        CalendarLayoutPlanner.Words words = words();
        CalendarCard next = new CalendarCard(getContext(), drawing, (widthDp, heightDp, measure) ->
            CalendarLayoutPlanner.plan(span, widthDp, heightDp, fontScale, drawing.content, words,
                measure));
        card = next;
        frame.addView(next, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT));
        shownSignature = signature(day);
        setContentDescription(describe(day, drawing));
    }

    /** What one drawing holds: the planner's content, and the events and days behind it. */
    private static final class Drawing {
        @NonNull final CalendarWidgetSupport.Day day;
        @NonNull final CalendarLayoutPlanner.Content content;
        @NonNull final List<CalendarEvent> today;
        @Nullable final CalendarEvent tomorrow;
        /** The days the design draws, from the first day of a week; null for a blank cell. */
        @NonNull final List<CalendarDays.Day> days;
        @NonNull final LocalDate weekStart;

        Drawing(@NonNull CalendarWidgetSupport.Day day,
                @NonNull CalendarLayoutPlanner.Content content, @NonNull List<CalendarEvent> today,
                @Nullable CalendarEvent tomorrow, @NonNull List<CalendarDays.Day> days,
                @NonNull LocalDate weekStart) {
            this.day = day; this.content = content; this.today = today; this.tomorrow = tomorrow;
            this.days = days; this.weekStart = weekStart;
        }

        @Nullable CalendarEvent lead() {
            return content.lead < 0 ? null : today.get(content.lead);
        }
    }

    @NonNull private Drawing drawing(@NonNull CalendarWidgetSupport.Day day) {
        Context context = getContext();
        CalendarDesign design = design();
        List<CalendarEvent> remaining = day.remaining;
        List<CalendarLayoutPlanner.Event> today = new ArrayList<>();
        for (CalendarEvent event : remaining) {
            today.add(new CalendarLayoutPlanner.Event(day.slot(event),
                CalendarWidgetSupport.title(context, event), day.relative(event),
                day.range(event)));
        }
        CalendarEvent next = CalendarWidgetFormats.next(remaining, day.now, day.zone);
        int lead = next == null ? -1 : remaining.indexOf(next);
        CalendarEvent tomorrowFirst = remaining.isEmpty() ? day.tomorrowFirst : null;
        CalendarLayoutPlanner.Event tomorrow = tomorrowFirst == null ? null
            : new CalendarLayoutPlanner.Event(day.clock(tomorrowFirst),
                CalendarWidgetSupport.title(context, tomorrowFirst), "", day.clock(tomorrowFirst));
        int leadDot = next == null ? -1 : day.todays.indexOf(next);

        DayOfWeek first = CalendarWidgetFormats.firstDayOfWeek(
            java.util.Calendar.getInstance().getFirstDayOfWeek());
        LocalDate weekStart = CalendarWidgetFormats.weekStart(day.today, first);
        YearMonth month = YearMonth.from(day.today);
        List<CalendarDays.Day> days = days(day, design, weekStart, month, first);
        String[] names = new String[7];
        String[] letters = new String[7];
        for (int i = 0; i < 7; i++) {
            names[i] = CalendarWidgetFormats.weekdayShort(first.plus(i), day.locale)
                .replace(".", "");
            letters[i] = CalendarWidgetFormats.weekdayLetter(first.plus(i), day.locale);
        }
        CalendarLayoutPlanner.MonthShape shape = new CalendarLayoutPlanner.MonthShape(
            CalendarWidgetFormats.monthRows(month, first),
            CalendarWidgetFormats.leadingBlanks(month, first) + day.today.getDayOfMonth() - 1,
            names, letters);
        String weekday = CalendarWidgetFormats.heading(
            CalendarWidgetFormats.weekdayLong(day.today.getDayOfWeek(), day.locale), day.locale);
        CalendarLayoutPlanner.DateNames date = new CalendarLayoutPlanner.DateNames(
            CalendarWidgetFormats.weekdayShort(day.today.getDayOfWeek(), day.locale), weekday,
            Integer.toString(day.today.getDayOfMonth()),
            CalendarWidgetFormats.heading(CalendarWidgetFormats.monthName(month.getMonth(),
                day.locale), day.locale),
            context.getString(R.string.bw_calendar_week, weekday,
                CalendarWidgetFormats.isoWeek(weekStart)));
        CalendarLayoutPlanner.Content content = new CalendarLayoutPlanner.Content(design,
            day.permitted, day.loaded, date, today, lead, day.todays.size(), leadDot, tomorrow,
            shape, !style().bare);
        return new Drawing(day, content, remaining, tomorrowFirst, days, weekStart);
    }

    /** The days {@code design} draws, with their marks; none for one that draws no days. */
    @NonNull private List<CalendarDays.Day> days(@NonNull CalendarWidgetSupport.Day day,
                                                 @NonNull CalendarDesign design,
                                                 @NonNull LocalDate weekStart,
                                                 @NonNull YearMonth month, @NonNull DayOfWeek first) {
        boolean whole = design != CalendarDesign.WEEK && design != CalendarDesign.WEEKS;
        if (whole && design != CalendarDesign.MONTH && !design.marksDays()) {
            return Collections.emptyList();
        }
        int weeks = design == CalendarDesign.WEEK ? 1 : CalendarDays.WEEKS;
        LocalDate from = whole ? month.atDay(1) : weekStart;
        LocalDate until = whole ? month.atEndOfMonth().plusDays(1) : weekStart.plusDays(weeks * 7L);
        Map<LocalDate, int[]> marks = design.marksDays()
            ? CalendarWidgetFormats.dayMarks(day.events, from, until, day.zone, style().primary,
                CalendarDays.MARKS_MAX) : Collections.<LocalDate, int[]>emptyMap();
        return whole ? CalendarDays.month(month, first, day.today, marks)
            : CalendarDays.weeks(weekStart, weeks, day.today, marks);
    }

    /** Everything on the card that moves with the clock; a tick that leaves it alone draws nothing. */
    @NonNull private String signature(@NonNull CalendarWidgetSupport.Day day) {
        StringBuilder out = new StringBuilder();
        out.append(day.today).append('|').append(day.permitted).append(day.loaded)
            .append('|').append(day.todays.size());
        int count = 0;
        for (CalendarEvent event : day.remaining) {
            if (count++ == CalendarLayoutPlanner.ROWS_MAX) break;
            out.append('|').append(event.id).append('@').append(event.startMs)
                .append(day.slot(event)).append(day.relative(event));
        }
        if (day.remaining.isEmpty() && day.tomorrowFirst != null) {
            out.append("|t").append(day.tomorrowFirst.id).append('@')
                .append(day.tomorrowFirst.startMs).append(day.relative(day.tomorrowFirst));
        }
        return out.toString();
    }

    @NonNull private String describe(@NonNull CalendarWidgetSupport.Day day,
                                     @NonNull Drawing drawing) {
        Context context = getContext();
        String date = day.date("EEEEdMMMM");
        if (!day.permitted) {
            if (!drawing.content.design.showsEvents()) return date;
            return context.getString(R.string.bw_calendar_cd_agenda, date,
                context.getString(R.string.bw_calendar_cd_access));
        }
        if (!day.loaded) return date;
        String state = day.countText(context);
        CalendarEvent lead = drawing.lead();
        if (lead != null) {
            state = context.getString(R.string.bw_calendar_cd_agenda, state,
                context.getString(R.string.bw_calendar_cd_next,
                    CalendarWidgetSupport.title(context, lead), day.relative(lead)));
        } else if (drawing.tomorrow != null) {
            state = context.getString(R.string.bw_calendar_cd_agenda,
                context.getString(R.string.bw_calendar_nothing_else_today),
                context.getString(R.string.bw_calendar_cd_next,
                    CalendarWidgetSupport.title(context, drawing.tomorrow),
                    day.relative(drawing.tomorrow)));
        }
        return context.getString(R.string.bw_calendar_cd_agenda, date, state);
    }

    @NonNull private CalendarLayoutPlanner.Words words() {
        Context context = getContext();
        return new CalendarLayoutPlanner.Words() {
            @NonNull @Override public String today() {
                return context.getString(R.string.bw_calendar_today);
            }
            @NonNull @Override public String nothingElseToday() {
                return context.getString(R.string.bw_calendar_nothing_else_today);
            }
            @NonNull @Override public String tomorrow() {
                return context.getString(R.string.bw_calendar_tomorrow);
            }
            @NonNull @Override public String allowAccess() {
                return context.getString(R.string.bw_calendar_allow_access);
            }
            @NonNull @Override public String allowShort() {
                return context.getString(R.string.bw_calendar_allow_short);
            }
            @NonNull @Override public String joined(@NonNull String first, @NonNull String second) {
                return CalendarWidgetSupport.joined(context, first, second);
            }
        };
    }

    // ----- the plan's views -----------------------------------------------------------------

    /** A view the widget draws into a FACE part's box, and how it takes the colours of its ground. */
    private static final class Face {
        @NonNull final View view;
        @NonNull final Consumer<CalendarInk> dress;
        /** Whether it is laid out over the whole card, its box in its own hands. */
        boolean wholeCard;

        Face(@NonNull View view, @NonNull Consumer<CalendarInk> dress) {
            this.view = view; this.dress = dress;
        }
    }

    /** The view drawn under the text in a FACE part's box, or null for none. */
    @Nullable private Face face(@NonNull Part part, @NonNull Drawing drawing,
                                @NonNull CalendarLayoutPlanner.Result result,
                                @NonNull CalendarInk ink) {
        BuiltinWidgetStyle style = style();
        Context context = getContext();
        String id = part.id;
        float round = Math.min(part.box.width, part.box.height) * style.density / 2f;
        if (id.startsWith(CalendarLayoutPlanner.DOT)) {
            boolean lead = index(id, 1) == drawing.content.leadDot;
            return shape(round, colours -> lead ? style.primary : style.outline);
        }
        if (id.equals(CalendarLayoutPlanner.NEXT_DISC) || id.endsWith(".chip")) {
            return shape(round, colours -> style.primaryContainer);
        }
        if (id.equals(CalendarLayoutPlanner.LINE) || id.equals(CalendarLayoutPlanner.DIVIDER)) {
            return shape(round, colours -> colours.line);
        }
        if (id.endsWith(".bar")) {
            CalendarEvent event = drawing.today.get(index(id, 1));
            return shape(round, colours ->
                colours.mark(CalendarWidgetSupport.colorOf(event, style.primary)));
        }
        if (id.equals(CalendarLayoutPlanner.MONTH) && result.grid != null) {
            return grid(result.grid, result.design, drawing, ink);
        }
        if (id.equals(CalendarLayoutPlanner.DOTS) && result.dots != null) {
            CalendarDotsView dots = new CalendarDotsView(context, style, ink, result.dots,
                drawing.days);
            return new Face(dots, dots::dress);
        }
        if (id.equals(CalendarLayoutPlanner.WEEK) && result.week != null) {
            CalendarLayoutPlanner.MonthShape names = drawing.content.month;
            CalendarWeekView week = ui().followCorner(new CalendarWeekView(context, style, ink,
                corner(), result.week, drawing.days,
                result.week.shortNames ? names.names : names.letters, result.plan.fontScale));
            return new Face(week, week::dress);
        }
        if (id.equals(CalendarLayoutPlanner.NAME)) {
            String name = drawing.content.names.month;
            CalendarNumberView month = new CalendarNumberView(context, name,
                CalendarTypefaces.serifFor(context, name), false, false, null);
            return new Face(month, colours -> month.dress(colours.strong));
        }
        if (id.equals(CalendarLayoutPlanner.NUMBER) && result.number != null) {
            return number(result, drawing.content.names.date);
        }
        return null;
    }

    @NonNull private Face grid(@NonNull CalendarLayoutPlanner.Grid plan,
                               @NonNull CalendarDesign design, @NonNull Drawing drawing,
                               @NonNull CalendarInk ink) {
        CalendarGridView grid = ui().followCorner(new CalendarGridView(getContext(), style(), ink,
            corner()));
        CalendarLayoutPlanner.MonthShape month = drawing.content.month;
        String[] names = plan.shortNames ? month.names : month.letters;
        if (design == CalendarDesign.WEEKS) {
            // The almanac's room may only be enough for the five weeks, from days it did not read.
            List<CalendarDays.Day> days = drawing.content.design == design ? drawing.days
                : days(drawing.day, design, drawing.weekStart, YearMonth.from(drawing.day.today),
                    drawing.weekStart.getDayOfWeek());
            grid.set(plan, days, CalendarGridView.TodayShape.CELL, false, names);
            grid.setWeeks((int) java.time.temporal.ChronoUnit.DAYS.between(drawing.weekStart,
                drawing.day.today), turns(days, drawing.day));
        } else {
            boolean almanac = design == CalendarDesign.ALMANAC;
            grid.set(plan, drawing.days, almanac ? CalendarGridView.TodayShape.DISC
                : CalendarGridView.TodayShape.FLOWER, almanac, names);
        }
        return new Face(grid, grid::dress);
    }

    /** Per cell of {@code days} that opens a month, what it is called there: "Jan 1". */
    @NonNull private static Map<Integer, String> turns(@NonNull List<CalendarDays.Day> days,
                                                       @NonNull CalendarWidgetSupport.Day day) {
        Map<Integer, String> turns = new HashMap<>();
        for (int cell : CalendarDays.turns(days)) {
            turns.put(cell, CalendarWidgetSupport.date(days.get(cell).date, "MMMd", day.locale,
                day.zone));
        }
        return turns;
    }

    /** Today's date, large: off the card's corner alone, or whole beside the month or the day. */
    @NonNull private Face number(@NonNull CalendarLayoutPlanner.Result result, @NonNull String date) {
        Context context = getContext();
        boolean alone = result.design == CalendarDesign.DATE;
        boolean day = result.design == CalendarDesign.DAY;
        android.graphics.Typeface face = day && style().monoNumerals() ? style().monoMedium
            : CalendarTypefaces.of(context, alone ? CalendarTypefaces.Face.CONDENSED
                : day ? CalendarTypefaces.Face.ROUNDED : CalendarTypefaces.Face.SERIF);
        CalendarNumberView number = new CalendarNumberView(context, date, face, true, alone,
            alone ? result.number : null);
        Face made = new Face(number, colours -> number.dress(day ? colours.strong : colours.accent));
        made.wholeCard = alone;
        return made;
    }

    @NonNull private Face shape(float radiusPx, @NonNull ToIntFunction<CalendarInk> colour) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(radiusPx);
        View view = new View(getContext());
        view.setBackground(fill);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return new Face(view, colours -> fill.setColor(colour.applyAsInt(colours)));
    }

    /** The transparent, rippling, accessible target over a TOUCH part, or null for none. */
    @Nullable private View target(@NonNull Part part, @NonNull Drawing drawing) {
        if (isPreview()) return null;
        Context context = getContext();
        String id = part.id;
        CalendarEvent event = null;
        Runnable action = null;
        String description = null;
        if (id.equals(CalendarLayoutPlanner.ALLOW_TOUCH)) {
            action = () -> services.host().requestCalendarPermission();
            description = context.getString(R.string.bw_calendar_allow_access);
        } else if (id.equals(CalendarLayoutPlanner.NEXT_TOUCH)) {
            event = drawing.lead() != null ? drawing.lead() : drawing.tomorrow;
        } else if (id.equals(CalendarLayoutPlanner.TOMORROW + "touch")) {
            event = drawing.tomorrow;
        } else if (id.startsWith(CalendarLayoutPlanner.ROW) && id.endsWith(".touch")) {
            int index = index(id, 1);
            if (index >= 0 && index < drawing.today.size()) event = drawing.today.get(index);
        }
        View view = new View(context);
        if (event != null) {
            CalendarWidgetSupport.makeEventRow(view, event, drawing.day.slot(event));
        } else if (action != null) {
            Runnable run = action;
            view.setOnClickListener(v -> run.run());
            view.setContentDescription(description);
            view.setClickable(true);
            view.setFocusable(true);
        } else {
            return null;
        }
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        GradientDrawable mask = ui().rounded(0xFFFFFFFF, style().dp(8));
        view.setForeground(null);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(
            ColorUtils.setAlphaComponent(style().onSurface, 0x1F)), null, mask));
        return view;
    }

    /** The number at dot-separated position {@code at} of {@code id}, or -1. */
    private static int index(@NonNull String id, int at) {
        String[] pieces = id.split("\\.");
        if (pieces.length <= at) return -1;
        try {
            return Integer.parseInt(pieces[at]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ----- for tests ------------------------------------------------------------------------

    /** The plan on screen, null before the first layout. */
    @VisibleForTesting @Nullable WidgetLayoutPlan plan() {
        CalendarCard card = this.card;
        return card == null || card.latest == null ? null : card.latest.plan;
    }

    /**
     * The card: the plan view over the whole card, the FACE parts' views under it and the TOUCH
     * parts' targets over it, each laid out in its part's box once the plan is made at the card's
     * size.
     */
    private final class CalendarCard extends FrameLayout {
        @NonNull private final WidgetPlanView planView;
        @NonNull private final Drawing drawing;
        @Nullable CalendarLayoutPlanner.Result latest;
        @Nullable private CalendarLayoutPlanner.Result synced;
        private final List<View> placed = new ArrayList<>();
        private final List<Part> placedParts = new ArrayList<>();
        private final List<Face> faces = new ArrayList<>();
        /** The ground the faces were last dressed for. */
        private int ground;

        CalendarCard(@NonNull Context context, @NonNull Drawing drawing,
                     @NonNull ResultPlanner planner) {
            super(context);
            this.drawing = drawing;
            // Today's shape at the edge of a grid reaches past it, into the card's inset.
            setClipChildren(false);
            planView = new WidgetPlanView(context, style(), (w, h, measure) -> {
                CalendarLayoutPlanner.Result result = planner.plan(w, h, measure);
                latest = result;
                return result.plan;
            });
            addView(planView, new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.MATCH_PARENT));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right,
                                          int bottom) {
            int width = right - left, height = bottom - top;
            planView.layout(0, 0, width, height);
            CalendarLayoutPlanner.Result result = latest;
            if (result == null) return;
            if (result != synced) {
                synced = result;
                for (View view : placed) removeViewInLayout(view);
                placed.clear();
                placedParts.clear();
                faces.clear();
                ground = groundSurface();
                CalendarInk ink = CalendarInk.of(style(), ground);
                int under = 0;
                for (Part part : result.plan.parts) {
                    View view;
                    int at;
                    if (part.type == WidgetLayoutPlan.Type.FACE) {
                        Face face = face(part, drawing, result, ink);
                        if (face == null) continue;
                        face.dress.accept(ink);
                        faces.add(face);
                        view = face.view;
                        at = under;
                    } else if (part.type == WidgetLayoutPlan.Type.TOUCH) {
                        view = target(part, drawing);
                        at = -1;
                    } else {
                        continue;
                    }
                    if (view == null) continue;
                    addViewInLayout(view, at, new LayoutParams(0, 0), true);
                    if (at >= 0) under++;
                    placed.add(view);
                    placedParts.add(part);
                }
            }
            float density = getResources().getDisplayMetrics().density;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            for (int i = 0; i < placed.size(); i++) {
                WidgetLayoutPlan.Box box = wholeCard(placed.get(i)) ? result.plan.card
                    : placedParts.get(i).box;
                int l = clamp(Math.round(box.left * density), width);
                int r = clamp(Math.round(box.right() * density), width);
                int t = clamp(Math.round(box.top * density), height);
                int b = clamp(Math.round(box.bottom() * density), height);
                if (rtl) {
                    int mirrored = width - r;
                    r = width - l;
                    l = mirrored;
                }
                View view = placed.get(i);
                view.measure(MeasureSpec.makeMeasureSpec(r - l, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(b - t, MeasureSpec.EXACTLY));
                view.layout(l, t, r, b);
            }
        }

        private boolean wholeCard(@NonNull View view) {
            for (Face face : faces) if (face.view == view) return face.wholeCard;
            return false;
        }

        /** The faces in the colours of the ground as it is now, where it moved. */
        void dress() {
            if (groundSurface() == ground) return;
            ground = groundSurface();
            CalendarInk ink = CalendarInk.of(style(), ground);
            for (Face face : faces) face.dress.accept(ink);
        }

        private int clamp(int value, int max) { return Math.max(0, Math.min(max, value)); }
    }

    /** Plans the card at a size. */
    private interface ResultPlanner {
        @NonNull CalendarLayoutPlanner.Result plan(float widthDp, float heightDp,
                                                   @NonNull WidgetLayoutPlan.Measure measure);
    }
}
