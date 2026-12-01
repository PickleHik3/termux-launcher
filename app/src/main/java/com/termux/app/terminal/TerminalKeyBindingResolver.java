package com.termux.app.terminal;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.leader.KeyTokens;
import com.termux.app.leader.Leader;
import com.termux.launcherctl.TerlDefaultBindings;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.logger.Logger;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Maps a hardware {@link KeyEvent} to a registry action ID using the
 * {@code defaultBindings} declared in {@link LauncherToolRegistry}.
 *
 * <p>This replaces the hard-coded multiplexer {@code switch} and the legacy
 * {@code Ctrl+Alt}+character chain, so a keystroke and a palette entry name
 * the same action. The registry is the single source of truth for which stroke
 * means what.
 *
 * <p>Strokes match on <b>key code</b>, not on the produced character, which keeps
 * binds on physical US key positions and reachable from non-Latin layouts. The
 * previous legacy chain matched {@code getUnicodeChar}; moving to key codes is the
 * one intentional behavior change, and it makes the binds work on layouts where
 * the old chain silently did nothing.
 *
 * <p>A stroke may be claimed by several tools under
 * {@link LauncherToolRegistry.BindingCondition}s that cannot both hold —
 * {@code Ctrl+Alt+V} splits a pane with split panes on and pastes with them off.
 * Resolution picks the first binding whose condition holds. Two claims on the same
 * stroke with overlapping conditions are a real conflict: the first registration
 * wins and the clash is recorded in {@link #getConflicts()}.
 *
 * <h2>Precedence when another surface owns the keyboard</h2>
 *
 * The terminal reaches this resolver through its own view client, so a surface that has taken
 * focus away from the terminal — the display window, where an X client is being typed into —
 * would otherwise lose every binding. Such a surface offers its keys to
 * {@code TermuxTerminalViewClient#consumeLauncherChord} first, which claims <em>only</em> strokes
 * holding both Ctrl and Alt. That is the launcher's own chord space and where every default
 * binding lives, so the ways back out always work; everything else, Ctrl+C and Alt+Tab and the
 * function keys included, belongs to whatever is running on that surface.
 */
public final class TerminalKeyBindingResolver {

    private static final String LOG_TAG = "TerminalKeyBindingResolver";

    /** A resolved action plus the arguments derived from the stroke itself. */
    public static final class Match {
        public final String toolName;
        @NonNull public final List<TerminalBindingConfig.Action> actions;
        public final JSONObject arguments;
        /** The normalized stroke that matched, e.g. {@code ctrl+alt+shift+left}. */
        public final String stroke;
        public final LauncherToolRegistry.BindingCondition condition;
        /** Empty for a root-keymap match. */
        @NonNull public final String mode;
        /** The binding's {@code --label}, or null to let the caller name the action itself. */
        @Nullable public final String label;

        Match(@NonNull Claim claim, @NonNull JSONObject arguments, @NonNull String stroke,
              @NonNull String mode) {
            this.actions = claim.actions;
            this.toolName = claim.toolName;
            this.arguments = arguments;
            this.stroke = stroke;
            this.condition = claim.condition;
            this.mode = mode;
            this.label = claim.label;
        }
    }

    /** Result of feeding one key-down event into the sequence state machine. */
    public static final class Step {
        public enum Kind { NONE, PENDING, MATCH, CANCELLED, IGNORED, PASSTHROUGH }

        public final Kind kind;
        @Nullable public final Match match;
        /** Human-readable normalized sequence accumulated so far. */
        @Nullable public final String pendingSequence;

        private Step(@NonNull Kind kind, @Nullable Match match, @Nullable String pendingSequence) {
            this.kind = kind;
            this.match = match;
            this.pendingSequence = pendingSequence;
        }

        static Step none() { return new Step(Kind.NONE, null, null); }
        static Step pending(@NonNull String sequence) {
            return new Step(Kind.PENDING, null, sequence);
        }
        static Step match(@NonNull Match match) { return new Step(Kind.MATCH, match, null); }
        static Step cancelled() { return new Step(Kind.CANCELLED, null, null); }
        static Step ignored() { return new Step(Kind.IGNORED, null, null); }
        static Step passthrough() { return new Step(Kind.PASSTHROUGH, null, null); }
    }

    /** One claim on a stroke. */
    static final class Claim {
        final String toolName;
        final LauncherToolRegistry.BindingCondition condition;
        @NonNull final List<TerminalBindingConfig.Action> actions;
        /** Display name the user gave this binding with {@code --label}, else null. */
        @Nullable final String label;
        /** Whether the user's file wrote this claim, rather than a built-in default. */
        final boolean configured;

        Claim(@NonNull String toolName, @NonNull LauncherToolRegistry.BindingCondition condition) {
            this(Collections.singletonList(TerminalBindingConfig.Action.tool(toolName)), condition,
                null, false);
        }

        Claim(@NonNull List<TerminalBindingConfig.Action> actions,
              @NonNull LauncherToolRegistry.BindingCondition condition, @Nullable String label) {
            this(actions, condition, label, true);
        }

        private Claim(@NonNull List<TerminalBindingConfig.Action> actions,
                      @NonNull LauncherToolRegistry.BindingCondition condition,
                      @Nullable String label, boolean configured) {
            this.toolName = actions.isEmpty() ? "unmap" : actions.get(0).diagnosticName();
            this.condition = condition;
            this.actions = Collections.unmodifiableList(new ArrayList<>(actions));
            this.label = label;
            this.configured = configured;
        }
    }

    /** What a stroke under a latched prefix does, as the keybind hint legend needs to print it. */
    public static final class Hint {
        @NonNull public final String toolName;
        /** The binding's {@code --label}, or null to fall back to the action's own title. */
        @Nullable public final String label;

        public Hint(@NonNull String toolName, @Nullable String label) {
            this.toolName = toolName;
            this.label = label;
        }

        /** Part of the popup's repopulate signature, so a renamed binding redraws the legend. */
        @NonNull
        @Override
        public String toString() {
            return label == null ? toolName : toolName + "=" + label;
        }
    }

    private static TerminalKeyBindingResolver instance;
    /** The leader the next table is built for; {@link #setLeader} rebuilds the live one. */
    @NonNull private static Leader sLeader = Leader.TERL_KEY;
    /**
     * Whether Terl's desktop is on. Off, an unbound leader chord is swallowed in the terminal, as
     * v1 swallowed every unbound Ctrl+Alt stroke; on, it goes to whatever is in front (ADR 0042).
     */
    private static volatile boolean sTerlDesktop;
    /**
     * Whether the table is Terl's: the desktop is running (it is built at launch, so a flip of the
     * switch waits for the next one), not merely switched on. Follows {@link #sTerlDesktop} unless
     * {@link #setLeader(Leader, boolean, boolean)} says otherwise.
     */
    private static volatile boolean sTerlTable;

    /**
     * The prefix the hint card asks {@link #hintsForPrefix} for while the Terl key is down: the
     * bindings under the leader whatever it is, as they are stored ({@link Leader#CANONICAL_PREFIX}).
     */
    public static final String LEADER_HINT_PREFIX = "leader+";

    @NonNull private final LauncherToolRegistry registry;
    @NonNull private final TerminalBindingConfig.Result config;
    @NonNull private final Leader leader;
    /** Whether the table was built from Terl's defaults ({@link TerlDefaultBindings}), not v1's. */
    private final boolean terlDefaults;
    /**
     * Root bindings as they are stored, leader-relative ones under {@link Leader#CANONICAL_PREFIX}:
     * what the Terl key asks, and what the hint card lists under the leader.
     */
    private final Map<String, List<Claim>> canonicalBindings;
    /** stroke -> claims, in registration order, as the active leader is typed. */
    private final Map<String, List<Claim>> bindings;
    /** Sequence prefixes that can lead to at least one full binding. */
    private final Map<String, List<Claim>> prefixes;
    private final Map<String, Map<String, List<Claim>>> modalBindings;
    private final Map<String, Map<String, List<Claim>>> modalPrefixes;
    /** Each mode's bindings as stored, for the Terl key (see {@link #canonicalBindings}). */
    private final Map<String, Map<String, List<Claim>>> modalCanonicalBindings;
    @NonNull private final Map<String, TerminalBindingConfig.Mode> modes;
    /** The {@code leader} stroke from the user file, or null when none is declared. */
    @Nullable private final String leaderStroke;
    /** Strokes claimed twice under conditions that can both hold. */
    private final Map<String, List<String>> conflicts;
    /** Terl defaults Android takes under the leader in force, by tool: bound to nothing, with why. */
    private final Map<String, DroppedDefault> droppedDefaults;
    @NonNull private final List<String> configErrors;
    private final List<String> pendingStrokes = new ArrayList<>();
    private final List<String> modeStack = new ArrayList<>();

    private TerminalKeyBindingResolver(@NonNull LauncherToolRegistry registry,
                                       @NonNull TerminalBindingConfig.Result config,
                                       @NonNull Leader leader) {
        this.registry = registry;
        this.config = config;
        this.leader = leader;
        this.terlDefaults = sTerlTable;
        Map<String, List<Claim>> map = new LinkedHashMap<>();
        Map<String, List<String>> clashes = new LinkedHashMap<>();
        // With Terl's desktop on its own table owns its strokes (#439): a v1 default on one of
        // them gives way, and the table's bindings come first in the order Settings lists them.
        Map<String, DroppedDefault> dropped = new LinkedHashMap<>();
        Map<String, List<LauncherToolRegistry.Binding>> defaults = defaultBindings(registry, sTerlTable,
            leader, clashes, dropped);
        for (Map.Entry<String, List<LauncherToolRegistry.Binding>> tool : defaults.entrySet()) {
            for (LauncherToolRegistry.Binding binding : tool.getValue()) {
                String stroke = normalizeSequenceSpec(binding.stroke);
                List<Claim> claims = map.get(stroke);
                if (claims == null) {
                    claims = new ArrayList<>(2);
                    map.put(stroke, claims);
                }
                Claim clashing = null;
                for (Claim existing : claims) {
                    if (existing.condition.overlaps(binding.condition)) {
                        clashing = existing;
                        break;
                    }
                }
                if (clashing != null) {
                    List<String> claimants = clashes.get(stroke);
                    if (claimants == null) {
                        claimants = new ArrayList<>();
                        claimants.add(clashing.toolName);
                        clashes.put(stroke, claimants);
                    }
                    claimants.add(tool.getKey());
                    Logger.logWarn(LOG_TAG, "Binding '" + stroke + "' claimed by both '"
                        + clashing.toolName + "' (" + clashing.condition.label + ") and '"
                        + tool.getKey() + "' (" + binding.condition.label + "); keeping the first");
                    continue;
                }
                claims.add(new Claim(tool.getKey(), binding.condition));

            }
        }

        // Mentioning a sequence in the user file replaces all defaults for that
        // exact sequence. Repeating map lines for the same condition creates one
        // ordered action list; unmap leaves the sequence absent.
        // Under Terl's table every shell is a window (ADR 0037): a line of the file that only splits
        // a pane (v1's leader+Enter, kept in a file written before the switch) does not resolve,
        // and the sequence it names keeps Terl's default instead of losing it (retiredSequences).
        Set<String> retired = retiredSequences(config, terlDefaults);
        for (String sequence : config.overriddenSequences)
            if (!retired.contains(sequence)) map.remove(sequence);
        for (TerminalBindingConfig.Mapping mapping : config.mappings) {
            if (!mapping.mode.isEmpty()) continue;
            if (retiredLine(mapping.actions, terlDefaults)) continue;
            List<Claim> claims = map.get(mapping.sequence);
            if (claims == null) {
                claims = new ArrayList<>(2);
                map.put(mapping.sequence, claims);
            }
            Claim configured = new Claim(mapping.actions, mapping.condition, mapping.label);
            Claim clashing = null;
            for (Claim existing : claims) {
                if (existing.condition.overlaps(configured.condition)) {
                    clashing = existing;
                    break;
                }
            }
            if (clashing != null) {
                List<String> claimants = clashes.get(mapping.sequence);
                if (claimants == null) {
                    claimants = new ArrayList<>();
                    claimants.add(clashing.toolName);
                    clashes.put(mapping.sequence, claimants);
                }
                claimants.add(configured.toolName);
                continue;
            }
            claims.add(configured);
        }

        canonicalBindings = freezeTable(map);
        // Bindings are leader-relative (ADR 0042): a Custom leader replaces the Ctrl+Alt every
        // leader-relative binding is stored under. A stroke that already holds the place it would
        // move to keeps it, and the clash is recorded like any other.
        if (leader.chord != null) {
            Map<String, List<Claim>> typed = new LinkedHashMap<>();
            for (Map.Entry<String, List<Claim>> entry : map.entrySet()) {
                if (!entry.getKey().startsWith(Leader.CANONICAL_PREFIX))
                    typed.put(entry.getKey(), entry.getValue());
            }
            // Unshifted first: under a leader that holds Shift, leader+X and leader+Shift+X are
            // the same keys, and the one without Shift is the one kept.
            List<Map.Entry<String, List<Claim>>> moving = new ArrayList<>();
            for (Map.Entry<String, List<Claim>> entry : map.entrySet()) {
                String key = entry.getKey();
                if (key.startsWith(Leader.CANONICAL_PREFIX)
                    && !key.startsWith(Leader.CANONICAL_PREFIX + "shift+")) moving.add(entry);
            }
            for (Map.Entry<String, List<Claim>> entry : map.entrySet()) {
                if (entry.getKey().startsWith(Leader.CANONICAL_PREFIX + "shift+")) moving.add(entry);
            }
            for (Map.Entry<String, List<Claim>> entry : moving) {
                String physical = leader.physicalSequence(entry.getKey());
                List<Claim> holding = typed.get(physical);
                if (holding != null) {
                    List<String> claimants = clashes.get(physical);
                    if (claimants == null) {
                        claimants = new ArrayList<>();
                        for (Claim claim : holding) claimants.add(claim.toolName);
                        clashes.put(physical, claimants);
                    }
                    for (Claim claim : entry.getValue()) claimants.add(claim.toolName);
                    continue;
                }
                typed.put(physical, entry.getValue());
            }
            map.clear();
            map.putAll(typed);
        }

        // tmux-style prefix: every root Ctrl+Alt stroke also answers to "<leader> then the same
        // key", which is the whole point on a keyboard where holding three keys is awkward. The
        // aliases are ordinary sequences, so the pending-chord overlay, the timeout and the
        // cancel-on-unknown behaviour come for free. A sequence the file spells out itself is
        // never overwritten.
        leaderStroke = config.leader;
        if (leaderStroke != null) {
            String aliasPrefix = leaderStroke + ">";
            for (Map.Entry<String, List<Claim>> entry
                    : new ArrayList<>(canonicalBindings.entrySet())) {
                String stroke = entry.getKey();
                if (stroke.indexOf('>') >= 0 || !stroke.startsWith("ctrl+alt+")) continue;
                String aliasSequence = aliasPrefix + stroke.substring("ctrl+alt+".length());
                if (map.containsKey(aliasSequence)) continue;
                map.put(aliasSequence, new ArrayList<>(entry.getValue()));
            }
        }

        Map<String, List<Claim>> prefixMap = new LinkedHashMap<>();
        for (Map.Entry<String, List<Claim>> entry : map.entrySet()) {
            List<String> sequence = splitSequence(entry.getKey());
            for (int i = 1; i < sequence.size(); i++) {
                String prefix = joinSequence(sequence.subList(0, i));
                List<Claim> prefixClaims = prefixMap.get(prefix);
                if (prefixClaims == null) {
                    prefixClaims = new ArrayList<>();
                    prefixMap.put(prefix, prefixClaims);
                }
                prefixClaims.addAll(entry.getValue());
            }
        }
        Map<String, List<Claim>> frozen = new LinkedHashMap<>();
        for (Map.Entry<String, List<Claim>> entry : map.entrySet()) {
            frozen.put(entry.getKey(), Collections.unmodifiableList(entry.getValue()));
        }
        bindings = Collections.unmodifiableMap(frozen);
        Map<String, List<Claim>> frozenPrefixes = new LinkedHashMap<>();
        for (Map.Entry<String, List<Claim>> entry : prefixMap.entrySet()) {
            frozenPrefixes.put(entry.getKey(), Collections.unmodifiableList(entry.getValue()));
        }
        prefixes = Collections.unmodifiableMap(frozenPrefixes);

        Map<String, Map<String, List<Claim>>> modeTables = new LinkedHashMap<>();
        Map<String, Map<String, List<Claim>>> modeCanonical = new LinkedHashMap<>();
        for (String mode : config.modes.keySet()) {
            modeTables.put(mode, new LinkedHashMap<>());
            modeCanonical.put(mode, new LinkedHashMap<>());
        }
        for (TerminalBindingConfig.Mapping mapping : config.mappings) {
            if (mapping.mode.isEmpty()) continue;
            Map<String, List<Claim>> table = modeTables.get(mapping.mode);
            if (table == null) continue;
            // A mode's leader-relative bindings follow the leader as the root's do; the stored
            // spelling is kept beside them for the Terl key.
            String typed = leader.physicalSequence(mapping.sequence);
            List<Claim> claims = table.get(typed);
            if (claims == null) {
                claims = new ArrayList<>(2);
                table.put(typed, claims);
                modeCanonical.get(mapping.mode).put(mapping.sequence, claims);
            }
            Claim configured = new Claim(mapping.actions, mapping.condition, mapping.label);
            Claim clashing = null;
            for (Claim existing : claims) {
                if (existing.condition.overlaps(configured.condition)) {
                    clashing = existing;
                    break;
                }
            }
            if (clashing != null) {
                String conflictKey = mapping.mode + ":" + mapping.sequence;
                List<String> claimants = clashes.get(conflictKey);
                if (claimants == null) {
                    claimants = new ArrayList<>();
                    claimants.add(clashing.toolName);
                    clashes.put(conflictKey, claimants);
                }
                claimants.add(configured.toolName);
            } else {
                claims.add(configured);
            }
        }
        Map<String, Map<String, List<Claim>>> frozenModes = new LinkedHashMap<>();
        Map<String, Map<String, List<Claim>>> frozenModePrefixes = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, List<Claim>>> entry : modeTables.entrySet()) {
            Map<String, List<Claim>> frozenTable = freezeTable(entry.getValue());
            frozenModes.put(entry.getKey(), frozenTable);
            frozenModePrefixes.put(entry.getKey(), freezeTable(buildPrefixes(entry.getValue())));
        }
        modalBindings = Collections.unmodifiableMap(frozenModes);
        Map<String, Map<String, List<Claim>>> frozenModeCanonical = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, List<Claim>>> entry : modeCanonical.entrySet())
            frozenModeCanonical.put(entry.getKey(), freezeTable(entry.getValue()));
        modalCanonicalBindings = Collections.unmodifiableMap(frozenModeCanonical);
        modalPrefixes = Collections.unmodifiableMap(frozenModePrefixes);
        modes = config.modes;
        conflicts = Collections.unmodifiableMap(clashes);
        droppedDefaults = Collections.unmodifiableMap(dropped);
        configErrors = config.errors;
    }

    /**
     * The default bindings by tool: the registry's (v1's) with the switch off. With it on, Terl's
     * table ({@link TerlDefaultBindings}) replacing v1's Ctrl+Alt defaults wholly (#439), beside
     * v1's defaults that are not leader chords;
     * a user's file still adds to and overrides it. A Terl binding that Android takes on a
     * hardware keyboard under {@code leader} is left out, recorded in {@code clashes} and
     * {@code dropped} (Settings says so in the row) instead of bound silently.
     */
    @NonNull
    private static Map<String, List<LauncherToolRegistry.Binding>> defaultBindings(
            @NonNull LauncherToolRegistry registry, boolean terlDesktop, @NonNull Leader leader,
            @NonNull Map<String, List<String>> clashes,
            @NonNull Map<String, DroppedDefault> dropped) {
        Map<String, List<LauncherToolRegistry.Binding>> out = new LinkedHashMap<>();
        if (!terlDesktop) {
            for (LauncherToolRegistry.ToolMetadata tool : registry.getUiTools(false))
                out.put(tool.name, tool.defaultBindings);
            return out;
        }
        for (Map.Entry<String, List<String>> entry : TerlDefaultBindings.table().entrySet()) {
            List<LauncherToolRegistry.Binding> bindings = new ArrayList<>();
            for (String stored : entry.getValue()) {
                String reason = TerlDefaultBindings.reservation(leader, stored);
                if (reason != null) {
                    String typed = leader.physicalSequence(stored);
                    List<String> claimants = clashes.get(typed);
                    if (claimants == null) {
                        claimants = new ArrayList<>();
                        clashes.put(typed, claimants);
                    }
                    claimants.add(entry.getKey());
                    claimants.add(reason);
                    dropped.put(entry.getKey(), new DroppedDefault(stored, reason));
                    continue;
                }
                bindings.add(LauncherToolRegistry.Binding.of(stored));
            }
            out.put(entry.getKey(), bindings);
        }
        // Only v1's Ctrl+Alt (leader-relative) defaults are replaced; its others (Ctrl+Shift+V
        // paste, Ctrl+Shift+C copy, ...) are not the leader's and stay.
        for (LauncherToolRegistry.ToolMetadata tool : registry.getUiTools(true)) {
            if (TerlDefaultBindings.table().containsKey(tool.name)) continue;
            if (LauncherToolRegistry.retired(tool.name, true)) continue;
            List<LauncherToolRegistry.Binding> kept = new ArrayList<>();
            for (LauncherToolRegistry.Binding binding : tool.defaultBindings)
                if (!normalizeSequenceSpec(binding.stroke).startsWith(Leader.CANONICAL_PREFIX)) kept.add(binding);
            if (!kept.isEmpty()) out.put(tool.name, kept);
        }
        return out;
    }

    /**
     * Whether every action of a line is retired under the table being built
     * ({@link LauncherToolRegistry#retired}, ADR 0037: no panes split inside a window).
     */
    private static boolean retiredLine(@NonNull List<TerminalBindingConfig.Action> actions,
                                       boolean terlTable) {
        if (actions.isEmpty()) return false;
        for (TerminalBindingConfig.Action action : actions)
            if (!LauncherToolRegistry.retired(action.diagnosticName(), terlTable)) return false;
        return true;
    }

    /**
     * Root sequences whose every map line is retired: under Terl's table they override nothing,
     * so its default for the sequence stands, even when the file also unmaps the sequence (the
     * unmap made room for the split). A sequence the file maps to anything else stays the file's;
     * one it only unmaps, with no retired map line, stays unbound.
     */
    @NonNull
    private static Set<String> retiredSequences(@NonNull TerminalBindingConfig.Result config,
                                                boolean terlTable) {
        Set<String> retired = new HashSet<>();
        Set<String> kept = new HashSet<>();
        for (TerminalBindingConfig.Mapping mapping : config.mappings) {
            if (!mapping.mode.isEmpty()) continue;
            if (retiredLine(mapping.actions, terlTable)) retired.add(mapping.sequence);
            else kept.add(mapping.sequence);
        }
        retired.removeAll(kept);
        return retired;
    }

    /** A Terl default left unbound because Android takes the chord: the stored stroke and why. */
    public static final class DroppedDefault {
        @NonNull public final String stored;
        @NonNull public final String reason;

        DroppedDefault(@NonNull String stored, @NonNull String reason) {
            this.stored = stored;
            this.reason = reason;
        }
    }

    /**
     * The default of {@code toolName} that Android takes under the leader in force, so it is
     * unbound, or null: Settings shows the reason in the row, the hint card leaves the chord out.
     */
    @Nullable
    public DroppedDefault droppedDefault(@NonNull String toolName) {
        return droppedDefaults.get(toolName);
    }

    @NonNull
    private static Map<String, List<Claim>> buildPrefixes(@NonNull Map<String, List<Claim>> table) {
        Map<String, List<Claim>> result = new LinkedHashMap<>();
        for (Map.Entry<String, List<Claim>> entry : table.entrySet()) {
            List<String> sequence = splitSequence(entry.getKey());
            for (int i = 1; i < sequence.size(); i++) {
                String prefix = joinSequence(sequence.subList(0, i));
                List<Claim> claims = result.get(prefix);
                if (claims == null) {
                    claims = new ArrayList<>();
                    result.put(prefix, claims);
                }
                claims.addAll(entry.getValue());
            }
        }
        return result;
    }

    @NonNull
    private static Map<String, List<Claim>> freezeTable(@NonNull Map<String, List<Claim>> table) {
        Map<String, List<Claim>> result = new LinkedHashMap<>();
        for (Map.Entry<String, List<Claim>> entry : table.entrySet())
            result.put(entry.getKey(), Collections.unmodifiableList(new ArrayList<>(entry.getValue())));
        return Collections.unmodifiableMap(result);
    }

    @NonNull
    public static synchronized TerminalKeyBindingResolver getInstance() {
        if (instance == null) {
            LauncherToolRegistry registry = LauncherToolRegistry.getInstance();
            instance = new TerminalKeyBindingResolver(registry, TerminalBindingConfig.load(registry),
                sLeader);
        }
        return instance;
    }

    /** Atomically reparses the user file; existing callers see old or new, never a partial table. */
    @NonNull
    public static synchronized TerminalKeyBindingResolver reloadUserBindings() {
        LauncherToolRegistry registry = LauncherToolRegistry.getInstance();
        instance = new TerminalKeyBindingResolver(registry, TerminalBindingConfig.load(registry),
            sLeader);
        return instance;
    }

    /**
     * Makes {@code leader} the leader bindings are typed under, rebuilding the live table from the
     * file it was built from; a leader already in force changes nothing.
     */
    public static synchronized void setLeader(@NonNull Leader leader) {
        setLeader(leader, sTerlDesktop);
    }

    /**
     * {@link #setLeader(Leader)} for the stored leader and the Terl desktop switch: with the switch
     * off the leader in force is v1's Ctrl+Alt ({@link Leader#effective}).
     */
    public static synchronized void setLeader(@NonNull Leader stored, boolean terlDesktop) {
        setLeader(stored, terlDesktop, terlDesktop);
    }

    /**
     * As {@link #setLeader(Leader, boolean)} with the table given apart from the switch: Terl's
     * table follows the running desktop, the leader follows the switch.
     */
    public static synchronized void setLeader(@NonNull Leader stored, boolean terlDesktop,
                                              boolean terlTable) {
        sTerlDesktop = terlDesktop;
        sTerlTable = terlTable;
        LauncherToolRegistry.setTerlDesktop(terlTable);
        Leader leader = Leader.effective(stored, terlDesktop);
        boolean tableChanged = instance != null && instance.terlDefaults != terlTable;
        if (leader.equals(sLeader) && !tableChanged) return;
        sLeader = leader;
        if (instance != null)
            instance = new TerminalKeyBindingResolver(instance.registry, instance.config, leader);
    }

    /** Whether the table in force is Terl's (#439) rather than v1's. */
    public static boolean terlTableInForce() {
        return sTerlTable;
    }

    /** Whether an unbound leader chord is swallowed in the terminal: only with Terl's desktop off. */
    public static boolean swallowsUnboundLeaderChords() {
        return !sTerlTable;
    }

    /**
     * Whether a binding claims {@code event} now: it runs one, starts or continues a sequence.
     * A surface with a meaning of its own for a chord (the terminal's hardware copy) defers to it.
     */
    public synchronized boolean claims(@NonNull KeyEvent event,
                                       @NonNull LauncherToolRegistry.ActionContext context) {
        if (!pendingStrokes.isEmpty()) return true;
        String stroke = strokeFor(event);
        if (stroke == null) return false;
        String modeName = getCurrentMode();
        Map<String, List<Claim>> table = modeName.isEmpty() ? bindings : modalBindings.get(modeName);
        Map<String, List<Claim>> prefixTable = modeName.isEmpty() ? prefixes : modalPrefixes.get(modeName);
        return firstHolding(table == null ? null : table.get(stroke), context) != null
            || firstHolding(prefixTable == null ? null : prefixTable.get(stroke), context) != null;
    }

    /**
     * Whether the user's own bindings file binds {@code event} now (a binding, or the first stroke
     * of a sequence), rather than a built-in default: over an app window such a stroke is the
     * launcher's whatever its shape ({@code AppWindowStrokes}).
     */
    public synchronized boolean userBinds(@NonNull KeyEvent event,
                                          @NonNull LauncherToolRegistry.ActionContext context) {
        String stroke = strokeFor(event);
        if (stroke == null) return false;
        String modeName = getCurrentMode();
        Map<String, List<Claim>> table = modeName.isEmpty() ? bindings : modalBindings.get(modeName);
        Map<String, List<Claim>> prefixTable = modeName.isEmpty() ? prefixes : modalPrefixes.get(modeName);
        Claim exact = firstHolding(table == null ? null : table.get(stroke), context);
        Claim prefix = firstHolding(prefixTable == null ? null : prefixTable.get(stroke), context);
        return (exact != null && exact.configured) || (prefix != null && prefix.configured);
    }

    /**
     * A chord from the launcher's keyboard while an app window (the Display, a Linux window) has
     * the keys: whether it goes to the binding table first ({@code AppWindowStrokes}). Only with
     * the Terl desktop on; off it the app keeps every chord, as it always has.
     */
    public static boolean offersKeyboardChordOverAppWindow(@NonNull KeyEvent chord) {
        if (!terlTableInForce()) return false;
        TerminalKeyBindingResolver resolver = getInstance();
        return com.termux.app.leader.AppWindowStrokes.offeredToLauncher(resolver.isLeaderStroke(chord),
            true, resolver.userBinds(chord, TerminalActionDispatcher.getInstance().actionContext()));
    }

    /** Whether the user's bindings file changes anything: maps, unmaps, modes or a leader. */
    public boolean hasCustomisedBindings() {
        return config.filePresent && (!config.mappings.isEmpty()
            || !config.overriddenSequences.isEmpty() || !config.modes.isEmpty()
            || config.leader != null);
    }

    /** The leader the live table is typed under. */
    @NonNull
    public Leader leader() {
        return leader;
    }

    /** Resets the singleton for unit tests. */
    static synchronized void resetForTesting() {
        instance = null;
        sLeader = Leader.TERL_KEY;
        sTerlDesktop = false;
        sTerlTable = false;
        LauncherToolRegistry.setTerlDesktop(false);
    }

    static synchronized void installConfigForTesting(@NonNull TerminalBindingConfig.Result config) {
        instance = new TerminalKeyBindingResolver(LauncherToolRegistry.getInstance(), config,
            sLeader);
    }

    /** Immutable stroke -> claims view, for the binding editor and diagnostics. */
    @NonNull
    public Map<String, List<Claim>> getBindings() {
        return bindings;
    }

    /**
     * Root-keymap bindings exactly one key beyond {@code prefix} (e.g. {@code "ctrl+alt+"}), as
     * suffix key -> claiming tool name and display name under {@code context}, in registration
     * order. Suffixes that add another modifier or start a sequence are excluded. Drives the
     * in-app keyboard's modifier hint popup.
     */
    @NonNull
    public Map<String, Hint> hintsForPrefix(@NonNull String prefix,
                                            @NonNull LauncherToolRegistry.ActionContext context) {
        Map<String, Hint> hints = new LinkedHashMap<>();
        Map<String, List<Claim>> table = bindings;
        if (prefix.startsWith(LEADER_HINT_PREFIX)) {
            table = canonicalBindings;
            prefix = Leader.CANONICAL_PREFIX + prefix.substring(LEADER_HINT_PREFIX.length());
        }
        for (Map.Entry<String, List<Claim>> entry : table.entrySet()) {
            String stroke = entry.getKey();
            if (!stroke.startsWith(prefix)) continue;
            String suffix = stroke.substring(prefix.length());
            // '>' rules out a longer sequence that merely starts with this prefix: under
            // "ctrl+alt+" the leader chord ctrl+alt+space>p is not a key you can press next.
            if (suffix.isEmpty() || suffix.indexOf('+') >= 0 || suffix.indexOf(' ') >= 0
                || suffix.indexOf('>') >= 0) continue;
            // Prefer the claim whose condition holds right now, but keep showing a configured
            // binding whose condition doesn't (splits off, nothing selected): the hint map
            // documents everything the config binds under the prefix, not just what would fire.
            Claim claim = firstHolding(entry.getValue(), context);
            if (claim == null) {
                for (Claim candidate : entry.getValue()) {
                    if (!"unmap".equals(candidate.toolName)) { claim = candidate; break; }
                }
            }
            if (claim == null || "unmap".equals(claim.toolName)) continue;
            hints.put(suffix, new Hint(claim.toolName, claim.label));
        }
        return hints;
    }

    /**
     * Who holds each single-stroke root binding as it is stored (leader-relative ones under
     * {@link Leader#CANONICAL_PREFIX}): stroke to the first claim that is not an unmap. Drives the
     * bindings page.
     */
    @NonNull
    public Map<String, Hint> holdersByStoredStroke() {
        return holders(canonicalBindings);
    }

    /** As {@link #holdersByStoredStroke}, keyed by the stroke as the leader in force is typed. */
    @NonNull
    public Map<String, Hint> holdersByTypedStroke() {
        return holders(bindings);
    }

    @NonNull
    private static Map<String, Hint> holders(@NonNull Map<String, List<Claim>> table) {
        Map<String, Hint> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<Claim>> entry : table.entrySet()) {
            if (entry.getKey().indexOf('>') >= 0) continue;
            for (Claim claim : entry.getValue()) {
                if ("unmap".equals(claim.toolName)) continue;
                out.put(entry.getKey(), new Hint(claim.toolName, claim.label));
                break;
            }
        }
        return Collections.unmodifiableMap(out);
    }

    /** The configured tmux-style prefix stroke, or null when the file declares none. */
    @Nullable
    public String getLeaderStroke() {
        return leaderStroke;
    }

    /** Strokes claimed twice under conditions that can both hold. */
    @NonNull
    public Map<String, List<String>> getConflicts() {
        return conflicts;
    }

    /** Non-fatal user-file diagnostics from the most recent reload. */
    @NonNull
    public List<String> getConfigErrors() {
        return configErrors;
    }

    /**
     * Effective (default plus user overrides) sequences that invoke a tool now, the user's own
     * first: a palette row shows the first, and a chord the user chose is the one they look for.
     */
    @NonNull
    public List<String> getStrokesForTool(@NonNull String toolName,
                                          @NonNull LauncherToolRegistry.ActionContext context) {
        List<String> configured = new ArrayList<>();
        List<String> defaults = new ArrayList<>();
        for (Map.Entry<String, List<Claim>> entry : bindings.entrySet()) {
            Claim claim = firstHolding(entry.getValue(), context);
            if (claim == null) continue;
            for (TerminalBindingConfig.Action action : claim.actions) {
                if (action.type == TerminalBindingConfig.ActionType.TOOL
                    && toolName.equals(action.value)) {
                    (claim.configured ? configured : defaults).add(entry.getKey());
                    break;
                }
            }
        }
        configured.addAll(defaults);
        return configured;
    }

    /**
     * Strokes bound to {@code toolName}, keyed by the value each one passes for
     * {@code argumentName}. {@link #getStrokesForTool} cannot answer this: one tool backs many
     * rows — every app row runs {@code app.launch} — and only the argument tells them apart, so a
     * row that advertised the tool's first stroke could promise a chord that launches a different
     * app. The first stroke wins per value, matching what the rest of the palette shows.
     */
    @NonNull
    public Map<String, String> getArgumentStrokesForTool(
            @NonNull String toolName, @NonNull String argumentName,
            @NonNull LauncherToolRegistry.ActionContext context) {
        Map<String, String> result = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, List<Claim>> entry : bindings.entrySet()) {
            Claim claim = firstHolding(entry.getValue(), context);
            if (claim == null) continue;
            for (TerminalBindingConfig.Action action : claim.actions) {
                if (action.type != TerminalBindingConfig.ActionType.TOOL
                    || !toolName.equals(action.value)) continue;
                String value = action.arguments.optString(argumentName, "");
                if (value.isEmpty() || result.containsKey(value)) continue;
                result.put(value, entry.getKey());
            }
        }
        return result;
    }

    /**
     * Whether {@code event} is typed under the leader, so a surface that keeps every other chord
     * for itself offers this one to the bindings first: the leader's modifiers held, the stroke
     * of a prefix leader, or any stroke while a sequence waits for its next key.
     */
    public synchronized boolean isLeaderStroke(@NonNull KeyEvent event) {
        if (!pendingStrokes.isEmpty()) return true;
        if (leader.chord != null && leader.chord.isPrefix())
            return leader.chord.spec().equals(strokeFor(event));
        return leader.held(event.isCtrlPressed(), event.isAltPressed(), event.isShiftPressed())
            != null;
    }

    /**
     * One key pressed under the Terl key: the leader-relative binding for it (in the current mode,
     * if one is on), whatever the leader is typed as. A key nothing is bound to is
     * {@link Step.Kind#NONE}: Terl takes a leader chord only when it is bound, so the caller sends
     * the key on without the Terl key, which no app ever receives. A binding that continues with
     * another key leaves the sequence pending, as typing the leader would.
     *
     * @param event the key with the modifiers held beside the Terl key (Shift), never the leader's
     */
    @NonNull
    public synchronized Step advanceLeaderKey(@NonNull KeyEvent event,
                                              @NonNull LauncherToolRegistry.ActionContext context) {
        pendingStrokes.clear();
        String key = keyToken(event.getKeyCode());
        if (key == null) return Step.none();
        String canonical = Leader.CANONICAL_PREFIX + (event.isShiftPressed() ? "shift+" : "") + key;
        String physical = leader.physicalSequence(canonical);
        String modeName = getCurrentMode();
        Map<String, List<Claim>> activePrefixes = modeName.isEmpty()
            ? prefixes : modalPrefixes.get(modeName);
        Claim prefix = firstHolding(activePrefixes == null ? null : activePrefixes.get(physical),
            context);
        if (prefix != null) {
            pendingStrokes.addAll(splitSequence(physical));
            return Step.pending(physical);
        }
        // The stored table, not the typed one: under a leader whose chord an app binding already
        // holds (Ctrl+Shift+V pastes), the Terl key still reaches the leader's binding.
        Map<String, List<Claim>> stored = modeName.isEmpty()
            ? canonicalBindings : modalCanonicalBindings.get(modeName);
        Claim exact = firstHolding(stored == null ? null : stored.get(canonical), context);
        // Unbound: the chord is not Terl's, so the key goes to whatever is in front (ADR 0042).
        if (exact == null) return Step.none();
        return Step.match(new Match(exact, argumentsFor(event.getKeyCode()), canonical, modeName));
    }

    /** Whether a multi-stroke binding is currently waiting for another key. */
    public synchronized boolean hasPendingSequence() {
        return !pendingStrokes.isEmpty();
    }

    /** Cancels a pending sequence. Returns true when there was one to cancel. */
    public synchronized boolean cancelPendingSequence() {
        if (pendingStrokes.isEmpty()) return false;
        pendingStrokes.clear();
        return true;
    }

    @NonNull
    public synchronized String getCurrentMode() {
        return modeStack.isEmpty() ? "" : modeStack.get(modeStack.size() - 1);
    }

    public synchronized long getCurrentModeTimeoutMillis() {
        TerminalBindingConfig.Mode mode = modes.get(getCurrentMode());
        return mode == null ? 0 : mode.timeoutMillis;
    }

    public synchronized boolean pushMode(@NonNull String mode) {
        if (!modes.containsKey(mode)) return false;
        pendingStrokes.clear();
        modeStack.add(mode);
        return true;
    }

    public synchronized boolean popMode() {
        pendingStrokes.clear();
        if (modeStack.isEmpty()) return false;
        modeStack.remove(modeStack.size() - 1);
        return true;
    }

    public synchronized boolean popCurrentModeOnTimeout() {
        return popMode();
    }

    public synchronized boolean clearModes() {
        pendingStrokes.clear();
        if (modeStack.isEmpty()) return false;
        modeStack.clear();
        return true;
    }

    /** Applies a mode's post-action policy without accidentally popping a newly pushed mode. */
    public synchronized boolean afterMatch(@NonNull Match match) {
        TerminalBindingConfig.Mode mode = modes.get(match.mode);
        if (mode == null || !mode.endOnAction || !match.mode.equals(getCurrentMode())) return false;
        return popMode();
    }

    /**
     * Feeds one key-down event to the multi-stroke state machine.
     *
     * <p>The caller owns the timeout so it can also update UI. A valid prefix is
     * consumed and reported as {@link Step.Kind#PENDING}. Escape and an unknown
     * continuation cancel and consume the sequence, matching kitty's default
     * {@code on_unknown=beep} behavior. Timeout cancellation discards buffered
     * keys, also matching kitty.
     */
    @NonNull
    public synchronized Step advance(@NonNull KeyEvent event,
                                     @NonNull LauncherToolRegistry.ActionContext context) {
        // A modifier on its own is never a continuation: it is how the *next* stroke is being
        // spelled. Reading it as an unknown key cancelled the sequence, which made "leader, then
        // Shift+key" impossible to type — the Shift press killed the leader before the key landed.
        if (isModifierKeyCode(event.getKeyCode())) return Step.none();

        if (!pendingStrokes.isEmpty() && event.getKeyCode() == KeyEvent.KEYCODE_ESCAPE) {
            pendingStrokes.clear();
            return Step.cancelled();
        }

        String stroke = strokeFor(event);
        if (stroke == null) {
            if (!pendingStrokes.isEmpty()) {
                pendingStrokes.clear();
                return Step.cancelled();
            }
            return Step.none();
        }

        List<String> candidateStrokes = new ArrayList<>(pendingStrokes.size() + 1);
        candidateStrokes.addAll(pendingStrokes);
        candidateStrokes.add(stroke);
        String candidate = joinSequence(candidateStrokes);

        String modeName = getCurrentMode();
        Map<String, List<Claim>> activeBindings = modeName.isEmpty()
            ? bindings : modalBindings.get(modeName);
        Map<String, List<Claim>> activePrefixes = modeName.isEmpty()
            ? prefixes : modalPrefixes.get(modeName);

        Claim exact = firstHolding(activeBindings == null ? null : activeBindings.get(candidate), context);
        Claim prefix = firstHolding(activePrefixes == null ? null : activePrefixes.get(candidate), context);
        if (prefix != null) {
            // A longer sequence wins over a same-prefix single action. This is
            // how a leader key remains useful; config validation reports the
            // shadowed exact mapping later rather than making the sequence dead.
            pendingStrokes.clear();
            pendingStrokes.addAll(candidateStrokes);
            return Step.pending(candidate);
        }
        if (exact != null) {
            pendingStrokes.clear();
            return Step.match(new Match(exact, argumentsFor(event.getKeyCode()), candidate, modeName));
        }
        if (!pendingStrokes.isEmpty()) {
            pendingStrokes.clear();
            return Step.cancelled();
        }
        if (!modeName.isEmpty()) {
            TerminalBindingConfig.Mode mode = modes.get(modeName);
            if (mode == null) return Step.passthrough();
            switch (mode.onUnknown) {
                case IGNORE: return Step.ignored();
                case PASSTHROUGH: return Step.passthrough();
                case END:
                    popMode();
                    return Step.cancelled();
                case BEEP:
                default: return Step.cancelled();
            }
        }
        return Step.none();
    }

    /** Whether a key code only ever modifies another key, and so can never end a sequence. */
    static boolean isModifierKeyCode(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_CTRL_LEFT:
            case KeyEvent.KEYCODE_CTRL_RIGHT:
            case KeyEvent.KEYCODE_ALT_LEFT:
            case KeyEvent.KEYCODE_ALT_RIGHT:
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
            case KeyEvent.KEYCODE_META_LEFT:
            case KeyEvent.KEYCODE_META_RIGHT:
            case KeyEvent.KEYCODE_SYM:
            case KeyEvent.KEYCODE_FUNCTION:
            case KeyEvent.KEYCODE_CAPS_LOCK:
            case KeyEvent.KEYCODE_NUM_LOCK:
            case KeyEvent.KEYCODE_SCROLL_LOCK:
                return true;
            default:
                return false;
        }
    }

    @Nullable
    private static Claim firstHolding(@Nullable List<Claim> claims,
                                      @NonNull LauncherToolRegistry.ActionContext context) {
        if (claims == null) return null;
        for (Claim claim : claims) {
            if (claim.condition.holds(context)) return claim;
        }
        return null;
    }

    /**
     * Resolves a key event against the current mode, or returns {@code null} when
     * nothing matches so the caller can pass the event through untouched.
     *
     * <p>Returns {@code null} immediately unless Ctrl and Alt are both held, so
     * ordinary typing never pays for a table lookup.
     */
    @Nullable
    public Match resolve(@NonNull KeyEvent event, @NonNull LauncherToolRegistry.ActionContext context) {
        String stroke = strokeFor(event);
        if (stroke == null) {
            return null;
        }
        String modeName = getCurrentMode();
        Map<String, List<Claim>> table = modeName.isEmpty() ? bindings : modalBindings.get(modeName);
        List<Claim> claims = table == null ? null : table.get(stroke);
        if (claims == null) {
            return null;
        }
        for (Claim claim : claims) {
            if (claim.condition.holds(context)) {
                return new Match(claim, argumentsFor(event.getKeyCode()), stroke, modeName);
            }
        }
        return null;
    }

    /** Builds the normalized stroke for an event, or null for an unmappable key code. */
    @Nullable
    static String strokeFor(@NonNull KeyEvent event) {
        String key = keyToken(event.getKeyCode());
        if (key == null) {
            return null;
        }
        StringBuilder stroke = new StringBuilder();
        if (event.isCtrlPressed()) stroke.append("ctrl+");
        if (event.isAltPressed()) stroke.append("alt+");
        if (event.isShiftPressed()) stroke.append("shift+");
        return stroke.append(key).toString();
    }

    /**
     * Arguments a stroke implies on its own: a direction for the arrow binds and a
     * zero-based index for the digit binds. One tool therefore covers a whole row
     * of keys instead of needing near-duplicate entries per key.
     */
    @NonNull
    private static JSONObject argumentsFor(int keyCode) {
        JSONObject arguments = new JSONObject();
        try {
            String direction = directionToken(keyCode);
            if (direction != null) {
                arguments.put("direction", direction);
            } else if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_9) {
                arguments.put("index", keyCode - KeyEvent.KEYCODE_1);
            }
        } catch (JSONException ignored) {
        }
        return arguments;
    }

    @Nullable
    private static String directionToken(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return "left";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "right";
            case KeyEvent.KEYCODE_DPAD_UP: return "up";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "down";
            default: return null;
        }
    }

    /**
     * Key code -> stroke token. Letters use physical US positions. Public so the keybind hint
     * board can name each drawn key the way a binding suffix would.
     */
    @Nullable
    /**
     * A normalized sequence as it is shown to the user: {@code ctrl+alt+space>p} reads
     * {@code Ctrl+Alt+Space  ›  P}. Lives beside the parsing it is the inverse of, rather than in
     * whichever surface happens to be displaying it.
     */
    @NonNull
    public static String displaySequence(@NonNull String normalizedSequence) {
        StringBuilder result = new StringBuilder();
        for (String stroke : normalizedSequence.split(">")) {
            if (result.length() > 0) result.append("  ›  ");
            String[] pieces = stroke.split("\\+");
            for (int i = 0; i < pieces.length; i++) {
                if (i > 0) result.append('+');
                String piece = pieces[i];
                if (piece.length() == 1) {
                    result.append(piece.toUpperCase(java.util.Locale.US));
                } else {
                    result.append(Character.toUpperCase(piece.charAt(0))).append(piece.substring(1));
                }
            }
        }
        return result.toString();
    }

    /** {@link KeyTokens#keyToken}: the stroke token for a key code, or null when none. */
    @Nullable
    public static String keyToken(int keyCode) {
        return KeyTokens.keyToken(keyCode);
    }

    /** {@link KeyTokens#tokenForChar}. */
    @NonNull
    public static String tokenForChar(char c) {
        return KeyTokens.tokenForChar(c);
    }

    /** {@link KeyTokens#keyCodeForToken}. */
    @Nullable
    public static Integer keyCodeForToken(@NonNull String token) {
        return KeyTokens.keyCodeForToken(token);
    }

    /**
     * Canonicalizes a declared binding string: modifier names are case-insensitive and always
     * appear in ctrl, alt, shift order, while <b>an upper-case letter is itself the Shift
     * modifier</b> — {@code Ctrl+Alt+R} is {@code ctrl+alt+shift+r} and {@code Ctrl+Alt+r} is
     * {@code ctrl+alt+r}, two different strokes that can hold two different actions.
     *
     * <p>Case used to be discarded wholesale, which made those two lines the same binding and left
     * a config file no way to say "the shifted one" other than spelling {@code shift+} out. Only a
     * single-character key is read this way; multi-character tokens ({@code Left}, {@code PageUp})
     * have no shifted spelling and keep folding to lower case.
     */
    @NonNull
    static String normalizeStrokeSpec(@NonNull String spec) {
        boolean ctrl = false, alt = false, shift = false;
        String key = "";
        for (String part : spec.trim().split("\\+")) {
            switch (part.toLowerCase(Locale.US)) {
                case "ctrl": case "control": ctrl = true; break;
                case "alt": alt = true; break;
                case "shift": shift = true; break;
                case "": break;
                default: key = part;
            }
        }
        if (key.length() == 1 && Character.isUpperCase(key.charAt(0))) shift = true;
        key = key.toLowerCase(Locale.US);
        StringBuilder normalized = new StringBuilder();
        if (ctrl) normalized.append("ctrl+");
        if (alt) normalized.append("alt+");
        if (shift) normalized.append("shift+");
        return normalized.append(key).toString();
    }

    /** Canonicalizes every stroke in a {@code key1>key2} binding. */
    @NonNull
    static String normalizeSequenceSpec(@NonNull String spec) {
        String[] raw = spec.trim().split(">", -1);
        List<String> normalized = new ArrayList<>(raw.length);
        for (String stroke : raw) {
            normalized.add(normalizeStrokeSpec(stroke));
        }
        return joinSequence(normalized);
    }

    static boolean isValidSequenceSpec(@NonNull String sequence) {
        List<String> strokes = splitSequence(sequence);
        if (strokes.isEmpty() || strokes.size() > 8) return false;
        for (String stroke : strokes) {
            if (!isValidStrokeSpec(stroke)) return false;
        }
        return true;
    }

    static boolean isValidStrokeSpec(@NonNull String stroke) {
        if (stroke.isEmpty() || stroke.indexOf('>') >= 0) return false;
        int separator = stroke.lastIndexOf('+');
        String key = separator >= 0 ? stroke.substring(separator + 1) : stroke;
        if (key.isEmpty()) return false;
        return keyCodeForToken(key) != null;
    }

    @NonNull
    private static List<String> splitSequence(@NonNull String sequence) {
        List<String> result = new ArrayList<>();
        Collections.addAll(result, sequence.split(">", -1));
        return result;
    }

    @NonNull
    private static String joinSequence(@NonNull List<String> strokes) {
        StringBuilder result = new StringBuilder();
        for (String stroke : strokes) {
            if (result.length() > 0) result.append('>');
            result.append(stroke);
        }
        return result.toString();
    }
}
