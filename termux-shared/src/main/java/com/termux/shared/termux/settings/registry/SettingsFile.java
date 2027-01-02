package com.termux.shared.termux.settings.registry;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The settings file ({@code terl.conf}): one {@code id = value} line per exported setting, {@code #}
 * comments and blank lines allowed. The settings are the truth, not the file (ADR 0041): it is a
 * way in, and a patch, so an id it leaves out keeps its value. {@code follow} puts a surface's own
 * value back on Global and {@code default} resets a setting; neither is a plain value.
 * {@link #export} writes it; {@link #check} reads every line without saving; {@link #apply} saves
 * all of it or none: any line that cannot be read or is refused while saving rolls every earlier
 * line back.
 */
public final class SettingsFile {

    private SettingsFile() {}

    /**
     * Ids an older export carries that the launcher no longer has: a file naming one still applies,
     * that line skipped. {@code text.size}, the launcher's own Text size, removed 2026-12-12;
     * {@code drawer.most_used_page}, the Apps item's page of frequent apps, a Dock item of its own
     * since 2026-12-22; {@code bar.app_rows}, the Apps item's Rows of apps, which its Icon size
     * decides since 2026-12-23; {@code motion.live_windows}, which did nothing, removed 2026-12-24,
     * and {@code bar.reading_kind}, which did nothing either, removed 2026-12-25; the Wall strip's
     * height, retired with the strip after pre.9. Removed 2026-12-28, as nothing on screen read them:
     * the older look's Global blur, grain, rim and edge and its Dock (the Dock wears {@code
     * look.control-bar.*}, the grain is {@code look.film_grain}), Global's opacity and tint colour
     * (each surface wears its own opacity, the colour is {@code look.tint}), Home's page transition,
     * the Dock's height, the indicators' percentages and the extra keys row. {@code assistant.moods}
     * went with the Assistant's face, 2026-12-31; {@code look.background.opacity} and {@code .blur},
     * which the windows' glass no longer wore, 2027-01-01.
     */
    static final List<String> RETIRED = Collections.unmodifiableList(
        Arrays.asList("text.size", "drawer.most_used_page", "bar.app_rows", "motion.live_windows",
            "bar.reading_kind", "layout.sizes.portrait.wall_strip_height",
            "layout.sizes.landscape.wall_strip_height",
            "look.blur", "look.grain", "look.rim", "look.edge", "look.dock.opacity", "look.dock.blur",
            "look.opacity", "look.colour",
            "motion.page_transition", "bar.reading_detail", "terl.extra_keys",
            "layout.sizes.portrait.dock_height", "layout.sizes.landscape.dock_height",
            "assistant.moods", "look.background.opacity", "look.background.blur"));

    /**
     * Whether {@code id} is one the launcher no longer has: one of {@link #RETIRED}, or a layout
     * field no page wears (the Dock's design, what a bar once wore, the Terminal's minimal layout).
     */
    static boolean retired(@NonNull String id) {
        if (RETIRED.contains(id)) return true;
        return id.startsWith("layout.") && (id.startsWith("layout.terminal_minimal.")
            || id.endsWith(".dock_design") || id.contains(".dress."));
    }

    /** One valid line: the setting and the value to save. */
    public static final class Assignment {
        @NonNull public final String id;
        @NonNull public final String value;
        /** Where it stands in the file, counted from 1, for a failure that shows only on saving. */
        public final int line;

        Assignment(@NonNull String id, @NonNull String value, int line) {
            this.id = id;
            this.value = value;
            this.line = line;
        }
    }

    /** A checked file: its assignments in order, and one error per bad line ({@code line 12: ...}). */
    public static final class Result {
        @NonNull public final List<Assignment> assignments;
        @NonNull public final List<String> errors;

        Result(@NonNull List<Assignment> assignments, @NonNull List<String> errors) {
            this.assignments = Collections.unmodifiableList(assignments);
            this.errors = Collections.unmodifiableList(errors);
        }
    }

    /** The first line of an export. */
    public static final String TITLE = "# terl.conf: one id = value per line; follow puts a surface back on Global, default resets";

    /** Every exported setting as a file, without a trailing newline. */
    @NonNull
    public static String export(@NonNull SettingsRegistry registry) {
        StringBuilder text = new StringBuilder(TITLE);
        for (SettingsRegistry.Entry entry : registry.exportedForFile()) {
            text.append('\n').append(line(entry));
        }
        return text.toString();
    }

    /**
     * The one line {@link #export} writes for {@code id} ({@code bar.apps_per_page = 5}, or
     * {@code look.bar.opacity = follow} for a surface on Global): a row's Copy as config. Null
     * for an id the file does not carry (unknown, or kept out of the file).
     */
    @Nullable
    public static String line(@NonNull SettingsRegistry registry, @NonNull String id) {
        for (SettingsRegistry.Entry entry : registry.exportedForFile()) {
            if (entry.declaration.id.equals(id)) return line(entry);
        }
        return null;
    }

    @NonNull
    private static String line(@NonNull SettingsRegistry.Entry entry) {
        return entry.declaration.id + " = " + entry.value;
    }

    /** Reads {@code text} against {@code registry}; saves nothing. */
    @NonNull
    public static Result check(@NonNull String text, @NonNull SettingsRegistry registry) {
        List<Assignment> assignments = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        String[] lines = text.split("\n", -1);
        registry.beginFile();
        try {
            readLines(lines, registry, assignments, errors);
            SettingsRegistry.Refusal whole = registry.finishFile(false);
            if (whole != null) errors.add(where(whole, assignments));
        } finally {
            registry.endFile();
        }
        return new Result(assignments, errors);
    }

    private static void readLines(@NonNull String[] lines, @NonNull SettingsRegistry registry,
                                  @NonNull List<Assignment> assignments, @NonNull List<String> errors) {
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String where = "line " + (i + 1) + ": ";
            int equals = line.indexOf('=');
            if (equals <= 0) {
                errors.add(where + "expected id = value");
                continue;
            }
            String id = line.substring(0, equals).trim();
            String value = line.substring(equals + 1).trim();
            if (retired(id)) continue;
            SettingDeclaration declaration = registry.declaration(id);
            if (declaration == null || !declaration.exported) {
                errors.add(where + SettingsRegistry.unknown(id).reason);
                continue;
            }
            SettingsRegistry.Refusal refusal = registry.check(id, value);
            if (refusal != null) {
                errors.add(where + refusal.reason);
                continue;
            }
            assignments.add(new Assignment(id, value, i + 1));
        }
    }

    /**
     * A refusal of the file as a whole as an error: at the last line naming the id its reason
     * begins with ({@code bar.terminal.row.2: ...}), else without a line.
     */
    @NonNull
    private static String where(@NonNull SettingsRegistry.Refusal refusal, @NonNull List<Assignment> assignments) {
        String reason = refusal.reason;
        for (int i = assignments.size() - 1; i >= 0; i--) {
            Assignment each = assignments.get(i);
            if (reason.length() > each.id.length() && reason.startsWith(each.id)) {
                char after = reason.charAt(each.id.length());
                if (after == ':' || after == ' ') return "line " + each.line + ": " + reason;
            }
        }
        return reason;
    }

    /** What an {@link #apply} did. */
    public static final class Applied {
        /** Whether every line landed; false means nothing changed. */
        public final boolean ok;
        /** Whether the file was unreadable or refused before anything was saved (false: refused while saving). */
        public final boolean beforeSaving;
        /** The saves that went through, in file order; empty when not {@link #ok}. */
        @NonNull public final List<SettingsRegistry.Change> changes;
        /** One {@code line N: ...} per bad line; empty when {@link #ok}. */
        @NonNull public final List<String> errors;

        Applied(boolean ok, boolean beforeSaving, @NonNull List<SettingsRegistry.Change> changes,
                @NonNull List<String> errors) {
            this.ok = ok;
            this.beforeSaving = beforeSaving;
            this.changes = Collections.unmodifiableList(changes);
            this.errors = Collections.unmodifiableList(errors);
        }
    }

    /**
     * Saves every line of {@code text} or none. Checks all lines first; then saves in order and,
     * if a save is refused, puts every setting already saved back as it was (a follower follows
     * again). The caller hands the changes of an ok result to its {@link SettingsApplier}.
     */
    @NonNull
    public static Applied apply(@NonNull String text, @NonNull SettingsRegistry registry) {
        return apply(check(text, registry), registry);
    }

    /**
     * {@link #apply(String, SettingsRegistry)} for a file already read by {@link #check}: only the
     * saving, so a caller can check off the main thread and save the whole batch in one task.
     */
    @NonNull
    public static Applied apply(@NonNull Result result, @NonNull SettingsRegistry registry) {
        if (!result.errors.isEmpty()) {
            return new Applied(false, true, new ArrayList<>(), new ArrayList<>(result.errors));
        }
        registry.beginFile();
        try {
            return save(result, registry);
        } finally {
            registry.endFile();
        }
    }

    /**
     * Saves the lines in order inside a file ({@link SettingsRegistry#beginFile}), then lets the
     * adapters save their batches; on any refusal puts back every line already saved.
     */
    @NonNull
    private static Applied save(@NonNull Result result, @NonNull SettingsRegistry registry) {
        List<SettingsRegistry.Change> done = new ArrayList<>();
        List<Boolean> followed = new ArrayList<>();
        List<Boolean> inheritanceMoved = new ArrayList<>();
        for (Assignment each : result.assignments) {
            boolean wasFollowing = registry.follows(each.id);
            SettingsRegistry.Refusal refusal;
            SettingsRegistry.Outcome outcome;
            try {
                outcome = registry.setAlone(each.id, each.value);
                refusal = outcome.refusal();
            } catch (RuntimeException e) {
                outcome = null;
                refusal = new SettingsRegistry.Refusal(each.id + " could not be saved", null);
            }
            if (refusal == null) {
                done.add(outcome.change());
                followed.add(wasFollowing);
                inheritanceMoved.add(wasFollowing != registry.follows(each.id));
                continue;
            }
            return rolledBack("line " + each.line + ": " + refusal.reason, done, followed,
                inheritanceMoved, registry);
        }
        SettingsRegistry.Refusal whole;
        try {
            whole = registry.finishFile(true);
        } catch (RuntimeException e) {
            whole = new SettingsRegistry.Refusal("the file could not be saved", null);
        }
        if (whole != null) {
            return rolledBack(where(whole, result.assignments), done, followed, inheritanceMoved, registry);
        }
        return new Applied(true, false, done, new ArrayList<>());
    }

    /**
     * Puts every saved line back as it was (a follower follows again), newest first, while the
     * file is still open, so an adapter's batch is dropped rather than written back line by line.
     */
    @NonNull
    private static Applied rolledBack(@NonNull String error, @NonNull List<SettingsRegistry.Change> done,
                                      @NonNull List<Boolean> followed, @NonNull List<Boolean> inheritanceMoved,
                                      @NonNull SettingsRegistry registry) {
        List<String> errors = new ArrayList<>();
        errors.add(error);
        for (int i = done.size() - 1; i >= 0; i--) {
            SettingsRegistry.Change change = done.get(i);
            if (!change.changed() && !inheritanceMoved.get(i)) continue;
            // A field that held nothing goes back by reset (removed), never by writing "".
            boolean wasAbsent = change.declaration.kind == SettingDeclaration.Kind.TEXT
                && change.oldValue.isEmpty();
            SettingsRegistry.Outcome back = followed.get(i)
                ? registry.setAlone(change.id, SettingsRegistry.FOLLOW)
                : registry.setAlone(change.id, wasAbsent ? SettingsRegistry.DEFAULT
                    : change.oldValue);
            if (back.refusal() != null) {
                errors.add(change.id + " could not be put back: " + back.refusal().reason);
            }
        }
        return new Applied(false, false, new ArrayList<>(), errors);
    }
}
