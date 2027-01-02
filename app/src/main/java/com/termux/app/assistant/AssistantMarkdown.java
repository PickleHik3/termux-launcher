package com.termux.app.assistant;

import android.graphics.Typeface;
import android.os.Build;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;
import android.text.style.UnderlineSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The Assistant's small markdown reader (sheet 01.6): paragraphs, headings, bulleted, numbered and
 * ticked lists, quotes, tables, rules, fenced code blocks, pictures of files, and inline bold, italic, struck
 * out, code and links. Nothing is read from the web: a picture that lies there is a link. It reads text that is still arriving: an unclosed fence is a code block
 * holding what has come so far, a table's first row is a table before the line under it is there, and an
 * unclosed marker stays as the characters typed, so a half-written answer never throws and never flickers
 * into the wrong shape.
 */
public final class AssistantMarkdown {

    public enum Kind { PARAGRAPH, HEADING, LIST_ITEM, CODE, QUOTE, TABLE, RULE, PICTURES }

    /** A picture's file as the answer names it, and the words that go with it. */
    public static final class Picture {
        @NonNull public final String words;
        @NonNull public final String file;

        Picture(@NonNull String words, @NonNull String file) {
            this.words = words;
            this.file = file;
        }
    }

    /** One block of an answer. {@code text} is the raw inline text, the code for CODE, and the lines as written for TABLE and PICTURES. */
    public static final class Block {
        @NonNull public final Kind kind;
        @NonNull public final String text;
        /** The fence's language for CODE, or empty. */
        @NonNull public final String lang;
        /** The nesting of a list item, 0 the top; of a heading how many marks it has, 1 the largest. */
        public final int level;
        /** The bullet or number of a list item. */
        @NonNull public final String marker;

        /** Code whose fence has not closed: more of it may come. */
        public final boolean open;

        Block(@NonNull Kind kind, @NonNull String text, @NonNull String lang, int level, @NonNull String marker) {
            this(kind, text, lang, level, marker, false);
        }

        Block(@NonNull Kind kind, @NonNull String text, @NonNull String lang, int level, @NonNull String marker, boolean open) {
            this.open = open;
            this.kind = kind;
            this.text = text;
            this.lang = lang;
            this.level = level;
            this.marker = marker;
        }

        /** What it says, as it is quoted: with its marker, where it is one of a list. */
        @NonNull
        String said() {
            return marker.isEmpty() ? text : marker + " " + text;
        }

        /** The cells of a TABLE, the head's first, every row as long as the head. */
        @NonNull
        public List<List<String>> rows() {
            List<List<String>> rows = new ArrayList<>();
            String[] lines = text.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (i == 1 && underHead(lines[i], true)) continue;
                List<String> cells = cells(lines[i]);
                if (!rows.isEmpty()) {
                    int columns = rows.get(0).size();
                    while (cells.size() < columns) cells.add("");
                    if (cells.size() > columns) cells = new ArrayList<>(cells.subList(0, columns));
                }
                rows.add(cells);
            }
            return rows;
        }

        /** What stands side by side in PICTURES, in its order. */
        @NonNull
        public List<Picture> pictures() {
            List<Picture> all = new ArrayList<>();
            for (String line : text.split("\n")) readPictures(line, all);
            return all;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Block)) return false;
            Block b = (Block) o;
            return kind == b.kind && text.equals(b.text) && lang.equals(b.lang) && level == b.level
                && marker.equals(b.marker) && open == b.open;
        }

        @Override
        public int hashCode() {
            return text.hashCode() * 31 + kind.hashCode();
        }

        @Override
        public String toString() {
            return kind + (level > 0 ? "@" + level : "") + "[" + marker + text + "]";
        }
    }

    /** Files that words name. */
    interface Paths {
        /** The file {@code said} names, null for none that is there. */
        @Nullable java.io.File file(@NonNull String said);

        void open(@NonNull java.io.File file);
    }

    /** Opens the file it stands for, where a link opens a page. */
    static final class FileSpan extends android.text.style.ClickableSpan {
        private final java.io.File file;
        private final Paths paths;

        FileSpan(@NonNull java.io.File file, @NonNull Paths paths) {
            this.file = file;
            this.paths = paths;
        }

        @Override public void onClick(@NonNull android.view.View view) {
            paths.open(file);
        }

        /** Its colours are the style's. */
        @Override public void updateDrawState(@NonNull android.text.TextPaint paint) {
        }
    }

    /** What the inline spans are drawn with. */
    public static final class Style {
        public final int codeBackground;
        public final int codeInk;
        public final int link;
        @Nullable public final Typeface mono;
        /** The files the words may name; null where none opens. */
        @Nullable final Paths paths;

        public Style(int codeBackground, int codeInk, int link, @Nullable Typeface mono) {
            this(codeBackground, codeInk, link, mono, null);
        }

        Style(int codeBackground, int codeInk, int link, @Nullable Typeface mono, @Nullable Paths paths) {
            this.paths = paths;
            this.codeBackground = codeBackground;
            this.codeInk = codeInk;
            this.link = link;
            this.mono = mono;
        }
    }

    private AssistantMarkdown() {
    }

    // ------------------------------------------------------------------------------- blocks

    @NonNull
    public static List<Block> parse(@Nullable String source) {
        List<Block> blocks = new ArrayList<>();
        if (source == null || source.isEmpty()) return blocks;
        String[] lines = source.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder paragraph = new StringBuilder();
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            String trimmed = line.trim();
            if (isFence(line)) {
                flush(blocks, paragraph);
                String lang = trimmed.substring(3).trim();
                StringBuilder code = new StringBuilder();
                i++;
                boolean first = true;
                while (i < lines.length && !isFence(lines[i])) {
                    if (!first) code.append('\n');
                    code.append(lines[i]);
                    first = false;
                    i++;
                }
                // i is on the closing fence, or past the end for a fence still open.
                boolean open = i >= lines.length;
                i++;
                blocks.add(new Block(Kind.CODE, code.toString(), lang, 0, "", open));
                continue;
            }
            if (trimmed.isEmpty()) {
                flush(blocks, paragraph);
                i++;
                continue;
            }
            int hashes = 0;
            while (hashes < trimmed.length() && trimmed.charAt(hashes) == '#') hashes++;
            if (hashes >= 1 && hashes <= 6 && trimmed.length() > hashes && trimmed.charAt(hashes) == ' ') {
                flush(blocks, paragraph);
                blocks.add(new Block(Kind.HEADING, trimmed.substring(hashes + 1).trim(), "", hashes, ""));
                i++;
                continue;
            }
            if (isRule(trimmed)) {
                flush(blocks, paragraph);
                blocks.add(new Block(Kind.RULE, trimmed, "", 0, ""));
                i++;
                continue;
            }
            if (trimmed.charAt(0) == '>') {
                flush(blocks, paragraph);
                StringBuilder quote = new StringBuilder();
                for (; i < lines.length && lines[i].trim().startsWith(">"); i++) {
                    if (quote.length() > 0) quote.append('\n');
                    quote.append(quoted(lines[i]));
                }
                blocks.add(new Block(Kind.QUOTE, quote.toString().trim(), "", 0, ""));
                continue;
            }
            if (startsTable(lines, i)) {
                flush(blocks, paragraph);
                StringBuilder table = new StringBuilder(trimmed);
                for (i++; i < lines.length && lines[i].indexOf('|') >= 0; i++) table.append('\n').append(lines[i].trim());
                blocks.add(new Block(Kind.TABLE, table.toString(), "", 0, ""));
                continue;
            }
            int shows = picturesAlone(trimmed, i == lines.length - 1);
            if (shows >= 0) {
                flush(blocks, paragraph);
                if (shows > 0) addPictures(blocks, trimmed.substring(0, shows).trim());
                i++;
                continue;
            }
            int indent = 0;
            while (indent < line.length() && line.charAt(indent) == ' ') indent++;
            String rest = line.substring(indent);
            if (rest.length() >= 2 && (rest.charAt(0) == '-' || rest.charAt(0) == '*' || rest.charAt(0) == '+')
                && rest.charAt(1) == ' ') {
                flush(blocks, paragraph);
                String item = rest.substring(2).trim();
                boolean ticked = item.startsWith("[x] ") || item.startsWith("[X] ");
                boolean box = ticked || item.startsWith("[ ] ");
                blocks.add(new Block(Kind.LIST_ITEM, box ? item.substring(4).trim() : item, "", Math.min(3, indent / 2),
                    ticked ? "☑" : box ? "☐" : "•"));
                i++;
                continue;
            }
            int digits = 0;
            while (digits < rest.length() && Character.isDigit(rest.charAt(digits))) digits++;
            if (digits > 0 && digits <= 3 && rest.length() > digits + 1
                && (rest.charAt(digits) == '.' || rest.charAt(digits) == ')') && rest.charAt(digits + 1) == ' ') {
                flush(blocks, paragraph);
                blocks.add(new Block(Kind.LIST_ITEM, rest.substring(digits + 2).trim(), "", Math.min(3, indent / 2),
                    rest.substring(0, digits) + "."));
                i++;
                continue;
            }
            if (paragraph.length() > 0) paragraph.append('\n');
            paragraph.append(trimmed);
            i++;
        }
        flush(blocks, paragraph);
        return blocks;
    }

    /** How much of {@code line} is pictures, -1 where it has anything else; what the {@code last} line ends in may be a part of one. */
    private static int picturesAlone(@NonNull String line, boolean last) {
        if (!line.startsWith("![")) return -1;
        int read = readPictures(line, null);
        return read == line.length() || last && maybePicture(line.substring(read)) ? read : -1;
    }

    /** All that follow each other, with or without room between them, stand in one row. */
    private static void addPictures(@NonNull List<Block> blocks, @NonNull String line) {
        Block over = blocks.isEmpty() ? null : blocks.get(blocks.size() - 1);
        boolean more = over != null && over.kind == Kind.PICTURES;
        if (more) blocks.remove(blocks.size() - 1);
        blocks.add(new Block(Kind.PICTURES, more ? over.text + "\n" + line : line, "", 0, ""));
    }

    /** How much of {@code line}, from its start on, is pictures of files and nothing else; {@code into} gets them. */
    private static int readPictures(@NonNull String line, @Nullable List<Picture> into) {
        int read = 0;
        while (line.startsWith("![", read)) {
            int mid = line.indexOf("](", read + 2);
            boolean fenced = mid > 0 && line.startsWith("<", mid + 2);
            int end = mid < 0 ? -1 : line.indexOf(fenced ? ">)" : ")", mid + 2);
            if (end < 0) break;
            String file = line.substring(fenced ? mid + 3 : mid + 2, end).trim();
            // What stands after the file's name is a title.
            int title = fenced ? -1 : file.indexOf(" \"");
            if (title > 0) file = file.substring(0, title).trim();
            if (isWeb(file) || !AssistantAttachments.isPicture(file)) break;
            if (into != null) into.add(new Picture(line.substring(read + 2, mid).trim(), file));
            read = end + (fenced ? 2 : 1);
            while (read < line.length() && line.charAt(read) == ' ') read++;
        }
        return read;
    }

    /** Whether {@code said}, the last that has come, can still become a picture: nothing of it is shown until then. */
    private static boolean maybePicture(@NonNull String said) {
        if (!said.startsWith("![")) return false;
        int close = said.indexOf(']', 2);
        return close < 0 || close == said.length() - 1 || said.startsWith("](", close) && said.indexOf(')', close) < 0 && !isWeb(said.substring(close + 2));
    }

    private static boolean isWeb(@NonNull String where) {
        return where.startsWith("http://") || where.startsWith("https://");
    }

    private static boolean isFence(@NonNull String line) {
        String t = line.trim();
        return t.startsWith("```") && line.length() - t.length() <= 3;
    }

    /** Three or more of one mark, and nothing else. */
    private static boolean isRule(@NonNull String trimmed) {
        char mark = trimmed.charAt(0);
        if (mark != '-' && mark != '*' && mark != '_') return false;
        int marks = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            if (trimmed.charAt(i) == mark) marks++;
            else if (trimmed.charAt(i) != ' ') return false;
        }
        return marks >= 3;
    }

    /** A line of a quote without its marks; a note's kind ("[!NOTE]") and a heading are said in bold, and its items keep their dots. */
    @NonNull
    private static String quoted(@NonNull String line) {
        String said = line.trim();
        while (said.startsWith(">")) said = said.substring(1).trim();
        if (said.startsWith("[!") && said.endsWith("]") && said.length() > 4) {
            String kind = said.substring(2, said.length() - 1);
            return "**" + kind.substring(0, 1).toUpperCase(java.util.Locale.ROOT)
                + kind.substring(1).toLowerCase(java.util.Locale.ROOT) + "**";
        }
        int hashes = 0;
        while (hashes < said.length() && said.charAt(hashes) == '#') hashes++;
        if (hashes >= 1 && hashes <= 6 && said.length() > hashes + 1 && said.charAt(hashes) == ' ')
            return "**" + said.substring(hashes + 1).trim() + "**";
        return said.startsWith("- ") || said.startsWith("* ") ? "• " + said.substring(2).trim() : said;
    }

    /**
     * A head with the line of dashes under it; as the last that has come, a line that starts as a head does, with
     * as much of the dashes as there is.
     */
    private static boolean startsTable(@NonNull String[] lines, int at) {
        String head = lines[at].trim();
        if (head.indexOf('|') < 0) return false;
        boolean edged = head.startsWith("|") && head.length() > 1;
        if (at + 1 >= lines.length) return edged;
        boolean last = at + 2 >= lines.length;
        if (last && edged && lines[at + 1].trim().isEmpty()) return true;
        if (!underHead(lines[at + 1], last && edged)) return false;
        return last && edged || cells(lines[at + 1]).size() == cells(head).size();
    }

    /** The line of dashes under a table's head; {@code part}: also the first of it. */
    private static boolean underHead(@NonNull String line, boolean part) {
        String under = line.trim();
        boolean dash = false, bar = false;
        for (int i = 0; i < under.length(); i++) {
            char c = under.charAt(i);
            if (c == '-') dash = true;
            else if (c == '|') bar = true;
            else if (c != ':' && c != ' ') return false;
        }
        return bar && (dash || part);
    }

    /** The cells of a table's line; a bar in code or behind a backslash parts nothing. */
    @NonNull
    private static List<String> cells(@NonNull String line) {
        String row = line.trim();
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean code = false;
        for (int i = row.startsWith("|") ? 1 : 0; i < row.length(); i++) {
            char c = row.charAt(i);
            if (c == '\\' && i + 1 < row.length() && row.charAt(i + 1) == '|') {
                cell.append('|');
                i++;
            } else if (c == '|' && !code) {
                cells.add(cell.toString().trim());
                cell.setLength(0);
            } else {
                if (c == '`') code = !code && row.indexOf('`', i + 1) > 0;
                cell.append(c);
            }
        }
        if (cell.toString().trim().length() > 0 || cells.isEmpty()) cells.add(cell.toString().trim());
        return cells;
    }

    private static void flush(@NonNull List<Block> blocks, @NonNull StringBuilder paragraph) {
        if (paragraph.length() == 0) return;
        blocks.add(new Block(Kind.PARAGRAPH, paragraph.toString(), "", 0, ""));
        paragraph.setLength(0);
    }

    // ------------------------------------------------------------------------------- inline

    /** The raw inline text as styled text. Unclosed markers are left as typed. */
    @NonNull
    public static Spannable inline(@NonNull String raw, @NonNull Style style) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        render(out, raw, 0, raw.length(), style);
        return out;
    }

    private static void render(SpannableStringBuilder out, String s, int from, int to, Style style) {
        int i = from;
        while (i < to) {
            char c = s.charAt(i);
            if (c == '`') {
                int close = s.indexOf('`', i + 1);
                if (close > i + 1 && close < to) {
                    int start = out.length();
                    out.append(s, i + 1, close);
                    int end = out.length();
                    // The span that takes a Typeface came with Android 9.
                    if (style.mono != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                        out.setSpan(new TypefaceSpan(style.mono), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    else out.setSpan(new TypefaceSpan("monospace"), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new RelativeSizeSpan(0.875f), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(style.codeBackground), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    java.io.File file = style.paths == null ? null : style.paths.file(s.substring(i + 1, close));
                    if (file != null) link(out, start, new FileSpan(file, style.paths), style);
                    else out.setSpan(new ForegroundColorSpan(style.codeInk), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 1;
                    continue;
                }
            } else if (c == '~' && i + 1 < to && s.charAt(i + 1) == '~') {
                int close = s.indexOf("~~", i + 2);
                if (close > i + 2 && close < to && !Character.isWhitespace(s.charAt(i + 2))) {
                    int start = out.length();
                    render(out, s, i + 2, close, style);
                    out.setSpan(new StrikethroughSpan(), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 2;
                    continue;
                }
            } else if ((c == '*' || c == '_') && i + 1 < to && s.charAt(i + 1) == c) {
                int close = s.indexOf(String.valueOf(c) + c, i + 2);
                if (close > i + 2 && close < to && !Character.isWhitespace(s.charAt(i + 2))) {
                    int start = out.length();
                    render(out, s, i + 2, close, style);
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 2;
                    continue;
                }
            } else if ((c == '*' || c == '_') && i + 1 < to && !Character.isWhitespace(s.charAt(i + 1))
                && s.charAt(i + 1) != c && !(c == '_' && i > from && Character.isLetterOrDigit(s.charAt(i - 1)))) {
                int close = closingSingle(s, c, i + 1, to);
                if (close > i + 1) {
                    int start = out.length();
                    render(out, s, i + 1, close, style);
                    out.setSpan(new StyleSpan(Typeface.ITALIC), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 1;
                    continue;
                }
            } else if (c == '[' || c == '!' && i + 1 < to && s.charAt(i + 1) == '[') {
                // Among words a picture is a link to it.
                int open = c == '[' ? i : i + 1;
                int mid = s.indexOf("](", open + 1);
                int end = mid < 0 ? -1 : s.indexOf(')', mid + 2);
                if (mid > open + 1 && end > mid + 2 && end < to) {
                    String url = s.substring(mid + 2, end).trim();
                    boolean web = isWeb(url);
                    java.io.File file = web || style.paths == null ? null : style.paths.file(url);
                    if (web || file != null) {
                        int start = out.length();
                        // One link: a path among its words leads nowhere else.
                        render(out, s, open + 1, mid, style.paths == null ? style : new Style(style.codeBackground, style.codeInk, style.link, style.mono));
                        link(out, start, web ? new URLSpan(url) : new FileSpan(file, style.paths), style);
                        i = end + 1;
                        continue;
                    }
                }
            }
            out.append(c);
            i++;
        }
    }

    /** What was written from {@code start} on leads somewhere. */
    private static void link(@NonNull SpannableStringBuilder out, int start, @NonNull android.text.style.ClickableSpan to, @NonNull Style style) {
        out.setSpan(to, start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new ForegroundColorSpan(style.link), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new UnderlineSpan(), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** The index of the {@code marker} that closes an emphasis opened before {@code from}, or -1. */
    private static int closingSingle(String s, char marker, int from, int to) {
        for (int j = from; j < to; j++) {
            char c = s.charAt(j);
            if (c == '`') {
                int close = s.indexOf('`', j + 1);
                if (close > j && close < to) j = close;
                continue;
            }
            if (c != marker) continue;
            if (j + 1 < to && s.charAt(j + 1) == marker) {
                j++;
                continue;
            }
            if (Character.isWhitespace(s.charAt(j - 1))) continue;
            if (marker == '_' && j + 1 < to && Character.isLetterOrDigit(s.charAt(j + 1))) continue;
            return j;
        }
        return -1;
    }

    // ------------------------------------------------------------------------------- plain

    /** The text without its markdown marks, for a chat list's preview. One line. */
    @NonNull
    public static String plain(@Nullable String source) {
        StringBuilder out = new StringBuilder();
        for (Block block : parse(source)) {
            if (block.kind == Kind.RULE) continue;
            String text = block.text.replace('\n', ' ').trim();
            if (block.kind == Kind.TABLE) {
                StringBuilder cells = new StringBuilder();
                for (List<String> row : block.rows()) for (String cell : row) cells.append(cell).append(' ');
                text = cells.toString().trim();
            }
            if (block.kind == Kind.PICTURES) {
                StringBuilder words = new StringBuilder();
                for (Picture each : block.pictures()) words.append(each.words).append(' ');
                text = words.toString().trim();
            }
            if (block.kind == Kind.CODE) text = text.isEmpty() ? "" : text;
            else {
                text = text.replaceAll("!?\\[([^\\]]*)\\]\\([^)]*\\)", "$1")
                    .replace("**", "").replace("__", "").replace("`", "")
                    .replaceAll("(^|\\s)[*_]([^*_\\s][^*_]*)[*_](?=\\s|$|[.,;:!?])", "$1$2");
            }
            if (text.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(text);
        }
        return out.toString();
    }
}
