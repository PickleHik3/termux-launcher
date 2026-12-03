package com.termux.app.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayoutText;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.shared.termux.settings.registry.SettingAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Dock layouts (ADR 0051) as registry ids, so the settings, {@code launcherctl config} and
 * {@code ~/.config/terl/terl.conf} read and write them by the same lines the model writes
 * ({@link DockLayoutText}):
 *
 * <pre>
 * bar.button.gs             = type "git status" enter, label "gs"
 * bar.terminal.cells        = 12
 * bar.terminal.row_height   = 44
 * bar.terminal.row.2        = esc tab ctrl+c . left down up right . gs
 * bar.terminal.row.2.show   = keyboard down
 * bar.terminal.row.2.page.2 = f1 f2 f3 f4 f5 f6 f7 f8 f9 f10
 * bar.linux_apps            = follow
 * </pre>
 *
 * <p>The ids are {@code bar.<home|terminal|linux_apps>.cells}, {@code .row_height}, {@code .row.N},
 * {@code .row.N.show}, {@code .row.N.page.M} (N from 1, M from 2), {@code bar.button.<name>} and
 * {@code bar.linux_apps}, whose value is {@code follow} (Terminal's arrangement) or {@code own}.
 * A save changes one line of the layouts as they stand, reads them back through the model and
 * stores the result through {@link DockLayoutStore#update}, so a refusal is the model's plain
 * sentence and nothing is saved. A line under {@code bar.linux_apps.} while it follows gives it its
 * own copy of Terminal's first. {@code default} removes a line (a row or page only while no later
 * one stands, a button only while no row uses it); a number goes back to its default, and on
 * {@code bar.linux_apps} the whole layout goes back to shipped. A value equal to the shipped
 * layout is not kept as the user's own.
 *
 * <p><b>Order in a file.</b> A file applies line by line, and a line sees what the lines before it
 * saved. So a {@code bar.button.<name>} line comes before the row that uses it, a row before its
 * {@code .show} and {@code .page.M} lines, row N before row N+1, and {@code cells} before rows that
 * use the new cells (to shrink, write the rows first). Checking a file is more lenient than saving
 * it, so such a file passes the check, but the line that comes too early is refused when it is
 * saved ("... is not a block, a defined button, ...", or "Not used: ...") and the file is rolled
 * back whole. Export ({@code DockLayoutExport}) writes the buttons first, then the layout's rows, the
 * rows it lacks as {@code default}, and {@code cells} after them when the layout is narrower than
 * the default (a shrink needs its rows ahead of the cells line) or before them when wider.
 *
 * <p>{@link #overrides} is true only for the lines of a layout the user has stored (and for buttons,
 * which only the user defines), so an export carries nothing for an untouched Dock.
 */
public final class DockLayoutSettingsAdapter implements SettingAdapter {

    /** What an id names. */
    private enum Type { BUTTON, LINUX_APPS, CELLS, ROW_HEIGHT, ROW, SHOW, PAGE }

    private static final String PREFIX = "bar.";
    private static final String BUTTON_PREFIX = "bar.button.";
    private static final String FOLLOW = "follow";
    private static final String FOLLOW_TERMINAL = "follow terminal";
    private static final String OWN = "own";
    private static final int MAX_NUMBER_DIGITS = 3;

    /** An id, read: the layout, what of it, and the row and page numbers. */
    private static final class Target {
        @NonNull final Type type;
        @Nullable final DockLayoutKind kind;
        @NonNull final String name;
        final int row;
        final int page;

        Target(@NonNull Type type, @Nullable DockLayoutKind kind, @NonNull String name, int row, int page) {
            this.type = type;
            this.kind = kind;
            this.name = name;
            this.row = row;
            this.page = page;
        }

        /** The id of the line of row {@code row} (the row's own line when {@code suffix} is empty). */
        @NonNull
        String rowId(int number, @NonNull String suffix) {
            return PREFIX + kind.id() + ".row." + number + suffix;
        }
    }

    /** What a change would make: the layouts, or why not. */
    private static final class Plan {
        @Nullable final DockLayouts layouts;
        @Nullable final SettingsRegistry.Refusal refusal;
        /** The dependent lines a reset removed with its row (its show line and extra pages). */
        @NonNull Map<String, String> removed = new LinkedHashMap<>();

        Plan(@Nullable DockLayouts layouts, @Nullable SettingsRegistry.Refusal refusal) {
            this.layouts = layouts;
            this.refusal = refusal;
        }

        static Plan of(@NonNull DockLayouts layouts) {
            return new Plan(layouts, null);
        }

        static Plan refuse(@NonNull String reason) {
            return new Plan(null, new SettingsRegistry.Refusal(reason, null));
        }
    }

    /**
     * A row reset that took its show line and pages with it. A file that fails later puts only the
     * row's own line back ({@code SettingsFile} replays the old value), so the next set of that row
     * to its old text brings the dependants back, while the lines still stand as the reset left them.
     */
    private static final class Cascade {
        @NonNull final String id;
        @NonNull final String rowText;
        @NonNull final Map<String, String> removed;
        @NonNull final Map<String, String> after;

        Cascade(@NonNull String id, @NonNull String rowText, @NonNull Map<String, String> removed,
                @NonNull Map<String, String> after) {
            this.id = id;
            this.rowText = rowText;
            this.removed = removed;
            this.after = after;
        }
    }

    @NonNull private final DockLayoutStore mStore;
    /** Row resets that can still be undone, the latest last; only while the stored lines are as they left them. */
    @NonNull private final ArrayList<Cascade> mCascades = new ArrayList<>();
    /** Linux apps' own arrangement from before the last {@code follow}, so {@code own} can put it back. */
    @Nullable private DockLayout mWasOwn;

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
        if (tail.equals("cells")) return new Target(Type.CELLS, kind, "", 0, 0);
        if (tail.equals("row_height")) return new Target(Type.ROW_HEIGHT, kind, "", 0, 0);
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
            case CELLS:
                return declaration.described(layout + " Dock cells", "How many cells wide the " + layout
                    + " Dock is.").shownAs(DockLayout.MIN_CELLS + " to " + DockLayout.MAX_CELLS,
                    String.valueOf(DockLayout.DEFAULT_CELLS));
            case ROW_HEIGHT:
                return declaration.described(layout + " Dock row height", "How tall a button row of the "
                    + layout + " Dock is, in dp.").shownAs(DockLayout.MIN_ROW_HEIGHT_DP + " to "
                    + DockLayout.MAX_ROW_HEIGHT_DP, String.valueOf(DockLayout.DEFAULT_ROW_HEIGHT_DP));
            case ROW:
                return declaration.described(layout + " Dock row " + target.row,
                    "The buttons and blocks on row " + target.row + " of the " + layout + " Dock, left to right.")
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
            default: return "Linux apps";
        }
    }

    /** The lines that exist now: the buttons first, then each layout's lines in an order that applies. */
    @NonNull
    @Override
    public List<SettingDeclaration> declarations() {
        DockLayouts layouts = mStore.current();
        Map<String, String> lines = DockLayoutText.format(layouts);
        List<SettingDeclaration> all = new ArrayList<>();
        for (String name : layouts.buttons().keySet()) add(all, BUTTON_PREFIX + name);
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            String prefix = PREFIX + kind.id();
            if (kind == DockLayoutKind.LINUX_APPS) {
                // Listed once the user has chosen: an untouched Dock exports nothing.
                if (!mStore.isStored(kind)) continue;
                add(all, prefix);
            }
            for (String id : lines.keySet()) if (id.startsWith(prefix + ".")) add(all, id);
        }
        return all;
    }

    private static void add(@NonNull List<SettingDeclaration> into, @NonNull String id) {
        Target target = parse(id);
        if (target != null) into.add(describe(SettingDeclaration.text(id, "", SettingRefresh.LISTENER), target));
    }

    // ----------------------------------------------------------------------------------------
    // Reading
    // ----------------------------------------------------------------------------------------

    @NonNull
    @Override
    public String get(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null) return "";
        DockLayouts layouts = mStore.current();
        if (target.type == Type.LINUX_APPS) return layouts.isLinked() ? FOLLOW : OWN;
        String line = DockLayoutText.format(layouts).get(declaration.id);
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
    // Saving
    // ----------------------------------------------------------------------------------------

    @Nullable
    @Override
    public SettingsRegistry.Refusal check(@NonNull SettingDeclaration declaration, @NonNull String value) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        synchronized (mStore) {
            return plan(target, declaration.id, value, false, null).refusal;
        }
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome set(@NonNull SettingDeclaration declaration, @NonNull String value) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        synchronized (mStore) {
            mStore.refresh();
            String old = get(declaration);
            Cascade undo = undoOf(target, declaration.id, value);
            Plan plan = plan(target, declaration.id, value, true, undo != null ? undo.removed : null);
            SettingsRegistry.Outcome outcome = save(declaration, old, plan);
            if (undo != null && outcome instanceof SettingsRegistry.Change) mCascades.remove(undo);
            return outcome;
        }
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome follow(@NonNull SettingDeclaration declaration) {
        synchronized (mStore) {
            mStore.refresh();
            String old = get(declaration);
            DockLayouts now = mStore.current();
            if (now.ownLinuxApps() != null) mWasOwn = now.ownLinuxApps();
            return save(declaration, old, Plan.of(now.link()));
        }
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal checkReset(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        synchronized (mStore) {
            return planReset(target, declaration.id).refusal;
        }
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome reset(@NonNull SettingDeclaration declaration) {
        Target target = parse(declaration.id);
        if (target == null) return SettingsRegistry.unknown(declaration.id);
        synchronized (mStore) {
            mStore.refresh();
            String old = get(declaration);
            if (target.type == Type.LINUX_APPS) {
                mStore.reset(DockLayoutKind.LINUX_APPS);
                return new SettingsRegistry.Change(declaration, old, get(declaration));
            }
            Plan plan = planReset(target, declaration.id);
            SettingsRegistry.Outcome outcome = save(declaration, old, plan);
            if (outcome instanceof SettingsRegistry.Change && !plan.removed.isEmpty()) {
                mCascades.add(new Cascade(declaration.id, old, plan.removed, mStore.storedLines()));
            }
            return outcome;
        }
    }

    /** The row reset that setting {@code id} to {@code value} undoes, or null; drops the ones gone stale. */
    @Nullable
    private Cascade undoOf(@NonNull Target target, @NonNull String id, @NonNull String value) {
        if (mCascades.isEmpty()) return null;
        Cascade top = mCascades.get(mCascades.size() - 1);
        if (!top.after.equals(mStore.storedLines())) {
            mCascades.clear();
            return null;
        }
        return target.type == Type.ROW && top.id.equals(id) && top.rowText.equals(value.trim()) ? top : null;
    }

    @NonNull
    private SettingsRegistry.Outcome save(@NonNull SettingDeclaration declaration, @NonNull String old,
                                          @NonNull Plan plan) {
        if (plan.refusal != null || plan.layouts == null) {
            return plan.refusal != null ? plan.refusal : new SettingsRegistry.Refusal(declaration.id
                + " could not be saved", null);
        }
        String refused = mStore.update(plan.layouts);
        if (refused != null) return new SettingsRegistry.Refusal(declaration.id + ": " + refused, null);
        return new SettingsRegistry.Change(declaration, old, get(declaration));
    }

    // ----------------------------------------------------------------------------------------
    // Plans
    // ----------------------------------------------------------------------------------------

    /**
     * The layouts after one line is set. A check ({@code strict} false) leaves out what the lines
     * before it in a file would have made: rows and pages below the one set are taken as present,
     * and a name no button defines yet is read as a key; saving is strict.
     */
    @NonNull
    private Plan plan(@NonNull Target target, @NonNull String id, @NonNull String value, boolean strict,
                      @Nullable Map<String, String> restore) {
        DockLayouts now = mStore.current();
        if (target.type == Type.LINUX_APPS) {
            String word = value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (word.equals(FOLLOW) || word.equals(FOLLOW_TERMINAL)) return Plan.of(now.link());
            if (word.equals(OWN)) {
                if (!now.isLinked()) return Plan.of(now);
                return Plan.of(mWasOwn != null ? now.with(DockLayoutKind.LINUX_APPS, mWasOwn) : now.split());
            }
            return Plan.refuse(id + " is follow (Terminal's arrangement) or own (its own)");
        }
        Map<String, String> lines = linesOf(target, now);
        if (!strict) fill(lines, target);
        lines.put(id, value.trim());
        if (restore != null) lines.putAll(restore);
        return read(lines, id, strict);
    }

    @NonNull
    private Plan planReset(@NonNull Target target, @NonNull String id) {
        DockLayouts now = mStore.current();
        if (target.type == Type.LINUX_APPS) return Plan.of(now);
        // Nothing of its own to remove while Linux apps follows Terminal.
        if (target.kind == DockLayoutKind.LINUX_APPS && now.isLinked()) return Plan.of(now);
        Map<String, String> lines = linesOf(target, now);
        Map<String, String> removed = new LinkedHashMap<>();
        switch (target.type) {
            case ROW:
                if (lines.containsKey(target.rowId(target.row + 1, ""))) {
                    return Plan.refuse(id + " cannot go while row " + (target.row + 1) + " follows it: remove that first");
                }
                lines.remove(id);
                String shown = lines.remove(id + ".show");
                if (shown != null) removed.put(id + ".show", shown);
                for (int page = 2; ; page++) {
                    String text = lines.remove(id + ".page." + page);
                    if (text == null) break;
                    removed.put(id + ".page." + page, text);
                }
                break;
            case PAGE:
                if (lines.containsKey(target.rowId(target.row, ".page." + (target.page + 1)))) {
                    return Plan.refuse(id + " cannot go while page " + (target.page + 1) + " follows it: remove that first");
                }
                lines.remove(id);
                break;
            default:
                lines.remove(id);
        }
        Plan plan = read(lines, id, true);
        plan.removed = removed;
        return plan;
    }

    /** The lines of the layouts as they stand; Linux apps gets its own copy first when a line of it is set. */
    @NonNull
    private static Map<String, String> linesOf(@NonNull Target target, @NonNull DockLayouts now) {
        boolean own = target.kind == DockLayoutKind.LINUX_APPS;
        return new LinkedHashMap<>(DockLayoutText.format(own ? now.split() : now));
    }

    /** Rows and pages below the one being set, as empty ones, so a line is judged on its own. */
    private static void fill(@NonNull Map<String, String> lines, @NonNull Target target) {
        if (target.type == Type.CELLS) {
            // The rows a file brings fit the new cells; only the number is judged here.
            for (int row = 1; lines.containsKey(target.rowId(row, "")); row++) {
                lines.put(target.rowId(row, ""), "");
                for (int page = 2; lines.remove(target.rowId(row, ".page." + page)) != null; page++) { /* gone */ }
            }
            return;
        }
        if (target.type != Type.ROW && target.type != Type.SHOW && target.type != Type.PAGE) return;
        // A file may widen the layout before its rows; saving holds the row to the cells then.
        lines.put(PREFIX + target.kind.id() + ".cells", String.valueOf(DockLayout.MAX_CELLS));
        int rows = target.type == Type.ROW ? target.row - 1 : target.row;
        for (int row = 1; row <= rows; row++) {
            String id = target.rowId(row, "");
            if (!lines.containsKey(id)) lines.put(id, "");
        }
        if (target.type == Type.PAGE) {
            for (int page = 2; page < target.page; page++) {
                String id = target.rowId(target.row, ".page." + page);
                if (!lines.containsKey(id)) lines.put(id, "");
            }
        }
    }

    @NonNull
    private static Plan read(@NonNull Map<String, String> lines, @NonNull String id, boolean strict) {
        DockLayoutText.Result result = DockLayoutText.parse(lines, null, strict ? DockNames.INSTANCE : null);
        DockLayouts layouts = result.layouts();
        if (result.ok() && layouts != null) return Plan.of(layouts);
        List<DockLayoutText.Problem> problems = result.problems();
        if (problems.isEmpty()) return Plan.refuse(id + " does not read");
        DockLayoutText.Problem first = problems.get(0);
        for (DockLayoutText.Problem problem : problems) {
            if (problem.id().equals(id)) {
                first = problem;
                break;
            }
        }
        return Plan.refuse(first.id() + ": " + first.message());
    }
}
