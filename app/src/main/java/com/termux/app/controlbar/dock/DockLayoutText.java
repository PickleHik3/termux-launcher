package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The line form of the Dock layouts (spec "terl.conf"): one string per id, used for the file
 * ({@code ~/.config/terl/terl.conf}) and for the settings store alike. {@link #format} gives the
 * ordered lines, {@link #parse} reads them back, and {@code parse(format(x))} equals {@code x} for
 * every layout that passes {@link DockLimits#check(DockLayouts)}.
 *
 * <pre>
 * bar.terminal.cells      = 10
 * bar.terminal.row_height = 44
 * bar.terminal.keyboard   = steady
 * bar.terminal.row.1      = chip*2 (new mouse) . . . . (navigation search)
 * bar.terminal.row.1.show = always, every page
 * bar.terminal.row.2      = esc tab ctrl+c . left down up right . enter
 * bar.terminal.row.2.show = keyboard down
 * bar.terminal.row.2.page.2 = f1 f2 f3 f4 f5 f6 f7 f8 f9 f10
 * bar.home.row.1          = apps*6x2 search
 * bar.home.row.1.line.2   = . . . . . . menu
 * bar.linux_apps          = follow
 * bar.button.gs           = type "git status" enter, up: type "git stash" enter, label "gs"
 * </pre>
 *
 * <p>In a row line {@code .} is an empty cell, {@code *n} a width in cells ({@code *nxh} also a
 * height of h lines), parentheses a group around the cells they hold ({@code )xh} when it is h
 * lines tall, its lower lines written as they are), {@code divider} a divider before the next cell,
 * and tokens are separated by spaces. A row is a band of
 * lines (spec "Rows × columns and tall items"): its line is the first, {@code .line.2} on the
 * second, and so on for each page; a cell under a taller item from a line above is written
 * {@code .}. A row with no {@code .line.} lines is one line tall, as every row was before. A token is resolved in this order: a block name; a name defined by
 * {@code bar.button.<name>}; a modifier; an action id ({@code new}, {@code mouse} and {@code menu}
 * stand for {@code new_terminal}, {@code mouse_mode} and {@code window_menu}); {@code app:<package>};
 * {@code field}; else a key or a {@code +} combination. An action beyond the built-in tools is written
 * {@code action:<id>}, which reads the same with or without {@link Names}. Rows and pages are numbered without gaps from
 * 1 and 2; a line past a gap is a problem, not silently dropped. Lines outside the namespaces
 * {@code bar.home}, {@code bar.terminal}, {@code bar.linux_apps} and {@code bar.button} are ignored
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
    /** {@code steady}: the Dock does not change as a keyboard comes up ({@link DockLayout#steady}); written only then. */
    private static final String KEYBOARD = ".keyboard";
    private static final String STEADY = "steady";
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
    /** The word for a divider in a row line: it stands before the next cell and takes none. */
    private static final String DIVIDER = "divider";
    private static final char PILL_OPEN = '(';
    private static final char PILL_CLOSE = ')';
    private static final String APP_PREFIX = "app:";
    private static final String ACTION_PREFIX = "action:";
    private static final String FIELD = "field";
    private static final String SHOW_ALWAYS = "always";
    private static final String SHOW_KEYBOARD_DOWN = "keyboard down";
    private static final String SHOW_TYPING = "typing";
    private static final String SHOW_LEFT = "left";
    private static final String SHOW_RIGHT = "right";
    /** Home's top row, a line of its own: {@code bar.home.top = clock*2 battery}. */
    private static final String TOP = ".top";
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
            out.put(prefix + CELLS, String.valueOf(layout.cells()));
            out.put(prefix + ROW_HEIGHT, String.valueOf(layout.rowHeightDp()));
            if (layout.steady()) out.put(prefix + KEYBOARD, STEADY);
            int number = FIRST_ROW_NUMBER;
            for (int r = 0; r < layout.rows().size(); r++) {
                DockRow row = layout.rows().get(r);
                if (row.isTop()) {
                    // The top row is no row of the Dock: its own line, and none while it is empty.
                    if (!row.isEmpty() || row.hasTrim()) out.put(prefix + TOP, formatPage(row.pages().get(0), row.trim(0), 0, defined, names));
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
     * One line of a page, cell by cell: its items, an empty cell where none starts, a group that
     * starts on this line around the cells it covers (with its height when it is taller than a
     * line), and a divider before the cell it stands before.
     */
    @NonNull
    private static String formatPage(@NonNull List<DockItem> items, @NonNull DockTrim trim, int line,
                                     @NonNull Set<String> defined, @Nullable Names names) {
        StringBuilder sb = new StringBuilder();
        int last = 0;
        for (DockItem item : items) if (item.line() == line) last = Math.max(last, item.end());
        for (DockGroup group : trim.groups()) if (group.line() == line) last = Math.max(last, group.end());
        for (DockDivider divider : trim.dividers()) if (divider.line() == line) last = Math.max(last, divider.cell() + 1);
        DockGroup open = null;
        int cell = 0;
        while (cell < last) {
            if (trim.hasDivider(line, cell)) {
                separate(sb);
                sb.append(DIVIDER);
            }
            if (open == null) {
                for (DockGroup group : trim.groups()) if (group.line() == line && group.first() == cell) open = group;
                if (open != null) {
                    separate(sb);
                    sb.append(PILL_OPEN);
                }
            }
            DockItem item = null;
            for (DockItem each : items) if (each.line() == line && each.first() == cell) item = each;
            separate(sb);
            if (item == null) {
                sb.append(EMPTY_CELL);
                cell++;
            } else {
                sb.append(tokenOf(item, defined, names));
                if (item.height() > 1) {
                    sb.append(WIDTH_MARK).append(item.width()).append(HEIGHT_MARK).append(item.height());
                } else if (item.width() > 1) {
                    sb.append(WIDTH_MARK).append(item.width());
                }
                cell = Math.max(cell + 1, item.end());
            }
            if (open != null && cell >= open.end()) {
                sb.append(PILL_CLOSE);
                if (open.lines() > 1) sb.append(HEIGHT_MARK).append(open.lines());
                open = null;
            }
        }
        return sb.toString();
    }

    private static void separate(@NonNull StringBuilder sb) {
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != PILL_OPEN) sb.append(' ');
    }

    @NonNull
    private static String tokenOf(@NonNull DockItem item, @NonNull Set<String> defined, @Nullable Names names) {
        DockBlock block = item.block();
        if (block != null) return block.id();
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

    /** One reading of the lines: what has been used, what is defined, what went wrong. */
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
                linux = own == null ? null : DockLayouts.refresh(own, mDefined);
            } else {
                problem(linuxKey, "Missing: write \"follow\" to share Terminal's arrangement, or its own lines.");
            }
            reportUnused();
            if (!mProblems.isEmpty() || home == null || terminal == null || (!linked && linux == null && mFallback == null)) {
                return new Result(null, mProblems);
            }
            DockLayouts layouts = new DockLayouts(home, terminal, linked ? null : linux, mDefined);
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
                if (mFallback != null) return DockLayouts.refresh(mFallback.of(kind), mDefined);
                problem(prefix, "Missing: there are no lines for this layout.");
                return null;
            }
            int cells = readNumber(prefix + CELLS, DockLayout.DEFAULT_CELLS);
            int height = readNumber(prefix + ROW_HEIGHT, DockLayout.DEFAULT_ROW_HEIGHT_DP);
            List<DockRow> rows = new ArrayList<>();
            for (int n = FIRST_ROW_NUMBER; mLines.containsKey(prefix + ROW + n); n++) {
                DockRow row = readRow(prefix + ROW + n, cells);
                if (row != null) rows.add(row);
            }
            if (mLines.containsKey(prefix + TOP)) {
                int[] lines = {1};
                List<DockTrim> trims = new ArrayList<>();
                List<DockItem> top = readPage(prefix + TOP, cells, lines, trims);
                if (top != null) rows.add(new DockRow(Collections.singletonList(top), trims, DockRow.Show.TOP, false, 1));
            }
            String keyboard = mLines.get(prefix + KEYBOARD);
            if (keyboard != null) mUsed.add(prefix + KEYBOARD);
            boolean steady = keyboard != null && STEADY.equals(keyboard.trim().toLowerCase(java.util.Locale.ROOT));
            if (keyboard != null && !steady) problem(prefix + KEYBOARD, "Expected \"steady\" or no line.");
            return new DockLayout(cells, height, rows, steady);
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
        private DockRow readRow(@NonNull String key, int cells) {
            List<List<DockItem>> pages = new ArrayList<>();
            int[] lines = {1};
            List<DockTrim> trims = new ArrayList<>();
            List<DockItem> first = readPage(key, cells, lines, trims);
            boolean ok = first != null;
            pages.add(ok ? first : Collections.<DockItem>emptyList());
            for (int n = SECOND_PAGE_NUMBER; mLines.containsKey(key + PAGE + n); n++) {
                List<DockItem> page = readPage(key + PAGE + n, cells, lines, trims);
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
        private static List<DockItem> widenAz(@NonNull List<DockItem> page, int cells) {
            for (int i = 0; i < page.size(); i++) {
                DockItem item = page.get(i);
                if (item.block() != DockBlock.AZ || item.width() >= DockBlock.AZ.minCells()) continue;
                DockItem wide = item.withWidth(DockBlock.AZ.minCells());
                if (wide.end() > cells) wide = wide.withFirst(cells - wide.width());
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
        private List<DockItem> readPage(@NonNull String key, int cells, @NonNull int[] lines,
                                        @NonNull List<DockTrim> trims) {
            List<DockGroup> groups = new ArrayList<>();
            List<DockDivider> dividers = new ArrayList<>();
            List<DockItem> items = readItems(key, valueOf(key), cells, 0, groups, dividers);
            boolean ok = items != null;
            List<DockItem> page = new ArrayList<>(ok ? items : Collections.<DockItem>emptyList());
            int line = 1;
            for (int n = SECOND_LINE_NUMBER; mLines.containsKey(key + LINE + n); n++, line++) {
                List<DockItem> more = readItems(key + LINE + n, valueOf(key + LINE + n), cells, line, groups, dividers);
                ok &= more != null;
                if (more != null) page.addAll(more);
            }
            lines[0] = Math.max(lines[0], line);
            trims.add(DockTrim.of(groups, dividers));
            return ok ? widenAz(page, cells) : null;
        }

        /**
         * The items of one page line, or null with the problems noted; the groups its parentheses
         * make and its dividers go to {@code groups} and {@code dividers}.
         */
        @Nullable
        private List<DockItem> readItems(@NonNull String key, @NonNull String text, int cells, int line,
                                         @NonNull List<DockGroup> groups, @NonNull List<DockDivider> dividers) {
            List<DockItem> items = new ArrayList<>();
            boolean ok = true;
            int cell = 0;
            int open = -1;
            for (String token : tokenize(text)) {
                if (token.length() == 1 && token.charAt(0) == PILL_OPEN) {
                    if (open >= 0) {
                        problem(key, "A group cannot hold another group.");
                        ok = false;
                    } else {
                        open = cell;
                    }
                } else if (token.charAt(0) == PILL_CLOSE) {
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
                    } else if (cell == open) {
                        problem(key, "A group holds at least one cell.");
                        ok = false;
                    } else if (tall < 1) {
                        problem(key, "After a ) write x and how many rows tall the group is, such as )x2.");
                        ok = false;
                    } else {
                        groups.add(new DockGroup(line, open, tall, cell - open));
                    }
                    open = -1;
                } else if (EMPTY_CELL.equals(token)) {
                    if (cell >= cells) {
                        problem(key, "There are more cells than the " + cells + " across: remove the empty cells past the last.");
                        ok = false;
                    }
                    cell++;
                } else if (DIVIDER.equals(token.toLowerCase(Locale.ROOT)) && !mDefined.containsKey(DIVIDER)) {
                    // A button a user named "divider" before the word meant one keeps the word.
                    dividers.add(new DockDivider(line, cell));
                } else {
                    DockItem item = readItem(key, token, cell);
                    if (item == null) {
                        ok = false;
                    } else {
                        if (line > 0) item = item.withLine(line);
                        items.add(item);
                        cell = item.end();
                    }
                }
            }
            if (open >= 0) {
                problem(key, "A ( is never closed.");
                ok = false;
            }
            return ok ? items : null;
        }

        @Nullable
        private DockItem readItem(@NonNull String key, @NonNull String token, int cell) {
            int width = 1;
            int height = 1;
            String name = token;
            int star = token.lastIndexOf(WIDTH_MARK);
            if (star >= 0) {
                String digits = token.substring(star + 1);
                String tall = null;
                int by = digits.indexOf(HEIGHT_MARK);
                if (by >= 0) {
                    tall = digits.substring(by + 1);
                    digits = digits.substring(0, by);
                }
                name = token.substring(0, star);
                if (name.isEmpty() || name.indexOf(WIDTH_MARK) >= 0 || !isDigits(digits)
                    || (tall != null && !isDigits(tall))) {
                    problem(key, "\"" + token + "\": write a width as name*number, like chip*2, or a width and"
                        + " a height in rows as name*numberxnumber, like apps*4x2.");
                    return null;
                }
                width = parseCount(digits);
                height = tall == null ? 1 : parseCount(tall);
                if (width < 1 || height < 1) {
                    problem(key, "\"" + token + "\": a width is a number of cells and a height a number of rows, at least 1.");
                    return null;
                }
            }
            String lower = name.toLowerCase(Locale.ROOT);
            DockBlock block = DockBlock.ofId(lower);
            if (block != null) return DockItem.block(block, cell, width).withHeight(height);
            DockButton button = mDefined.get(lower);
            if (button == null) button = resolve(key, name, lower);
            return button == null ? null : DockItem.button(button, cell, width).withHeight(height);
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
            switch (found.reason()) {
                case CELLS_OUT_OF_RANGE: return prefix + CELLS;
                case ROW_HEIGHT_OUT_OF_RANGE: return prefix + ROW_HEIGHT;
                default: break;
            }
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
