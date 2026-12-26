package com.termux.app.launcher.widget.builtin;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Box;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Ink;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Measure;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Part;
import com.termux.app.launcher.widget.builtin.WidgetTokens.Role;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Calendar's layout plan for each of its designs ({@link CalendarDesign}, spec #101, ticket
 * #114). A design that lists events says "Nothing else today" and shows tomorrow's first once none
 * is left, and asks for calendar access on its own line. A design too big for its room (a small
 * grid, a large font) shows fewer weeks, then a simpler design; its text never goes under the
 * floor. Android-free.
 *
 * <p>The plan's text, glyphs and rules are drawn by {@link WidgetPlanView}. The parts the widget
 * draws itself are FACE parts, laid out under the text: the 1×1 dots ({@code dot.N}), the next
 * event's disc ({@code next.disc}), the time chips ({@code row.N.chip}, {@code tomorrow.chip}),
 * the days ({@code month}, from a {@link Grid}), the month's dots ({@code dots}, from
 * {@link Dots}), the week's pills ({@code week}, from {@link Week}), the large date
 * ({@code number}) and month name ({@code name}), and the day's line and event bars
 * ({@code line}, {@code row.N.bar}). Taps land on the TOUCH parts: {@code next.touch},
 * {@code row.N.touch}, {@code tomorrow.touch} and {@code allow.touch}.</p>
 */
final class CalendarLayoutPlanner {
    private CalendarLayoutPlanner() { }

    /** The kind declares it ({@link BuiltinWidgetKind#maxSpan}); past it the widget only gains room. */
    static final BuiltinWidgetSpan MAX_SPAN = BuiltinWidgetKind.CALENDAR.maxSpan;

    static final String GLYPH_CALENDAR = WidgetIcons.CALENDAR;

    static final String WEEKDAY = "weekday";
    static final String DATE = "date";
    static final String DOT = "dot.";
    static final String NEXT_DISC = "next.disc";
    static final String NEXT_ICON = "next.icon";
    static final String NEXT_TITLE = "next.title";
    static final String NEXT_DETAIL = "next.detail";
    static final String NEXT_TOUCH = "next.touch";
    static final String HEADER = "header";
    static final String EMPTY = "empty";
    static final String TOMORROW_LABEL = "tomorrow.label";
    static final String TOMORROW = "tomorrow.";
    static final String ROW = "row.";
    static final String ALLOW = "allow";
    static final String ALLOW_TOUCH = "allow.touch";
    /** The days of a month or of five weeks. */
    static final String MONTH = "month";
    static final String MONTH_TITLE = "month.title";
    static final String DOTS = "dots";
    static final String WEEK = "week";
    static final String NUMBER = "number";
    static final String NAME = "name";
    static final String FOOTER = "footer";
    static final String LINE = "line";
    static final String DIVIDER = "divider";

    /** At least this much between two day cells of a grid, either way. */
    static final float CELL_GAP_DP = 2f;
    /**
     * Two day numbers side by side stand at least this share of their size apart, a word space,
     * so "11 12 13" never reads as "111213": the 2 dp cell gap alone did not, at font 2.0.
     */
    static final float DAY_SPACING_EM = 0.25f;
    /** The event dot under a day's digit. */
    static final float DOT_DP = 4f;
    /** The 1×1's dots, one per event of today. */
    static final float ONE_DOT_DP = 6f;
    static final int ONE_DOTS_MAX = 3;
    /** The disc the next event's calendar glyph sits on. */
    static final float DISC_DP = 48f;
    static final float DISC_GLYPH_DP = 22f;
    /** The events the 2×2 and the 4×2 list at most. */
    static final int ROWS_MAX = 3;
    /** A title is not cut narrower than this to make room for a chip or a disc. */
    private static final float TEXT_MIN_DP = 56f;
    /** The day's events are not drawn in a column narrower than this beside the date. */
    private static final float EVENTS_MIN_DP = 96f;
    /** The day numbers' weight, and their size before the card grows past its design. */
    static final Role DAY_ROLE = Role.LABEL;
    private static final float DAY_SP = 13f;
    private static final float DAY_STEP_DP = 0.5f;
    /** A card bigger than its design draws its numbers bigger, up to this much. */
    private static final float GROW_MAX = 1.4f;
    /** The month's dots, as radii in shares of the space between two of them. */
    private static final float DOT_TODAY = 0.6f;
    private static final float DOT_BUSY = 0.29f;
    private static final float DOT_FREE = 0.21f;
    private static final float DOT_PAST = 0.12f;
    /** Two weeks of dots stand at most this much further apart than two days do. */
    private static final float DOT_ROW_STRETCH = 1.5f;
    /** The most a week stands from the next, in shares of a day's column. */
    private static final float WEEK_STRETCH = 1.75f;
    /** What the weekday names stand off the first week, in shares of the room between weeks. */
    private static final float NAMES_GAP = 0.5f;
    /** How wide a figure of the almanac's or the day's date is, in shares of its height. */
    private static final float FIGURE_WIDTH = 0.74f;
    /** How far the large date runs past the card's end and foot, in shares of the card. */
    private static final float BLEED_END = 0.03f;
    private static final float BLEED_FOOT = 0.08f;
    /** The date's side of the day, and of the almanac. */
    private static final float DATE_SHARE = 0.44f;
    /** The almanac's month name, in shares of its column's height. */
    private static final float NAME_SHARE = 0.27f;
    /** The day's line, and an event's bar on it. */
    static final float LINE_DP = 3f;
    static final float BAR_DP = 7f;
    /** A pill's number, as the height of its figures. */
    private static final float PILL_NUMBER_DP = 17f;
    /** Figures drawn this tall are text of this size: the floor is kept on the size. */
    private static final float FIGURE_OF_SIZE = 0.72f;
    /** The widest day number, for the grids' column test; numerals have tabular figures. */
    private static final String WIDEST_DAY = "28";

    private static final float GAP_S = WidgetTokens.GAP_TIGHT_DP;
    private static final float GAP_M = WidgetTokens.GAP_DP;
    private static final float GAP_L = WidgetTokens.GAP_LOOSE_DP;
    private static final float TARGET = WidgetTokens.TOUCH_TARGET_DP;
    private static final float EPS = WidgetLayoutPlan.EPSILON;

    // ----- input ----------------------------------------------------------------------------

    /** One event as the card shows it. */
    static final class Event {
        /** Its start time today ("15:00"), or "All day". */
        @NonNull final String time;
        @NonNull final String title;
        /** How far off it is: "in 40 min", "now", "All day". */
        @NonNull final String when;
        /** From when to when ("15:00–16:00"), or its time where it has no end to say. */
        @NonNull final String range;

        Event(@NonNull String time, @NonNull String title, @NonNull String when,
              @NonNull String range) {
            this.time = time; this.title = title; this.when = when; this.range = range;
        }
    }

    /** Today, as the designs name it. */
    static final class DateNames {
        /** "Wed", "Wednesday" and "21". */
        @NonNull final String weekday;
        @NonNull final String weekdayLong;
        @NonNull final String date;
        /** "October". */
        @NonNull final String month;
        /** "Wednesday, week 43". */
        @NonNull final String footer;

        DateNames(@NonNull String weekday, @NonNull String weekdayLong, @NonNull String date,
                  @NonNull String month, @NonNull String footer) {
            this.weekday = weekday; this.weekdayLong = weekdayLong; this.date = date;
            this.month = month; this.footer = footer;
        }
    }

    /** The shape of today's month, and the names of the days of a week. */
    static final class MonthShape {
        /** The weeks the month spans, and today's cell in them. */
        final int rows;
        final int todayCell;
        /** The column names, short ("Mon") and narrow ("M"), from the first day of the week. */
        @NonNull final String[] names;
        @NonNull final String[] letters;

        MonthShape(int rows, int todayCell, @NonNull String[] names, @NonNull String[] letters) {
            this.rows = rows; this.todayCell = todayCell; this.names = names;
            this.letters = letters;
        }
    }

    /** What the Calendar has to say now. */
    static final class Content {
        @NonNull final CalendarDesign design;
        final boolean permitted;
        final boolean loaded;
        @NonNull final DateNames names;
        /** Today's events not yet over, in order, and the one to lead with. */
        @NonNull final List<Event> today;
        final int lead;
        /** The 1×1's dots: one per event of today, and which is the next (-1: none). */
        final int dots;
        final int leadDot;
        /** Tomorrow's first event, shown once today has nothing left. */
        @Nullable final Event tomorrow;
        @NonNull final MonthShape month;
        /** Whether there is a card to cut a date that runs off it; Bare there is none. */
        final boolean bleeds;

        Content(@NonNull CalendarDesign design, boolean permitted, boolean loaded,
                @NonNull DateNames names, @NonNull List<Event> today, int lead, int dots,
                int leadDot, @Nullable Event tomorrow, @NonNull MonthShape month, boolean bleeds) {
            this.design = design; this.permitted = permitted; this.loaded = loaded;
            this.names = names;
            this.today = Collections.unmodifiableList(new ArrayList<>(today));
            this.lead = today.isEmpty() ? -1 : Math.max(0, Math.min(lead, today.size() - 1));
            this.dots = dots; this.leadDot = leadDot; this.tomorrow = tomorrow;
            this.month = month; this.bleeds = bleeds;
        }

        @Nullable Event leadEvent() { return lead < 0 ? null : today.get(lead); }
    }

    /** The words the plan shows, from the app's strings. */
    interface Words {
        @NonNull String today();
        @NonNull String nothingElseToday();
        @NonNull String tomorrow();
        @NonNull String allowAccess();
        @NonNull String allowShort();
        /** "first · second". */
        @NonNull String joined(@NonNull String first, @NonNull String second);
    }

    // ----- output ---------------------------------------------------------------------------

    /**
     * The geometry of weeks of days, in dp from the grid's own top left: the column names, and per
     * day cell the number's box and the event marks' under it. Day cells are at least
     * {@link #CELL_GAP_DP} apart either way.
     */
    static final class Grid {
        /** The weeks drawn, and the first of the month's drawn (0 unless they do not all fit). */
        final int rows;
        final int firstRow;
        final float width, height;
        /** The names' role and size, or null with no names row. */
        @Nullable final Role letterRole;
        final float letterSizeDp;
        /** Whether the names are the short ones ("Mon") rather than the narrow ("M"). */
        final boolean shortNames;
        final float digitSizeDp;
        /** From one week's top to the next one's. */
        final float pitch;
        /** Per column, the name's box; empty with no names row. */
        @NonNull final List<Box> letters;
        /** Per drawn cell, row by row: the cell, the number in it, and its first mark's place. */
        @NonNull final List<Box> cells;
        @NonNull final List<Box> digits;
        @NonNull final List<Box> marks;

        Grid(int rows, int firstRow, float width, float height, @Nullable Role letterRole,
             float letterSizeDp, boolean shortNames, float digitSizeDp, float pitch,
             @NonNull List<Box> letters, @NonNull List<Box> cells, @NonNull List<Box> digits,
             @NonNull List<Box> marks) {
            this.rows = rows; this.firstRow = firstRow;
            this.width = width; this.height = height;
            this.letterRole = letterRole; this.letterSizeDp = letterSizeDp;
            this.shortNames = shortNames; this.digitSizeDp = digitSizeDp; this.pitch = pitch;
            this.letters = letters; this.cells = cells; this.digits = digits; this.marks = marks;
        }
    }

    /** The geometry of a month of dots, in dp from its own top left. */
    static final class Dots {
        final float pitchX, pitchY, top;
        /** The radii: today, a day with events, a free one, one that is over. */
        final float today, busy, free, past;

        Dots(float width, float height, int rows) {
            pitchX = width / 7f;
            pitchY = Math.min(height / rows, pitchX * DOT_ROW_STRETCH);
            top = (height - pitchY * rows) / 2f;
            float space = Math.min(pitchX, pitchY);
            today = space * DOT_TODAY;
            busy = space * DOT_BUSY;
            free = space * DOT_FREE;
            past = space * DOT_PAST;
        }

        float x(int cell) { return pitchX * (cell % 7 + 0.5f); }
        float y(int cell) { return top + pitchY * (cell / 7 + 0.5f); }
    }

    /** The geometry of a week of pills, in dp from its own top left. */
    static final class Week {
        @NonNull final Role nameRole;
        final boolean shortNames;
        /** Per day: the pill, and in it the name's line, the number's figures, the first mark. */
        @NonNull final List<Box> pills = new ArrayList<>();
        @NonNull final List<Box> names = new ArrayList<>();
        @NonNull final List<Box> numbers = new ArrayList<>();
        @NonNull final List<Box> marks = new ArrayList<>();

        Week(@NonNull Role nameRole, boolean shortNames) {
            this.nameRole = nameRole; this.shortNames = shortNames;
        }
    }

    /** The plan, and the geometry of what the widget draws in it (null where it holds none). */
    static final class Result {
        @NonNull final WidgetLayoutPlan plan;
        /** The design drawn: the one asked for, or the simpler one its room was enough for. */
        @NonNull final CalendarDesign design;
        @Nullable final Grid grid;
        @Nullable final Dots dots;
        @Nullable final Week week;
        /** Where the large date's figures go, from the card's top left; it may run off the card. */
        @Nullable final Box number;

        Result(@NonNull WidgetLayoutPlan plan, @NonNull CalendarDesign design, @Nullable Grid grid,
               @Nullable Dots dots, @Nullable Week week, @Nullable Box number) {
            this.plan = plan; this.design = design; this.grid = grid; this.dots = dots;
            this.week = week; this.number = number;
        }
    }

    // ----- planning -------------------------------------------------------------------------

    /** The Calendar at {@code span} in a {@code widthDp}×{@code heightDp} card. */
    @NonNull static Result plan(@NonNull BuiltinWidgetSpan span, float widthDp, float heightDp,
                                float fontScale, @NonNull Content content, @NonNull Words words,
                                @NonNull Measure measure) {
        Box card = new Box(0f, 0f, widthDp, heightDp);
        float insetDp = WidgetTokens.insetDp(span);
        Box inner = WidgetLayoutPlan.insetBox(widthDp, heightDp, insetDp);
        Builder b = new Builder(card, fontScale, grow(span, widthDp, heightDp), content, words,
            measure);
        switch (content.design) {
            case DATE_CELL: b.oneByOne(inner); break;
            case NEXT: b.next(inner); break;
            case WEEK: if (!b.week(inner)) b.next(inner); break;
            case MONTH: b.month(inner); break;
            case DOTS: b.dots(inner); break;
            case DATE: b.date(inner); break;
            case ALMANAC: if (!b.almanac(inner)) b.weeksOrEvents(inner); break;
            case WEEKS: b.weeksOrEvents(inner); break;
            case DAY: if (!b.day(inner)) b.events(inner, words.today(), true); break;
            case EVENTS:
            default: b.events(inner, words.today(), false); break;
        }
        WidgetLayoutPlan plan = new WidgetLayoutPlan(BuiltinWidgetKind.CALENDAR, span, MAX_SPAN,
            fontScale, card, inner, b.parts);
        return new Result(plan, b.drawn, b.grid, b.dots, b.week, b.number);
    }

    /** How much bigger than its design the card is, for what grows with it. */
    private static float grow(@NonNull BuiltinWidgetSpan span, float widthDp, float heightDp) {
        return clamp(Math.min(widthDp / span.widthDp, heightDp / span.heightDp), 1f, GROW_MAX);
    }

    /**
     * {@code rows} weeks in {@code width}×{@code height}, their numbers as large as fit from
     * {@code largestDp} down to the text floor; null when not even those do.
     */
    @Nullable static Grid grid(float width, float height, int rows, int firstRow,
                               @Nullable String[] shortNames, @Nullable String[] narrowNames,
                               boolean marks, float largestDp, float fontScale,
                               @NonNull Measure measure) {
        float floor = WidgetTokens.TEXT_FLOOR_SP * fontScale;
        for (float size = Math.max(floor, largestDp); ; size = Math.max(floor, size - DAY_STEP_DP)) {
            Grid grid = gridAt(width, height, rows, firstRow, shortNames, narrowNames, marks, size,
                fontScale, measure);
            if (grid != null || size <= floor) return grid;
        }
    }

    /** As {@link #grid}, with the numbers at {@code digitSize}; null when it does not fit. */
    @Nullable private static Grid gridAt(float width, float height, int rows, int firstRow,
                                         @Nullable String[] shortNames,
                                         @Nullable String[] narrowNames, boolean marks,
                                         float digitSize, float fontScale,
                                         @NonNull Measure measure) {
        float colW = (width - 6 * CELL_GAP_DP) / 7f;
        if (colW <= 0f || rows <= 0) return null;
        float spacing = Math.max(0f, DAY_SPACING_EM * digitSize - CELL_GAP_DP);
        if (measure.widthDp(WIDEST_DAY, DAY_ROLE, true, digitSize) + spacing > colW + EPS) {
            return null;
        }
        Role letterRole = null;
        float letterSize = 0f;
        float lettersBlock = 0f;
        boolean useShort = false;
        if (narrowNames != null) {
            letterRole = digitSize >= WidgetTokens.sizeDp(Role.LABEL, fontScale) ? Role.LABEL
                : Role.LABEL_FORCED;
            letterSize = WidgetTokens.sizeDp(letterRole, fontScale);
            useShort = shortNames != null && allFit(shortNames, letterRole, letterSize, colW, measure);
            if (!useShort && !allFit(narrowNames, letterRole, letterSize, colW, measure)) return null;
            lettersBlock = WidgetTokens.lineDp(letterSize) + GAP_S;
        }
        float digitH = WidgetTokens.lineDp(digitSize);
        float cellH = digitH + (marks ? DOT_DP : 0f);
        float slack = height - lettersBlock - rows * cellH;
        if (slack < (rows - 1) * CELL_GAP_DP - EPS) return null;
        // The weeks spread over the height, but stay weeks: not so far apart that the eye runs
        // down a column instead of along a row.
        float most = Math.max(cellH, (colW + CELL_GAP_DP) * WEEK_STRETCH - cellH);
        float share = letterRole == null ? 0f : NAMES_GAP;
        float rowGap = rows > 1
            ? Math.max(CELL_GAP_DP, Math.min(most, slack / (rows - 1 + share))) : 0f;
        // The names stand over the first week, nearer to it than the weeks are to each other.
        lettersBlock += Math.max(0f, Math.min(share * rowGap, slack - (rows - 1) * rowGap));
        List<Box> letters = new ArrayList<>();
        List<Box> cells = new ArrayList<>();
        List<Box> digits = new ArrayList<>();
        List<Box> dots = new ArrayList<>();
        for (int col = 0; col < 7 && letterRole != null; col++) {
            letters.add(new Box(col * (colW + CELL_GAP_DP), 0f, colW,
                WidgetTokens.lineDp(letterSize)));
        }
        for (int row = 0; row < rows; row++) {
            float top = lettersBlock + row * (cellH + rowGap);
            for (int col = 0; col < 7; col++) {
                float left = col * (colW + CELL_GAP_DP);
                cells.add(new Box(left, top, colW, cellH));
                digits.add(new Box(left, top, colW, digitH));
                if (marks) {
                    dots.add(new Box(left + colW / 2f - DOT_DP / 2f, top + digitH, DOT_DP, DOT_DP));
                }
            }
        }
        return new Grid(rows, firstRow, width, lettersBlock + rows * cellH + (rows - 1) * rowGap,
            letterRole, letterSize, useShort, digitSize, cellH + rowGap, letters, cells, digits,
            dots);
    }

    private static boolean allFit(@NonNull String[] names, @NonNull Role role, float size,
                                  float width, @NonNull Measure measure) {
        for (String name : names) {
            if (measure.widthDp(name, role, false, size) > width + EPS) return false;
        }
        return true;
    }

    /** The first week shown when only {@code shown} of {@code total} fit: today's, if it is there. */
    static int firstWeek(int todayCell, int total, int shown) {
        if (shown >= total || todayCell < 0) return 0;
        return Math.max(0, Math.min(todayCell / 7, total - shown));
    }

    private static final class Builder {
        final Box card;
        final float fontScale;
        /** How much bigger than its design the card is ({@link CalendarLayoutPlanner#grow}). */
        final float grow;
        final Content content;
        final Words words;
        final Measure measure;
        final List<Part> parts = new ArrayList<>();
        CalendarDesign drawn;
        @Nullable Grid grid;
        @Nullable Dots dots;
        @Nullable Week week;
        @Nullable Box number;

        Builder(Box card, float fontScale, float grow, Content content, Words words,
                Measure measure) {
            this.card = card; this.fontScale = fontScale; this.grow = grow;
            this.content = content; this.words = words; this.measure = measure;
            drawn = content.design;
        }

        float sp(Role role) { return WidgetTokens.sizeDp(role, fontScale); }

        float lineH(Role role) { return WidgetTokens.lineDp(sp(role)); }

        float width(String text, Role role, boolean numeric) {
            return measure.widthDp(text, role, numeric, sp(role));
        }

        void text(String id, float left, float top, float maxWidth, String text, Role role,
                  boolean numeric, Ink ink) {
            float w = Math.max(0f, Math.min(maxWidth, width(text, role, numeric)));
            parts.add(Part.text(id, new Box(left, top, w, lineH(role)), text, role, numeric,
                sp(role), ink));
        }

        /** {@code text}, right-aligned so it ends at {@code right}. */
        void textEnd(String id, float right, float top, float maxWidth, String text, Role role,
                     boolean numeric, Ink ink) {
            float w = Math.max(0f, Math.min(maxWidth, width(text, role, numeric)));
            parts.add(Part.text(id, new Box(right - w, top, w, lineH(role)), text, role, numeric,
                sp(role), ink));
        }

        /** A 48 dp target centred on {@code box} where it is smaller, kept inside the card. */
        Box target(Box box) {
            float w = Math.min(card.width, Math.max(TARGET, box.width));
            float h = Math.min(card.height, Math.max(TARGET, box.height));
            float left = clamp(box.centerX() - w / 2f, 0f, card.width - w);
            float top = clamp(box.centerY() - h / 2f, 0f, card.height - h);
            return new Box(left, top, w, h);
        }

        // ----- 1×1 ---------------------------------------------------------------------------

        /**
         * The weekday over the date, and a dot per event of today. Short of room the weekday
         * drops to Label, then the dots go, then the weekday; the date is fit to what is left.
         */
        void oneByOne(Box inner) {
            int dots = content.permitted && content.loaded ? Math.min(ONE_DOTS_MAX, content.dots) : 0;
            Role[] weekdayRoles = { Role.TITLE, Role.LABEL, Role.LABEL, null };
            boolean[] withDots = { true, true, false, false };
            for (int i = 0; i < weekdayRoles.length; i++) {
                Role weekdayRole = weekdayRoles[i];
                boolean dotted = withDots[i] && dots > 0;
                float weekdayH = weekdayRole == null ? 0f : lineH(weekdayRole) + GAP_S;
                float dotsH = dotted ? GAP_M + ONE_DOT_DP : 0f;
                float room = inner.height - weekdayH - dotsH;
                float hero = Math.min(WidgetTokens.heroMaxDp(),
                    room / WidgetTokens.HERO_LINE_HEIGHT);
                while (hero > 1f
                    && measure.widthDp(content.names.date, Role.HERO, true, hero) > inner.width) {
                    hero -= 1f;
                }
                boolean last = i == weekdayRoles.length - 1;
                if (!last && hero < WidgetTokens.heroMinDp(BuiltinWidgetSpan.ONE_BY_ONE, fontScale)) {
                    continue;
                }
                hero = Math.max(1f, hero);
                float heroH = WidgetTokens.heroLineDp(hero);
                float total = weekdayH + heroH + dotsH;
                float top = inner.top + Math.max(0f, (inner.height - total) / 2f);
                if (weekdayRole != null) {
                    text(WEEKDAY, inner.left, top, inner.width, content.names.weekday, weekdayRole,
                        false, Ink.STRONG);
                    top += weekdayH;
                }
                float heroW = Math.min(inner.width,
                    measure.widthDp(content.names.date, Role.HERO, true, hero));
                parts.add(Part.text(DATE, new Box(inner.left, top, heroW, heroH), content.names.date,
                    Role.HERO, true, hero, Ink.STRONG));
                top += heroH;
                if (dotted) {
                    top += GAP_M;
                    int fit = (int) Math.floor((inner.width + GAP_S + EPS) / (ONE_DOT_DP + GAP_S));
                    for (int d = 0; d < dots && d < fit; d++) {
                        parts.add(Part.face(DOT + d, new Box(inner.left + d * (ONE_DOT_DP + GAP_S),
                            top, ONE_DOT_DP, ONE_DOT_DP)));
                    }
                }
                return;
            }
        }

        // ----- the next event ---------------------------------------------------------------

        /** The next event beside its disc; with none left today, tomorrow's first. */
        void next(Box inner) {
            String primary;
            String secondary = "";
            Ink primaryInk = Ink.STRONG;
            boolean allow = !content.permitted;
            Event lead = content.leadEvent();
            if (allow) {
                primary = words.allowAccess();
                primaryInk = Ink.MOON;
            } else if (!content.loaded) {
                primary = "";
            } else if (lead != null) {
                primary = lead.title;
                secondary = detail(lead);
            } else {
                primary = words.nothingElseToday();
                primaryInk = Ink.SOFT;
                if (content.tomorrow != null) secondary = tomorrowLine(content.tomorrow);
            }
            float disc = Math.min(DISC_DP, inner.height);
            boolean withDisc = inner.width >= disc + GAP_L + TEXT_MIN_DP;
            float textLeft = inner.left;
            if (withDisc) {
                Box discBox = new Box(inner.left, inner.centerY() - disc / 2f, disc, disc);
                parts.add(Part.face(NEXT_DISC, discBox));
                float glyph = Math.min(DISC_GLYPH_DP, disc / 2f);
                parts.add(Part.glyph(NEXT_ICON, new Box(discBox.centerX() - glyph / 2f,
                    discBox.centerY() - glyph / 2f, glyph, glyph), GLYPH_CALENDAR, Ink.ON_CHIP));
                textLeft = discBox.right() + GAP_L;
            }
            float textW = Math.max(0f, inner.right() - textLeft);
            if (allow && width(primary, Role.TITLE, false) > textW) primary = words.allowShort();
            if (!primary.isEmpty()) {
                twoLines(NEXT_TITLE, NEXT_DETAIL, textLeft, inner, textW, primary, primaryInk,
                    secondary);
            }
            if (allow) {
                parts.add(Part.touch(ALLOW_TOUCH, target(inner)));
            } else if (content.loaded && (lead != null || content.tomorrow != null)) {
                parts.add(Part.touch(NEXT_TOUCH, target(inner)));
            }
        }

        /** "15:00 · in 40 min", or the one of them for an all-day event. */
        String detail(Event event) {
            return event.time.equals(event.when) || event.when.isEmpty() ? event.time
                : words.joined(event.time, event.when);
        }

        /** "Tomorrow 10:00 · Dentist". */
        String tomorrowLine(Event event) {
            return words.joined(words.tomorrow() + " " + event.time, event.title);
        }

        /**
         * A title over a detail line, centred in {@code inner}'s height: the title at Title, else
         * Body; the detail at Body, else Label, else left out, whichever first fits.
         */
        void twoLines(String titleId, String detailId, float left, Box inner, float width,
                      String title, Ink titleInk, String detail) {
            Role[][] ladder = {
                { Role.TITLE, Role.BODY }, { Role.TITLE, Role.LABEL }, { Role.BODY, Role.LABEL },
                { Role.TITLE, null }, { Role.BODY, null }, { Role.LABEL, null }
            };
            for (int i = 0; i < ladder.length; i++) {
                Role titleRole = ladder[i][0];
                Role detailRole = detail.isEmpty() ? null : ladder[i][1];
                if (detail.isEmpty() && ladder[i][1] != null) continue;
                float gap = detailRole == Role.BODY ? GAP_S : 0f;
                float total = lineH(titleRole) + (detailRole == null ? 0f : gap + lineH(detailRole));
                if (total > inner.height + EPS && i < ladder.length - 1) continue;
                float top = inner.top + Math.max(0f, (inner.height - total) / 2f);
                text(titleId, left, top, width, title, titleRole, false, titleInk);
                if (detailRole != null) {
                    text(detailId, left, top + lineH(titleRole) + gap, width, detail, detailRole,
                        true, Ink.SOFT);
                }
                return;
            }
        }

        // ----- events ----------------------------------------------------------------------

        /**
         * A header on its own line, then up to three of today's events as 48 dp rows with their
         * time in a chip; with none left, "Nothing else today" and tomorrow's first event.
         * {@code withWhen} adds how far off each one is under its title.
         */
        void events(Box area, String header, boolean withWhen) {
            Role headerRole = Role.TITLE;
            if (lineH(headerRole) * 2f > area.height) headerRole = Role.BODY;
            float headerH = lineH(headerRole);
            text(HEADER, area.left, area.top, area.width, header, headerRole, false, Ink.STRONG);
            float top = area.top + headerH + GAP_S;
            if (!content.permitted) {
                float lineTop = top + GAP_S;
                if (lineTop + lineH(Role.BODY) > area.bottom() + EPS) {
                    lineTop = area.bottom() - lineH(Role.BODY);
                }
                allow(area.left, lineTop, area.width);
                return;
            }
            if (!content.loaded) return;
            if (content.today.isEmpty()) {
                emptyToday(area, top, withWhen);
                return;
            }
            float chip = chipWidth(content.today, area.width);
            float rowsTop = top;
            Event first = content.today.get(0);
            float firstH = rowHeight(first, chip, withWhen);
            // A row is a 48 dp target with its text in the middle, so the first one may reach up
            // under the header and still leave the header a gap of 8 dp to its text.
            float slack = (firstH - rowContent(first, chip, withWhen)) / 2f;
            rowsTop -= Math.max(0f, Math.min(slack, GAP_S + slack - GAP_M));
            int shown = 0;
            for (int i = 0; i < content.today.size() && shown < ROWS_MAX; i++) {
                Event event = content.today.get(i);
                float h = rowHeight(event, chip, withWhen);
                if (!fits(area, rowsTop, event, chip, withWhen)) break;
                boolean more = i + 1 < content.today.size() && shown + 1 < ROWS_MAX
                    && fits(area, rowsTop + h, content.today.get(i + 1), chip, withWhen);
                row(ROW + i + ".", event, area.left, rowsTop, area.width, chip, withWhen, more);
                rowsTop += h;
                shown++;
            }
        }

        /**
         * The line that asks for calendar access, in the longest form that fits whole, never cut:
         * the sentence, the short form, its first word, each at Body then Label; none fitting, the
         * line is left out and its target still opens the request.
         */
        void allow(float left, float top, float width) {
            String shortForm = words.allowShort();
            int space = shortForm.indexOf(' ');
            String[] forms = { words.allowAccess(), shortForm,
                space > 0 ? shortForm.substring(0, space) : shortForm };
            Role shown = null;
            for (Role role : new Role[] { Role.BODY, Role.LABEL }) {
                for (String form : forms) {
                    if (shown != null || width(form, role, false) > width + EPS) continue;
                    text(ALLOW, left, top, width, form, role, false, Ink.MOON);
                    shown = role;
                }
            }
            parts.add(Part.touch(ALLOW_TOUCH, target(new Box(left, top, width,
                lineH(shown == null ? Role.BODY : shown)))));
        }

        /**
         * Whether a row at {@code top} fits: what it shows inside {@code area}, its target inside
         * the card (the last row's may reach into the inset below, as the first one's reaches up
         * under the header).
         */
        boolean fits(Box area, float top, Event event, float chip, boolean withWhen) {
            float h = rowHeight(event, chip, withWhen);
            float shown = rowContent(event, chip, withWhen);
            return top + (h + shown) / 2f <= area.bottom() + EPS && top + h <= card.height + EPS;
        }

        /** "Nothing else today", "Tomorrow" and tomorrow's first event, as far as they fit. */
        void emptyToday(Box area, float top, boolean withWhen) {
            float y = top + GAP_S;
            float emptyH = lineH(Role.BODY);
            if (y + emptyH > area.bottom() + EPS) return;
            text(EMPTY, area.left, y, area.width, words.nothingElseToday(), Role.BODY, false,
                Ink.SOFT);
            y += emptyH;
            Event tomorrow = content.tomorrow;
            if (tomorrow == null) return;
            List<Event> one = Collections.singletonList(tomorrow);
            float chip = chipWidth(one, area.width);
            float rowH = rowHeight(tomorrow, chip, withWhen);
            float labelH = lineH(Role.LABEL);
            boolean withLabel = y + GAP_M + labelH + rowH <= area.bottom() + EPS;
            if (withLabel) {
                text(TOMORROW_LABEL, area.left, y + GAP_M, area.width, words.tomorrow(),
                    Role.LABEL, false, Ink.SOFT);
                y += GAP_M + labelH;
            } else {
                // Without the label the row's time says the day.
                String when = words.tomorrow() + " " + tomorrow.time;
                tomorrow = new Event(when, tomorrow.title, "", when);
                one = Collections.singletonList(tomorrow);
                chip = chipWidth(one, area.width);
                rowH = rowHeight(tomorrow, chip, withWhen);
                if (y + rowH > area.bottom() + EPS) return;
            }
            row(TOMORROW, tomorrow, area.left, y, area.width, chip, withWhen, false);
        }

        /** The chip width the rows share: their widest time; zero when the titles would starve. */
        float chipWidth(List<Event> events, float width) {
            float widest = 0f;
            int count = 0;
            for (Event event : events) {
                if (count++ == ROWS_MAX) break;
                widest = Math.max(widest, width(event.time, Role.LABEL, true));
            }
            float chip = widest + 2f * GAP_M;
            return width - chip - GAP_M >= TEXT_MIN_DP ? chip : 0f;
        }

        float chipHeight() { return lineH(Role.LABEL) + 2f * GAP_S; }

        /** What a row's visible content is tall: its chip, or its text lines. */
        float rowContent(Event event, float chip, boolean withWhen) {
            float text = lineH(Role.BODY) + (hasSecondLine(event, chip, withWhen)
                ? lineH(Role.LABEL) : 0f);
            return Math.max(chip > 0f ? chipHeight() : 0f, text);
        }

        float rowHeight(Event event, float chip, boolean withWhen) {
            // A row keeps a little air at its foot for the rule under it.
            return Math.max(TARGET, rowContent(event, chip, withWhen) + GAP_S);
        }

        boolean hasSecondLine(Event event, float chip, boolean withWhen) {
            return !secondLine(event, chip, withWhen).isEmpty();
        }

        /** Under the title: how far off (4×2), and the time where there is no chip for it. */
        String secondLine(Event event, float chip, boolean withWhen) {
            String when = withWhen && !event.when.equals(event.time) ? event.when : "";
            if (chip > 0f) return when;
            return when.isEmpty() ? event.time : words.joined(event.time, when);
        }

        void row(String id, Event event, float left, float top, float width, float chip,
                 boolean withWhen, boolean ruleBelow) {
            float h = rowHeight(event, chip, withWhen);
            float textLeft = left;
            if (chip > 0f) {
                float chipH = chipHeight();
                Box chipBox = new Box(left, top + (h - chipH) / 2f, chip, chipH);
                parts.add(Part.face(id + "chip", chipBox));
                text(id + "time", chipBox.left + GAP_M, chipBox.top + GAP_S, chip - 2f * GAP_M,
                    event.time, Role.LABEL, true, Ink.ON_CHIP);
                textLeft = chipBox.right() + GAP_M;
            }
            float textW = Math.max(0f, left + width - textLeft);
            String second = secondLine(event, chip, withWhen);
            float titleH = lineH(Role.BODY);
            float block = titleH + (second.isEmpty() ? 0f : lineH(Role.LABEL));
            float y = top + (h - block) / 2f;
            text(id + "title", textLeft, y, textW, event.title, Role.BODY, false, Ink.STRONG);
            if (!second.isEmpty()) {
                text(id + "when", textLeft, y + titleH, textW, second, Role.LABEL, true, Ink.SOFT);
            }
            if (ruleBelow) parts.add(Part.rule(id + "rule", new Box(left, top + h - 1f, width, 1f)));
            parts.add(Part.touch(id + "touch", new Box(left, top, width, h)));
        }

        // ----- the month ---------------------------------------------------------------------

        /** The largest of {@code roles} {@code text} fits {@code width} in whole, else the last. */
        Role roleFor(String text, float width, Role... roles) {
            for (Role role : roles) if (width(text, role, false) <= width + EPS) return role;
            return roles[roles.length - 1];
        }

        /** The largest a day's number is drawn. */
        float dayDp() { return DAY_SP * fontScale * grow; }

        /** Today's month in the room given, as many of its weeks as fit; null when none does. */
        @Nullable Grid monthGrid(float width, float height, boolean named) {
            MonthShape m = content.month;
            for (int shown = m.rows; shown >= 1; shown--) {
                Grid fit = CalendarLayoutPlanner.grid(width, height, shown,
                    firstWeek(m.todayCell, m.rows, shown), null, named ? m.letters : null, named,
                    dayDp(), fontScale, measure);
                if (fit != null) return fit;
            }
            return null;
        }

        /** The month's name over its numbers; over its dots where numbers do not fit. */
        void month(Box area) {
            String name = content.names.month;
            Role role = roleFor(name, area.width, Role.TITLE, Role.BODY, Role.LABEL);
            text(MONTH_TITLE, area.left, area.top, area.width, name, role, false, Ink.STRONG);
            float top = area.top + lineH(role) + GAP_M;
            Box room = new Box(area.left, top, area.width, area.bottom() - top);
            Grid fit = monthGrid(room.width, room.height, false);
            if (fit == null) {
                dots(room);
                return;
            }
            grid = fit;
            parts.add(Part.face(MONTH, new Box(room.left,
                top + Math.max(0f, room.height - fit.height) / 2f, room.width, fit.height)));
        }

        /** The month as dots; on a card their middle is the card's. */
        void dots(Box area) {
            drawn = CalendarDesign.DOTS;
            dots = new Dots(area.width, area.height, content.month.rows);
            parts.add(Part.face(DOTS, area));
        }

        // ----- the date ----------------------------------------------------------------------

        /**
         * The weekday and the next event's line over a date that fills the rest of the card. It
         * runs off the card's end and foot; with no card to cut it, it stands whole.
         */
        void date(Box inner) {
            String weekday = content.names.weekdayLong;
            Role role = roleFor(weekday, inner.width, Role.TITLE, Role.BODY, Role.LABEL);
            text(WEEKDAY, inner.left, inner.top, inner.width, weekday, role, false, Ink.STRONG);
            float top = inner.top + lineH(role);
            if (!content.permitted) {
                allow(inner.left, top, inner.width);
                top += lineH(Role.BODY);
            } else if (content.loaded) {
                Event lead = content.leadEvent();
                String line = lead == null ? words.nothingElseToday()
                    : words.joined(lead.time, lead.title);
                text(NEXT_DETAIL, inner.left, top, inner.width, line, Role.LABEL, true, Ink.SOFT);
                top += lineH(Role.LABEL);
                if (lead != null) {
                    parts.add(Part.touch(NEXT_TOUCH, target(new Box(inner.left, inner.top,
                        inner.width, top - inner.top))));
                }
            }
            top += GAP_M;
            Box room = new Box(inner.left, top, inner.width, inner.bottom() - top);
            number = content.bleeds ? new Box(inner.left, top,
                card.width * (1f + BLEED_END) - inner.left, card.height * (1f + BLEED_FOOT) - top)
                : room;
            parts.add(Part.face(NUMBER, room));
        }

        // ----- the week ----------------------------------------------------------------------

        /**
         * This week as seven pills: the day's name over its number over its marks. False, drawing
         * nothing, when not even the one-letter names and the smallest numbers fit.
         */
        boolean week(Box inner) {
            float column = inner.width / 7f;
            float pillW = column - GAP_M;
            float least = WidgetTokens.TEXT_FLOOR_SP * fontScale * FIGURE_OF_SIZE;
            for (Role role : new Role[] { Role.LABEL, Role.LABEL_FORCED }) {
                boolean shortNames = allFit(content.month.names, role, sp(role), pillW, measure);
                if (!shortNames && !allFit(content.month.letters, role, sp(role), pillW, measure)) {
                    continue;
                }
                float name = lineH(role);
                // Two figures are about as wide as one and a half times their height.
                float number = Math.min(Math.max(least, PILL_NUMBER_DP * grow), pillW / 1.5f);
                // The gaps close before the number shrinks.
                float gap = Math.min(GAP_M, (inner.height - name - number - DOT_DP) / 4f);
                if (gap < GAP_S) {
                    gap = GAP_S;
                    number = Math.min(number, inner.height - name - DOT_DP - 3f * GAP_S);
                }
                if (number < least - EPS) continue;
                float top = (inner.height - name - number - DOT_DP - 1.5f * gap) / 2f;
                Week fit = new Week(role, shortNames);
                for (int i = 0; i < 7; i++) {
                    float left = column * i + (column - pillW) / 2f;
                    fit.pills.add(new Box(left, 0f, pillW, inner.height));
                    fit.names.add(new Box(left, top, pillW, name));
                    fit.numbers.add(new Box(left, top + name + gap / 2f, pillW, number));
                    fit.marks.add(new Box(left + (pillW - DOT_DP) / 2f,
                        top + name + gap / 2f + number + gap, DOT_DP, DOT_DP));
                }
                week = fit;
                parts.add(Part.face(WEEK, inner));
                return true;
            }
            drawn = CalendarDesign.NEXT;
            return false;
        }

        // ----- 4×2 ---------------------------------------------------------------------------

        /** Five weeks from this one, fewer where five do not fit; today's events where one does not. */
        void weeksOrEvents(Box inner) {
            drawn = CalendarDesign.WEEKS;
            MonthShape m = content.month;
            for (int shown = CalendarDays.WEEKS; shown >= 1; shown--) {
                Grid fit = CalendarLayoutPlanner.grid(inner.width, inner.height, shown, 0, m.names,
                    m.letters, true, dayDp(), fontScale, measure);
                if (fit == null) continue;
                grid = fit;
                parts.add(Part.face(MONTH, new Box(inner.left,
                    inner.top + (inner.height - fit.height) / 2f, inner.width, fit.height)));
                return;
            }
            drawn = CalendarDesign.EVENTS;
            events(inner, words.today(), true);
        }

        /**
         * The date, the month's name and the weekday down the start, a rule, and the month beside
         * them; false, drawing nothing, when the month's numbers do not fit there.
         */
        boolean almanac(Box inner) {
            float dateW = Math.round(inner.width * DATE_SHARE);
            float gridLeft = inner.left + dateW + 2f * GAP_L + 1f;
            Grid fit = monthGrid(inner.right() - gridLeft, inner.height, true);
            Role role = roleFor(content.names.footer, dateW, Role.BODY, Role.LABEL,
                Role.LABEL_FORCED);
            float footer = lineH(role);
            float name = inner.height * NAME_SHARE;
            float date = inner.height - footer - GAP_S - name - GAP_M;
            if (fit == null || date < name) return false;
            grid = fit;
            // On a tall card the date is as wide as it can be before it is as tall: the three
            // lines keep together, in the middle.
            float tall = Math.min(date, dateW / (content.names.date.length() * FIGURE_WIDTH));
            float top = inner.top + (date - tall) / 2f;
            number = new Box(inner.left, top, dateW, tall);
            parts.add(Part.face(NUMBER, number));
            top += tall + GAP_M;
            parts.add(Part.face(NAME, new Box(inner.left, top, dateW, name)));
            text(FOOTER, inner.left, top + name + GAP_S, dateW, content.names.footer, role,
                false, Ink.SOFT);
            parts.add(Part.face(DIVIDER, new Box(inner.left + dateW + GAP_L, inner.top, 1f,
                inner.height)));
            parts.add(Part.face(MONTH, new Box(gridLeft, inner.top + (inner.height - fit.height) / 2f,
                fit.width, fit.height)));
            return true;
        }

        /**
         * The weekday, the date and the month down the start; a line; and along it today's events,
         * each with a bar in its calendar's colour. False, drawing nothing, when the events' side
         * is too narrow to read.
         */
        boolean day(Box inner) {
            float head = lineH(Role.TITLE);
            float date = inner.height - 2f * (head + GAP_M);
            // Two figures' room whatever the day, so the line stays where it is all month; on a
            // wide, low card that is less than the date's share, and the events get the rest.
            float needed = Math.max(2f * FIGURE_WIDTH * date,
                Math.max(width(content.names.weekdayLong, Role.TITLE, false),
                    width(content.names.month, Role.TITLE, false)));
            float dateW = Math.round(Math.min(needed, inner.width * DATE_SHARE - GAP_L));
            float lineLeft = inner.left + dateW + GAP_L;
            float textLeft = lineLeft + LINE_DP + GAP_L;
            float textW = inner.right() - textLeft;
            if (textW < EVENTS_MIN_DP || date < head) {
                drawn = CalendarDesign.EVENTS;
                return false;
            }
            text(WEEKDAY, inner.left, inner.top, dateW, content.names.weekdayLong,
                roleFor(content.names.weekdayLong, dateW, Role.TITLE, Role.BODY, Role.LABEL),
                false, Ink.STRONG);
            number = new Box(inner.left, inner.top + head + GAP_M, dateW, date);
            parts.add(Part.face(NUMBER, number));
            Role monthRole = roleFor(content.names.month, dateW, Role.TITLE, Role.BODY, Role.LABEL);
            text(MONTH_TITLE, inner.left, inner.bottom() - lineH(monthRole), dateW,
                content.names.month, monthRole, false, Ink.SOFT);
            parts.add(Part.face(LINE, new Box(lineLeft, inner.top, LINE_DP, inner.height)));
            if (!content.permitted) {
                allow(textLeft, inner.centerY() - lineH(Role.BODY) / 2f, textW);
            } else if (content.loaded && content.today.isEmpty()) {
                dayDone(inner, textLeft, textW);
            } else if (content.loaded) {
                dayEvents(inner, lineLeft, textLeft, textW);
            }
            return true;
        }

        /** Up to three of today's events, evenly down the line. */
        void dayEvents(Box inner, float lineLeft, float textLeft, float textW) {
            Role titleRole = lineH(Role.TITLE) + lineH(Role.LABEL) <= TARGET ? Role.TITLE : Role.BODY;
            float shown = lineH(titleRole) + lineH(Role.LABEL);
            float least = Math.max(TARGET, shown + GAP_S);
            int count = Math.min(ROWS_MAX, content.today.size());
            while (count > 1 && (inner.height - shown) / (count - 1) < least) count--;
            // No further apart than the rows of a full day.
            float pitch = Math.min((inner.height - shown) / (ROWS_MAX - 1), least * 1.25f);
            pitch = Math.max(least, pitch);
            for (int i = 0; i < count; i++) {
                Event event = content.today.get(i);
                String id = ROW + i + ".";
                float cy = inner.centerY() + (i - (count - 1) / 2f) * pitch;
                float top = cy - shown / 2f;
                parts.add(Part.face(id + "bar", new Box(lineLeft + (LINE_DP - BAR_DP) / 2f, top,
                    BAR_DP, shown)));
                text(id + "title", textLeft, top, textW, event.title, titleRole, false, Ink.STRONG);
                float second = top + lineH(titleRole);
                String when = i == content.lead && !event.when.equals(event.time) ? event.when : "";
                float whenW = when.isEmpty() ? 0f : width(when, Role.LABEL, true) + GAP_M;
                String time = width(event.range, Role.LABEL, true) + whenW <= textW + EPS
                    ? event.range : event.time;
                float timeW = width(time, Role.LABEL, true);
                if (timeW + whenW > textW + EPS) whenW = 0f;
                text(id + "when", textLeft, second, textW, time, Role.LABEL, true, Ink.SOFT);
                if (whenW > 0f) {
                    textEnd(id + "left", inner.right(), second, whenW, when, Role.LABEL, true,
                        Ink.MOON);
                }
                float reach = card.width - textLeft;
                parts.add(Part.touch(id + "touch", new Box(textLeft, cy - least / 2f, reach, least)));
            }
        }

        /** "Nothing else today", then tomorrow's first event under when it is. */
        void dayDone(Box inner, float left, float width) {
            String done = words.nothingElseToday();
            Role role = roleFor(done, width, Role.TITLE, Role.BODY, Role.LABEL);
            Event tomorrow = content.tomorrow;
            float detail = lineH(Role.BODY);
            float total = lineH(role) + (tomorrow == null ? 0f : GAP_M + 2f * detail);
            boolean fits = tomorrow != null && total <= inner.height;
            float top = inner.centerY() - (fits ? total : lineH(role)) / 2f;
            text(EMPTY, left, top, width, done, role, false, Ink.STRONG);
            if (!fits) return;
            top += lineH(role) + GAP_M;
            text(TOMORROW + "when", left, top, width, words.tomorrow() + " " + tomorrow.time,
                Role.BODY, true, Ink.SOFT);
            text(TOMORROW + "title", left, top + detail, width, tomorrow.title, Role.BODY, false,
                Ink.STRONG);
            parts.add(Part.touch(TOMORROW + "touch", target(new Box(left, top, width, 2f * detail))));
        }
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
