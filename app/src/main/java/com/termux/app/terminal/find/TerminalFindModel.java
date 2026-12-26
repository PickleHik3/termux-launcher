package com.termux.app.terminal.find;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Everything a find session decides, with no Android and no views in it.
 *
 * <p>The session has three modes and they are the whole state machine. {@link Mode#TYPING} builds
 * the query and re-searches on every keystroke, so matches light up as the query is typed.
 * {@link Mode#NAVIGATE} is vim's normal mode over the transcript: {@code n}/{@code N} walk matches,
 * motions move a copy-mode cursor. {@link Mode#SELECT} is the same with a selection anchored, so
 * every motion extends it until it is yanked or dropped.</p>
 *
 * <p>Rows are transcript rows in the emulator's coordinate system — negative above the screen,
 * {@code 0..rows-1} on it — as it was when they were read. Output moves them on, so a row
 * here goes to the view through {@link com.termux.view.TerminalFindOverlay#rowNow}.</p>
 */
public final class TerminalFindModel {

    /**
     * The most matches kept, the ones nearest the screen; a query matching everything is not a
     * search.
     */
    public static final int MAX_MATCHES = 500;

    /** The longest dropped end, and how far from where it should be a place is looked for. */
    private static final int FOLLOW_REACH = 1024;
    /** How many characters on each side tell a place from the others like it. */
    private static final int FOLLOW_CONTEXT = 256;

    public enum Mode { TYPING, NAVIGATE, SELECT }

    /** What the caller has to do after a key: nothing, redraw, or the session is over. */
    public enum Result { IGNORED, HANDLED, YANKED, CLOSED }

    /** Selection shapes, mirroring vim's v, V and Ctrl-V. */
    public enum Selection { NONE, CHAR, LINE, BLOCK }

    /** One row of the searched snapshot. */
    public static final class Line {
        public final int row;
        @NonNull public final String text;

        public Line(int row, @NonNull String text) {
            this.row = row;
            this.text = text;
        }
    }

    /** One match, on one row, columns inclusive. */
    public static final class Match {
        public final int row;
        public final int startColumn;
        public final int endColumn;

        Match(int row, int startColumn, int endColumn) {
            this.row = row;
            this.startColumn = startColumn;
            this.endColumn = endColumn;
        }
    }

    /** The terminal's rows, as the search reads them. */
    public interface Rows {
        /** Every row there is, oldest first. This is the slow one: a long history takes a while. */
        @NonNull List<Line> read();

        /** What changed since the last read, in that read's numbering; null when that is not known. */
        @Nullable default Newer newer() { return null; }

        /** The oldest row still in the history, in the last read's numbering. */
        default int oldest() { return Integer.MIN_VALUE; }
    }

    /** What a terminal printed since its rows were read. */
    public static final class Newer {
        /** The oldest row still in the history. */
        final int oldest;
        /** The rows that may have changed since, and those printed after them. */
        @NonNull final List<Line> lines;

        public Newer(int oldest, @NonNull List<Line> lines) {
            this.oldest = oldest;
            this.lines = lines;
        }
    }

    @NonNull private final List<Line> lines = new ArrayList<>();
    @NonNull private Rows source;
    /** Whether {@link #lines} hold what {@link #source} had; until something needs them they do not. */
    private boolean read;
    /** The last row searched: those printed after the search was typed wait for it to change. */
    private int newestSearched = Integer.MAX_VALUE;
    @NonNull private final StringBuilder query = new StringBuilder();
    @NonNull private final List<Match> matches = new ArrayList<>();
    /** The query {@link #matches} answers, in lower case; empty before the first. */
    @NonNull private String searched = "";
    @NonNull private Mode mode = Mode.TYPING;
    @NonNull private Selection selection = Selection.NONE;
    private int current = -1;
    private int cursorRow;
    private int cursorColumn;
    /** Whether a match or a motion has put the cursor somewhere. */
    private boolean cursorPlaced;
    private int anchorRow;
    private int anchorColumn;
    /** Set by a first {@code g}, cleared by whatever follows it. */
    private boolean pendingG;
    @Nullable private String yanked;

    /**
     * @param rows reads the rows to search. Asked once, by the first letter typed or by entering
     *             the copy mode: reading a long history takes long, and until then the terminal
     *             still changes size to make room for the keyboard.
     */
    public TerminalFindModel(@NonNull Rows rows) {
        source = rows;
    }

    /** The rows to search, read when they are first needed; the cursor starts on the last. */
    @NonNull
    private List<Line> lines() {
        if (!read) {
            read = true;
            lines.addAll(source.read());
            cursorRow = lastRow();
        }
        return lines;
    }

    /**
     * The terminal took another size, which moved its rows: {@code rows} reads where they lie now.
     * The query, the match it stands on, the cursor and the selection stay on the text they were on.
     */
    public void rowsMoved(@NonNull Rows rows) {
        source = rows;
        if (!read) return;
        List<Line> snapshot = rows.read();
        if (snapshot.isEmpty()) return;
        Match was = currentMatch();
        String before = text();
        int match = was == null ? 0 : offsetOf(was.row, was.startColumn);
        int cursor = offsetOf(cursorRow, cursorColumn);
        int anchor = offsetOf(anchorRow, anchorColumn);
        int end = newestSearched == Integer.MAX_VALUE ? before.length() - 1
            : offsetOf(newestSearched, Integer.MAX_VALUE);
        lines.clear();
        lines.addAll(snapshot);
        String after = text();
        int dropped = dropped(before, after);
        newestSearched = before.isEmpty() ? Integer.MAX_VALUE
            : placeAt(follow(before, end, after, dropped))[0];
        searched = "";
        search();
        int[] place = placeAt(follow(before, match, after, dropped));
        if (was != null) current = matchAt(place[0], place[1]);
        place = placeAt(follow(before, cursor, after, dropped));
        cursorRow = place[0];
        cursorColumn = place[1];
        place = placeAt(follow(before, anchor, after, dropped));
        anchorRow = place[0];
        anchorColumn = place[1];
    }

    /** All rows down to the last with anything on it as one run of text, however they wrap. */
    @NonNull
    private String text() {
        StringBuilder text = new StringBuilder();
        for (int i = 0, newest = newestText(); i <= newest; i++)
            text.append(lines.get(i).text.isEmpty() ? "\n" : lines.get(i).text);
        return text.toString();
    }

    /** A place as an offset in {@link #text}; each blank row below the text is one further. */
    private int offsetOf(int row, int column) {
        // A row that has left the history since counts as the oldest there is.
        int index = clamp(row - firstRow(), 0, lines.size() - 1);
        int newest = newestText();
        int offset = 0;
        for (int i = 0; i < index && i <= newest; i++) offset += extent(i);
        return index > newest ? offset + index - newest - 1
            : offset + Math.min(column, extent(index) - 1);
    }

    /** The row and column of an offset in {@link #text}. */
    @NonNull
    private int[] placeAt(int offset) {
        int newest = newestText();
        int last = lines.size() - 1;
        for (int i = 0; i <= newest; i++) {
            int extent = extent(i);
            if (offset < extent || i == last)
                return new int[] {lines.get(i).row, Math.min(offset, extent - 1)};
            offset -= extent;
        }
        return new int[] {lines.get(Math.min(newest + 1 + offset, last)).row, 0};
    }

    /**
     * How much of the end of {@code before} is gone in {@code after}: a prompt's right side is
     * dropped when the width changes. The last characters left stood just before it; -1 when they
     * are not found.
     */
    private static int dropped(@NonNull String before, @NonNull String after) {
        int tail = Math.min(FOLLOW_CONTEXT, after.length());
        for (int gone = 0; gone <= FOLLOW_REACH && gone + tail <= before.length(); gone++)
            if (before.regionMatches(before.length() - gone - tail, after, after.length() - tail, tail))
                return gone;
        return -1;
    }

    /**
     * Where the text at {@code offset} of {@code before} lies in {@code after}, which is a piece of
     * it, but for the blanks wide characters leave at one width only.
     */
    private static int follow(@NonNull String before, int offset, @NonNull String after, int dropped) {
        if (offset >= before.length()) return after.length() + offset - before.length();
        int last = Math.max(0, after.length() - 1);
        int fromEnd = after.length() - before.length() + offset;
        if (dropped < 0) {
            // Blanks differ near the end, so it is not known how much is gone: count from both ends.
            int byEnd = nearby(before, offset, after, fromEnd);
            int byStart = nearby(before, offset, after, offset);
            boolean start = alike(before, offset, after, byStart) > alike(before, offset, after, byEnd);
            int near = start ? byStart : byEnd;
            // A lot printed on a full history moves it out of reach of both: it is further up.
            int up = further(before, offset, after);
            boolean further = up >= 0
                && alike(before, offset, after, up) > alike(before, offset, after, near);
            return clamp(further ? up : near, 0, last);
        }
        int expected = fromEnd + dropped;
        // Its text fell off the top of a full history, or was dropped with the end.
        if (expected < 0) return 0;
        if (expected > last) return last;
        int newer = same(before, offset, after, expected, 1);
        int older = same(before, offset - 1, after, expected - 1, -1);
        if ((newer == FOLLOW_CONTEXT || expected + newer == after.length())
            && (older == FOLLOW_CONTEXT || older == expected)) return expected;
        return nearby(before, offset, after, expected);
    }

    /** The last place not below {@code offset} with the same text right around it; -1 for none. */
    private static int further(@NonNull String before, int offset, @NonNull String after) {
        int from = Math.max(0, offset - FOLLOW_CONTEXT / 2);
        int to = Math.min(before.length(), offset + FOLLOW_CONTEXT / 2);
        int at = after.lastIndexOf(before.substring(from, to), from);
        return at < 0 ? -1 : at + offset - from;
    }

    /** The place near {@code expected} with the most characters the same around it, the nearest such. */
    private static int nearby(@NonNull String before, int offset, @NonNull String after, int expected) {
        int found = expected;
        int most = 0;
        for (int away = 0; away <= FOLLOW_REACH; away++) {
            for (int there = expected - away; there <= expected + away; there += Math.max(1, 2 * away)) {
                int alike = alike(before, offset, after, there);
                if (alike <= most) continue;
                most = alike;
                found = there;
            }
        }
        return found;
    }

    /** How many characters around two places are the same; 0 when those at them differ. */
    private static int alike(@NonNull String a, int atA, @NonNull String b, int atB) {
        int newer = same(a, atA, b, atB, 1);
        return newer == 0 ? 0 : newer + same(a, atA - 1, b, atB - 1, -1);
    }

    /** How many characters in a row are the same from two places on, going by {@code step}. */
    private static int same(@NonNull String a, int atA, @NonNull String b, int atB, int step) {
        int same = 0;
        while (same < FOLLOW_CONTEXT && atA >= 0 && atA < a.length() && atB >= 0 && atB < b.length()
            && a.charAt(atA) == b.charAt(atB)) {
            same++;
            atA += step;
            atB += step;
        }
        return same;
    }

    private int extent(int index) { return Math.max(1, lines.get(index).text.length()); }

    /** The last row with anything on it, as an index; -1 when there is none. */
    private int newestText() {
        int index = lines.size() - 1;
        while (index >= 0 && lines.get(index).text.trim().isEmpty()) index--;
        return index;
    }

    /** The match at a place, else the last one before it, else the first; -1 without matches. */
    private int matchAt(int row, int column) {
        int at = matches.isEmpty() ? -1 : 0;
        for (int i = 0; i < matches.size(); i++) {
            Match match = matches.get(i);
            if (match.row < row || match.row == row && match.startColumn <= column) at = i;
        }
        return at;
    }

    @NonNull public String query() { return query.toString(); }
    @NonNull public Mode mode() { return mode; }
    @NonNull public Selection selection() { return selection; }
    @NonNull public List<Match> matches() { return Collections.unmodifiableList(matches); }
    public int currentIndex() { return current; }
    public int cursorRow() { return cursorRow; }
    public int cursorColumn() { return cursorColumn; }
    public int anchorRow() { return anchorRow; }
    public int anchorColumn() { return anchorColumn; }
    @Nullable public String yankedText() { return yanked; }

    /** The row the caller should scroll into view, or null when nothing needs revealing. */
    @Nullable
    public Integer focusRow() {
        if (mode != Mode.TYPING) return cursorRow;
        if (current < 0 || current >= matches.size()) return null;
        return matches.get(current).row;
    }

    /** "3/17", or "0/0" for a query with no hits, or empty while the query is. */
    @NonNull
    public String counter() {
        if (query.length() == 0) return "";
        return (matches.isEmpty() ? 0 : current + 1) + "/" + matches.size();
    }

    // ------------------------------------------------------------------------------ query editing

    public Result typeText(@NonNull String text) {
        if (mode != Mode.TYPING || text.isEmpty()) return Result.IGNORED;
        query.append(text);
        research();
        return Result.HANDLED;
    }

    /** The whole query at once (a cut, an undo); only while it is being typed. */
    public Result replaceQuery(@NonNull String text) {
        if (mode != Mode.TYPING) return Result.IGNORED;
        query.setLength(0);
        query.append(text);
        research();
        return Result.HANDLED;
    }

    public Result backspace() {
        if (mode != Mode.TYPING) return Result.IGNORED;
        if (query.length() == 0) return Result.CLOSED;
        query.deleteCharAt(query.length() - 1);
        research();
        return Result.HANDLED;
    }

    /** ⏎ leaves the query behind and drops the cursor on the current match. */
    public Result commitQuery() {
        if (mode != Mode.TYPING) return Result.IGNORED;
        mode = Mode.NAVIGATE;
        lines();
        Match match = currentMatch();
        if (match != null) {
            cursorRow = match.row;
            cursorColumn = match.startColumn;
            cursorPlaced = true;
        } else if (!cursorPlaced) {
            // It starts on the last row there is now; what was read for that is not searched yet.
            readNewer();
            searched = "";
            cursorRow = lastRow();
        }
        return Result.HANDLED;
    }

    /** Back to editing the query, keeping what was typed. */
    public Result editQuery() {
        mode = Mode.TYPING;
        selection = Selection.NONE;
        return Result.HANDLED;
    }

    /**
     * Escape unwinds one layer at a time — selection, then navigation, then the session — so a
     * mis-started block select costs one key rather than the whole search.
     */
    public Result escape() {
        if (mode == Mode.SELECT) {
            selection = Selection.NONE;
            mode = Mode.NAVIGATE;
            return Result.HANDLED;
        }
        return Result.CLOSED;
    }

    // -------------------------------------------------------------------------- match navigation

    /** Walks matches, wrapping at both ends the way vim's n/N does. */
    public Result step(int delta) {
        dropGone();
        if (matches.isEmpty()) return Result.HANDLED;
        int size = matches.size();
        current = ((current + delta) % size + size) % size;
        Match match = matches.get(current);
        if (mode != Mode.TYPING) {
            cursorRow = match.row;
            cursorColumn = match.startColumn;
            cursorPlaced = true;
        }
        return Result.HANDLED;
    }

    /** Matches whose rows have left a full history cannot be shown any more. */
    private void dropGone() {
        int oldest = source.oldest();
        int gone = 0;
        while (gone < matches.size() && matches.get(gone).row < oldest) gone++;
        if (gone == 0) return;
        matches.subList(0, gone).clear();
        current = matches.isEmpty() ? -1 : Math.max(0, current - gone);
    }

    // ---------------------------------------------------------------------------- vim key intake

    /**
     * One key in navigate or select mode. Characters only; the caller maps its own key events and
     * soft keys onto these so all three input channels agree on what a key means.
     *
     * @param ctrl whether Ctrl was held, which is the only modifier that changes a meaning here.
     */
    public Result command(char key, boolean ctrl) {
        if (mode == Mode.TYPING) return Result.IGNORED;
        if (ctrl) {
            if (key == 'v' || key == 'V') return startSelection(Selection.BLOCK);
            return Result.IGNORED;
        }
        boolean hadPendingG = pendingG;
        pendingG = false;
        if (hadPendingG && key == 'g') return moveTo(firstRow(), 0);
        switch (key) {
            case 'n': return step(1);
            case 'N': return step(-1);
            case 'h': return moveTo(cursorRow, cursorColumn - 1);
            case 'l': return moveTo(cursorRow, cursorColumn + 1);
            case 'j': return moveTo(cursorRow + 1, cursorColumn);
            case 'k': return moveTo(cursorRow - 1, cursorColumn);
            case '0': return moveTo(cursorRow, 0);
            case '$': return moveTo(cursorRow, lastColumn(cursorRow));
            case 'w': return moveTo(cursorRow, nextWord(cursorRow, cursorColumn));
            case 'b': return moveTo(cursorRow, previousWord(cursorRow, cursorColumn));
            case 'g': pendingG = true; return Result.HANDLED;
            case 'G': return moveTo(lastRow(), 0);
            case 'v': return startSelection(Selection.CHAR);
            case 'V': return startSelection(Selection.LINE);
            case 'y': return yank();
            case '/': return editQuery();
            default: return Result.IGNORED;
        }
    }

    private Result startSelection(@NonNull Selection shape) {
        if (selection == shape) {
            // The same key again drops the selection, exactly as it does in vim.
            selection = Selection.NONE;
            mode = Mode.NAVIGATE;
            return Result.HANDLED;
        }
        if (selection == Selection.NONE) {
            anchorRow = cursorRow;
            anchorColumn = cursorColumn;
        }
        selection = shape;
        mode = Mode.SELECT;
        return Result.HANDLED;
    }

    private Result moveTo(int row, int column) {
        cursorRow = clamp(row, firstRow(), lastRow());
        cursorPlaced = true;
        cursorColumn = Math.max(0, Math.min(column, Math.max(0, lastColumn(cursorRow))));
        return Result.HANDLED;
    }

    /**
     * Yanks the selection, or the current match's whole line when nothing is selected, and ends the
     * session — a yank with nowhere to put the text is not worth a mode.
     */
    public Result yank() {
        yanked = selectedText();
        return yanked == null ? Result.HANDLED : Result.YANKED;
    }

    @Nullable
    public String selectedText() {
        if (selection == Selection.NONE) {
            String line = textOf(cursorRow);
            return line == null ? null : trimTrailing(line);
        }
        int firstRow = Math.min(anchorRow, cursorRow);
        int lastRow = Math.max(anchorRow, cursorRow);
        StringBuilder out = new StringBuilder();
        for (int row = firstRow; row <= lastRow; row++) {
            String line = textOf(row);
            if (line == null) continue;
            if (out.length() > 0) out.append('\n');
            out.append(trimTrailing(sliceForRow(line, row, firstRow, lastRow)));
        }
        return out.toString();
    }

    @NonNull
    private String sliceForRow(@NonNull String line, int row, int firstRow, int lastRow) {
        switch (selection) {
            case LINE:
                return line;
            case BLOCK: {
                int from = Math.min(anchorColumn, cursorColumn);
                int to = Math.max(anchorColumn, cursorColumn);
                return substring(line, from, to);
            }
            default: {
                boolean forward = cursorRow > anchorRow
                    || (cursorRow == anchorRow && cursorColumn >= anchorColumn);
                int startColumn = forward ? anchorColumn : cursorColumn;
                int endColumn = forward ? cursorColumn : anchorColumn;
                int from = row == firstRow ? startColumn : 0;
                int to = row == lastRow ? endColumn : Math.max(0, line.length() - 1);
                return substring(line, from, to);
            }
        }
    }

    // --------------------------------------------------------------------------------- searching

    /** The query changed: looks for it in the rows as they are now, those printed since included. */
    private void research() {
        if (newestSearched != Integer.MAX_VALUE) {
            newestSearched = Integer.MAX_VALUE;
            searched = "";
        }
        Newer newer = query.length() > 0 ? readNewer() : null;
        if (newer == null || !narrows()) {
            search();
            return;
        }
        // What matched in the rows that are gone or read again is not known any more.
        List<Line> rows = matchedLines(newer.oldest, newer.lines.get(0).row);
        rows.addAll(newer.lines);
        search(rows);
    }

    /** Brings {@link #lines} up to what the terminal holds now; what changed, or null. */
    @Nullable
    private Newer readNewer() {
        Newer newer = read ? source.newer() : null;
        if (newer == null || newer.lines.isEmpty()) return null;
        int from = newer.lines.get(0).row;
        lines.removeIf(line -> line.row < newer.oldest || line.row >= from);
        lines.addAll(newer.lines);
        return newer;
    }

    private void search() {
        search(narrows() ? matchedLines(firstRow(), lastRow() + 1) : query.length() == 0 ? lines : lines());
    }

    /**
     * One more letter can only match in rows the query matched without it, when those are all known;
     * anything else is looked for in every row.
     */
    private boolean narrows() {
        return !searched.isEmpty() && needle().startsWith(searched) && matches.size() < MAX_MATCHES;
    }

    @NonNull
    private String needle() { return query.toString().toLowerCase(Locale.ROOT); }

    private void search(@NonNull List<Line> rows) {
        String needle = needle();
        searched = needle;
        matches.clear();
        current = -1;
        if (needle.isEmpty()) return;
        // From the newest row up, so a query that matches everywhere keeps the matches nearest the
        // screen.
        for (int i = rows.size() - 1; i >= 0 && matches.size() < MAX_MATCHES; i--) {
            if (rows.get(i).row > newestSearched) continue;
            String haystack = rows.get(i).text.toLowerCase(Locale.ROOT);
            int index = haystack.lastIndexOf(needle);
            while (index >= 0 && matches.size() < MAX_MATCHES) {
                matches.add(new Match(rows.get(i).row, index, index + needle.length() - 1));
                index = haystack.lastIndexOf(needle, index - 1);
            }
        }
        if (matches.isEmpty()) return;
        Collections.reverse(matches);
        // Start on the last match: the newest output is where the eye already is, and it is what
        // the old sheet's newest-first list put at the top.
        current = matches.size() - 1;
    }

    /** The rows from {@code from} up to {@code to} that hold a match, oldest first. */
    @NonNull
    private List<Line> matchedLines(int from, int to) {
        List<Line> rows = new ArrayList<>();
        for (Match match : matches)
            if (match.row >= from && match.row < to
                && (rows.isEmpty() || rows.get(rows.size() - 1).row != match.row))
                rows.add(lines.get(match.row - firstRow()));
        return rows;
    }

    @Nullable
    private Match currentMatch() {
        return current >= 0 && current < matches.size() ? matches.get(current) : null;
    }

    // ---------------------------------------------------------------------------------- geometry

    private int firstRow() { return lines.isEmpty() ? 0 : lines.get(0).row; }

    private int lastRow() { return lines.isEmpty() ? 0 : lines.get(lines.size() - 1).row; }

    @Nullable
    private String textOf(int row) {
        int index = row - firstRow();
        return index >= 0 && index < lines.size() ? lines.get(index).text : null;
    }

    private int lastColumn(int row) {
        String line = textOf(row);
        return line == null ? 0 : Math.max(0, line.length() - 1);
    }

    private int nextWord(int row, int column) {
        String line = textOf(row);
        if (line == null) return column;
        int i = column;
        while (i < line.length() && !Character.isWhitespace(line.charAt(i))) i++;
        while (i < line.length() && Character.isWhitespace(line.charAt(i))) i++;
        return Math.min(i, Math.max(0, line.length() - 1));
    }

    private int previousWord(int row, int column) {
        String line = textOf(row);
        if (line == null) return column;
        int i = Math.min(column, line.length()) - 1;
        while (i > 0 && Character.isWhitespace(line.charAt(i))) i--;
        while (i > 0 && !Character.isWhitespace(line.charAt(i - 1))) i--;
        return Math.max(0, i);
    }

    @NonNull
    private static String substring(@NonNull String line, int from, int to) {
        int start = Math.max(0, Math.min(from, line.length()));
        int end = Math.max(start, Math.min(to + 1, line.length()));
        return line.substring(start, end);
    }

    @NonNull
    private static String trimTrailing(@NonNull String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == ' ') end--;
        return value.substring(0, end);
    }

    private static int clamp(int value, int min, int max) {
        return value < min ? min : (value > max ? max : value);
    }
}
