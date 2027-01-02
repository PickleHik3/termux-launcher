package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.launcherctl.StateRoutes;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingsApplier;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * The launcher as an agent's tool (ADR 0078 §4): its settings, found by words, read and changed.
 * A change is written through the registry and the applier, as Settings and launcherctl write it,
 * so a value the setting does not allow is refused; what was changed stands on the answer's card,
 * where Undo puts it back. The rest of the launcher the model drives with launcherctl in bash.
 */
public final class AssistantLauncherTool implements AgentTool {
    static final String NAME = "launcher";
    private static final String SEARCH = "settings_search";
    private static final String GET = "settings_get";
    private static final String SET = "settings_set";
    private static final int CHANGES_MOST = 8;

    @NonNull private final Supplier<SettingsRegistry> registry;
    @NonNull private final Supplier<SettingsApplier> applier;
    @NonNull private final AssistantCards cards;
    /** Keeps what it changes, for the way back; null where nobody does. */
    @Nullable private final AssistantChanges changes;

    AssistantLauncherTool(@NonNull Supplier<SettingsRegistry> registry, @NonNull Supplier<SettingsApplier> applier,
                          @NonNull AssistantCards cards) {
        this(registry, applier, cards, null);
    }

    AssistantLauncherTool(@NonNull Supplier<SettingsRegistry> registry, @NonNull Supplier<SettingsApplier> applier,
                          @NonNull AssistantCards cards, @Nullable AssistantChanges changes) {
        this.changes = changes;
        this.registry = registry;
        this.applier = applier;
        this.cards = cards;
    }

    @NonNull @Override public String name() {
        return NAME;
    }

    @NonNull @Override public String description() {
        return "The launcher's own settings (look, text size, dock, gestures, keyboard and the rest). "
            + SEARCH + " finds settings by words and says what each holds and allows; " + GET + " reads one by id; "
            + SET + " changes up to " + CHANGES_MOST + " at once, each an id and a value it allows, or up or down for one step. "
            + "Search before you set: never guess an id. Change only what the user asked for.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        JSONObject change = new JSONObject().put("type", "object")
            .put("properties", new JSONObject()
                .put("id", new JSONObject().put("type", "string"))
                .put("value", new JSONObject().put("type", "string").put("description", "the new value, or up or down")))
            .put("required", new JSONArray().put("id").put("value"));
        return new JSONObject().put("type", "object")
            .put("properties", new JSONObject()
                .put("action", new JSONObject().put("type", "string").put("enum", new JSONArray().put(SEARCH).put(GET).put(SET)))
                .put("query", new JSONObject().put("type", "string").put("description", SEARCH + ": what the setting is about, in a few words"))
                .put("id", new JSONObject().put("type", "string").put("description", GET + ": the setting's id"))
                .put("changes", new JSONObject().put("type", "array").put("items", change).put("description", SET + ": the changes")))
            .put("required", new JSONArray().put("action"));
    }

    @NonNull @Override public String consent() {
        return "settings";
    }

    @Nullable @Override public Risk besidesLauncher(@NonNull JSONObject args, @NonNull ToolContext context) {
        return SET.equals(args.optString("action")) ? Risk.READ : null;
    }

    /** A setting is the user's own, as a file of theirs is: changing it asks in Ask and Auto. */
    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        if (!SET.equals(args.optString("action"))) return Risk.READ;
        // A change the setting refuses is told to the model, not asked of the user.
        SettingsRegistry settings = registry.get();
        for (Asked asked : asked(args)) if (plan(settings, asked).change != null) return Risk.OVERWRITE;
        return Risk.READ;
    }

    /** What the user is asked about: each change as Settings names it, never an id. */
    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        String action = args.optString("action");
        if (!SET.equals(action)) {
            String about = SEARCH.equals(action) ? args.optString("query") : args.optString("id");
            return NAME + " " + action + (about.isEmpty() ? "" : " " + about);
        }
        SettingsRegistry settings = registry.get();
        StringBuilder out = new StringBuilder();
        for (Asked asked : asked(args)) {
            Planned planned = plan(settings, asked);
            // Only what would be changed, named as Settings names it.
            if (planned.change == null) continue;
            if (out.length() > 0) out.append('\n');
            out.append(item(planned.change).line());
        }
        return out.length() == 0 ? NAME + " " + action : out.toString();
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        SettingsRegistry settings = registry.get();
        switch (args.optString("action")) {
            case SEARCH:
                return search(settings, args.optString("query").trim());
            case GET:
                return get(settings, args.optString("id").trim());
            case SET:
                if (changes == null) return set(settings, asked(args), context.answerId);
                try {
                    return changes.by(context.chatId, context.answerId, () -> set(settings, asked(args), context.answerId));
                } catch (com.termux.app.state.LauncherStates.Unread e) {
                    return ToolResult.error(StateRoutes.NOT_NOW);
                }
            default:
                return ToolResult.error("action must be one of " + SEARCH + ", " + GET + ", " + SET + ".");
        }
    }

    @NonNull
    private static ToolResult search(@NonNull SettingsRegistry settings, @NonNull String query) {
        if (query.isEmpty()) return ToolResult.error("Missing argument: query");
        String found = found(settings, query);
        return ToolResult.ok(found.isEmpty()
            ? "No setting matches those words. Try others; `launcherctl config list` in bash prints every setting." : found);
    }

    /** The settings {@code query} is about, one a line with its id, what it holds and what it allows; "" for none. */
    @NonNull
    static String found(@NonNull SettingsRegistry settings, @NonNull String query) {
        AssistantSettingsTurn.Shortlist found = AssistantSettingsTurn.lookup(settings, query);
        StringBuilder out = new StringBuilder();
        for (AssistantSettingsTurn.Candidate each : found.offered) {
            out.append(line(each.declaration, each.current)).append('\n');
        }
        for (SettingDeclaration each : found.linked) {
            out.append(each.title).append(" | only the user can change this one, in Settings: tell them to search Settings for \"")
                .append(each.title).append("\"\n");
        }
        return out.toString();
    }

    @NonNull
    private static ToolResult get(@NonNull SettingsRegistry settings, @NonNull String id) {
        SettingDeclaration declaration = settings.declaration(id);
        if (declaration == null) return ToolResult.error("There is no setting " + id + ". Find it with " + SEARCH + ".");
        return ToolResult.ok(line(declaration, AssistantSettingsTurn.now(settings, declaration)));
    }

    @NonNull
    private ToolResult set(@NonNull SettingsRegistry settings, @NonNull List<Asked> asked, long answerId) {
        if (asked.isEmpty()) return ToolResult.error("Missing argument: changes, each with an id and a value.");
        if (asked.size() > CHANGES_MOST) return ToolResult.error("At most " + CHANGES_MOST + " changes at once. Nothing was changed.");
        StringBuilder out = new StringBuilder();
        List<SettingsCard.Item> written = new ArrayList<>();
        List<String> granted = new ArrayList<>();
        boolean refused = false;
        for (Asked one : asked) {
            Planned planned = plan(settings, one);
            if (planned.change != null || planned.already) granted.add(one.id);
            if (planned.already && AssistantCards.askedForToo(written, one.id) != written) {
                out.append(one.id).append(": changed already, as said above.\n");
                continue;
            }
            if (planned.change == null) {
                refused = true;
                out.append(one.id).append(": not changed. ").append(planned.why).append('\n');
                continue;
            }
            AssistantCards.Made made = AssistantCards.make(settings, applier.get(), one.id, planned.change.newValue);
            SettingsRegistry.Change change = made.outcome.change();
            if (change == null) {
                SettingsRegistry.Refusal refusal = made.outcome.refusal();
                refused = true;
                out.append(one.id).append(": not changed. ").append(refusal == null ? "It was refused." : refusal.reason).append('\n');
                continue;
            }
            for (SettingsCard.Item item : made.items) {
                if (!item.moved()) continue;
                if (item.along) out.append("With it: ");
                out.append(item.title).append(" (").append(item.id).append("): ").append(item.oldValue)
                    .append(" → ").append(item.newValue).append('\n');
            }
            if (change.missing != null) out.append(change.missing).append('\n');
            written = AssistantCards.joined(written, made.items);
        }
        // One that another change took where it was asked to go is on the card like the rest.
        for (String id : granted) written = AssistantCards.askedForToo(written, id);
        keep(answerId, written, granted);
        if (!written.isEmpty()) out.append("The user sees these on a card with Undo.");
        return refused && written.isEmpty() ? ToolResult.error(out.toString()) : ToolResult.ok(out.toString());
    }

    /** Adds what was written to the answer's card, the one Undo reads, and lists there what {@code granted} asked for. */
    private void keep(long answerId, @NonNull List<SettingsCard.Item> written, @NonNull List<String> granted) {
        SettingsCard held = cards.get(answerId);
        boolean goesOn = held != null && held.kind == SettingsCard.Kind.CHANGES && held.state() == SettingsCard.State.APPLIED;
        List<SettingsCard.Item> before = goesOn ? held.items : new ArrayList<>();
        List<SettingsCard.Item> items = AssistantCards.joined(before, written);
        for (String id : granted) items = AssistantCards.askedForToo(items, id);
        if (items.equals(before)) return;
        cards.put(answerId, SettingsCard.restore(SettingsCard.Kind.CHANGES, SettingsCard.State.APPLIED, items, new ArrayList<>()));
    }

    private static final class Asked {
        final String id;
        final String value;

        Asked(String id, String value) {
            this.id = id;
            this.value = value;
        }
    }

    /** What a change would come to, unwritten: the change, or why there is none. */
    private static final class Planned {
        @Nullable final SettingsRegistry.Change change;
        @NonNull final String why;
        /** There is none because the setting holds that value. */
        final boolean already;

        Planned(@Nullable SettingsRegistry.Change change, @NonNull String why) {
            this(change, why, false);
        }

        Planned(@Nullable SettingsRegistry.Change change, @NonNull String why, boolean already) {
            this.change = change;
            this.why = why;
            this.already = already;
        }
    }

    @NonNull
    private static List<Asked> asked(@NonNull JSONObject args) {
        List<Asked> out = new ArrayList<>();
        JSONArray changes = args.optJSONArray("changes");
        if (changes == null && args.has("id") && args.has("value")) {
            // The one change sent bare.
            out.add(new Asked(args.optString("id").trim(), String.valueOf(args.opt("value")).trim()));
            return out;
        }
        for (int i = 0; changes != null && i < changes.length(); i++) {
            JSONObject each = changes.optJSONObject(i);
            if (each == null || !each.has("id") || !each.has("value")) continue;
            out.add(new Asked(each.optString("id").trim(), String.valueOf(each.opt("value")).trim()));
        }
        return out;
    }

    @NonNull
    private static Planned plan(@NonNull SettingsRegistry settings, @NonNull Asked asked) {
        SettingDeclaration d = settings.declaration(asked.id);
        // What the user sees: a switch another one holds off is off, and turning it on is a change.
        String old = settings.shown(asked.id);
        if (d == null || old == null) return new Planned(null, "There is no such setting: find it with " + SEARCH + ".");
        if (!d.mayOffer) {
            return new Planned(null, "Only the user can change this one, in Settings: tell them to search Settings for \"" + d.title + "\".");
        }
        String value = asked.value.toLowerCase(Locale.ROOT);
        String next;
        if (!d.choices.contains(value) && (value.equals("up") || value.equals("down"))) {
            SettingsRegistry.Change step = settings.previewStep(d.id, value.equals("up")
                ? SettingsRegistry.Direction.UP : SettingsRegistry.Direction.DOWN).change();
            if (step == null) return new Planned(null, "It is already at its end. It holds " + old + ".");
            next = step.newValue;
        } else {
            next = d.kind == SettingDeclaration.Kind.INTEGER && value.endsWith("%") ? value.substring(0, value.length() - 1).trim() : value;
            SettingsRegistry.Refusal refusal = settings.check(d.id, next);
            if (refusal != null) return new Planned(null, refusal.reason + " It takes " + AssistantSettingsTurn.allowed(d) + ".");
            String stored = settings.canonical(d.id, next);
            if (stored != null) next = stored;
        }
        if (old.equals(next)) return new Planned(null, "It already holds " + old + ".", true);
        return new Planned(new SettingsRegistry.Change(d, old, next), "");
    }

    @NonNull
    private static SettingsCard.Item item(@NonNull SettingsRegistry.Change change) {
        return new SettingsCard.Item(change.id, change.declaration.title, change.oldValue, change.newValue,
            AssistantSettingsTurn.label(change.declaration, change.oldValue),
            AssistantSettingsTurn.label(change.declaration, change.newValue));
    }

    @NonNull
    private static String line(@NonNull SettingDeclaration d, @NonNull String value) {
        return d.id + " | " + d.title + (d.summary.isEmpty() ? "" : " - " + d.summary) + " | "
            + AssistantSettingsTurn.allowed(d) + " | now: " + value
            + (d.mayOffer ? "" : " | only the user can change this one, in Settings");
    }
}
