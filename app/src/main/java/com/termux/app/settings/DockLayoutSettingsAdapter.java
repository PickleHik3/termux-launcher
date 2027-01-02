package com.termux.app.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayoutText;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.FrequentShow;
import com.termux.shared.termux.settings.registry.SettingAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Dock layouts (ADR 0051) as registry ids, so the settings, {@code launcherctl config} and
 * {@code ~/.config/terl/terl.conf} read and write them by the same lines the model writes
 * ({@link DockLayoutText}):
 *
 * <pre>
 * bar.button.gs             = type "git status" enter, label "gs"
 * bar.terminal.row.2        = esc tab ctrl+c . left down up right . gs
 * bar.home.row.1            = apps*66.67%x2 search*16.67%
 * bar.terminal.row.2.show   = keyboard down
 * bar.terminal.row.2.page.2 = f1 f2 f3 f4 f5 f6 f7 f8 f9 f10
 * bar.linux_apps            = follow
 * </pre>
 *
 * <p>The ids are {@code bar.<home|terminal|linux_apps|assistant>.row.N},
 * {@code .row.N.show}, {@code .row.N.page.M} (N from 1, M from 2), {@code .top} for the top bar, a
 * {@code .line.L} (L from 2) after a row, a page or the top bar with more lines than one,
 * {@code bar.button.<name>} and
 * {@code bar.linux_apps}, whose value is {@code follow} (Terminal's arrangement) or {@code own}.
 *
 * <p><b>One draft per change.</b> Every change is made on a draft: the lines of all four layouts
 * and the buttons as they stand. A line is written into the draft as text, the draft is read back
 * through the model, and only a draft that reads is stored, in one {@link DockLayoutStore#update};
 * otherwise nothing is. A single {@code set} is a draft of one line. A settings file
 * ({@link #beginFile}) is one draft for all its Dock lines, in file order, judged and stored once
 * when the file is finished, so the order of the lines does not matter (a row may use a button
 * defined further down), and a file refused for any
 * line leaves the Dock and its stored lines exactly as they were. A line under
 * {@code bar.linux_apps.} while it follows gives it its own copy of Terminal's first.
 *
 * <p>{@code default} removes a line: a row with its show line and pages (a row only while no later
 * one stands), a page with the pages after it and a line with the lines after it (but not one the same file sets), a button (only
 * while no row uses it); a number goes back to its default, and on {@code bar.linux_apps} the whole
 * layout goes back to shipped. Removing a row or page the layout does not have changes nothing. A
 * value equal to the shipped layout is not kept as the user's own. Linking Linux apps drops its
 * own arrangement for good; {@code own} starts from a copy of Terminal's as it is then.
 *
 * <p>{@link #overrides} is true only for the lines of a layout the user has stored (and for buttons,
 * which only the user defines), so an export carries nothing for an untouched Dock. A stored layout
 * also lists the rows it lacks, up to the most a layout can show, and the page and the line after each row's
 * last, as {@link #removed}: an export writes them as {@code default}, so the file brings back an
 * empty or shorter layout on a Dock that has more rows or pages.
 *
 * <p>A file is kept as its lines, not as a copy of the layouts: when it is saved they are replayed,
 * in file order, on the layouts as the store holds them then, under its lock. An edit another
 * writer saved meanwhile survives unless the file states the same line, and every line the file
 * states lands, one equal to the value it started from included.
 */
public final class DockLayoutSettingsAdapter implements SettingAdapter {

    /** What an id names. */
    private enum Type { BUTTON, LINUX_APPS, KEYBOARD, REFLECTION, OUTLINE, FREQUENT, ROW, SHOW, PAGE, TOP, LINE }

    private static final String PREFIX = "bar.";
    private static final String BUTTON_PREFIX = "bar.button.";
    private static final String LINUX = PREFIX + DockLayoutKind.LINUX_APPS.id();
    private static final String TERMINAL = PREFIX + DockLayoutKind.TERMINAL.id();
    private static final String FOLLOW = "follow";
    private static final String FOLLOW_TERMINAL = "follow terminal";
    private static final String OWN = "own";
    /** A row's later lines, after the id of the row, the page or the top bar they belong to. */
    private static final String LINE = ".line.";
    /** The longest row or page number a line can name: 999. */
    private static final int MAX_NUMBER_DIGITS = 3;
    private static final int MOST_ROWS = DockLimits.MOST_ROWS;

    /** An id, read: the layout, what of it, and the row and page numbers. */
    private static final class Target {
        @NonNull final Type type;
        @Nullable final DockLayoutKind kind;
        @NonNull final String name;
        /** The Dock row's number; 0 for the top bar. */
        final int row;
        final int page;
        /** The line inside the row, from 2; 0 for the row's own id, its first line. */
        final int line;

        Target(@NonNull Type type, @Nullable DockLayoutKind kind, @NonNull String name, int row, int page) {
            this(type, kind, name, row, page, 0);
        }

        Target(@NonNull Type type, @Nullable DockLayoutKind kind, @NonNull String name, int row, int page, int line) {
            this.type = type;
            this.kind = kind;
            this.name = name;
            this.row = row;
            this.page = page;
            this.line = line;
        }
    }

    /**
     * The layouts as lines, being changed: every line of the four layouts and the buttons as
     * {@link DockLayoutText#format} gives them when the draft began, with the lines written since.
     */
    private static final class Draft {
        @NonNull final Map<String, String> start;
        @NonNull final Map<String, String> lines;
        /** The ids a line of this draft wrote a value to; a removed page does not take these with it. */
        @NonNull final Set<String> written = new HashSet<>();

        Draft(@NonNull Map<String, String> start) {
            this.start = start;
            this.lines = new LinkedHashMap<>(start);
        }

        boolean linked() {
            return lines.containsKey(LINUX);
        }
    }

    /**
     * A settings file's Dock lines, in file order, with how they read so far. The edits are what
     * is saved: they are replayed on the layouts as they are when the file is finished; the
     * preview only answers reads while the file is open.
     */
    private static final class FileDraft {
        @NonNull final List<Edit> edits = new ArrayList<>();
        @NonNull final Draft preview;

        FileDraft(@NonNull Draft preview) {
            this.preview = preview;
        }
    }

    /** What a draft reads as: the layouts, or why not. */
    private static final class Read {
        @Nullable final DockLayouts layouts;
        @Nullable final SettingsRegistry.Refusal refusal;

        Read(@Nullable DockLayouts layouts, @Nullable SettingsRegistry.Refusal refusal) {
            this.layouts = layouts;
            this.refusal = refusal;
        }
    }

    @NonNull private final DockLayoutStore mStore;
    /** The draft of the settings file this thread is in, if any ({@link #beginFile}). */
    @NonNull private final ThreadLocal<FileDraft> mFile = new ThreadLocal<>();

    public DockLayoutSettingsAdapter(@NonNull DockLayoutStore store) {
        mStore = store;
    }

    /** Whether {@code id} is one of the Dock layout ids. */
    public static boolean claims(@Nullable String id) {
        return id != null && parse(id) != null;
    }

    // ----------------------------------------------------------------------------------------
    // Ids
    // ----------------------------------------------------------------------------------------

    @Nullable
    private static Target parse(@NonNull String id) {
        if (!id.startsWith(PREFIX)) return null;
        if (id.startsWith(BUTTON_PREFIX)) {
            String name = id.substring(BUTTON_PREFIX.length());
            return DockButton.isValidName(name) ? new Target(Type.BUTTON, null, name, 0, 0) : null;
        }
        String rest = id.substring(PREFIX.length());
        int dot = rest.indexOf('.');
        DockLayoutKind kind = DockLayoutKind.ofId(dot < 0 ? rest : rest.substring(0, dot));
        if (kind == null) return null;
        if (dot < 0) return kind == DockLayoutKind.LINUX_APPS ? new Target(Type.LINUX_APPS, kind, "", 0, 0) : null;
        String tail = rest.substring(dot + 1);
        if (tail.equals("keyboard")) return new Target(Type.KEYBOARD, kind, "", 0, 0);
        if (tail.equals("reflection")) return new Target(Type.REFLECTION, kind, "", 0, 0);
        if (tail.equals("outline")) return new Target(Type.OUTLINE, kind, "", 0, 0);
        if (tail.equals("frequent")) return new Target(Type.FREQUENT, kind, "", 0, 0);
        int under = tail.lastIndexOf(LINE);
        if (under > 0) {
            Target of = parse(id.substring(0, id.length() - tail.length() + under));
            int line = number(tail.substring(under + LINE.length()), 2);
            boolean holdsLines = of != null && (of.type == Type.TOP || of.type == Type.ROW || of.type == Type.PAGE);
            return line < 0 || !holdsLines ? null : new Target(Type.LINE, kind, "", of.row, of.page, line);
        }
        if (tail.equals("top")) return new Target(Type.TOP, kind, "", 0, 0);
        if (!tail.startsWith("row.")) return null;
        String[] parts = tail.substring("row.".length()).split("\\.", -1);
        int row = number(parts[0], 1);
        if (row < 0) return null;
        if (parts.length == 1) return new Target(Type.ROW, kind, "", row, 0);
        if (parts.length == 2 && parts[1].equals("show")) return new Target(Type.SHOW, kind, "", row, 0);
        if (parts.length == 3 && parts[1].equals("page")) {
            int page = number(parts[2], 2);
            return page < 0 ? null : new Target(Type.PAGE, kind, "", row, page);
        }
        return null;
    }

    /** {@code digits} as a number of at least {@code min} written plainly, else -1. */
    private static int number(@NonNull String digits, int min) {
        if (digits.isEmpty() || digits.length() > MAX_NUMBER_DIGITS) return -1;
        for (int i = 0; i < digits.length(); i++) {
            if (digits.charAt(i) < '0' || digits.charAt(i) > '9') return -1;
        }
        int value = Integer.parseInt(digits);
        return value >= min && String.valueOf(value).equals(digits) ? value : -1;
    }

    @Nullable
    @Override
    public SettingDeclaration declaration(@NonNull String id) {
        Target target = parse(id);
        return target == null ? null : describe(SettingDeclaration.text(id, "", SettingRefresh.LISTENER), target);
    }

    @NonNull
    private static SettingDeclaration describe(@NonNull SettingDeclaration declaration, @NonNull Target target) {
        String layout = target.kind == null ? "" : titleOf(target.kind);
        switch (target.type) {
            case BUTTON:
                return declaration.described("Dock button " + target.name,
                    "A button you named, which Dock rows can use: what a tap does, and optionally a second key, a label.")
                    .shownAs("type \"text\" enter, up: key esc, label \"gs\"", "not set");
            case LINUX_APPS:
                return declaration.described("Linux apps Dock",
                    "Whether Linux apps share Terminal's Dock arrangement or have their own.")
                    .shownAs("follow or own", "follow");
            case KEYBOARD:
                return declaration.described(layout + " Dock with the keyboard up",
                    "Whether the " + layout + " Dock stays as it is while a keyboard is up.")
                    .shownAs("steady", "follows the keyboard");
            case REFLECTION:
                return declaration.described(layout + " Dock reflection",
                    "Whether the pinned apps in the " + layout + " Dock show a reflection under each icon.")
                    .shownAs("on or off", "on");
            case OUTLINE:
                return declaration.described(layout + " Dock outline",
                    "Whether the pinned apps in the " + layout + " Dock stand on a bordered plane, or bare.")
                    .shownAs("on or off", "on");
            case FREQUENT:
                return declaration.described(layout + " Dock frequent apps",
                    "Which apps Frequent apps shows in the " + layout + " Dock.")
                    .shownAs("all or linux", FrequentShow.usual(target.kind).id());
            case ROW:
                return declaration.described(layout + " Dock row " + target.row,
                    "The buttons and blocks on row " + target.row + " of the " + layout + " Dock, left to right.")
                    .shownAs("keys, buttons and blocks; . is an empty cell", "not set");
            case TOP:
                return declaration.described(layout + " top bar",
                    "The items in the " + layout + " Dock's top bar, left to right.")
                    .shownAs("keys, buttons and blocks; . is an empty cell", "not set");
            case LINE:
                String of = target.row == 0 ? layout + " top bar" : layout + " Dock row " + target.row
                    + (target.page == 0 ? "" : " page " + target.page);
                return declaration.described(of + " line " + target.line,
                    "The buttons and blocks on line " + target.line + ", left to right.")
                    .shownAs("keys, buttons and blocks; . is an empty cell", "not set");
            case SHOW:
                return declaration.described(layout + " Dock row " + target.row + " shown",
                    "When row " + target.row + " of the " + layout + " Dock shows.")
                    .shownAs("always, keyboard down or typing, then optionally , every page", "always");
            default:
                return declaration.described(layout + " Dock row " + target.row + " page " + target.page,
                    "The buttons on page " + target.page + " of row " + target.row + " of the " + layout
                        + " Dock.").shownAs("keys, buttons and blocks; . is an empty cell", "not set");
        }
    }

    @NonNull
    private static String titleOf(@NonNull DockLayoutKind kind) {
        switch (kind) {
            case HOME: return "Home";
            case TERMINAL: return "Terminal";
            case ASSISTANT: return "Assistant";
            default: return "Linux apps";
        }
    }

    /**
     * The lines that exist now: the buttons, then each layout's lines, then for a stored layout
     * the rows it lacks ({@link #removed}).
     */
    @NonNull
    @Override
    public List<SettingDeclaration> declarations() {
        DockLayouts layouts = mStore.current();
        Map<String, String> lines = linesOf(layouts);
        List<SettingDeclaration> all = new ArrayList<>();
        for (String name : layouts.buttons().keySet()) add(all, BUTTON_PREFIX + name);
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            String prefix = PREFIX + kind.id();
            boolean stored = mStore.isStored(kind);
            if (kind == DockLayoutKind.LINUX_APPS) {
                // Listed once the user has chosen: an untouched Dock exports nothing.
                if (!stored) continue;
                add(all, prefix);
                if (layouts.isLinked()) continue;
            }
            for (String id : lines.keySet()) if (id.startsWith(prefix + ".")) add(all, id);
            if (!stored) continue;
            List<DockRow> rows = dockRows(layouts.of(kind));
            // The page after each row's last: taking it away takes every later page of the reader's.
            for (int row = 1; row <= rows.size(); row++) {
                String id = prefix + ".row." + row;
                int pages = rows.get(row - 1).pages().size();
                int next = rows.get(row - 1).lines() + 1;
                for (int page = 1; page <= pages; page++) add(all, (page == 1 ? id : id + ".page." + page) + LINE + next);
                add(all, id + ".page." + (pages + 1));
            }
            for (int row = rows.size() + 1; row <= MOST_ROWS; row++) {
                add(all, prefix + ".row." + row);
            }
            // An empty top row is listed too, so an export takes another Dock's away.
            boolean topHolds = lines.containsKey(prefix + ".top");
            add(all, topHolds ? prefix + ".top" + LINE + (topLines(layouts.of(kind)) + 1) : prefix + ".top");
        }
        return all;
    }

    /** How many lines the top bar has; at least 1. */
    private static int topLines(@NonNull DockLayout layout) {
        for (DockRow row : layout.rows()) if (row.isTop()) return Math.max(1, row.lines());
        return 1;
    }

    /** The rows that are numbered: every row but the top row, which has lines of its own. */
    @NonNull
    private static List<DockRow> dockRows(@NonNull DockLayout layout) {
        List<DockRow> rows = new ArrayList<>(layout.rows().size());
        for (DockRow row : layout.rows()) if (!row.isTop()) rows.add(row);
        return rows;
    }

    private static void add(@NonNull List<SettingDeclaration> into, @NonNull String id) {
        Target target = parse(id);
        if (target != null) into.add(describe(SettingDeclaration.text(id, "", SettingRefresh.LISTENER), target));
    }

    /**
     * A row a stored layout does not have, or a page or a line past a row's last, listed so an export can
     * take it away from another Dock.
     */
    @Override
    public boolean removed(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null || target.kind == null) return false;
        boolean counted = target.type == Type.ROW || target.type == Type.PAGE || target.type == Type.LINE
            || target.type == Type.TOP;
        if (!counted || target.row > MOST_ROWS || !mStore.isStored(target.kind)) return false;
        DockLayouts layouts = mStore.current();
        if (target.kind == DockLayoutKind.LINUX_APPS && layouts.isLinked()) return false;
        if (target.type == Type.TOP) {
            return com.termux.app.controlbar.dock.StatusItems.top(layouts.of(target.kind)).isEmpty();
        }
        if (target.type == Type.LINE && target.row == 0) return target.line > topLines(layouts.of(target.kind));
        List<DockRow> rows = dockRows(layouts.of(target.kind));
        if (target.type == Type.LINE) {
            return target.row <= rows.size() && target.line > rows.get(target.row - 1).lines();
        }
        if (target.type == Type.ROW) return target.row > rows.size();
        return target.row <= rows.size() && target.page > rows.get(target.row - 1).pages().size();
    }

    // ----------------------------------------------------------------------------------------
    // Reading
    // ----------------------------------------------------------------------------------------

    /** {@code layouts} as lines, a key that shares a word with an action or a button as {@code key:<name>}. */
    @NonNull
    private static Map<String, String> linesOf(@NonNull DockLayouts layouts) {
        return DockLayoutText.format(layouts, DockNames.INSTANCE);
    }

    /** The value as it stands: in this thread's file draft while a file is being read or saved. */
    @NonNull
    @Override
    public String get(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null) return "";
        FileDraft file = mFile.get();
        if (file != null) return valueIn(file.preview.lines, target, declaration.id);
        return valueIn(linesOf(mStore.current()), target, declaration.id);
    }

    @NonNull
    private static String valueIn(@NonNull Map<String, String> lines, @NonNull Target target, @NonNull String id) {
        if (target.type == Type.LINUX_APPS) return lines.containsKey(LINUX) ? FOLLOW : OWN;
        String line = lines.get(id);
        return line == null ? "" : line;
    }

    @Override
    public boolean overrides(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null) return false;
        if (target.type == Type.BUTTON) return mStore.isButtonStored(target.name);
        if (target.type == Type.LINUX_APPS) return !mStore.current().isLinked();
        return target.kind != null && mStore.isStored(target.kind);
    }

    @Override
    public boolean canFollow(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        return target != null && target.type == Type.LINUX_APPS;
    }

    // ----------------------------------------------------------------------------------------
    // A settings file: one draft, stored once
    // ----------------------------------------------------------------------------------------

    @Override
    public void beginFile() {
        synchronized (mStore) {
            mFile.set(new FileDraft(draftNow()));
        }
    }

    /**
     * Replays the file's lines on the layouts as they are now and judges the result; with
     * {@code save}, inside the store's update, so a change another writer saved meanwhile is the
     * ground the lines land on and every line the file states lands.
     */
    @Nullable
    @Override
    public SettingsRegistry.Refusal finishFile(boolean save) {
        FileDraft file = mFile.get();
        if (file == null || file.edits.isEmpty()) return null;
        if (save) return commit(file.edits, null);
        synchronized (mStore) {
            mStore.refresh();
            Draft draft = new Draft(linesOf(mStore.current()));
            SettingsRegistry.Refusal refusal = replay(file.edits, draft);
            if (refusal != null || draft.lines.equals(draft.start)) return refusal;
            return judge(draft.lines, draft.start, null).refusal;
        }
    }

    @Override
    public void endFile() {
        mFile.remove();
    }

    /** What the layouts would be with {@code lines}, by id, in place of their own; nothing is stored. */
    @NonNull
    public DockLayouts with(@NonNull Map<String, String> lines) throws DockLayoutStore.Refused {
        synchronized (mStore) {
            Draft draft = draftNow();
            SettingsRegistry.Refusal refusal = null;
            for (Map.Entry<String, String> line : lines.entrySet()) {
                Target target = parse(line.getKey());
                if (target == null) refusal = SettingsRegistry.unknown(line.getKey());
                else refusal = line.getValue().equals(SettingsRegistry.DEFAULT) ? remove(draft, target, line.getKey())
                    : put(draft, target, line.getKey(), line.getValue());
                if (refusal != null) throw new DockLayoutStore.Refused(refusal.reason);
            }
            Read read = judge(draft.lines, draft.start, null);
            if (read.layouts == null) throw new DockLayoutStore.Refused(read.refusal.reason);
            return read.layouts;
        }
    }

    // ----------------------------------------------------------------------------------------
    // Saving
    // ----------------------------------------------------------------------------------------

    /** What one line of the draft does to it; a line the draft cannot take at all is refused. */
    private interface Edit {
        @Nullable
        SettingsRegistry.Refusal apply(@NonNull Draft draft);
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal check(@NonNull SettingDeclaration declaration, @NonNull String value) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        return checkEdit(declaration.id, draft -> put(draft, target, declaration.id, value));
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome set(@NonNull SettingDeclaration declaration, @NonNull String value) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        return save(declaration, target, draft -> put(draft, target, declaration.id, value));
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal checkFollow(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        return checkEdit(declaration.id, draft -> put(draft, target, declaration.id, FOLLOW));
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome follow(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        return save(declaration, target, draft -> put(draft, target, declaration.id, FOLLOW));
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal checkReset(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        return checkEdit(declaration.id, draft -> remove(draft, target, declaration.id));
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome reset(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        return save(declaration, target, draft -> remove(draft, target, declaration.id));
    }

    /**
     * {@code edit} on this thread's file draft (judged when the file is finished), or on a draft of
     * its own, judged now and dropped.
     */
    @Nullable
    private SettingsRegistry.Refusal checkEdit(@NonNull String id, @NonNull Edit edit) {
        FileDraft file = mFile.get();
        if (file != null) return record(file, edit);
        synchronized (mStore) {
            Draft draft = draftNow();
            SettingsRegistry.Refusal refusal = edit.apply(draft);
            if (refusal != null || draft.lines.equals(draft.start)) return refusal;
            return judge(draft.lines, draft.start, id).refusal;
        }
    }

    /**
     * {@code edit} on this thread's file draft (stored when the file is finished), or on a draft
     * of its own, stored now: the old and new value as they read, or why nothing was stored.
     */
    @NonNull
    private SettingsRegistry.Outcome save(@NonNull SettingDeclaration declaration, @NonNull Target target,
                                          @NonNull Edit edit) {
        FileDraft file = mFile.get();
        if (file != null) {
            String old = valueIn(file.preview.lines, target, declaration.id);
            SettingsRegistry.Refusal refusal = record(file, edit);
            if (refusal != null) return refusal;
            return new SettingsRegistry.Change(declaration, old, valueIn(file.preview.lines, target, declaration.id));
        }
        synchronized (mStore) {
            mStore.refresh();
            String old = valueIn(linesOf(mStore.current()), target, declaration.id);
            List<Edit> one = new ArrayList<>(1);
            one.add(edit);
            SettingsRegistry.Refusal refusal = commit(one, declaration.id);
            if (refusal != null) return refusal;
            return new SettingsRegistry.Change(declaration, old, get(declaration));
        }
    }

    /** Adds one line to the file: on its preview now, and to the lines replayed when it is saved. */
    @Nullable
    private static SettingsRegistry.Refusal record(@NonNull FileDraft file, @NonNull Edit edit) {
        SettingsRegistry.Refusal refusal = edit.apply(file.preview);
        if (refusal == null) file.edits.add(edit);
        return refusal;
    }

    /** {@code edits} on {@code draft} in order; the first refusal, or null. */
    @Nullable
    private static SettingsRegistry.Refusal replay(@NonNull List<Edit> edits, @NonNull Draft draft) {
        for (Edit edit : edits) {
            SettingsRegistry.Refusal refusal = edit.apply(draft);
            if (refusal != null) return refusal;
        }
        return null;
    }

    /** A draft of the layouts as they stand. */
    @NonNull
    private Draft draftNow() {
        // Shipped layouts follow their settings; a store whose source does not watch them catches up here.
        mStore.refresh();
        return new Draft(new LinkedHashMap<>(linesOf(mStore.current())));
    }

    /**
     * Replays {@code edits} on the layouts as the store holds them, under its lock, judges the
     * result and stores it in one update; null when stored (or nothing changed), else why not, with
     * nothing stored. {@code id} is the one line being set, whose problem is named first, or null
     * for a file.
     */
    @Nullable
    private SettingsRegistry.Refusal commit(@NonNull List<Edit> edits, @Nullable String id) {
        final SettingsRegistry.Refusal[] judged = {null};
        String refused = mStore.update(current -> {
            Draft draft = new Draft(linesOf(current));
            SettingsRegistry.Refusal refusal = replay(edits, draft);
            if (refusal == null && draft.lines.equals(draft.start)) return current;
            Read read = refusal == null ? judge(draft.lines, draft.start, id) : null;
            if (read != null && read.layouts != null) return read.layouts;
            judged[0] = refusal != null ? refusal : read.refusal;
            throw new DockLayoutStore.Refused(judged[0].reason);
        });
        if (judged[0] != null) return judged[0];
        if (refused != null) return new SettingsRegistry.Refusal(id == null ? refused : id + ": " + refused, null);
        return null;
    }

    /** The lines of {@code group}: the id itself and every id under it. */
    @NonNull
    private static Map<String, String> group(@NonNull Map<String, String> lines, @NonNull String group) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : lines.entrySet()) {
            String id = entry.getKey();
            if (id.equals(group) || id.startsWith(group + ".")) out.put(id, entry.getValue());
        }
        return out;
    }

    // ----------------------------------------------------------------------------------------
    // Lines on a draft
    // ----------------------------------------------------------------------------------------

    /** Writes one line into {@code draft}. */
    @Nullable
    private SettingsRegistry.Refusal put(@NonNull Draft draft, @NonNull Target target, @NonNull String id,
                                         @NonNull String value) {
        if (target.type == Type.LINUX_APPS) {
            String word = value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (word.equals(FOLLOW) || word.equals(FOLLOW_TERMINAL)) {
                follow(draft);
                return null;
            }
            if (word.equals(OWN)) {
                if (draft.linked()) unlink(draft);
                return null;
            }
            return new SettingsRegistry.Refusal(id + " is follow (Terminal's arrangement) or own (its own)", null);
        }
        // A line of Linux apps while it follows gives it its own copy of Terminal's first.
        if (target.kind == DockLayoutKind.LINUX_APPS && draft.linked()) unlink(draft);
        draft.lines.put(id, value.trim());
        draft.written.add(id);
        return null;
    }

    /** Takes one line out of {@code draft}, or puts its number back to the default. */
    @Nullable
    private SettingsRegistry.Refusal remove(@NonNull Draft draft, @NonNull Target target, @NonNull String id) {
        if (target.type == Type.LINUX_APPS) {
            // Back to shipped: its lines as the shipped layouts have them.
            Map<String, String> shipped = group(linesOf(mStore.shipped()), LINUX);
            draft.lines.keySet().removeAll(group(draft.lines, LINUX).keySet());
            draft.lines.putAll(shipped);
            return null;
        }
        // Nothing of its own to remove while Linux apps follows Terminal.
        if (target.kind == DockLayoutKind.LINUX_APPS && draft.linked()) return null;
        draft.written.remove(id);
        switch (target.type) {
            case ROW:
                draft.lines.remove(id);
                draft.lines.remove(id + ".show");
                for (Iterator<String> it = draft.lines.keySet().iterator(); it.hasNext(); ) {
                    String each = it.next();
                    if (each.startsWith(id + ".page.") || each.startsWith(id + LINE)) it.remove();
                }
                break;
            case PAGE:
                removeFrom(draft, id, target.page);
                break;
            case LINE:
                removeFrom(draft, id, target.line);
                break;
            case TOP:
                draft.lines.remove(id);
                removeFrom(draft, id + LINE + 2, 2);
                break;
            default:
                draft.lines.remove(id);
        }
        return null;
    }

    /**
     * Takes the page or line {@code id}, its family's number {@code number}, out of {@code draft} with the
     * ones after it, but not with one this draft wrote.
     */
    private static void removeFrom(@NonNull Draft draft, @NonNull String id, int number) {
        String family = id.substring(0, id.lastIndexOf('.') + 1);
        for (Iterator<String> it = draft.lines.keySet().iterator(); it.hasNext(); ) {
            String each = it.next();
            if (!each.startsWith(family) || draft.written.contains(each)) continue;
            // A page's own lines go with it: "2.line.3" counts as page 2.
            String rest = each.substring(family.length());
            int dot = rest.indexOf('.');
            if (number(dot < 0 ? rest : rest.substring(0, dot), 2) >= number) it.remove();
        }
    }

    /** Linux apps follows Terminal; its own arrangement is dropped for good. */
    private static void follow(@NonNull Draft draft) {
        if (draft.linked()) return;
        draft.lines.keySet().removeAll(group(draft.lines, LINUX).keySet());
        draft.lines.put(LINUX, FOLLOW);
    }

    /** Linux apps gets lines of its own: a copy of Terminal's as the draft has them now. */
    private static void unlink(@NonNull Draft draft) {
        draft.lines.remove(LINUX);
        for (Map.Entry<String, String> entry : group(draft.lines, TERMINAL).entrySet()) {
            String id = entry.getKey();
            if (id.equals(TERMINAL)) continue;
            draft.lines.put(LINUX + id.substring(TERMINAL.length()), entry.getValue());
        }
    }

    // ----------------------------------------------------------------------------------------
    // Judging a draft
    // ----------------------------------------------------------------------------------------

    /**
     * What {@code lines} read as, strictly (every name must be a key, a button or an action).
     * {@code start} tells a row taken away from one never there, for a plainer refusal; the
     * problem of {@code id}, when given, is named first.
     */
    @NonNull
    private static Read judge(@NonNull Map<String, String> lines, @NonNull Map<String, String> start,
                              @Nullable String id) {
        SettingsRegistry.Refusal stranded = stranded(lines, start);
        if (stranded != null) return new Read(null, stranded);
        DockLayoutText.Result result = DockLayoutText.parse(lines, null, DockNames.INSTANCE);
        DockLayouts layouts = result.layouts();
        if (result.ok() && layouts != null) return new Read(layouts, null);
        List<DockLayoutText.Problem> problems = result.problems();
        if (problems.isEmpty()) {
            return new Read(null, new SettingsRegistry.Refusal("The Dock layouts do not read.", null));
        }
        DockLayoutText.Problem first = problems.get(0);
        for (DockLayoutText.Problem problem : problems) {
            if (problem.id().equals(id)) {
                first = problem;
                break;
            }
        }
        return new Read(null, new SettingsRegistry.Refusal(first.id() + ": " + first.message(), null));
    }

    /** A row or page taken away while a later one stays, as a refusal naming it; else null. */
    @Nullable
    private static SettingsRegistry.Refusal stranded(@NonNull Map<String, String> lines,
                                                     @NonNull Map<String, String> start) {
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            if (kind == DockLayoutKind.LINUX_APPS && lines.containsKey(LINUX)) continue;
            String rows = PREFIX + kind.id() + ".row.";
            SettingsRegistry.Refusal refusal = stranded(lines, start, rows, 1, "row ");
            if (refusal != null) return refusal;
            for (int row = 1; lines.containsKey(rows + row); row++) {
                refusal = stranded(lines, start, rows + row + ".page.", 2, "page ");
                if (refusal != null) return refusal;
            }
        }
        return null;
    }

    /** The first of {@code family}'s numbered lines that was taken away while a later one stands. */
    @Nullable
    private static SettingsRegistry.Refusal stranded(@NonNull Map<String, String> lines,
                                                     @NonNull Map<String, String> start,
                                                     @NonNull String family, int first, @NonNull String word) {
        int last = 0;
        for (String id : lines.keySet()) {
            if (!id.startsWith(family)) continue;
            int n = number(id.substring(family.length()), first);
            if (n > last) last = n;
        }
        for (int n = first; n < last; n++) {
            if (lines.containsKey(family + n) || !start.containsKey(family + n)) continue;
            int next = n + 1;
            while (!lines.containsKey(family + next)) next++;
            return new SettingsRegistry.Refusal(family + n + " cannot go while " + word + next
                + " stays: remove " + word + next + " too", null);
        }
        return null;
    }
}
