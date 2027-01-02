package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockDivider;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.DockTrim;
import com.termux.app.controlbar.dock.model.FrequentShow;
import com.termux.app.controlbar.dock.model.MediaLook;
import com.termux.app.controlbar.dock.model.PinnedLook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The line form of the Dock layouts: one string per id, used for the file
 * ({@code ~/.config/terl/terl.conf}) and for the settings store alike. {@link #format} gives the
 * ordered lines, {@link #parse} reads them back, and {@code parse(format(x))} equals {@code x} for
 * every layout that passes {@link DockLimits#check(DockLayouts)}.
 *
 * <pre>
 * bar.terminal.keyboard   = steady
 * bar.terminal.row.1      = chip*20% (new*10% mouse*10%) .*30% (navigation*10% search*10%)
 * bar.terminal.row.1.show = always, every page
 * bar.terminal.row.2      = esc tab ctrl+c . left down up right . enter
 * bar.terminal.row.2.show = keyboard down
 * bar.terminal.row.2.page.2 = f1 f2 f3 f4 f5 f6 f7 f8 f9 f10
 * bar.home.row.1          = apps*60%x2 search*10%
 * bar.home.row.1.line.2   = .*60% menu*10%
 * bar.linux_apps          = follow
 * bar.button.gs           = type "git status" enter, up: type "git stash" enter, label "gs"
 * </pre>
 *
 * <p>A line is {@link DockLayout#UNITS} across ({@code docs/architecture/dock.md}). In a row line
 * {@code *w%} is a width as a percent of the line, at most two decimals ({@code *w%xh} also a
 * height of h lines), {@code .} empty room, parentheses a group around what they hold ({@code )xh}
 * when it is h lines tall, its lower lines written as they are), {@code divider} a divider before
 * what follows, and tokens are separated by spaces. Tokens with no width share the room the widths
 * leave, evenly, so {@code esc tab ctrl+c} fills its line; the writer leaves the widths out only
 * when a line's tokens are one width and fill it. A row is a band of lines: its line is the first, {@code .line.2} on the second, and so on for each page; room
 * under a taller item from a line above is written {@code .}. A row with no {@code .line.} lines is
 * one line tall.
 *
 * <p>A layout with a {@code .cells} or {@code .row_height} line is the form from before the canvas
 * (format 3): its row lines count in cells of a line {@code .cells} across (10 when only the row
 * height is written), {@code *n} a width in cells and {@code .} one empty cell, and it is read onto
 * units ({@link DockCellLayouts}). The writer writes only the canvas form. A token is resolved in this order: a block name; a name defined by
 * {@code bar.button.<name>}; a modifier; an action id ({@code new}, {@code mouse} and {@code menu}
 * stand for {@code new_terminal}, {@code mouse_mode} and {@code window_menu}); {@code app:<package>};
 * {@code field}; else a key or a {@code +} combination. An action beyond the built-in tools is written
 * {@code action:<id>}, which reads the same with or without {@link Names}. Rows and pages are numbered without gaps from
 * 1 and 2; a line past a gap is a problem, not silently dropped. Lines outside the namespaces
 * {@code bar.home}, {@code bar.terminal}, {@code bar.linux_apps}, {@code bar.assistant} and {@code bar.button} are ignored
 * (other {@code bar.*} settings share the store).
 */
public final class DockLayoutText {

    /** What the caller knows, so that an unknown name is a problem: both answers default to "no". */
    public interface Names {
        /** Whether {@code name} (lower case, one part of a combination) is a key the terminal can send. */
        boolean isKey(@NonNull String name);

        /** Whether {@code id} is a launcher action beyond the built-in tools. */
        boolean isAction(@NonNull String id);
    }

    /** One thing wrong in the lines: the id of the line and what is wrong in plain words. */
    public static final class Problem {
        @NonNull private final String mId;
        @NonNull private final String mMessage;

        Problem(@NonNull String id, @NonNull String message) {
            mId = id;
            mMessage = message;
        }

        /** The id of the line, such as {@code bar.terminal.row.2}. */
        @NonNull
        public String id() {
            return mId;
        }

        @NonNull
        public String message() {
            return mMessage;
        }

        @Override
        public String toString() {
            return mId + ": " + mMessage;
        }
    }

    /** The layouts, or the problems that kept them from being read. */
    public static final class Result {
        @Nullable private final DockLayouts mLayouts;
        @NonNull private final List<Problem> mProblems;

        Result(@Nullable DockLayouts layouts, @NonNull List<Problem> problems) {
            mLayouts = layouts;
            mProblems = Collections.unmodifiableList(problems);
        }

        /** The layouts; null when there are problems. */
        @Nullable
        public DockLayouts layouts() {
            return mLayouts;
        }

        @NonNull
        public List<Problem> problems() {
            return mProblems;
        }

        public boolean ok() {
            return mLayouts != null;
        }
    }

    private static final String PREFIX = "bar.";
    private static final String BUTTON_PREFIX = "bar.button.";
    private static final String CELLS = ".cells";
    private static final String ROW_HEIGHT = ".row_height";
    /** {@code steady}: the Dock does not change as a keyboard comes up ({@link DockLayout#steady}); written then. */
    private static final String KEYBOARD = ".keyboard";
    /** {@code off}: the Pinned apps' reflections or outline are switched off ({@link PinnedLook}); written only then. */
    private static final String REFLECTION = ".reflection";
    private static final String OUTLINE = ".outline";
    /** {@code all} or {@code linux}: the apps the Frequent apps item shows ({@link FrequentShow}); written only when chosen. */
    private static final String FREQUENT = ".frequent";
    private static final String OFF = "off";
    private static final String ON = "on";
    private static final String STEADY = "steady";
    /**
     * {@code follows}: the Dock changes with the keyboard, as it does with no line; written only for
     * a layout with no rows, so an empty Dock still has a line and reads back empty.
     */
    private static final String FOLLOWS = "follows";
    private static final String FOLLOWS_THE_KEYBOARD = "follows the keyboard";
    private static final String ROW = ".row.";
    private static final String SHOW = ".show";
    private static final String PAGE = ".page.";
    private static final String LINE = ".line.";
    private static final char HEIGHT_MARK = 'x';
    private static final int SECOND_LINE_NUMBER = 2;
    private static final String FOLLOW = "follow";
    private static final String FOLLOW_TERMINAL = "follow terminal";
    private static final String EMPTY_CELL = ".";
    private static final char WIDTH_MARK = '*';
    private static final char PERCENT = '%';
    /** The word for a divider in a row line: it stands before the next cell and takes none. */
    private static final String DIVIDER = "divider";
    private static final char PILL_OPEN = '(';
    private static final char PILL_CLOSE = ')';
    private static final String APP_PREFIX = "app:";
    private static final String ACTION_PREFIX = "action:";
    /** The Apps item whose pages end with the frequent apps ({@link DockItem#frequentPage}). */
    private static final String APPS_WITH_FREQUENT = DockBlock.PINNED_APPS.id() + ":" + DockBlock.FREQUENT_APPS.id();
    /** What stands before the words of a Now playing item's look ({@link MediaLook}). */
    private static final String MEDIA_PREFIX = DockBlock.MEDIA.id() + ":";
    private static final String FIELD = "field";
    private static final String SHOW_ALWAYS = "always";
    private static final String SHOW_KEYBOARD_DOWN = "keyboard down";
    private static final String SHOW_TYPING = "typing";
    private static final String SHOW_LEFT = "left";
    private static final String SHOW_RIGHT = "right";
    /** The top row, a line of its own: {@code bar.home.top = clock*2 battery}, its later lines {@code bar.home.top.line.<n>}. */
    private static final String TOP = ".top";
    /** The action of the Switch text size button, which a saved Text size item becomes. */
    public static final String TEXT_SIZE_ACTION = "terminal.font_size_toggle_compact";
    /** The action whose button the Assistant's widget ({@link DockBlock#ASSISTANT}) took the place of. */
    public static final String ASSISTANT_ACTION = "wall.assistant";
    private static final String EVERY_PAGE = "every page";
    private static final String PART_SEPARATOR = ",";
    private static final String UP_PREFIX = "up:";
    private static final String LABEL = "label";
    private static final String KEY = "key";
    private static final String KEYS = "keys";
    private static final String KEY_PREFIX = "key:";
    private static final String TYPE = "type";
    private static final String ACTION = "action";
    private static final String APP = "app";
    private static final String ENTER = "enter";
    private static final int FIRST_PAGE_NUMBER = 1;
    private static final int SECOND_PAGE_NUMBER = 2;
    private static final int FIRST_ROW_NUMBER = 1;

    /** The short names of the tools a row line may use, and the ids they stand for. */
    private static final Map<String, String> SHORT_TO_ACTION = shortNames();
    private static final Map<String, String> ACTION_TO_SHORT = reverse(SHORT_TO_ACTION);

    private DockLayoutText() {}

    /** Whether {@code act} is an action whose id is a short name of another action, so "action id" would read back changed. */
    static boolean collidesWithShortName(@NonNull DockAct act) {
        return act.kind() == DockAct.Kind.ACTION && SHORT_TO_ACTION.containsKey(act.value());
    }

    @NonNull
    private static Map<String, String> shortNames() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("new", "new_terminal");
        map.put("mouse", "mouse_mode");
        map.put("menu", "window_menu");
        return Collections.unmodifiableMap(map);
    }

    @NonNull
    private static Map<String, String> reverse(@NonNull Map<String, String> map) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : map.entrySet()) out.put(entry.getValue(), entry.getKey());
        return Collections.unmodifiableMap(out);
    }

    // ----------------------------------------------------------------------------------------
    // Format
    // ----------------------------------------------------------------------------------------

    /**
     * The lines of {@code layouts}, ordered: Home, Terminal, Linux apps (one {@code follow} line
     * while linked), then the named buttons. Expects layouts that pass {@link DockLimits}.
     */
    @NonNull
    public static Map<String, String> format(@NonNull DockLayouts layouts) {
        return format(layouts, null);
    }

    /**
     * {@link #format(DockLayouts)}; with {@code names}, a key that is also the id of an action is
     * written {@code key:<name>} so it reads back as the key.
     */
    @NonNull
    public static Map<String, String> format(@NonNull DockLayouts layouts, @Nullable Names names) {
        Map<String, String> out = new LinkedHashMap<>();
        Set<String> defined = layouts.buttons().keySet();
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            String prefix = PREFIX + kind.id();
            if (kind == DockLayoutKind.LINUX_APPS && layouts.isLinked()) {
                out.put(prefix, FOLLOW);
                continue;
            }
            DockLayout layout = layouts.of(kind);
            // A layout with nothing else to write still says how it meets the keyboard, so an empty
            // Dock reads back as empty rather than missing.
            boolean bare = layout.rows().isEmpty() || (layout.rows().size() == 1 && layout.rows().get(0).isTop()
                && layout.rows().get(0).isEmpty() && !layout.rows().get(0).hasTrim());
            if (!layout.look().reflection()) out.put(prefix + REFLECTION, OFF);
            if (!layout.look().outline()) out.put(prefix + OUTLINE, OFF);
            if (layout.frequent() != null) out.put(prefix + FREQUENT, layout.frequent().id());
            if (layout.steady()) out.put(prefix + KEYBOARD, STEADY);
            else if (bare) out.put(prefix + KEYBOARD, FOLLOWS);
            int number = FIRST_ROW_NUMBER;
            for (int r = 0; r < layout.rows().size(); r++) {
                DockRow row = layout.rows().get(r);
                if (row.isTop()) {
                    // The top row is no row of the Dock: its own line, and none while it is empty.
                    if (!row.isEmpty() || row.hasTrim()) formatLines(out, prefix + TOP, row, 0, defined, names);
                    continue;
                }
                String rowKey = prefix + ROW + number++;
                formatLines(out, rowKey, row, 0, defined, names);
                out.put(rowKey + SHOW, formatShow(row));
                for (int p = 1; p < row.pages().size(); p++) {
                    formatLines(out, rowKey + PAGE + (p + FIRST_PAGE_NUMBER), row, p, defined, names);
                }
            }
        }
        for (Map.Entry<String, DockButton> entry : layouts.buttons().entrySet()) {
            out.put(BUTTON_PREFIX + entry.getKey(), formatDefinition(entry.getValue()));
        }
        return out;
    }

    /** A page's lines: its first under {@code key}, each later one under {@code key.line.<n>}. */
    private static void formatLines(@NonNull Map<String, String> out, @NonNull String key, @NonNull DockRow row,
                                    int page, @NonNull Set<String> defined, @Nullable Names names) {
        List<DockItem> items = row.pages().get(page);
        DockTrim trim = row.trim(page);
        out.put(key, formatPage(items, trim, 0, defined, names));
        for (int line = 1; line < row.lines(); line++) {
            out.put(key + LINE + (line + 1), formatPage(items, trim, line, defined, names));
        }
    }

    @NonNull
    private static String formatShow(@NonNull DockRow row) {
        String show;
        switch (row.show()) {
            case KEYBOARD_DOWN: show = SHOW_KEYBOARD_DOWN; break;
            case TYPING: show = SHOW_TYPING; break;
            case LEFT: show = SHOW_LEFT; break;
            case RIGHT: show = SHOW_RIGHT; break;
            default: show = SHOW_ALWAYS;
        }
        return row.everyPage() ? show + PART_SEPARATOR + " " + EVERY_PAGE : show;
    }

    /**
     * One line of a page, left to right: its items, empty room where none stands, a group that
     * starts on this line around what it holds (with its height when it is taller than a line), and
     * a divider before what it stands before. Widths are left out when every token is one width and
     * the tokens fill the line.
     */
    @NonNull
    private static String formatPage(@NonNull List<DockItem> items, @NonNull DockTrim trim, int line,
                                     @NonNull Set<String> defined, @Nullable Names names) {
        List<String> words = new ArrayList<>();
        List<Integer> widths = new ArrayList<>();
        List<Integer> heights = new ArrayList<>();
        int last = 0;
        for (DockItem item : items) if (item.line() == line) last = Math.max(last, item.end());
        for (DockGroup group : trim.groups()) if (group.line() == line) last = Math.max(last, group.end());
        int lastDivider = -1;
        for (DockDivider divider : trim.dividers()) if (divider.line() == line) lastDivider = Math.max(lastDivider, divider.cell());
        last = Math.max(last, lastDivider);
        DockGroup open = null;
        int at = 0;
        while (at < last || at == lastDivider) {
            if (open != null && at >= open.end()) {
                words.add(open.lines() > 1 ? PILL_CLOSE + "" + HEIGHT_MARK + open.lines() : String.valueOf(PILL_CLOSE));
                widths.add(-1);
                heights.add(1);
                open = null;
            }
            if (trim.hasDivider(line, at)) {
                words.add(DIVIDER);
                widths.add(-1);
                heights.add(1);
            }
            if (at >= last) break;
            if (open == null) {
                for (DockGroup group : trim.groups()) if (group.line() == line && group.first() == at) open = group;
                if (open != null) {
                    words.add(String.valueOf(PILL_OPEN));
                    widths.add(-1);
                    heights.add(1);
                }
            }
            DockItem item = null;
            for (DockItem each : items) if (each.line() == line && each.first() == at) item = each;
            if (item != null) {
                words.add(tokenOf(item, defined, names));
                widths.add(item.width());
                heights.add(item.height());
                at = Math.max(at + 1, item.end());
                continue;
            }
            // Empty room up to whatever comes next: an item, a group's edge or a divider.
            int next = last;
            for (DockItem each : items) if (each.line() == line && each.first() > at) next = Math.min(next, each.first());
            for (DockGroup group : trim.groups()) {
                if (group.line() != line) continue;
                if (group.first() > at) next = Math.min(next, group.first());
                if (group.end() > at) next = Math.min(next, group.end());
            }
            for (DockDivider divider : trim.dividers()) {
                if (divider.line() == line && divider.cell() > at) next = Math.min(next, divider.cell());
            }
            words.add(EMPTY_CELL);
            widths.add(next - at);
            heights.add(1);
            at = next;
        }
        if (open != null) {
            words.add(open.lines() > 1 ? PILL_CLOSE + "" + HEIGHT_MARK + open.lines() : String.valueOf(PILL_CLOSE));
            widths.add(-1);
            heights.add(1);
        }
        // Widths go unwritten when every token is one width, none is taller, and they fill the line.
        int width = -1;
        int sum = 0;
        boolean bare = true;
        for (int i = 0; i < words.size(); i++) {
            if (widths.get(i) < 0) continue;
            if (heights.get(i) > 1 || (width >= 0 && widths.get(i) != width)) bare = false;
            width = widths.get(i);
            sum += widths.get(i);
        }
        bare &= sum == DockLayout.UNITS;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            if (word.charAt(0) != PILL_CLOSE) separate(sb);
            sb.append(word);
            if (widths.get(i) < 0 || bare) continue;
            sb.append(WIDTH_MARK).append(percentOf(widths.get(i))).append(PERCENT);
            if (heights.get(i) > 1) sb.append(HEIGHT_MARK).append(heights.get(i));
        }
        return sb.toString();
    }

    /** {@code units} as a percent of the line, at most two decimals: enough to read back to the same unit. */
    @NonNull
    static String percentOf(int units) {
        return new java.math.BigDecimal(units * 100L).divide(new java.math.BigDecimal(DockLayout.UNITS), 2,
            java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** {@code percent} of the line in units, rounded to the nearest. */
    static int unitsOf(double percent) {
        return (int) Math.round(percent * DockLayout.UNITS / 100d);
    }

    private static void separate(@NonNull StringBuilder sb) {
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != PILL_OPEN) sb.append(' ');
    }

    @NonNull
    private static String tokenOf(@NonNull DockItem item, @NonNull Set<String> defined, @Nullable Names names) {
        DockBlock block = item.block();
        if (item.frequentPage()) return APPS_WITH_FREQUENT;
        if (block != null) return item.media().equals(MediaLook.BUTTONS) ? block.id() : MEDIA_PREFIX + item.media().words();
        DockButton button = item.button();
        if (button.name() != null) return button.name();
        String bare = bareToken(button, defined, names);
        // A button no bare word can say is refused by DockLimits; its key stands in so the line reads.
        return bare != null ? bare : button.tap().value();
    }

    /**
     * The one word of a row line that says {@code button} when it has no name, or null when only a
     * definition can say it: text, a second key, a label, or a word that would resolve to something
     * else (a key called {@code search}).
     */
    @Nullable
    static String bareToken(@NonNull DockButton button, @NonNull Set<String> definedNames) {
        return bareToken(button, definedNames, null);
    }

    /** {@link #bareToken(DockButton, Set)}; a key that {@code names} also knows as an action is {@code key:<name>}. */
    @Nullable
    static String bareToken(@NonNull DockButton button, @NonNull Set<String> definedNames, @Nullable Names names) {
        if (button.up() != null || button.label() != null) return null;
        DockAct act = button.tap();
        String token;
        switch (act.kind()) {
            case KEY:
                token = act.value();
                if (!DockAct.isWord(token) || EMPTY_CELL.equals(token) || resolvesBeforeKey(token)) return null;
                // A key whose word is also an action or a defined button is written key:<name>.
                if ((names != null && names.isAction(token)) || definedNames.contains(token)) token = KEY_PREFIX + token;
                break;
            case MODIFIER:
                token = act.value();
                break;
            case ACTION:
                if (!DockAct.isToolAction(act.value())) {
                    token = ACTION_PREFIX + act.value();
                    break;
                }
                String alias = ACTION_TO_SHORT.get(act.value());
                token = alias != null ? alias : act.value();
                break;
            case APP:
                if (!DockAct.isWord(act.value())) return null;
                token = APP_PREFIX + act.value();
                break;
            case TEXT_FIELD:
                token = FIELD;
                break;
            default:
                return null;
        }
        return definedNames.contains(token) ? null : token;
    }

    private static boolean resolvesBeforeKey(@NonNull String token) {
        return DockBlock.ofId(token) != null || DockAct.isModifier(token) || DockAct.isToolAction(token)
            || SHORT_TO_ACTION.containsKey(token) || token.startsWith(APP_PREFIX)
            || token.startsWith(ACTION_PREFIX) || token.startsWith(KEY_PREFIX) || FIELD.equals(token)
            || DIVIDER.equals(token);
    }

    @NonNull
    private static String formatDefinition(@NonNull DockButton button) {
        StringBuilder sb = new StringBuilder(formatAct(button.tap()));
        if (button.up() != null) sb.append(PART_SEPARATOR).append(' ').append(UP_PREFIX).append(' ').append(formatAct(button.up()));
        if (button.label() != null) {
            sb.append(PART_SEPARATOR).append(' ').append(LABEL).append(' ').append(quote(button.label()));
        }
        return sb.toString();
    }

    @NonNull
    private static String formatAct(@NonNull DockAct act) {
        switch (act.kind()) {
            case KEY: return KEY + " " + act.value();
            case KEYS: return KEYS + " " + act.value();
            case MODIFIER: return act.value();
            case TEXT: return TYPE + " " + quote(act.value()) + (act.enter() ? " " + ENTER : "");
            case ACTION: return ACTION + " " + act.value();
            case APP: return APP + " " + act.value();
            default: return FIELD;
        }
    }

    @NonNull
    private static String quote(@NonNull String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    // ----------------------------------------------------------------------------------------
    // Parse
    // ----------------------------------------------------------------------------------------

    /** {@link #parse(Map, DockLayouts, Names)} with no fallback and no names to check. */
    @NonNull
    public static Result parse(@NonNull Map<String, String> lines) {
        return parse(lines, null, null);
    }

    /**
     * Reads the layouts out of {@code lines}, or says what is wrong.
     *
     * @param fallback where a layout that has no lines at all comes from (and the named buttons it
     *                 uses, which the lines may redefine); null makes a missing layout a problem
     * @param names    when given, a key or action it does not know is a problem
     */
    @NonNull
    public static Result parse(@NonNull Map<String, String> lines, @Nullable DockLayouts fallback,
                               @Nullable Names names) {
        return new Reader(lines, fallback, names).read();
    }

    /** The most cells across the old form had. */
    private static final int MOST_OLD_CELLS = 12;

    /** The steps a layout's row lines count in: units, or cells for the old form. */
    private static final class Grid {
        /** How many steps a line is across. */
        final int across;
        /** Whether the steps are the old form's cells. */
        final boolean old;

        Grid(int across, boolean old) {
            this.across = across;
            this.old = old;
        }

        /** A least width given in units, in this grid's steps: rounded up, so a cell layout keeps it. */
        int leastOf(int units) {
            return old ? (int) Math.ceil((double) units * across / DockLayout.UNITS) : units;
        }
    }

    /** One reading of the lines: what has been used, what is defined, what went wrong. */
    /**
     * {@code layout} with the command palette once across its top row and its Dock rows. A
     * Search and a Command palette stored before they became one button
     * ({@link DockAct#actionId}) read back as the same button; one on each would otherwise be
     * refused as a button standing twice, and the whole stored Dock with it. The top row's stays.
     */
    @NonNull
    static DockLayout paletteOnce(@NonNull DockLayout layout) {
        int top = StatusItems.topIndex(layout);
        if (top < 0) return layout;
        List<DockButton> palettes = new ArrayList<>();
        for (DockItem item : layout.rows().get(top).itemsOf(0)) {
            DockButton button = item.button();
            if (button != null && isPalette(button.tap())) palettes.add(button);
        }
        if (palettes.isEmpty()) return layout;
        List<DockRow> rows = new ArrayList<>(layout.rows());
        boolean changed = false;
        for (int r = 0; r < rows.size(); r++) {
            if (r == top) continue;
            DockRow row = rows.get(r);
            for (int p = 0; p < row.pages().size(); p++) {
                List<DockItem> kept = new ArrayList<>();
                for (DockItem item : row.pages().get(p)) {
                    if (item.button() == null || !palettes.contains(item.button())) kept.add(item);
                }
                if (kept.size() == row.pages().get(p).size()) continue;
                row = row.withPage(p, kept);
                changed = true;
            }
            rows.set(r, row);
        }
        return changed ? layout.withRows(rows) : layout;
    }

    private static boolean isPalette(@Nullable DockAct act) {
        return act != null && act.kind() == DockAct.Kind.ACTION && ControlBarToolOrder
            .id(ControlBarTool.SEARCH).equals(act.value());
    }

    private static final class Reader {
        private final Map<String, String> mLines;
        @Nullable private final DockLayouts mFallback;
        @Nullable private final Names mNames;
        private final List<Problem> mProblems = new ArrayList<>();
        private final Set<String> mUsed = new TreeSet<>();
        private final Map<String, DockButton> mDefined = new LinkedHashMap<>();

        Reader(@NonNull Map<String, String> lines, @Nullable DockLayouts fallback, @Nullable Names names) {
            mLines = lines;
            mFallback = fallback;
            mNames = names;
        }

        @NonNull
        Result read() {
            if (mFallback != null) mDefined.putAll(mFallback.buttons());
            readButtons();
            DockLayout home = readLayout(DockLayoutKind.HOME);
            DockLayout terminal = readLayout(DockLayoutKind.TERMINAL);
            boolean linked = false;
            DockLayout linux = null;
            String linuxKey = PREFIX + DockLayoutKind.LINUX_APPS.id();
            if (mLines.containsKey(linuxKey)) {
                linked = readFollow(linuxKey);
            } else if (hasLinesUnder(linuxKey + ".")) {
                linux = readLayout(DockLayoutKind.LINUX_APPS);
            } else if (mFallback != null) {
                DockLayout own = mFallback.ownLinuxApps();
                linux = own == null ? null : DockLayouts.beside(own, mDefined);
            } else {
                problem(linuxKey, "Missing: write \"follow\" to share Terminal's arrangement, or its own lines.");
            }
            // A file from before the Assistant's page had a Dock says nothing of it: it stands as it ships.
            boolean stated = hasLinesUnder(PREFIX + DockLayoutKind.ASSISTANT.id() + ".");
            DockLayout assistant = stated ? readLayout(DockLayoutKind.ASSISTANT)
                : mFallback == null ? DockLayouts.shippedAssistant(mDefined)
                : DockLayouts.beside(mFallback.of(DockLayoutKind.ASSISTANT), mDefined);
            reportUnused();
            if (!mProblems.isEmpty() || assistant == null || home == null || terminal == null || (!linked && linux == null && mFallback == null)) {
                return new Result(null, mProblems);
            }
            DockLayouts layouts = new DockLayouts(paletteOnce(home), paletteOnce(terminal),
                linked ? null : linux == null ? null : paletteOnce(linux), paletteOnce(assistant), mDefined);
            for (DockLimits.Problem found : DockLimits.all(layouts)) {
                mProblems.add(new Problem(idOf(found, layouts), describe(found)));
            }
            return mProblems.isEmpty() ? new Result(layouts, mProblems) : new Result(null, mProblems);
        }

        private void problem(@NonNull String id, @NonNull String message) {
            mProblems.add(new Problem(id, message));
        }


        @Nullable
        private String valueOf(@NonNull String key) {
            mUsed.add(key);
            String value = mLines.get(key);
            return value == null ? "" : value.trim();
        }

        private boolean hasLinesUnder(@NonNull String prefix) {
            for (String key : mLines.keySet()) if (key.startsWith(prefix)) return true;
            return false;
        }

        private void readButtons() {
            Set<String> keys = new TreeSet<>(mLines.keySet());
            for (String key : keys) {
                if (!key.startsWith(BUTTON_PREFIX)) continue;
                String name = key.substring(BUTTON_PREFIX.length());
                String value = valueOf(key);
                if (!DockButton.isValidName(name)) {
                    problem(key, "A button's name uses lower case letters, digits, _ and - and is not a block's name.");
                    continue;
                }
                DockButton button = readDefinition(key, name, value);
                if (button != null) mDefined.put(name, button);
            }
        }

        private boolean readFollow(@NonNull String key) {
            String value = valueOf(key).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (!FOLLOW.equals(value) && !FOLLOW_TERMINAL.equals(value)) {
                problem(key, "Write \"follow\" to share Terminal's arrangement, or remove this line and give it its own.");
                return false;
            }
            if (hasLinesUnder(key + ".")) {
                for (String other : mLines.keySet()) if (other.startsWith(key + ".")) mUsed.add(other);
                problem(key, "It follows Terminal, so its own lines are not used: remove one or the other.");
                return false;
            }
            return true;
        }

        /** One layout from its lines, or null with the problems noted. */
        @Nullable
        private DockLayout readLayout(@NonNull DockLayoutKind kind) {
            String prefix = PREFIX + kind.id();
            if (!hasLinesUnder(prefix + ".")) {
                if (mFallback != null) return DockLayouts.beside(mFallback.of(kind), mDefined);
                problem(prefix, "Missing: there are no lines for this layout.");
                return null;
            }
            // A cells or row height line marks the form from before the canvas: its rows count in cells.
            boolean old = mLines.containsKey(prefix + CELLS) || mLines.containsKey(prefix + ROW_HEIGHT);
            int cells = old ? readNumber(prefix + CELLS, DockCellLayouts.SHIPPED_CELLS) : DockLayout.UNITS;
            if (mLines.containsKey(prefix + ROW_HEIGHT)) valueOf(prefix + ROW_HEIGHT);
            if (old && (cells < 1 || cells > MOST_OLD_CELLS)) {
                problem(prefix + CELLS, "The cells across must be from 1 to " + MOST_OLD_CELLS + ".");
                return null;
            }
            Grid grid = new Grid(cells, old);
            List<DockRow> rows = new ArrayList<>();
            for (int n = FIRST_ROW_NUMBER; mLines.containsKey(prefix + ROW + n); n++) {
                DockRow row = readRow(prefix + ROW + n, grid);
                if (row != null) rows.add(row);
            }
            if (mLines.containsKey(prefix + TOP)) {
                int[] lines = {1};
                List<DockTrim> trims = new ArrayList<>();
                List<DockItem> top = readPage(prefix + TOP, grid, lines, trims);
                if (top != null) rows.add(new DockRow(Collections.singletonList(top), trims, DockRow.Show.TOP, false, lines[0]));
            }
            String keyboard = mLines.get(prefix + KEYBOARD);
            if (keyboard != null) mUsed.add(prefix + KEYBOARD);
            String said = keyboard == null ? "" : keyboard.trim().toLowerCase(java.util.Locale.ROOT);
            boolean steady = STEADY.equals(said);
            boolean follows = FOLLOWS.equals(said) || FOLLOWS_THE_KEYBOARD.equals(said);
            if (keyboard != null && !steady && !follows) {
                problem(prefix + KEYBOARD, "Expected \"steady\", \"follows\" or no line.");
            }
            PinnedLook look = PinnedLook.of(readSwitch(prefix + REFLECTION), readSwitch(prefix + OUTLINE));
            DockLayout read = new DockLayout(rows, steady, look, readFrequent(prefix + FREQUENT));
            return old ? DockCellLayouts.toUnits(read, cells) : read;
        }

        /** The Frequent apps line; null with no line. */
        @Nullable
        private FrequentShow readFrequent(@NonNull String key) {
            String line = mLines.get(key);
            if (line == null) return null;
            mUsed.add(key);
            FrequentShow show = FrequentShow.ofId(line.trim().toLowerCase(java.util.Locale.ROOT));
            if (show == null) problem(key, "Expected \"all\" or \"linux\".");
            return show;
        }

        /** A switch line: {@code off} is off; {@code on} or no line is on. */
        private boolean readSwitch(@NonNull String key) {
            String line = mLines.get(key);
            if (line == null) return true;
            mUsed.add(key);
            String said = line.trim().toLowerCase(java.util.Locale.ROOT);
            if (OFF.equals(said)) return false;
            if (!ON.equals(said)) problem(key, "Expected \"on\" or \"off\".");
            return true;
        }

        private int readNumber(@NonNull String key, int fallback) {
            if (!mLines.containsKey(key)) return fallback;
            String value = valueOf(key);
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException e) {
                problem(key, "It must be a whole number.");
                return fallback;
            }
        }

        @Nullable
        private DockRow readRow(@NonNull String key, @NonNull Grid grid) {
            List<List<DockItem>> pages = new ArrayList<>();
            int[] lines = {1};
            List<DockTrim> trims = new ArrayList<>();
            List<DockItem> first = readPage(key, grid, lines, trims);
            boolean ok = first != null;
            pages.add(ok ? first : Collections.<DockItem>emptyList());
            for (int n = SECOND_PAGE_NUMBER; mLines.containsKey(key + PAGE + n); n++) {
                List<DockItem> page = readPage(key + PAGE + n, grid, lines, trims);
                ok &= page != null;
                pages.add(page != null ? page : Collections.<DockItem>emptyList());
            }
            DockRow.Show show = DockRow.Show.ALWAYS;
            boolean everyPage = false;
            String showKey = key + SHOW;
            if (mLines.containsKey(showKey)) {
                String value = valueOf(showKey).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
                List<String> parts = new ArrayList<>(java.util.Arrays.asList(value.split(PART_SEPARATOR, -1)));
                String when = parts.get(0).trim();
                if (SHOW_ALWAYS.equals(when)) show = DockRow.Show.ALWAYS;
                else if (SHOW_KEYBOARD_DOWN.equals(when)) show = DockRow.Show.KEYBOARD_DOWN;
                else if (SHOW_TYPING.equals(when)) show = DockRow.Show.TYPING;
                else if (SHOW_LEFT.equals(when)) show = DockRow.Show.LEFT;
                else if (SHOW_RIGHT.equals(when)) show = DockRow.Show.RIGHT;
                else {
                    problem(showKey, "Write always, keyboard down, typing, left or right, then optionally \", every page\".");
                    ok = false;
                }
                if (parts.size() == 2 && EVERY_PAGE.equals(parts.get(1).trim())) {
                    everyPage = true;
                } else if (parts.size() > 1) {
                    problem(showKey, "After the comma only \"every page\" is allowed.");
                    ok = false;
                }
            }
            return ok ? new DockRow(pages, trims, show, everyPage, lines[0]) : null;
        }

        /**
         * A stored A-Z narrower than its least width (it was allowed one cell before the fold)
         * is widened where the cells beside it are free; where they are not it stays as it is,
         * drawn folded at its width. Either way the layout loads.
         */
        @NonNull
        private static List<DockItem> widenAz(@NonNull List<DockItem> page, @NonNull Grid grid) {
            int least = grid.leastOf(DockBlock.AZ.leastWidth());
            for (int i = 0; i < page.size(); i++) {
                DockItem item = page.get(i);
                if (item.block() != DockBlock.AZ || item.width() >= least) continue;
                DockItem wide = item.withWidth(least);
                if (wide.end() > grid.across) wide = wide.withFirst(grid.across - wide.width());
                boolean free = wide.first() >= 0;
                for (int j = 0; free && j < page.size(); j++) if (j != i && wide.overlaps(page.get(j))) free = false;
                if (free) page.set(i, wide);
            }
            return page;
        }

        /**
         * One page's lines: {@code key}, then {@code key.line.2} and on with no gap. Raises
         * {@code lines[0]} to the page's line count; null with the problems noted.
         */
        @Nullable
        private List<DockItem> readPage(@NonNull String key, @NonNull Grid grid, @NonNull int[] lines,
                                        @NonNull List<DockTrim> trims) {
            List<DockGroup> groups = new ArrayList<>();
            List<DockDivider> dividers = new ArrayList<>();
            List<DockItem> items = readItems(key, valueOf(key), grid, 0, groups, dividers);
            boolean ok = items != null;
            List<DockItem> page = new ArrayList<>(ok ? items : Collections.<DockItem>emptyList());
            int line = 1;
            for (int n = SECOND_LINE_NUMBER; mLines.containsKey(key + LINE + n); n++, line++) {
                List<DockItem> more = readItems(key + LINE + n, valueOf(key + LINE + n), grid, line, groups, dividers);
                ok &= more != null;
                if (more != null) page.addAll(more);
            }
            lines[0] = Math.max(lines[0], line);
            trims.add(DockTrim.of(groups, dividers));
            return ok ? widenAz(page, grid) : null;
        }

        /**
         * The items of one page line, or null with the problems noted; the groups its parentheses
         * make and its dividers go to {@code groups} and {@code dividers}. Positions are in
         * {@code grid}'s steps: units, or cells for the old form.
         */
        @Nullable
        private List<DockItem> readItems(@NonNull String key, @NonNull String text, @NonNull Grid grid, int line,
                                         @NonNull List<DockGroup> groups, @NonNull List<DockDivider> dividers) {
            // First the words and their widths; then the room the widths leave is shared out.
            List<String> tokens = tokenize(text);
            int[] widths = new int[tokens.size()];
            int[] heights = new int[tokens.size()];
            String[] names = new String[tokens.size()];
            boolean ok = true;
            long fixed = 0;
            int sharing = 0;
            for (int t = 0; t < tokens.size(); t++) {
                String token = tokens.get(t);
                widths[t] = -1;
                heights[t] = 1;
                if (isPill(token) || isDivider(token)) continue;
                names[t] = token;
                int star = token.lastIndexOf(WIDTH_MARK);
                if (star > 0) {
                    names[t] = token.substring(0, star);
                    if (!readSize(key, token, token.substring(star + 1), grid, widths, heights, t)) {
                        ok = false;
                        continue;
                    }
                }
                if (widths[t] < 0) {
                    if (grid.old) widths[t] = 1;
                    else sharing++;
                } else {
                    fixed += widths[t];
                }
            }
            if (!ok) return null;
            long room = grid.across - fixed;
            if (!grid.old && sharing > 0 && room < sharing) {
                problem(key, "The widths leave no room for the words without one: give them widths too.");
                return null;
            }
            int shared = 0;
            List<DockItem> items = new ArrayList<>();
            int at = 0;
            int open = -1;
            for (int t = 0; t < tokens.size(); t++) {
                String token = tokens.get(t);
                if (token.length() == 1 && token.charAt(0) == PILL_OPEN) {
                    if (open >= 0) {
                        problem(key, "A group cannot hold another group.");
                        ok = false;
                    } else {
                        open = at;
                    }
                    continue;
                }
                if (token.charAt(0) == PILL_CLOSE) {
                    int tall = 1;
                    if (token.length() > 1) {
                        try {
                            tall = Integer.parseInt(token.substring(2));
                        } catch (NumberFormatException e) {
                            tall = 0;
                        }
                    }
                    if (open < 0) {
                        problem(key, "A ) closes a group that was not opened.");
                        ok = false;
                    } else if (at == open) {
                        problem(key, "A group holds at least one item.");
                        ok = false;
                    } else if (tall < 1) {
                        problem(key, "After a ) write x and how many rows tall the group is, such as )x2.");
                        ok = false;
                    } else {
                        groups.add(new DockGroup(line, open, tall, at - open));
                    }
                    open = -1;
                    continue;
                }
                if (isDivider(token)) {
                    dividers.add(new DockDivider(line, at));
                    continue;
                }
                int width = widths[t];
                if (width < 0) {
                    // An even share of the room left: the k-th of n gets the room between k/n and (k+1)/n.
                    width = (int) ((shared + 1) * room / sharing - shared * room / sharing);
                    shared++;
                }
                if (EMPTY_CELL.equals(names[t])) {
                    if (at + width > grid.across) {
                        problem(key, grid.old
                            ? "There are more cells than the " + grid.across + " across: remove the empty cells past the last."
                            : "The line is fuller than its width: take some room away.");
                        ok = false;
                    }
                    at += width;
                    continue;
                }
                DockItem item = readItem(key, names[t], at, width, heights[t]);
                if (item == null && mLeftOut) {
                    mLeftOut = false;
                    at += width;
                } else if (item == null) {
                    ok = false;
                } else {
                    if (line > 0) item = item.withLine(line);
                    items.add(item);
                    at = item.end();
                }
            }
            if (open >= 0) {
                problem(key, "A ( is never closed.");
                ok = false;
            }
            return ok ? items : null;
        }

        private static boolean isPill(@NonNull String token) {
            return (token.length() == 1 && token.charAt(0) == PILL_OPEN) || token.charAt(0) == PILL_CLOSE;
        }

        private boolean isDivider(@NonNull String token) {
            // A button a user named "divider" before the word meant one keeps the word.
            return DIVIDER.equals(token.toLowerCase(Locale.ROOT)) && !mDefined.containsKey(DIVIDER);
        }

        /**
         * Reads the size after a token's {@code *} into {@code widths[t]} and {@code heights[t]}: a
         * percent of the line ({@code 20%}, {@code 20%x2}), or for the old form a count of cells
         * ({@code 2}, {@code 4x2}). False with the problem noted.
         */
        private boolean readSize(@NonNull String key, @NonNull String token, @NonNull String size, @NonNull Grid grid,
                                 @NonNull int[] widths, @NonNull int[] heights, int t) {
            String width = size;
            String tall = null;
            int by = size.indexOf(HEIGHT_MARK);
            if (by >= 0) {
                tall = size.substring(by + 1);
                width = size.substring(0, by);
            }
            if (tall != null && (!isDigits(tall) || parseCount(tall) < 1)) {
                problem(key, "\"" + token + "\": a height is a number of rows, at least 1, such as apps*60%x2.");
                return false;
            }
            heights[t] = tall == null ? 1 : parseCount(tall);
            if (grid.old) {
                if (!isDigits(width) || parseCount(width) < 1) {
                    problem(key, "\"" + token + "\": a width is a number of cells, at least 1.");
                    return false;
                }
                widths[t] = parseCount(width);
                return true;
            }
            double percent = -1;
            if (width.length() > 1 && width.charAt(width.length() - 1) == PERCENT) {
                String number = width.substring(0, width.length() - 1);
                if (number.matches("\\d{1,3}(\\.\\d{1,2})?")) percent = Double.parseDouble(number);
            }
            if (!(percent > 0) || percent > 100) {
                problem(key, "\"" + token + "\": write a width as a percent of the line, like chip*20%, or with a"
                    + " height in rows, like apps*60%x2.");
                return false;
            }
            widths[t] = Math.max(1, unitsOf(percent));
            return true;
        }

        /** The Docks whose Text size item became the button, and whether the last item read was left out. */
        private final java.util.Set<String> mTextSizeTaken = new java.util.HashSet<>();
        private boolean mLeftOut;

        /** The Dock a line's key belongs to: {@code bar.home.} of {@code bar.home.row.1}. */
        @NonNull
        private static String dockOf(@NonNull String key) {
            int second = key.indexOf('.', key.indexOf('.') + 1);
            return second < 0 ? key : key.substring(0, second + 1);
        }

        /** The Docks whose Go to Assistant button became the Assistant's widget. */
        private final java.util.Set<String> mAssistantTaken = new java.util.HashSet<>();

        /** Whether a line of {@code dock} names {@code block}. */
        private boolean holds(@NonNull String dock, @NonNull DockBlock block) {
            for (Map.Entry<String, String> line : mLines.entrySet()) {
                if (!line.getKey().startsWith(dock) || line.getValue() == null) continue;
                for (String token : line.getValue().trim().split("[\\s()]+")) {
                    int mark = token.indexOf(WIDTH_MARK);
                    if (block.id().equals((mark < 0 ? token : token.substring(0, mark)).toLowerCase(Locale.ROOT))) return true;
                }
            }
            return false;
        }

        /** Whether a line of {@code dock} names the Switch text size button itself. */
        private boolean holdsTextSizeButton(@NonNull String dock) {
            String shortName = ACTION_TO_SHORT.get(TEXT_SIZE_ACTION);
            for (Map.Entry<String, String> line : mLines.entrySet()) {
                if (!line.getKey().startsWith(dock) || line.getValue() == null) continue;
                for (String token : line.getValue().trim().split("\\s+")) {
                    int mark = token.indexOf(WIDTH_MARK);
                    String name = (mark < 0 ? token : token.substring(0, mark)).toLowerCase(Locale.ROOT);
                    if (name.equals(TEXT_SIZE_ACTION) || name.equals(ACTION_PREFIX + TEXT_SIZE_ACTION)
                        || name.equals(shortName)) {
                        return true;
                    }
                }
            }
            return false;
        }

        @Nullable
        private DockItem readItem(@NonNull String key, @NonNull String name, int at, int width, int height) {
            if (name.isEmpty() || name.indexOf(WIDTH_MARK) >= 0) {
                problem(key, "\"" + name + "\": a name comes before its width, like chip*20%.");
                return null;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            DockBlock block = DockBlock.ofId(lower);
            // The Text size item is retired: a saved one is the Switch text size button, which does the same.
            if (block == DockBlock.TEXT_SIZE) {
                // The Dock has one of each button: where the button already stands in this Dock,
                // or an earlier Text size item became it, this one only leaves its room.
                String dock = dockOf(key);
                if (holdsTextSizeButton(dock) || !mTextSizeTaken.add(dock)) {
                    mLeftOut = true;
                    return null;
                }
                return DockItem.button(DockButton.of(DockAct.action(TEXT_SIZE_ACTION)), at, width).withHeight(height);
            }
            if (block != null) return DockItem.block(block, at, width).withHeight(height);
            if (lower.equals(APPS_WITH_FREQUENT)) {
                return DockItem.block(DockBlock.PINNED_APPS, at, width).withHeight(height).withFrequentPage(true);
            }
            if (lower.startsWith(MEDIA_PREFIX)) {
                MediaLook look = MediaLook.ofWords(lower.substring(MEDIA_PREFIX.length()));
                if (look == null) {
                    problem(key, "\"" + name + "\": media: is followed by title, bars or hide, with a + between two.");
                    return null;
                }
                return DockItem.block(DockBlock.MEDIA, at, width).withHeight(height).withMedia(look);
            }
            DockButton button = mDefined.get(lower);
            // The Assistant's widget took the place of its button, which did the same and showed nothing
            // (2026-12-29). The Dock has one of each widget: a second button stays what it is.
            if (button == null && (lower.equals(ACTION_PREFIX + ASSISTANT_ACTION) || lower.equals(ASSISTANT_ACTION))) {
                String dock = dockOf(key);
                if (!holds(dock, DockBlock.ASSISTANT) && mAssistantTaken.add(dock)) {
                    // A button stands taller than a widget may.
                    return DockItem.block(DockBlock.ASSISTANT, at, width)
                        .withHeight(Math.min(height, DockLimits.mostLines(DockBlock.ASSISTANT)));
                }
            }
            if (button == null) button = resolve(key, name, lower);
            return button == null ? null : DockItem.button(button, at, width).withHeight(height);
        }

        private int parseCount(@NonNull String digits) {
            try {
                return Integer.parseInt(digits);
            } catch (NumberFormatException e) {
                return 0;
            }
        }

        /** A token that is not a block or a defined name: a modifier, an action, an app, the field or a key. */
        @Nullable
        private DockButton resolve(@NonNull String key, @NonNull String name, @NonNull String lower) {
            if (DockAct.isModifier(lower)) return DockButton.of(DockAct.modifier(lower));
            String actionId = SHORT_TO_ACTION.containsKey(lower) ? SHORT_TO_ACTION.get(lower) : lower;
            if (DockAct.isToolAction(actionId) || (mNames != null && mNames.isAction(lower))) {
                return DockButton.of(DockAct.action(actionId));
            }
            if (lower.startsWith(ACTION_PREFIX)) {
                String id = name.substring(ACTION_PREFIX.length());
                DockAct act = DockAct.action(id);
                boolean known = DockAct.isToolAction(id) || mNames == null || mNames.isAction(id);
                if (!act.isValid() || !known) {
                    problem(key, "\"" + name + "\": action: is followed by the id of an action.");
                    return null;
                }
                return DockButton.of(act);
            }
            if (lower.startsWith(APP_PREFIX)) {
                DockAct app = DockAct.app(name.substring(APP_PREFIX.length()));
                if (!app.isValid()) {
                    problem(key, "\"" + name + "\": app: is followed by a package, and optionally /activity.");
                    return null;
                }
                return DockButton.of(app);
            }
            if (FIELD.equals(lower)) return DockButton.of(DockAct.textField());
            if (lower.startsWith(KEY_PREFIX)) {
                DockAct explicit = DockAct.key(lower.substring(KEY_PREFIX.length()));
                if (!explicit.isValid() || !knownKey(explicit.value())) {
                    problem(key, "\"" + name + "\": key: is followed by the name of a key.");
                    return null;
                }
                return DockButton.of(explicit);
            }
            DockAct keyAct = DockAct.key(lower);
            if (!keyAct.isValid() || !knownKey(lower)) {
                problem(key, "\"" + name + "\" is not a block, a defined button, a modifier, an action or a key.");
                return null;
            }
            return DockButton.of(keyAct);
        }

        /** Whether the names accept {@code key}, a name or a {@code +} combination; true without names. */
        private boolean knownKey(@NonNull String key) {
            if (mNames == null) return true;
            if (key.length() > 1 && key.indexOf('+') >= 0) {
                for (String part : key.split("\\+", -1)) {
                    if (part.isEmpty() || !(DockAct.isModifier(part) || mNames.isKey(part))) return false;
                }
                return true;
            }
            return mNames.isKey(key);
        }

        // -- button definitions --------------------------------------------------------------

        @Nullable
        private DockButton readDefinition(@NonNull String key, @NonNull String name, @NonNull String text) {
            List<String> parts = splitTopLevel(text);
            if (parts == null) {
                problem(key, "A quote is never closed.");
                return null;
            }
            DockAct tap = readAct(key, parts.get(0));
            if (tap == null) return null;
            DockAct up = null;
            String label = null;
            boolean ok = true;
            boolean sawUp = false;
            boolean sawLabel = false;
            for (int i = 1; i < parts.size(); i++) {
                String part = parts.get(i);
                if (part.startsWith(UP_PREFIX) && !sawUp) {
                    sawUp = true;
                    up = readAct(key, part.substring(UP_PREFIX.length()).trim());
                    ok &= up != null;
                } else if (part.startsWith(LABEL) && !sawLabel) {
                    sawLabel = true;
                    String rest = part.substring(LABEL.length()).trim();
                    int[] end = new int[1];
                    if (!rest.startsWith("\"")) {
                        problem(key, "A label is written label \"text\".");
                        ok = false;
                        continue;
                    }
                    String quoted = readQuoted(key, rest, end);
                    if (quoted == null) {
                        ok = false;
                    } else if (!rest.substring(end[0]).trim().isEmpty()) {
                        problem(key, "Nothing may follow the label's closing quote.");
                        ok = false;
                    } else {
                        label = quoted;
                    }
                } else {
                    problem(key, "\"" + part + "\" is not allowed here: after the first act only up: <act> and label \"text\", each once.");
                    ok = false;
                }
            }
            return ok ? new DockButton(tap, up, label, name) : null;
        }

        @Nullable
        private DockAct readAct(@NonNull String key, @NonNull String text) {
            String s = text.trim();
            if (FIELD.equals(s)) return DockAct.textField();
            if (DockAct.isModifier(s)) return DockAct.modifier(s);
            int space = s.indexOf(' ');
            String head = space < 0 ? s : s.substring(0, space);
            String rest = space < 0 ? "" : s.substring(space + 1).trim();
            DockAct act;
            switch (head) {
                case KEY:
                    act = DockAct.key(rest);
                    if (act.isValid() && !knownKey(act.value())) {
                        problem(key, "\"" + rest + "\" is not a key.");
                        return null;
                    }
                    break;
                case KEYS:
                    act = readKeys(key, rest);
                    if (act == null) return null;
                    break;
                case ACTION:
                    String id = SHORT_TO_ACTION.containsKey(rest) ? SHORT_TO_ACTION.get(rest) : rest;
                    act = DockAct.action(id);
                    if (act.isValid() && mNames != null && !DockAct.isToolAction(id) && !mNames.isAction(id)) {
                        problem(key, "\"" + rest + "\" is not an action.");
                        return null;
                    }
                    break;
                case APP:
                    act = DockAct.app(rest);
                    break;
                case TYPE:
                    act = readType(key, rest);
                    if (act == null) return null;
                    break;
                default:
                    problem(key, "\"" + s + "\" is not an act: use key <name>, keys <key> <key>, type \"text\" [enter], action <id>, app <package>, field or a modifier.");
                    return null;
            }
            if (!act.isValid()) {
                problem(key, "\"" + s + "\" cannot be stored: a key, action or app is one word, and typed text is one line and not empty.");
                return null;
            }
            return act;
        }

        @Nullable
        private DockAct readKeys(@NonNull String key, @NonNull String rest) {
            String[] words = rest.isEmpty() ? new String[0] : rest.split("\\s+");
            if (words.length < 2) {
                problem(key, "A key sequence needs two or more keys, like keys ctrl+b d. For one key write key <name>.");
                return null;
            }
            for (String word : words) {
                if (!DockAct.isWord(word) || !knownKey(word.toLowerCase(Locale.ROOT))) {
                    problem(key, "\"" + word + "\" is not a key.");
                    return null;
                }
            }
            return DockAct.keys(java.util.Arrays.asList(words));
        }

        @Nullable
        private DockAct readType(@NonNull String key, @NonNull String rest) {
            if (!rest.startsWith("\"")) {
                problem(key, "Typed text is written type \"text\" [enter].");
                return null;
            }
            int[] end = new int[1];
            String text = readQuoted(key, rest, end);
            if (text == null) return null;
            String after = rest.substring(end[0]).trim();
            if (!after.isEmpty() && !ENTER.equals(after)) {
                problem(key, "After the text only \"enter\" is allowed.");
                return null;
            }
            return DockAct.text(text, !after.isEmpty());
        }

        /** The text of the quoted string at the start of {@code s}; {@code end[0]} is the index after it. */
        @Nullable
        private String readQuoted(@NonNull String key, @NonNull String s, @NonNull int[] end) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\\') {
                    if (i + 1 >= s.length() || (s.charAt(i + 1) != '"' && s.charAt(i + 1) != '\\')) {
                        problem(key, "In a quote, \\ is written \\\\ and a quote \\\".");
                        return null;
                    }
                    sb.append(s.charAt(++i));
                } else if (c == '"') {
                    end[0] = i + 1;
                    return sb.toString();
                } else {
                    sb.append(c);
                }
            }
            problem(key, "A quote is never closed.");
            return null;
        }

        private void reportUnused() {
            for (String key : mLines.keySet()) {
                if (mUsed.contains(key) || !inNamespace(key)) continue;
                if (key.indexOf(ROW) >= 0) {
                    problem(key, "Not used: rows are numbered from 1, pages and lines from 2, with no gap, and each row line comes first.");
                } else {
                    problem(key, "Not a line of the Dock layouts.");
                }
            }
        }

        private boolean inNamespace(@NonNull String key) {
            if (key.startsWith(BUTTON_PREFIX)) return true;
            for (DockLayoutKind kind : DockLayoutKind.values()) {
                String prefix = PREFIX + kind.id();
                if (key.equals(prefix) || key.startsWith(prefix + ".")) return true;
            }
            return false;
        }

        // -- problems from the limits ----------------------------------------------------------

        @NonNull
        private static String idOf(@NonNull DockLimits.Problem found, @NonNull DockLayouts layouts) {
            if (found.layout() == null) return BUTTON_PREFIX + found.name();
            String prefix = PREFIX + found.layout().id();
            if (found.row() < 0) return prefix;
            // Whatever is wrong in the top row is wrong on its own line: it has no number.
            List<DockRow> rows = layouts.of(found.layout()).rows();
            if (found.reason() == DockLimits.Reason.BAD_TOP_ROW
                || (found.row() < rows.size() && rows.get(found.row()).isTop())) {
                return prefix + TOP;
            }
            String row = prefix + ROW + (found.row() + FIRST_ROW_NUMBER);
            return found.page() > 0 ? row + PAGE + (found.page() + FIRST_PAGE_NUMBER) : row;
        }

        @NonNull
        private static String describe(@NonNull DockLimits.Problem found) {
            String where = found.item() >= 0 ? " (item " + (found.item() + 1) + ")" : "";
            return found.message() + where;
        }
    }

    private static boolean isDigits(@NonNull String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return true;
    }

    /** The words of a row line; a parenthesis is a word of its own. */
    @NonNull
    private static List<String> tokenize(@NonNull String text) {
        List<String> tokens = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == PILL_OPEN || c == PILL_CLOSE) {
                if (word.length() > 0) tokens.add(word.toString());
                word.setLength(0);
                if (c == PILL_CLOSE) {
                    // A height written straight after it belongs to it: )x2.
                    int end = i + 1;
                    if (end < text.length() && text.charAt(end) == HEIGHT_MARK) {
                        end++;
                        while (end < text.length() && Character.isDigit(text.charAt(end))) end++;
                    }
                    boolean tall = end > i + 2 && (end == text.length() || Character.isWhitespace(text.charAt(end))
                        || text.charAt(end) == PILL_OPEN);
                    tokens.add(tall ? text.substring(i, end) : String.valueOf(c));
                    if (tall) i = end - 1;
                } else if (c == PILL_OPEN) {
                    tokens.add(String.valueOf(c));
                }
            } else {
                word.append(c);
            }
        }
        if (word.length() > 0) tokens.add(word.toString());
        return tokens;
    }

    /** {@code text} cut at the commas outside quotes and trimmed; null when a quote is never closed. */
    @Nullable
    private static List<String> splitTopLevel(@NonNull String text) {
        List<String> parts = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted && c == '\\' && i + 1 < text.length()) {
                part.append(c).append(text.charAt(++i));
                continue;
            }
            if (c == '"') quoted = !quoted;
            if (c == ',' && !quoted) {
                parts.add(part.toString().trim());
                part.setLength(0);
            } else {
                part.append(c);
            }
        }
        if (quoted) return null;
        parts.add(part.toString().trim());
        return parts;
    }
}
