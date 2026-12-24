package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.launcher.widget.LauncherWidgetRepository;
import com.termux.app.launcher.widget.WidgetCellRect;
import com.termux.app.launcher.widget.builtin.CalendarLayoutPlanner.Content;
import com.termux.app.launcher.widget.builtin.CalendarLayoutPlanner.Event;
import com.termux.app.launcher.widget.builtin.CalendarLayoutPlanner.Grid;
import com.termux.app.launcher.widget.builtin.CalendarLayoutPlanner.MonthShape;
import com.termux.app.launcher.widget.builtin.CalendarLayoutPlanner.Result;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Box;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Part;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * The Calendar (#114): the old Agenda and Calendar month open as it, on the events and on the
 * month, and keep their ids; the 2×2 and the 4×2 each keep a design of their own; at every span,
 * font scale and content every design's plan keeps its parts in the inset, apart and at 11 sp or
 * more, with 48 dp targets, and gives way to a simpler design where it does not fit; with nothing
 * left today it says so and shows tomorrow's first; access is asked for on the card.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class CalendarWidgetTest {
    private static final float DENSITY = 2.625f;
    private static final float[] FONT_SCALES = {1f, 1.3f, 2f};
    private static final float EPS = 0.02f;

    private static final WidgetLayoutPlan.Measure MEASURE = (text, role, numeric, size) -> {
        float em = 0f;
        for (int i = 0; i < text.length(); i++) em += Character.isDigit(text.charAt(i)) ? 0.57f : 0.6f;
        return em * size;
    };

    private static final CalendarLayoutPlanner.Words WORDS = new CalendarLayoutPlanner.Words() {
        @NonNull @Override public String today() { return "Today"; }
        @NonNull @Override public String nothingElseToday() { return "Nothing else today"; }
        @NonNull @Override public String tomorrow() { return "Tomorrow"; }
        @NonNull @Override public String allowAccess() { return "Allow calendar access"; }
        @NonNull @Override public String allowShort() { return "Allow access"; }
        @NonNull @Override public String joined(@NonNull String first, @NonNull String second) {
            return first.isEmpty() ? second : second.isEmpty() ? first : first + " · " + second;
        }
    };

    private static final String[] NAMES = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    private static final String[] LETTERS = {"M", "T", "W", "T", "F", "S", "S"};

    private int permissionAsks;
    private final BuiltinWidgetServices.Host host = new BuiltinWidgetServices.Host() {
        @Override public void requestCalendarPermission() { permissionAsks++; }
        @Override public boolean openCommandWindow(@NonNull List<String> command,
                                                   String title) { return false; }
        @Override public android.graphics.Typeface monoTypeface() { return null; }
    };

    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        fontScale(1f);
    }

    // ----- kind loading ---------------------------------------------------------------------

    @Test public void theOldCalendarsOpenAsTheCalendarOnTheirView() {
        assertEquals(BuiltinWidgetKind.CALENDAR, BuiltinWidgetKind.fromId("calendar"));
        assertEquals(BuiltinWidgetKind.CALENDAR, BuiltinWidgetKind.fromId("agenda"));
        assertEquals(BuiltinWidgetKind.CALENDAR, BuiltinWidgetKind.fromId("calendar.month"));
        assertTrue(BuiltinWidgetAliases.isAlias("agenda"));
        assertTrue(BuiltinWidgetAliases.isAlias("calendar.month"));
        assertFalse(BuiltinWidgetAliases.isAlias("calendar"));

        int calendars = 0;
        for (BuiltinWidgetKind kind : BuiltinWidgetKind.values()) {
            assertFalse(kind.id, kind.id.equals("agenda") || kind.id.equals("calendar.month"));
            if (kind.id.startsWith("calendar") || kind.id.equals("agenda")) calendars++;
        }
        assertEquals("one Calendar in the picker", 1, calendars);

        BuiltinWidgetServices services = new BuiltinWidgetServices(context, host);
        BuiltinWidgetHost widgets = new BuiltinWidgetHost(context, services,
            () -> BuiltinWidgetStyle.Numerals.SANS);
        try {
            LauncherWidgetRecord agenda = LauncherWidgetRecord.builtin(-1, "agenda",
                new WidgetCellRect(0, 0, 2, 2), 0, null);
            View agendaView = widgets.viewFor(agenda);
            assertTrue("an agenda opens as the Calendar", agendaView instanceof CalendarWidgetView);
            assertEquals("on today's events", CalendarDesign.EVENTS,
                designOf(agendaView, BuiltinWidgetSpan.TWO_BY_TWO));
            assertEquals("the stored id never changes", "agenda", agenda.builtinKind);

            LauncherWidgetRecord month = LauncherWidgetRecord.builtin(-2, "calendar.month",
                new WidgetCellRect(0, 0, 2, 2), 0, null);
            View monthView = widgets.viewFor(month);
            assertTrue(monthView instanceof CalendarWidgetView);
            assertEquals("on the month", CalendarDesign.MONTH,
                designOf(monthView, BuiltinWidgetSpan.TWO_BY_TWO));
            assertEquals("and at 4×2 on the five weeks, as every Calendar", CalendarDesign.WEEKS,
                designOf(monthView, BuiltinWidgetSpan.FOUR_BY_TWO));

            LauncherWidgetRecord placed = LauncherWidgetRecord.builtin(-3, "calendar",
                new WidgetCellRect(0, 0, 2, 2), 0, null);
            assertEquals("a new Calendar starts on the events", CalendarDesign.EVENTS,
                designOf(widgets.viewFor(placed), BuiltinWidgetSpan.TWO_BY_TWO));

            // What a record stores itself wins over what its old kind implied.
            Bundle own = new Bundle();
            own.putString(CalendarDesign.KEY_SQUARE, CalendarDesign.SQUARE_EVENTS);
            Bundle opened = widgets.settingsOf(LauncherWidgetRecord.builtin(-4, "calendar.month",
                new WidgetCellRect(0, 0, 2, 2), 0, own));
            assertEquals(CalendarDesign.SQUARE_EVENTS,
                opened.getString(CalendarDesign.KEY_SQUARE));
        } finally {
            widgets.destroy();
            services.destroy();
        }
    }

    @Test public void anOldCalendarKeepsItsIdThroughTheStore() {
        Memory memory = new Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(memory);
        assertTrue(repository.putRecord(LauncherWidgetRecord.builtin(-1, "agenda",
            new WidgetCellRect(0, 0, 2, 1), 0, null)));
        assertTrue(repository.putRecord(LauncherWidgetRecord.builtin(-2, "calendar.month",
            new WidgetCellRect(0, 1, 2, 2), 0, null)));
        LauncherWidgetRepository reloaded = new LauncherWidgetRepository(memory);
        assertNotNull("an old agenda is not dropped as unknown", reloaded.get(-1));
        assertEquals("agenda", reloaded.get(-1).builtinKind);
        assertNotNull(reloaded.get(-2));
        assertEquals("calendar.month", reloaded.get(-2).builtinKind);
        assertEquals(BuiltinWidgetKind.CALENDAR, BuiltinWidgetKind.fromId(reloaded.get(-2).builtinKind));
    }

    @Test public void eachSizeKeepsItsOwnDesign() {
        assertEquals(CalendarDesign.DOTS, CalendarDesign.of(BuiltinWidgetSpan.TWO_BY_TWO,
            CalendarDesign.SQUARE_DOTS, CalendarDesign.WIDE_DAY));
        assertEquals(CalendarDesign.DAY, CalendarDesign.of(BuiltinWidgetSpan.FOUR_BY_TWO,
            CalendarDesign.SQUARE_DOTS, CalendarDesign.WIDE_DAY));
        // A value from a newer version, or none, opens on the first of each.
        assertEquals(CalendarDesign.EVENTS,
            CalendarDesign.of(BuiltinWidgetSpan.TWO_BY_TWO, "later", null));
        assertEquals(CalendarDesign.WEEKS,
            CalendarDesign.of(BuiltinWidgetSpan.FOUR_BY_TWO, null, "later"));
    }

    // ----- the layout plan ------------------------------------------------------------------

    @Test public void everyDesignFitsItsInsetAtEverySizeFontScaleAndContent() {
        for (CalendarDesign design : CalendarDesign.values()) {
            BuiltinWidgetSpan span = spanOf(design);
            for (float fs : FONT_SCALES) {
                for (int[] size : sizes(span)) {
                    for (Content content : contents(design)) {
                        String what = design + " " + size[0] + "x" + size[1] + " at " + fs + " "
                            + describe(content);
                        check(CalendarLayoutPlanner.plan(span, size[0], size[1], fs, content, WORDS,
                            MEASURE), what);
                    }
                }
            }
        }
    }

    @Test public void eachDesignShowsWhatItIsFor() {
        WidgetLayoutPlan one = plan(typical(CalendarDesign.DATE_CELL));
        assertEquals("Wed", one.part(CalendarLayoutPlanner.WEEKDAY).text);
        assertEquals("21", one.part(CalendarLayoutPlanner.DATE).text);
        assertEquals("a dot per event of today", 3,
            one.partsStartingWith(CalendarLayoutPlanner.DOT).size());

        WidgetLayoutPlan two = plan(typical(CalendarDesign.NEXT));
        assertEquals("Design review", two.part(CalendarLayoutPlanner.NEXT_TITLE).text);
        assertEquals("15:00 · in 40 min", two.part(CalendarLayoutPlanner.NEXT_DETAIL).text);
        assertTrue(two.has(CalendarLayoutPlanner.NEXT_TOUCH));

        WidgetLayoutPlan events = plan(typical(CalendarDesign.EVENTS));
        assertEquals("Today", events.part(CalendarLayoutPlanner.HEADER).text);
        for (int i = 0; i < 3; i++) {
            assertTrue("row " + i, events.has("row." + i + ".title"));
            assertTrue("row " + i + " chip", events.has("row." + i + ".chip"));
        }
        assertEquals("15:00", events.part("row.0.time").text);

        Result month = result(typical(CalendarDesign.MONTH), 1f);
        assertEquals("October", month.plan.part(CalendarLayoutPlanner.MONTH_TITLE).text);
        assertEquals("the whole month", 5, month.grid.rows);

        WidgetLayoutPlan date = plan(typical(CalendarDesign.DATE));
        assertEquals("Wednesday", date.part(CalendarLayoutPlanner.WEEKDAY).text);
        assertEquals("15:00 · Design review", date.part(CalendarLayoutPlanner.NEXT_DETAIL).text);

        Result weeks = result(typical(CalendarDesign.WEEKS), 1f);
        assertEquals(CalendarDays.WEEKS, weeks.grid.rows);
        assertTrue("whole weekday names", weeks.grid.shortNames);

        WidgetLayoutPlan almanac = plan(typical(CalendarDesign.ALMANAC));
        assertEquals("Wednesday, week 43", almanac.part(CalendarLayoutPlanner.FOOTER).text);
        assertTrue(almanac.part(CalendarLayoutPlanner.MONTH).box.left
            > almanac.part(CalendarLayoutPlanner.NUMBER).box.right());

        WidgetLayoutPlan day = plan(typical(CalendarDesign.DAY));
        for (int i = 0; i < 3; i++) assertTrue("row " + i, day.has("row." + i + ".bar"));
        assertEquals("15:00–16:00", day.part("row.0.when").text);
        assertEquals("how soon, on the next one alone", "in 40 min", day.part("row.0.left").text);
        assertFalse(day.has("row.1.left"));

        for (CalendarDesign design : CalendarDesign.values()) {
            assertEquals("at its own size no design gives way", design,
                result(typical(design), 1f).design);
        }
    }

    /** Where the numbers would be too small to read, a simpler design takes over. */
    @Test public void aDesignThatDoesNotFitGivesWay() {
        assertEquals("the month's numbers become its dots", CalendarDesign.DOTS,
            result(typical(CalendarDesign.MONTH), 2f).design);
        assertEquals("the almanac becomes the weeks", CalendarDesign.WEEKS,
            result(typical(CalendarDesign.ALMANAC), 2f).design);
        assertEquals("the pills become the next event", CalendarDesign.NEXT,
            CalendarLayoutPlanner.plan(BuiltinWidgetSpan.FOUR_BY_ONE, 245f, 56f, 1f,
                typical(CalendarDesign.WEEK), WORDS, MEASURE).design);
    }

    /** The big date runs off the card's corner, and with no card to cut it stands whole. */
    @Test public void theBigDateIsCutOnlyByACard() {
        Result cut = result(typical(CalendarDesign.DATE), 1f);
        assertTrue(cut.number.right() > cut.plan.card.right());
        assertTrue(cut.number.bottom() > cut.plan.card.bottom());
        Result bare = result(content(CalendarDesign.DATE, 3, true, true, true, false, OCTOBER,
            false), 1f);
        assertTrue(bare.plan.inset.contains(bare.number));
    }

    @Test public void withNothingLeftTodayItSaysSoAndShowsTomorrow() {
        WidgetLayoutPlan next = plan(empty(CalendarDesign.NEXT, true));
        assertEquals("Nothing else today", next.part(CalendarLayoutPlanner.NEXT_TITLE).text);
        assertEquals("Tomorrow 10:00 · Dentist", next.part(CalendarLayoutPlanner.NEXT_DETAIL).text);

        WidgetLayoutPlan events = plan(empty(CalendarDesign.EVENTS, true));
        assertEquals("Nothing else today", events.part(CalendarLayoutPlanner.EMPTY).text);
        assertEquals("Tomorrow", events.part(CalendarLayoutPlanner.TOMORROW_LABEL).text);
        assertEquals("Dentist", events.part(CalendarLayoutPlanner.TOMORROW + "title").text);
        assertTrue(events.has(CalendarLayoutPlanner.TOMORROW + "touch"));

        WidgetLayoutPlan day = plan(empty(CalendarDesign.DAY, true));
        assertEquals("Nothing else today", day.part(CalendarLayoutPlanner.EMPTY).text);
        assertEquals("Tomorrow 10:00", day.part(CalendarLayoutPlanner.TOMORROW + "when").text);
        assertEquals("Dentist", day.part(CalendarLayoutPlanner.TOMORROW + "title").text);
        assertTrue(day.has(CalendarLayoutPlanner.TOMORROW + "touch"));

        assertEquals("Nothing else today",
            plan(empty(CalendarDesign.DATE, true)).part(CalendarLayoutPlanner.NEXT_DETAIL).text);

        // With nothing tomorrow either, it just says so.
        for (CalendarDesign design : new CalendarDesign[] {CalendarDesign.EVENTS,
            CalendarDesign.DAY}) {
            WidgetLayoutPlan bare = plan(empty(design, false));
            assertEquals("Nothing else today", bare.part(CalendarLayoutPlanner.EMPTY).text);
            assertFalse(bare.has(CalendarLayoutPlanner.TOMORROW + "title"));
        }
    }

    @Test public void tomorrowsFirstIsTheFirstToStartTomorrow() {
        ZoneId zone = ZoneId.of("UTC");
        LocalDate today = LocalDate.of(2026, 10, 21);
        List<CalendarEvent> events = new ArrayList<>();
        events.add(event(1, today.atTime(18, 0), zone, "Dinner"));
        events.add(event(2, today.plusDays(1).atTime(10, 0), zone, "Dentist"));
        events.add(event(3, today.plusDays(1).atTime(15, 0), zone, "Gym"));
        CalendarEvent first = CalendarWidgetFormats.firstStarting(events, today.plusDays(1), zone);
        assertNotNull(first);
        assertEquals("Dentist", first.title);
        assertNull(CalendarWidgetFormats.firstStarting(events, today.plusDays(2), zone));
    }

    /** The designs that say something about events, and so ask in words. */
    private static final CalendarDesign[] ASKING = {CalendarDesign.NEXT, CalendarDesign.EVENTS,
        CalendarDesign.DATE, CalendarDesign.DAY};

    /** "Allow ac…" was cut in a narrow column at font 2.0: a form that fits whole, or none. */
    @Test public void theAllowLineIsNeverCut() {
        for (CalendarDesign design : ASKING) {
            BuiltinWidgetSpan span = spanOf(design);
            for (float fs : FONT_SCALES) {
                for (float width : new float[] {span.widthDp, span.widthDp * 0.8f}) {
                    WidgetLayoutPlan plan = CalendarLayoutPlanner.plan(span, width, span.heightDp,
                        fs, denied(design), WORDS, MEASURE).plan;
                    assertTrue(design + " " + fs, plan.has(CalendarLayoutPlanner.ALLOW_TOUCH));
                    WidgetLayoutPlan.Part allow = plan.part(CalendarLayoutPlanner.ALLOW);
                    if (allow == null) continue;
                    assertTrue(design + " " + fs + " " + allow.text + " is cut to "
                        + allow.box.width, MEASURE.widthDp(allow.text, allow.role, false,
                            allow.sizeDp) <= allow.box.width + WidgetLayoutPlan.EPSILON);
                }
            }
        }
    }

    @Test public void calendarAccessIsAskedForOnTheCard() {
        BuiltinWidgetServices services = new BuiltinWidgetServices(context, host);
        try {
            CalendarWidgetView events = laidOut(services, CalendarDesign.EVENTS, false);
            View target = find(events,
                context.getString(com.termux.R.string.bw_calendar_allow_access));
            assertNotNull("a target for the access line", target);
            permissionAsks = 0;
            assertTrue(target.performClick());
            assertEquals(1, permissionAsks);

            // The dots have no words for it: a tap anywhere on them asks.
            assertTrue(laidOut(services, CalendarDesign.DOTS, false).performClick());
            assertEquals(2, permissionAsks);
            // The plain month shows no events, so it has nothing to ask for.
            laidOut(services, CalendarDesign.MONTH, false).performClick();
            assertEquals(2, permissionAsks);
        } finally {
            services.destroy();
        }
    }

    // ----- the card -------------------------------------------------------------------------

    @Test public void everyDesignLaysOutOnTheCard() {
        List<String> clips = new ArrayList<>();
        for (float fs : FONT_SCALES) {
            fontScale(fs);
            for (CalendarDesign design : CalendarDesign.values()) {
                BuiltinWidgetServices services = new BuiltinWidgetServices(context, host);
                CalendarWidgetView view = laidOut(services, design, true);
                String where = design + " at " + fs;
                assertEquals(where, design, view.design());
                WidgetLayoutPlan plan = view.plan();
                assertNotNull(where, plan);
                assertFalse(where + " draws something", plan.parts.isEmpty());
                collectClips(view, where, clips);
                services.destroy();
            }
        }
        assertTrue("clipped views:\n" + String.join("\n", clips), clips.isEmpty());
    }

    /**
     * "in 50 min" stayed put on a card whose own design does not count down, though its place was
     * taken by one that does; and in what every card says to a screen reader.
     */
    @Test public void howFarOffAnEventIsFollowsTheClock() {
        long now = CalendarWidgetSupport.previewNow(ZoneId.systemDefault());
        BuiltinWidgetServices services = new BuiltinWidgetServices(context, host);
        try {
            CalendarWidgetView low = laidOut(services, CalendarDesign.WEEK, true);
            layOut(low, 245f, 56f);
            assertTrue(texts(low), texts(low).contains("in 50 min"));
            low.refresh(now + 10 * 60_000L);
            layOut(low, 245f, 56f);
            assertTrue(texts(low), texts(low).contains("in 40 min"));

            for (CalendarDesign design : CalendarDesign.values()) {
                CalendarWidgetView view = laidOut(services, design, true);
                String before = String.valueOf(view.getContentDescription());
                view.refresh(now + 10 * 60_000L);
                String after = String.valueOf(view.getContentDescription());
                assertEquals(design.name(), before.replace("in 50 min", "in 40 min"), after);
            }
        } finally {
            services.destroy();
        }
    }

    /** The last choices stood past the strip's edge, with nothing to show there were more. */
    @Config(qualifiers = "w411dp-h914dp")
    @Test public void everyDesignIsInSightInTheSettings() {
        android.app.Activity activity = org.robolectric.Robolectric
            .buildActivity(android.app.Activity.class).create().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_Dark);
        BuiltinWidgetServices services = new BuiltinWidgetServices(context, host);
        try {
            com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(activity);
            View sheet = BuiltinWidgetConfigSheet.build(dialog.getContext(), "Calendar",
                laidOut(services, CalendarDesign.EVENTS, true).configFields(), new Bundle(),
                config -> true, BuiltinWidgetKind.CALENDAR, true, dialog);
            float density = activity.getResources().getDisplayMetrics().density;
            sheet.measure(View.MeasureSpec.makeMeasureSpec(Math.round(411 * density),
                View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0,
                View.MeasureSpec.UNSPECIFIED));
            sheet.layout(0, 0, sheet.getMeasuredWidth(), sheet.getMeasuredHeight());
            List<android.widget.HorizontalScrollView> strips = new ArrayList<>();
            strips(sheet, strips);
            assertEquals("one strip for each size", 2, strips.size());
            for (android.widget.HorizontalScrollView strip : strips) {
                assertTrue(strip.getChildAt(0).getWidth() + " in " + strip.getWidth(),
                    strip.getChildAt(0).getWidth() <= strip.getWidth());
                assertEquals("no empty line under the names", strip.getChildAt(0).getHeight(),
                    strip.getHeight());
            }
        } finally {
            services.destroy();
        }
    }

    // ----- checks ---------------------------------------------------------------------------

    private static void check(@NonNull Result result, @NonNull String what) {
        WidgetLayoutPlan plan = result.plan;
        List<Part> parts = plan.parts;
        for (Part part : parts) {
            boolean target = part.type == WidgetLayoutPlan.Type.TOUCH;
            if (target) {
                assertTrue(what + ": " + part + " inside the card " + plan.card,
                    plan.card.contains(part.box));
                if (plan.card.height >= 48f && plan.card.width >= 48f) {
                    assertTrue(what + ": " + part + " is a 48 dp target",
                        part.box.width >= 48f - EPS && part.box.height >= 48f - EPS);
                }
            } else {
                assertTrue(what + ": " + part + " inside " + plan.inset,
                    plan.inset.contains(part.box));
            }
            if (part.role != null && part.role != WidgetTokens.Role.HERO) {
                assertTrue(what + ": " + part + " under the text floor",
                    part.sizeDp >= 11f * plan.fontScale - EPS);
            }
        }
        for (int i = 0; i < parts.size(); i++) {
            for (int j = i + 1; j < parts.size(); j++) {
                Part a = parts.get(i), b = parts.get(j);
                boolean aTouch = a.type == WidgetLayoutPlan.Type.TOUCH;
                boolean bTouch = b.type == WidgetLayoutPlan.Type.TOUCH;
                // A target lies over what it acts on; targets must not share any area.
                if (aTouch != bTouch) continue;
                // A chip holds its time, a disc its glyph.
                if (inside(a, b) || inside(b, a)) continue;
                assertFalse(what + ": " + a + " overlaps " + b, a.box.overlaps(b.box));
            }
        }
        if (result.grid != null) checkGrid(result.grid, plan.part(CalendarLayoutPlanner.MONTH),
            plan.fontScale, what);
        if (result.dots != null) checkDots(result.dots, plan.part(CalendarLayoutPlanner.DOTS), what);
        if (result.week != null) checkWeek(result.week, plan.part(CalendarLayoutPlanner.WEEK), what);
    }

    /** Whether {@code inner} is drawn on {@code outer}: a chip's time, a disc's glyph. */
    private static boolean inside(@NonNull Part outer, @NonNull Part inner) {
        if (outer.type != WidgetLayoutPlan.Type.FACE) return false;
        if (outer.id.endsWith(".chip")) {
            String prefix = outer.id.substring(0, outer.id.length() - "chip".length());
            return inner.id.equals(prefix + "time") && outer.box.contains(inner.box);
        }
        // An event's bar lies over the day's line.
        if (outer.id.equals(CalendarLayoutPlanner.LINE)) return inner.id.endsWith(".bar");
        return outer.id.equals(CalendarLayoutPlanner.NEXT_DISC)
            && inner.id.equals(CalendarLayoutPlanner.NEXT_ICON) && outer.box.contains(inner.box);
    }

    private static void checkGrid(@NonNull Grid grid, @Nullable Part face, float fs,
                                  @NonNull String what) {
        assertNotNull(what + ": the grid's box", face);
        assertTrue(what + ": " + grid.width + "x" + grid.height + " in " + face,
            grid.width <= face.box.width + EPS && grid.height <= face.box.height + EPS);
        assertTrue(what + ": digits under the floor", grid.digitSizeDp >= 11f * fs - EPS);
        if (grid.letterRole != null) {
            assertTrue(what + ": names under the floor", grid.letterSizeDp >= 11f * fs - EPS);
            float namesBottom = grid.letters.get(0).bottom();
            assertTrue(what + ": names above the days", namesBottom <= grid.cells.get(0).top + EPS);
        }
        Box whole = new Box(0f, 0f, grid.width, grid.height);
        for (int i = 0; i < grid.cells.size(); i++) {
            Box cell = grid.cells.get(i);
            Box digit = grid.digits.get(i);
            assertTrue(what + ": cell " + i + " inside", whole.contains(cell));
            assertTrue(what + ": digit " + i + " in its cell", cell.contains(digit));
            if (!grid.marks.isEmpty()) {
                Box mark = grid.marks.get(i);
                assertTrue(what + ": mark " + i + " in its cell", cell.contains(mark));
                assertTrue(what + ": mark " + i + " under the digit",
                    mark.top >= digit.bottom() - EPS);
            }
            assertTrue(what + ": \"28\" fits cell " + i, MEASURE.widthDp("28",
                CalendarLayoutPlanner.DAY_ROLE, true, grid.digitSizeDp) <= digit.width + EPS);
            int col = i % 7;
            if (col + 1 < 7) {
                float gap = grid.cells.get(i + 1).left - cell.right();
                assertTrue(what + ": cells " + i + " and " + (i + 1) + " " + gap + " dp apart",
                    gap >= CalendarLayoutPlanner.CELL_GAP_DP - EPS);
                // Two centred "28"s stand a word space apart, never run together.
                float digits = MEASURE.widthDp("28", CalendarLayoutPlanner.DAY_ROLE, true, grid.digitSizeDp);
                float apart = gap + cell.width - digits;
                assertTrue(what + ": day numbers at cell " + i + " " + apart + " dp apart",
                    apart >= CalendarLayoutPlanner.DAY_SPACING_EM * grid.digitSizeDp - EPS);
            }
            if (i + 7 < grid.cells.size()) {
                float gap = grid.cells.get(i + 7).top - cell.bottom();
                assertTrue(what + ": rows at cell " + i + " " + gap + " dp apart",
                    gap >= CalendarLayoutPlanner.CELL_GAP_DP - EPS);
            }
        }
    }

    /** The dots keep apart, today's from its neighbours too, and inside their box. */
    private static void checkDots(@NonNull CalendarLayoutPlanner.Dots dots, @Nullable Part face,
                                  @NonNull String what) {
        assertNotNull(what + ": the dots' box", face);
        assertTrue(what + ": today's beside a busy day", dots.today + dots.busy
            < Math.min(dots.pitchX, dots.pitchY));
        assertTrue(what + ": past, free, busy, today by size", dots.past < dots.free
            && dots.free < dots.busy && dots.busy < dots.today);
        for (int i = 0; i < 5 * 7; i++) {
            assertTrue(what + ": dot " + i + " inside", dots.x(i) - dots.busy >= -EPS
                && dots.x(i) + dots.busy <= face.box.width + EPS && dots.y(i) - dots.busy >= -EPS
                && dots.y(i) + dots.busy <= face.box.height + EPS);
        }
    }

    /** A pill holds its name, its number and its marks, one under the other. */
    private static void checkWeek(@NonNull CalendarLayoutPlanner.Week week, @Nullable Part face,
                                  @NonNull String what) {
        assertNotNull(what + ": the week's box", face);
        Box whole = new Box(0f, 0f, face.box.width, face.box.height);
        for (int i = 0; i < 7; i++) {
            Box pill = week.pills.get(i), name = week.names.get(i), number = week.numbers.get(i),
                mark = week.marks.get(i);
            assertTrue(what + ": pill " + i + " inside", whole.contains(pill));
            assertTrue(what + ": pill " + i + " holds its parts", pill.contains(name)
                && pill.contains(number) && pill.contains(mark));
            assertTrue(what + ": pill " + i + " in order", name.bottom() <= number.top + EPS
                && number.bottom() <= mark.top + EPS);
        }
    }

    // ----- content --------------------------------------------------------------------------

    @NonNull private static BuiltinWidgetSpan spanOf(@NonNull CalendarDesign design) {
        switch (design) {
            case DATE_CELL: return BuiltinWidgetSpan.ONE_BY_ONE;
            case NEXT: return BuiltinWidgetSpan.TWO_BY_ONE;
            case WEEK: return BuiltinWidgetSpan.FOUR_BY_ONE;
            case WEEKS: case ALMANAC: case DAY: return BuiltinWidgetSpan.FOUR_BY_TWO;
            default: return BuiltinWidgetSpan.TWO_BY_TWO;
        }
    }

    @NonNull private static Result result(@NonNull Content content, float fontScale) {
        BuiltinWidgetSpan span = spanOf(content.design);
        return CalendarLayoutPlanner.plan(span, span.widthDp, span.heightDp, fontScale, content,
            WORDS, MEASURE);
    }

    @NonNull private static WidgetLayoutPlan plan(@NonNull Content content) {
        return result(content, 1f).plan;
    }

    @NonNull private static Content typical(@NonNull CalendarDesign design) {
        return content(design, 3, true, true, true, false, OCTOBER, true);
    }

    @NonNull private static Content empty(@NonNull CalendarDesign design, boolean tomorrow) {
        return content(design, 0, tomorrow, true, true, false, OCTOBER, true);
    }

    @NonNull private static Content denied(@NonNull CalendarDesign design) {
        return content(design, 0, false, false, false, false, OCTOBER, true);
    }

    @NonNull private static int[][] sizes(@NonNull BuiltinWidgetSpan span) {
        if (span == BuiltinWidgetSpan.ONE_BY_ONE) {
            return new int[][] {{57, 57}, {span.widthDp, span.heightDp}, {120, 120}};
        }
        return new int[][] {
            {span.minWidthDp, span.minHeightDp},
            {span.widthDp, span.heightDp},
            {Math.round(span.widthDp * 1.4f), Math.round(span.heightDp * 1.4f)}
        };
    }

    @NonNull private static List<Content> contents(@NonNull CalendarDesign design) {
        List<Content> out = new ArrayList<>();
        for (MonthShape month : new MonthShape[] {OCTOBER, AUGUST}) {
            for (boolean bleeds : new boolean[] {true, false}) {
                out.add(content(design, 3, true, true, true, false, month, bleeds));
                out.add(content(design, 5, true, true, true, true, month, bleeds));
                out.add(content(design, 1, false, true, true, false, month, bleeds));
                out.add(content(design, 0, true, true, true, true, month, bleeds));
                out.add(content(design, 0, false, true, true, false, month, bleeds));
                out.add(content(design, 0, false, true, false, false, month, bleeds));
                out.add(content(design, 0, false, false, false, false, month, bleeds));
            }
        }
        return out;
    }

    @NonNull private static String describe(@NonNull Content content) {
        return "events=" + content.today.size() + " tomorrow=" + (content.tomorrow != null)
            + " permitted=" + content.permitted + " loaded=" + content.loaded
            + " rows=" + content.month.rows + " card=" + content.bleeds;
    }

    @NonNull private static Content content(@NonNull CalendarDesign design, int events,
                                            boolean tomorrow, boolean permitted, boolean loaded,
                                            boolean longText, @NonNull MonthShape month,
                                            boolean card) {
        String[] titles = {"Design review", "Team sync", "Dinner", "Gym", "Call home"};
        String[] times = {"15:00", "16:30", "18:00", "All day", "21:00"};
        String[] ranges = {"15:00–16:00", "16:30–17:00", "18:00–20:00", "All day", "21:00–21:30"};
        String[] whens = {"in 40 min", "in 2 h", "in 4 h", "All day", "in 7 h"};
        List<Event> today = new ArrayList<>();
        for (int i = 0; i < events && permitted && loaded; i++) {
            String title = longText ? titles[i] + " with the whole product and design group"
                : titles[i];
            today.add(new Event(times[i], title, whens[i], ranges[i]));
        }
        Event next = tomorrow && permitted && loaded && today.isEmpty()
            ? new Event("10:00", longText ? "Dentist appointment on the far side of town"
                : "Dentist", "", "10:00") : null;
        return new Content(design, permitted, loaded, new CalendarLayoutPlanner.DateNames("Wed",
            "Wednesday", "21", "October", "Wednesday, week 43"), today, 0, today.size(),
            today.isEmpty() ? -1 : 0, next, month, card);
    }

    /** October 2026 from Monday: five weeks, today the 21st. */
    private static final MonthShape OCTOBER = new MonthShape(5, 23, NAMES, LETTERS);
    /** August 2026 from Monday: six weeks, today the 31st. */
    private static final MonthShape AUGUST = new MonthShape(6, 35, NAMES, LETTERS);

    @NonNull private static CalendarEvent event(long id, @NonNull java.time.LocalDateTime start,
                                                @NonNull ZoneId zone, @NonNull String title) {
        long begin = start.atZone(zone).toInstant().toEpochMilli();
        return CalendarEvent.of(id, begin, begin + 60 * 60_000L, false, title, "", "", 0, zone);
    }

    // ----- views ----------------------------------------------------------------------------

    /** The design a placed Calendar draws once it stands at {@code span}. */
    @NonNull private static CalendarDesign designOf(@NonNull View view,
                                                    @NonNull BuiltinWidgetSpan span) {
        CalendarWidgetView calendar = (CalendarWidgetView) view;
        layOut(calendar, span);
        return calendar.design();
    }

    /** A Calendar set to {@code design}, laid out at its size. */
    @NonNull private CalendarWidgetView laidOut(@NonNull BuiltinWidgetServices services,
                                                @NonNull CalendarDesign design, boolean preview) {
        BuiltinWidgetSpan span = spanOf(design);
        Bundle config = new Bundle();
        for (String square : new String[] {CalendarDesign.SQUARE_EVENTS,
            CalendarDesign.SQUARE_MONTH, CalendarDesign.SQUARE_DOTS, CalendarDesign.SQUARE_DATE}) {
            for (String wide : new String[] {CalendarDesign.WIDE_WEEKS,
                CalendarDesign.WIDE_ALMANAC, CalendarDesign.WIDE_DAY}) {
                if (CalendarDesign.of(span, square, wide) != design) continue;
                config.putString(CalendarDesign.KEY_SQUARE, square);
                config.putString(CalendarDesign.KEY_WIDE, wide);
            }
        }
        BuiltinWidgetStyle style = BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.SANS, false, null);
        CalendarWidgetView view = new CalendarWidgetView(context, services, style);
        view.setPreview(preview);
        view.bind(config);
        layOut(view, span);
        return view;
    }

    private static void layOut(@NonNull CalendarWidgetView view, @NonNull BuiltinWidgetSpan span) {
        view.setCells(span.columns, span.rows);
        layOut(view, span.widthDp, span.heightDp);
    }

    private static void layOut(@NonNull CalendarWidgetView view, float widthDp, float heightDp) {
        int w = (int) Math.ceil(widthDp * DENSITY);
        int h = (int) Math.ceil(heightDp * DENSITY);
        // The plan's views are placed in the layout after the plan is made.
        for (int i = 0; i < 2; i++) {
            view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, w, h);
        }
    }

    /** Every text the card draws, in one line. */
    @NonNull private static String texts(@NonNull CalendarWidgetView view) {
        StringBuilder out = new StringBuilder();
        WidgetLayoutPlan plan = view.plan();
        assertNotNull(plan);
        for (Part part : plan.parts) {
            if (part.text != null) out.append(part.text).append(" | ");
        }
        return out.toString();
    }

    private static void strips(@NonNull View root,
                               @NonNull List<android.widget.HorizontalScrollView> out) {
        if (root instanceof android.widget.HorizontalScrollView) {
            out.add((android.widget.HorizontalScrollView) root);
        }
        if (!(root instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) strips(group.getChildAt(i), out);
    }

    @Nullable private static View find(@NonNull View root, @NonNull CharSequence description) {
        if (description.toString().contentEquals(
            root.getContentDescription() == null ? "" : root.getContentDescription())
            && root.isClickable()) {
            return root;
        }
        if (!(root instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = find(group.getChildAt(i), description);
            if (found != null) return found;
        }
        return null;
    }

    private static void collectClips(@NonNull ViewGroup parent, @NonNull String where,
                                     @NonNull List<String> out) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child.getVisibility() == View.GONE) continue;
            if (child.getLeft() < 0 || child.getTop() < 0 || child.getRight() > parent.getWidth()
                || child.getBottom() > parent.getHeight()) {
                out.add(where + ": " + child.getClass().getSimpleName() + " [" + child.getLeft()
                    + "," + child.getTop() + "," + child.getRight() + "," + child.getBottom()
                    + "] outside " + parent.getWidth() + "x" + parent.getHeight());
            }
            if (child instanceof ViewGroup) collectClips((ViewGroup) child, where, out);
        }
    }

    private void fontScale(float scale) {
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.fontScale = scale;
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        metrics.density = DENSITY;
        metrics.scaledDensity = DENSITY * scale;
        metrics.densityDpi = 420;
        context.getResources().updateConfiguration(configuration, metrics);
        metrics = context.getResources().getDisplayMetrics();
        metrics.density = DENSITY;
        metrics.scaledDensity = DENSITY * scale;
        metrics.densityDpi = 420;
    }

    private static final class Memory implements LauncherWidgetRepository.Storage {
        String value;
        @Override public String read() { return value; }
        @Override public boolean write(@NonNull String next) { value = next; return true; }
    }
}
