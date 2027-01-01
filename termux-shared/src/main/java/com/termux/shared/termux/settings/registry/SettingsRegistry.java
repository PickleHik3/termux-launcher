package com.termux.shared.termux.settings.registry;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The one list of the launcher's settings. Every door (launcherctl, and later Settings rows, the
 * Appearance editor, restore and the Assistant) reads and saves a setting through it. Storage does
 * not move: it reads and writes the stores and keys the settings already use, through
 * {@link SettingStore}. Constructing one costs nothing; its index builds on the first lookup.
 */
public final class SettingsRegistry {

    /** A settings file's word for "put this surface's own value back on Global". */
    public static final String FOLLOW = "follow";
    /** A settings file's word for "reset this setting"; never a value of its own. */
    public static final String DEFAULT = "default";

    @NonNull private final SettingStore.Stores mStores;
    @NonNull private final List<SettingDeclaration> mDeclarations;
    @NonNull private final List<SettingAdapter> mAdapters;
    @Nullable private final Veto mVeto;
    @Nullable private final ByHand mByHand;
    @Nullable private Map<String, SettingDeclaration> mIndex;

    /**
     * Refuses a value the declaration allows but this build or phone cannot run (Wayland without
     * the Wayland host), so every door refuses it as it refuses a value outside the range.
     */
    public interface Veto {
        /** The refusal for {@code value}, a name or digits the declaration allows; null to allow it. */
        @Nullable
        Refusal refuse(@NonNull SettingDeclaration declaration, @NonNull String value);
    }

    /**
     * What a setting changed by hand takes with it: a switch that others hold off, or that needs
     * another, turns those too, so it does what it says. Asked only for a value other than the one
     * the setting shows, as a row can only be flipped away from where it stands. {@link #set} asks it for every door alike
     * (a Settings row, launcherctl, the Assistant); {@link #setAlone} does not ask.
     */
    public interface ByHand {
        /**
         * The other settings that have to move for {@code value} to hold, by id, in the order to save
         * them; null for a setting that moves no other, whatever its value. Writes nothing.
         */
        @Nullable
        Map<String, String> along(@NonNull SettingDeclaration declaration, @NonNull String value);

        /** A setting that may move others is about to be saved: whatever stands in its way that is no setting goes. */
        void saving(@NonNull SettingDeclaration declaration, @NonNull String value);

        /** What {@code id} reads as in Settings while it holds {@code held}: off where another holds it off. */
        @NonNull
        default String shown(@NonNull SettingDeclaration declaration, @NonNull String held) {
            return held;
        }

        /** The settings that may read otherwise in Settings once this one changes, whether or not they are saved with it. */
        @NonNull
        default List<String> shownWith(@NonNull SettingDeclaration declaration) {
            return Collections.emptyList();
        }

        /**
         * What the phone still has to give before {@code value} shows, as a sentence for whoever
         * changed it away from Settings; null when nothing is missing.
         */
        @Nullable
        default String missing(@NonNull SettingDeclaration declaration, @NonNull String value) {
            return null;
        }
    }

    /** The launcher's declarations ({@link SettingDeclarations#ALL}) over {@code stores}. */
    public SettingsRegistry(@NonNull SettingStore.Stores stores) {
        this(stores, SettingDeclarations.ALL);
    }

    public SettingsRegistry(@NonNull SettingStore.Stores stores,
                            @NonNull List<SettingDeclaration> declarations) {
        this(stores, declarations, Collections.emptyList());
    }

    /** As above, and {@code adapters} answer for the ids the declarations do not name. */
    public SettingsRegistry(@NonNull SettingStore.Stores stores,
                            @NonNull List<SettingDeclaration> declarations,
                            @NonNull List<SettingAdapter> adapters) {
        this(stores, declarations, adapters, null);
    }

    /** As above, and {@code veto} refuses the declared values this build or phone cannot run. */
    public SettingsRegistry(@NonNull SettingStore.Stores stores,
                            @NonNull List<SettingDeclaration> declarations,
                            @NonNull List<SettingAdapter> adapters, @Nullable Veto veto) {
        this(stores, declarations, adapters, veto, null);
    }

    /** As above, and {@code byHand} says what a setting changed by hand takes with it. */
    public SettingsRegistry(@NonNull SettingStore.Stores stores,
                            @NonNull List<SettingDeclaration> declarations,
                            @NonNull List<SettingAdapter> adapters, @Nullable Veto veto,
                            @Nullable ByHand byHand) {
        mStores = stores;
        mDeclarations = declarations;
        mAdapters = adapters;
        mVeto = veto;
        mByHand = byHand;
        mAliases = new SettingAliases(stores, this);
    }

    /** The retired ids that still read and write the setting they were folded into. */
    @NonNull private final SettingAliases mAliases;

    /** The declaration {@code id} names, or null for an unknown id. */
    @Nullable
    public synchronized SettingDeclaration declaration(@Nullable String id) {
        if (mIndex == null) {
            Map<String, SettingDeclaration> index = new HashMap<>();
            for (SettingDeclaration each : mDeclarations) index.put(each.id, each);
            mIndex = index;
        }
        if (id == null) return null;
        SettingDeclaration own = mIndex.get(id);
        if (own != null) return own;
        // A retired id answers only where the setting it stands for is declared.
        SettingDeclaration alias = mAliases.declaration(id);
        if (alias == SettingDeclarations.BAR_MARGIN && mIndex.containsKey(SettingDeclarations.WINDOWS_GAP.id))
            return alias;
        for (SettingAdapter adapter : mAdapters) {
            SettingDeclaration adapted = adapter.declaration(id);
            if (adapted != null) return adapted;
        }
        return null;
    }

    /** The adapter answering for {@code declaration}, or null when the registry's own does. */
    @Nullable
    private SettingAdapter adapterOf(@NonNull SettingDeclaration declaration) {
        if (mAliases.declaration(declaration.id) == declaration) return mAliases;
        if (mIndex != null && mIndex.get(declaration.id) == declaration) return null;
        for (SettingAdapter adapter : mAdapters) {
            if (adapter.declaration(declaration.id) != null) return adapter;
        }
        return null;
    }

    /** {@code declaration}'s value as text, through its adapter or alias when it has one. */
    @NonNull
    private String valueOf(@NonNull SettingDeclaration declaration) {
        SettingAdapter adapter = adapterOf(declaration);
        return adapter == null ? read(declaration) : adapter.get(declaration);
    }

    /**
     * Whether {@code id} holds a value of its own: false for one that follows a default the phone
     * decides or only names other settings ({@link SettingAdapter#overrides}), and for an unknown id.
     */
    public boolean holdsOwn(@Nullable String id) {
        SettingDeclaration declaration = declaration(id);
        if (declaration == null) return false;
        SettingAdapter adapter = adapterOf(declaration);
        return adapter == null || adapter.overrides(declaration);
    }

    /** The current value of {@code id} as text, or null for an unknown id. */
    @Nullable
    public String get(@Nullable String id) {
        SettingDeclaration declaration = declaration(id);
        if (declaration == null) return null;
        SettingAdapter adapter = adapterOf(declaration);
        return adapter == null ? read(declaration) : adapter.get(declaration);
    }

    /**
     * The user changes {@code id} to {@code value} (an integer's digits, a choice's name in any
     * case), whichever door they do it at: saves what the change takes with it ({@link ByHand}) and
     * then the value. A {@link Change} with the old and new value, what moved {@link Change#along
     * along} and what is still {@link Change#missing missing}, or a {@link Refusal} that writes nothing.
     */
    @NonNull
    public Outcome set(@Nullable String id, @Nullable String value) {
        SettingDeclaration declaration = mByHand == null ? null : declaration(id);
        String word = wordOf(id, value);
        if (declaration == null || word.equals(FOLLOW) || word.equals(DEFAULT)) return setAlone(id, value);
        List<Change> moved = new ArrayList<>();
        Map<String, String> along = mByHand.along(declaration, word);
        if (along != null && !word.equals(shown(id))) {
            Refusal refusal = check(id, value);
            if (refusal != null) return refusal;
            mByHand.saving(declaration, word);
            for (Map.Entry<String, String> each : along.entrySet()) {
                Change change = setAlone(each.getKey(), each.getValue()).change();
                if (change != null && change.changed()) moved.add(change);
            }
        }
        Outcome outcome = setAlone(id, value);
        Change change = outcome.change();
        if (change == null) return outcome;
        String missing = mByHand.missing(declaration, word);
        return moved.isEmpty() && missing == null ? change
            : new Change(change.declaration, change.oldValue, change.newValue, moved, missing);
    }

    /** What the phone still has to give before what {@code id} holds shows, as {@link ByHand#missing} says it; null for nothing. */
    @Nullable
    public String missing(@Nullable String id) {
        SettingDeclaration declaration = mByHand == null ? null : declaration(id);
        return declaration == null ? null : mByHand.missing(declaration, valueOf(declaration));
    }

    /**
     * The value of {@code id} as Settings shows it: what it holds ({@link #get}), or off where
     * another setting holds it off. Null for an unknown id.
     */
    @Nullable
    public String shown(@Nullable String id) {
        SettingDeclaration declaration = declaration(id);
        if (declaration == null) return null;
        String held = valueOf(declaration);
        return mByHand == null ? held : mByHand.shown(declaration, held);
    }

    /** What the settings that may move on the screen with {@code id} read as in Settings now, by id, in the order of that page. */
    @NonNull
    public Map<String, String> shownWith(@Nullable String id) {
        SettingDeclaration declaration = mByHand == null ? null : declaration(id);
        Map<String, String> shown = new LinkedHashMap<>();
        if (declaration != null) for (String each : mByHand.shownWith(declaration)) shown.put(each, shown(each));
        return shown;
    }

    /** What {@link #set} would move besides {@code id} itself, without saving. */
    @NonNull
    public List<Change> previewAlong(@Nullable String id, @Nullable String value) {
        SettingDeclaration declaration = mByHand == null ? null : declaration(id);
        String word = wordOf(id, value);
        if (declaration == null || word.equals(FOLLOW) || word.equals(DEFAULT)) return Collections.emptyList();
        Map<String, String> along = mByHand.along(declaration, word);
        if (along == null || word.equals(shown(id)) || check(id, word) != null) return Collections.emptyList();
        List<Change> moves = new ArrayList<>();
        for (Map.Entry<String, String> each : along.entrySet()) {
            SettingDeclaration other = declaration(each.getKey());
            if (other == null) continue;
            Change change = new Change(other, valueOf(other), each.getValue());
            if (change.changed()) moves.add(change);
        }
        return moves;
    }

    /** {@code value} as it would be stored, or as written where its adapter reads it its own way. */
    @NonNull
    private String wordOf(@Nullable String id, @Nullable String value) {
        String stored = canonical(id, value);
        if (stored != null) return stored;
        return value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Saves {@code value} to {@code id}'s store and nothing else: a settings file, which says every
     * value it means, and an Undo. A {@link Change} with the old and new value, or a {@link Refusal}
     * that writes nothing. Undo is {@code setAlone(change.id, change.oldValue)}, or {@link #FOLLOW}
     * where {@link #follows} was true before.
     */
    @NonNull
    public Outcome setAlone(@Nullable String id, @Nullable String value) {
        SettingDeclaration declaration = declaration(id);
        if (declaration == null) return unknown(id);
        String word = value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
        if (word.equals(FOLLOW)) return follow(declaration);
        if (word.equals(DEFAULT)) {
            SettingAdapter owner = adapterOf(declaration);
            return owner != null ? owner.reset(declaration)
                : setValue(declaration, declaration.defaultValue());
        }
        return setValue(declaration, value);
    }

    @NonNull
    private Outcome setValue(@NonNull SettingDeclaration declaration, @Nullable String value) {
        SettingAdapter adapter = adapterOf(declaration);
        if (adapter != null) return adapter.set(declaration, value == null ? "" : value);
        String normal = normalized(declaration, value);
        if (normal == null) return outside(declaration);
        Refusal vetoed = vetoed(declaration, normal);
        return vetoed != null ? vetoed : write(declaration, normal);
    }

    @Nullable
    private Refusal vetoed(@NonNull SettingDeclaration declaration, @NonNull String normal) {
        return mVeto == null ? null : mVeto.refuse(declaration, normal);
    }

    /**
     * What {@link #set} would refuse, without saving: the Refusal for an unknown id or a value
     * outside the range or choices, else null.
     */
    @Nullable
    public Refusal check(@Nullable String id, @Nullable String value) {
        SettingDeclaration declaration = declaration(id);
        if (declaration == null) return unknown(id);
        String word = value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
        SettingAdapter adapter = adapterOf(declaration);
        if (word.equals(FOLLOW)) {
            return canFollow(declaration) ? adapter.checkFollow(declaration) : cannotFollow(declaration);
        }
        if (word.equals(DEFAULT) && adapter != null) return adapter.checkReset(declaration);
        String plain = word.equals(DEFAULT) ? declaration.defaultValue() : value;
        if (adapter != null) return adapter.check(declaration, plain == null ? "" : plain);
        String normal = normalized(declaration, plain);
        return normal == null ? outside(declaration) : vetoed(declaration, normal);
    }

    /**
     * The value {@link #set} would store for {@code value}: a retired choice name as the choice it
     * now means (Depth as Slide), a number as written. Null for an unknown id, a value outside
     * the range or choices, and a setting whose adapter reads values its own way.
     */
    @Nullable
    public String canonical(@Nullable String id, @Nullable String value) {
        SettingDeclaration declaration = declaration(id);
        if (declaration == null || adapterOf(declaration) != null) return null;
        return normalized(declaration, value);
    }

    /** Whether {@code id}'s value is its own to put back on what it follows. */
    public boolean canFollow(@Nullable String id) {
        SettingDeclaration declaration = declaration(id);
        return declaration != null && canFollow(declaration);
    }

    private boolean canFollow(@NonNull SettingDeclaration declaration) {
        SettingAdapter adapter = adapterOf(declaration);
        return adapter != null && adapter.canFollow(declaration);
    }

    /** Whether {@code id} can follow and does now, so its value is not its own. */
    public boolean follows(@Nullable String id) {
        SettingDeclaration declaration = declaration(id);
        if (declaration == null || !canFollow(declaration)) return false;
        SettingAdapter adapter = adapterOf(declaration);
        return adapter != null && !adapter.overrides(declaration);
    }

    @NonNull
    private Outcome follow(@NonNull SettingDeclaration declaration) {
        if (!canFollow(declaration)) return cannotFollow(declaration);
        SettingAdapter adapter = adapterOf(declaration);
        return adapter.follow(declaration);
    }

    @NonNull
    private static Refusal cannotFollow(@NonNull SettingDeclaration declaration) {
        return new Refusal(declaration.id + " has no Global to follow", null);
    }

    /** {@code value} as the declaration holds it (digits, or a choice's name), or null if outside. */
    @Nullable
    private static String normalized(@NonNull SettingDeclaration declaration, @Nullable String value) {
        String text = value == null ? "" : value.trim();
        if (declaration.kind == SettingDeclaration.Kind.INTEGER) {
            Integer number = parseInteger(text);
            if (number == null || number < declaration.min || number > declaration.max) return null;
            return String.valueOf(number);
        }
        return declaration.parseChoice(text);
    }

    /** Which way {@link #step} moves. */
    public enum Direction { UP, DOWN }

    /**
     * Moves an ordered setting one step from its current value: an integer by its step, an ordered
     * choice to the next name. Refused at either end, for a choice with no order and for an
     * unknown id. An integer an adapter answers for steps through that adapter.
     */
    @NonNull
    public synchronized Outcome step(@Nullable String id, @NonNull Direction direction) {
        Outcome next = previewStep(id, direction);
        Change change = next.change();
        if (change == null) return next;
        return adapterOf(change.declaration) != null ? setValue(change.declaration, change.newValue)
            : write(change.declaration, change.newValue);
    }

    /**
     * What {@link #step} would do, without writing it: the Change it would make, or the Refusal it
     * would give. The Assistant shows a step on a card before anything is saved.
     */
    @NonNull
    public synchronized Outcome previewStep(@Nullable String id, @NonNull Direction direction) {
        SettingDeclaration declaration = declaration(id);
        if (declaration == null) return unknown(id);
        SettingAdapter adapter = adapterOf(declaration);
        if (adapter != null && declaration.kind != SettingDeclaration.Kind.INTEGER)
            return new Refusal(declaration.id + " has no step; set it to a value",
                declaration.allowed());
        if ((declaration.kind == SettingDeclaration.Kind.CHOICE
            || declaration.kind == SettingDeclaration.Kind.BOOLEAN) && !declaration.ordered)
            return new Refusal(declaration.id + " has no order; it is one of "
                + declaration.allowed(), declaration.allowed());
        String current = adapter == null ? read(declaration) : adapter.get(declaration);
        boolean up = direction == Direction.UP;
        String next;
        String uneven = adapter == null ? null : adapter.nextStep(declaration, current, up);
        if (uneven != null) {
            next = uneven;
        } else if (declaration.kind == SettingDeclaration.Kind.INTEGER) {
            int value;
            try {
                value = Integer.parseInt(current.trim());
            } catch (NumberFormatException e) {
                return new Refusal(declaration.id + " has no step; set it to a value",
                    declaration.allowed());
            }
            next = String.valueOf(declaration.clamp(up ? value + declaration.step
                : value - declaration.step));
        } else {
            int index = declaration.choices.indexOf(current) + (up ? 1 : -1);
            next = index < 0 || index >= declaration.choices.size() ? current
                : declaration.choices.get(index);
        }
        if (next.equals(current)) {
            return new Refusal(declaration.id + " is already at its " + (up ? "highest" : "lowest")
                + ", " + current, declaration.allowed());
        }
        // An adapter may hold a narrower range than the declaration (font sizes follow the density).
        Refusal refused = adapter == null ? null : adapter.check(declaration, next);
        if (refused != null) {
            return new Refusal(declaration.id + " is already at its " + (up ? "highest" : "lowest")
                + ", " + current, refused.allowed);
        }
        return new Change(declaration, current, next);
    }

    /** One declaration and its current value, as {@link #list} answers it. */
    public static final class Entry {
        @NonNull public final SettingDeclaration declaration;
        @NonNull public final String value;

        Entry(@NonNull SettingDeclaration declaration, @NonNull String value) {
            this.declaration = declaration;
            this.value = value;
        }
    }

    /** Every declaration with its current value, in declaration order. */
    @NonNull
    public List<Entry> list() {
        List<Entry> entries = new ArrayList<>(mDeclarations.size());
        for (SettingDeclaration each : mDeclarations) entries.add(new Entry(each, valueOf(each)));
        for (SettingAdapter adapter : mAdapters) {
            for (SettingDeclaration each : adapter.declarations()) {
                if (!adapter.removed(each)) entries.add(new Entry(each, adapter.get(each)));
            }
        }
        return entries;
    }

    /**
     * What a settings file is built from: each setting, with {@code follow} in place of the value
     * for each surface setting that follows Global, so an apply leaves it following.
     */
    @NonNull
    public List<Entry> exportedForFile() {
        List<Entry> entries = new ArrayList<>();
        for (SettingDeclaration each : mDeclarations) {
            if (each.exported) entries.add(new Entry(each, valueOf(each)));
        }
        for (SettingAdapter adapter : mAdapters) {
            for (SettingDeclaration each : adapter.declarations()) {
                if (!each.exported) continue;
                if (adapter.overrides(each)) entries.add(new Entry(each, valueForFile(adapter, each)));
                else if (adapter.canFollow(each)) entries.add(new Entry(each, FOLLOW));
            }
        }
        return entries;
    }

    /** Writes {@code value}, already checked against the declaration, and answers the Change. */
    @NonNull
    private synchronized Outcome write(@NonNull SettingDeclaration declaration, @NonNull String value) {
        String old = read(declaration);
        if (!old.equals(value)) {
            SettingStore store = mStores.store(declaration.store);
            if (declaration.kind == SettingDeclaration.Kind.INTEGER) {
                store.putInt(declaration.key, Integer.parseInt(value));
            } else if (declaration.kind == SettingDeclaration.Kind.BOOLEAN) {
                store.putBoolean(declaration.key, Boolean.parseBoolean(value));
            } else {
                int index = declaration.choices.indexOf(value);
                store.putString(declaration.key,
                    index < 0 ? value : declaration.storedChoices.get(index));
            }
            // A store that could not keep the value (a file that would not write) is a refusal,
            // so a settings file never counts a line as saved that is not.
            if (!read(declaration).equals(value)) {
                return new Refusal(declaration.id + " could not be saved", null);
            }
        }
        return new Change(declaration, old, value);
    }

    /** An adapter's value as a file writes it: {@code default} for a line kept only to be taken away. */
    @NonNull
    private static String valueForFile(@NonNull SettingAdapter adapter, @NonNull SettingDeclaration each) {
        return adapter.removed(each) ? DEFAULT : adapter.get(each);
    }

    /**
     * A settings file starts on this thread: every adapter is told ({@link SettingAdapter#beginFile}),
     * so the lines that follow may gather on its draft. Always pair it with {@link #endFile}.
     */
    public void beginFile() {
        for (SettingAdapter adapter : mAdapters) adapter.beginFile();
    }

    /**
     * Every line of the file is in: each adapter judges, and when {@code save} saves, its batch.
     * The first refusal, or null. Adapters are asked in order, so only one may keep a batch that
     * can fail on saving (one already saved cannot be taken back).
     */
    @Nullable
    public Refusal finishFile(boolean save) {
        for (SettingAdapter adapter : mAdapters) {
            Refusal refusal = adapter.finishFile(save);
            if (refusal != null) return refusal;
        }
        return null;
    }

    /** The file is over on this thread: what an adapter gathered and did not save is dropped. */
    public void endFile() {
        for (SettingAdapter adapter : mAdapters) adapter.endFile();
    }

    /** The refusal for an id no declaration or adapter names; every door words it the same. */
    @NonNull
    public static Refusal unknown(@Nullable String id) {
        return new Refusal("no setting is called \"" + id + "\"", null);
    }

    @NonNull
    private static Refusal outside(@NonNull SettingDeclaration declaration) {
        String allowed = declaration.allowed();
        return new Refusal(declaration.id
            + (declaration.kind == SettingDeclaration.Kind.INTEGER ? " is " : " is one of ")
            + allowed, allowed);
    }

    @Nullable
    private static Integer parseInteger(@NonNull String text) {
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @NonNull
    private String read(@NonNull SettingDeclaration declaration) {
        SettingStore store = mStores.store(declaration.store);
        if (declaration.kind == SettingDeclaration.Kind.INTEGER)
            return String.valueOf(declaration.clamp(
                store.getInt(declaration.key, declaration.defaultInt)));
        if (declaration.kind == SettingDeclaration.Kind.BOOLEAN)
            return String.valueOf(store.getBoolean(declaration.key,
                Boolean.parseBoolean(declaration.defaultValue())));
        return declaration.choiceForStored(store.getString(declaration.key));
    }

    /** What a save answers: a {@link Change} or a {@link Refusal}. */
    public abstract static class Outcome {
        Outcome() {}

        /** This outcome as a Change, or null when it was refused. */
        @Nullable
        public Change change() {
            return this instanceof Change ? (Change) this : null;
        }

        /** This outcome as a Refusal, or null when it was saved. */
        @Nullable
        public Refusal refusal() {
            return this instanceof Refusal ? (Refusal) this : null;
        }
    }

    /** A save that went through: the setting, its value before and its value now, as text. */
    public static final class Change extends Outcome {
        @NonNull public final SettingDeclaration declaration;
        @NonNull public final String id;
        @NonNull public final String oldValue;
        @NonNull public final String newValue;
        /** The other settings that moved with it, in the order they were saved; empty for most. */
        @NonNull public final List<Change> along;
        /** What the phone still has to give before it shows, as a sentence; null for most. */
        @Nullable public final String missing;

        public Change(@NonNull SettingDeclaration declaration, @NonNull String oldValue,
               @NonNull String newValue) {
            this(declaration, oldValue, newValue, Collections.emptyList(), null);
        }

        public Change(@NonNull SettingDeclaration declaration, @NonNull String oldValue,
               @NonNull String newValue, @NonNull List<Change> along, @Nullable String missing) {
            this.declaration = declaration;
            this.id = declaration.id;
            this.oldValue = oldValue;
            this.newValue = newValue;
            this.along = Collections.unmodifiableList(along);
            this.missing = missing;
        }

        /** Whether the value moved; a save of the value already held writes nothing. */
        public boolean changed() {
            return !oldValue.equals(newValue);
        }
    }

    /** A save that was refused and wrote nothing: why, and what the value may be. */
    public static final class Refusal extends Outcome {
        @NonNull public final String reason;
        /** The allowed range or choices ({@code 80–150}); null when the id itself is unknown. */
        @Nullable public final String allowed;

        public Refusal(@NonNull String reason, @Nullable String allowed) {
            this.reason = reason;
            this.allowed = allowed;
        }
    }
}
