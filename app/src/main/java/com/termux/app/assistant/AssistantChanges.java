package com.termux.app.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.app.fragments.settings.trmx.TrmxSettings;
import com.termux.app.state.LauncherStates;
import com.termux.app.state.SavedStates;
import com.termux.app.state.Setup;
import com.termux.shared.termux.settings.preferences.LookGrid;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What the chats change of the launcher (ADR 0107): whatever a chat does it with, the launcher is saved before, the change
 * stands on the answer's card, and Undo there, or Put everything back, has the launcher as it was.
 */
public final class AssistantChanges implements LauncherStates.Heard {
    private static final String LOG_TAG = "AssistantChanges";
    /** In the ids of a card's lines that are no settings. */
    private static final String DOCK = "dock/all", LAYOUT = "layout/", FILE = "file/", OTHER = "main/other", PROPERTIES = "file/.termux/termux.properties";

    /** Told on the main thread of what putting back came to. */
    interface After {
        void done(@NonNull LauncherStates.Back back);
    }

    @SuppressLint("StaticFieldLeak") @Nullable private static AssistantChanges shared;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(run -> {
        Thread thread = new Thread(run, "assistant-changes");
        thread.setDaemon(true);
        return thread;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    @NonNull private final LauncherStates states;
    @NonNull private final AssistantCards cards;
    /** The newest answer of each chat: a command it left running changes things in its name. */
    private final Map<Long, Long> newest = new ConcurrentHashMap<>();
    /** Hears that the card of an answer is another one: the chat and the answer. */
    @NonNull private volatile java.util.function.BiConsumer<Long, Long> onCard = (chat, answer) -> { };

    @NonNull
    public static synchronized AssistantChanges of(@NonNull Context context) {
        if (shared == null) {
            shared = new AssistantChanges(LauncherStates.of(context), AssistantCards.shared());
            LauncherStates.of(context).hear(shared);
        }
        return shared;
    }

    @VisibleForTesting
    AssistantChanges(@NonNull LauncherStates states, @NonNull AssistantCards cards) {
        this.states = states;
        this.cards = cards;
    }

    void setOnCard(@NonNull java.util.function.BiConsumer<Long, Long> told) {
        onCard = told;
    }

    // ---- while a chat changes something ----

    /** {@code answer} is the one {@code chat} is making. */
    void answers(long chat, long answer) {
        newest.put(chat, answer);
    }

    /** Does {@code work}, which may change the launcher, for {@code answer} of {@code chat}. */
    @WorkerThread
    <T> T by(long chat, long answer, @NonNull Callable<T> work) throws Exception {
        return states.by(chat, answer, false, work);
    }

    /** Does {@code work}, a command, for the chat {@code caller} works for; for no chat's it only does it. {@code pictures}: it may set a wallpaper. */
    @WorkerThread
    static <T> T byCommand(@NonNull Context context, @Nullable String caller, boolean pictures, @NonNull Callable<T> work) throws Exception {
        AssistantShells.Behind behind = caller == null || caller.isEmpty() ? null : AssistantShells.shared().behind(caller);
        // It may be a chat's: then the launcher is saved first.
        if (behind == null && caller != null && !caller.isEmpty()) throw new LauncherStates.Unread(null);
        long chat = behind == null || behind.usersOwn ? 0L : LauncherctlCheck.chat(behind, caller);
        if (chat <= 0L) return work.call();
        AssistantChanges changes = of(context);
        Long answer = changes.newest.get(chat);
        return changes.states.by(chat, answer == null ? 0L : answer, pictures, work);
    }

    /** The files that say how the launcher looks, as the steps of one answer write them: looked at before a step goes and once it has ended. */
    final class Steps {
        private final long chat, answer;
        private final Set<String> running = new HashSet<>();
        @Nullable private Setup files;

        Steps(long chat, long answer) {
            this.chat = chat;
            this.answer = answer;
            answers(chat, answer);
        }

        /** The step {@code call} goes now, or as soon as the user said yes: then this comes again. */
        synchronized void goes(@NonNull String call) {
            running.add(call);
            // What another step that runs has written by now is not lost for this one.
            if (running.size() > 1) return;
            Setup last = files, now = looked(states::files);
            // What a step left damaged, the next may repair: it is held against what was there before both.
            files = now == null || last == null ? now : now.or(last);
        }

        synchronized void ended(@NonNull String call) {
            Setup before = files;
            if (running.remove(call) && before != null) files = looked(() -> states.byFiles(chat, answer, before));
        }
    }

    /** A step goes on however the look at it ends. */
    @Nullable
    private static Setup looked(@NonNull Callable<Setup> look) {
        try {
            return look.call();
        } catch (Exception e) {
            Log.w(LOG_TAG, "The launcher's files could not be looked at: " + e);
            return null;
        }
    }

    // ---- the card ----

    @Override
    public void changed(long chat, long answer, @NonNull LauncherStates.Changed what) {
        if (answer == 0L) return;
        SettingsCard held = cards.get(answer);
        boolean goesOn = held != null && held.kind == SettingsCard.Kind.CHANGES && held.state() == SettingsCard.State.APPLIED;
        SavedStates.State state = states.saved().ofChat(chat);
        Collection<String> touched = state == null ? Collections.emptyList() : state.touched(answer);
        List<SettingsCard.Item> items = items(goesOn ? held.items : Collections.emptyList(), what, touched);
        if (!items.isEmpty()) {
            cards.put(answer, SettingsCard.recorded(SettingsCard.State.APPLIED, items, goesOn ? held.links : Collections.emptyList()));
        } else if (goesOn) {
            cards.remove(answer);
        } else {
            return;
        }
        onCard.accept(chat, answer);
    }

    /** What the card lists: the settings of {@code held}, then those of {@code what}, then the parts that {@code touched} names. */
    @NonNull
    @VisibleForTesting
    static List<SettingsCard.Item> items(@NonNull List<SettingsCard.Item> held, @NonNull LauncherStates.Changed what, @NonNull Collection<String> touched) {
        List<SettingsCard.Item> items = new ArrayList<>();
        for (SettingsCard.Item each : held) if (!each.isPart()) items.add(each);
        for (Map.Entry<String, LauncherStates.Value> each : what.after.entrySet()) {
            LauncherStates.Value before = what.before.get(each.getKey());
            SettingDeclaration setting = each.getValue().setting;
            String old = before == null ? null : before.shown, now = each.getValue().shown;
            // The rows of the Dock and the numbers of a layout say nothing to the user: each is listed as the part it belongs to.
            if (old == null || old.equals(now) || Setup.isInPart(setting.id)) continue;
            SettingsCard.Item next = new SettingsCard.Item(setting.id, setting.title, old, now,
                AssistantSettingsTurn.label(setting, old), AssistantSettingsTurn.label(setting, now));
            next.before = old;
            next.written = now;
            int at = -1;
            for (int i = 0; i < items.size(); i++) if (stored(items.get(i).id).equals(stored(setting.id))) at = i;
            // The launcher tool has it on the card already, with what moved along; or it is the same one by its other id.
            if (at >= 0 && items.get(at).newValue.equals(now)) continue;
            if (at < 0) items.add(next);
            else items.set(at, AssistantCards.joined(Collections.singletonList(items.get(at)), Collections.singletonList(next)).get(0));
        }
        items.removeIf(each -> !each.along && each.oldValue.equals(each.newValue));
        Collection<String> parts = new LinkedHashSet<>();
        for (String entry : touched) {
            String id = idOf(entry);
            if (id != null && SettingsCard.isPart(id)) parts.add(id);
        }
        if (items.isEmpty() && parts.isEmpty() && !touched.isEmpty()) parts.add(OTHER);
        for (String id : parts) {
            SettingsCard.Item part = new SettingsCard.Item(id, titleOf(id), "", "", "", "");
            part.written = "";
            items.add(part);
        }
        return items;
    }

    /** The setting that {@code id} is a second name of: the look's margin is the windows' gap. */
    @NonNull
    private static String stored(@NonNull String id) {
        LookGrid.Property property = id.startsWith("look.") ? LookGrid.Property.forKey(id.substring("look.".length())) : null;
        String key = property == null ? null : LookGrid.oneStoreKey(property);
        SettingDeclaration setting = key == null ? null : SettingDeclarations.forPreferenceKey(key);
        return setting == null ? id : setting.id;
    }

    /** The line of the card that {@code entry} of a state is listed as; null where no name is known for it. */
    @Nullable
    private static String idOf(@NonNull String entry) {
        String name = Setup.name(entry);
        switch (Setup.part(entry)) {
            case Setup.DOCK:
                return DOCK;
            case Setup.LAYOUT:
                return LAYOUT + Setup.part(name);
            case Setup.PROPERTY:
                for (SettingDeclaration each : SettingDeclarations.ALL) {
                    if (each.store == SettingDeclaration.Store.PROPERTIES && each.key.equals(name)) return each.id;
                }
                return PROPERTIES;
            case Setup.MAIN:
                SettingDeclaration setting = SettingDeclarations.forPreferenceKey(name);
                return setting == null ? null : setting.id;
            default:
                return entry;
        }
    }

    /** What the model reads for a part, as a setting's English title. */
    @NonNull
    private static String titleOf(@NonNull String id) {
        switch (id) {
            case DOCK:
                return "The Dock's buttons";
            case "home/items":
                return "Home's icons and widgets";
            case "home/pinned":
                return "The pinned apps";
            case "wallpaper/home":
                return "The wallpaper";
            case "wallpaper/lock":
                return "The lock screen's wallpaper";
            case OTHER:
                return "Other settings of the launcher";
            default:
                return id.startsWith(FILE) ? "~/" + id.substring(FILE.length()) : "The layout " + Setup.name(id);
        }
    }

    /** The name of a card's line for the user. */
    @NonNull
    static String nameOf(@NonNull Context context, @NonNull String id, @NonNull String title) {
        if (!SettingsCard.isPart(id)) return TrmxSettings.nameOf(context, id, title);
        if (id.startsWith(FILE)) return "~/" + id.substring(FILE.length());
        @StringRes int name;
        switch (id) {
            case DOCK: name = R.string.assistant_card_part_dock; break;
            case LAYOUT + "home": name = R.string.assistant_card_part_home; break;
            case LAYOUT + "terminal": name = R.string.assistant_card_part_workspaces; break;
            case LAYOUT + "sizes": name = R.string.assistant_card_part_sizes; break;
            case "home/items": name = R.string.assistant_card_part_items; break;
            case "home/pinned": name = R.string.assistant_card_part_pinned; break;
            case "wallpaper/home": name = R.string.assistant_card_part_wallpaper; break;
            case "wallpaper/lock": name = R.string.assistant_card_part_lock; break;
            default: name = R.string.assistant_card_part_other; break;
        }
        return context.getString(name);
    }

    // ---- the way back ----

    /** The states there are, the newest first. Off the main thread the first time. */
    @WorkerThread
    @NonNull
    public List<SavedStates.State> saved() {
        return states.saved().list();
    }

    /** Saves the launcher as it is as {@code name}. */
    @WorkerThread
    @NonNull
    public SavedStates.State save(@NonNull String name) throws LauncherStates.Unread {
        return states.save(name);
    }

    /** Puts back what the answer {@code answer} of {@code chat} changed. */
    void undo(long chat, long answer, @NonNull After after) {
        WORK.execute(() -> {
            if (isUndone(answer)) return;
            LauncherStates.Back back = states.undo(chat, answer);
            put(answer, back);
            MAIN.post(() -> after.done(back));
        });
    }

    /** Puts back all that {@code chat} changed; {@code answer} has the card the user tapped, {@code before} names what is there now. */
    void backAll(long chat, long answer, @NonNull String before, @NonNull After after) {
        WORK.execute(() -> {
            if (isUndone(answer)) return;
            SavedStates.State state = states.saved().ofChat(chat);
            LauncherStates.Back back = state == null ? new LauncherStates.Back() : backTo(state, before, answer);
            if (state == null) put(answer, back);
            MAIN.post(() -> after.done(back));
        });
    }

    /** Puts the launcher back to {@code state}; the cards of the chat that changed it since say so. */
    @WorkerThread
    @NonNull
    public LauncherStates.Back backTo(@NonNull SavedStates.State state, @NonNull String before) {
        return backTo(state, before, 0L);
    }

    @NonNull
    private LauncherStates.Back backTo(@NonNull SavedStates.State state, @NonNull String before, long tapped) {
        List<Long> answers = new ArrayList<>(state.answers());
        LauncherStates.Back back = states.backTo(state, before);
        // Nothing went back: the cards still can.
        if (back.unread || back.back.isEmpty() && !back.failed.isEmpty()) return back;
        // What stayed is said once: where the user tapped, else on the newest card.
        long says = answers.contains(tapped) || answers.isEmpty() ? tapped : answers.get(answers.size() - 1);
        for (long answer : answers) {
            SettingsCard card = cards.get(answer);
            if (card == null || card.kind != SettingsCard.Kind.CHANGES || card.state() != SettingsCard.State.APPLIED) continue;
            cards.put(answer, answer == says ? SettingsCard.recorded(SettingsCard.State.UNDONE, card.items, card.links, idsOf(back.kept), idsOf(back.failed))
                : SettingsCard.recorded(SettingsCard.State.UNDONE, card.items, card.links));
            onCard.accept(state.chat, answer);
        }
        return back;
    }

    /** A second tap comes after the first one's work is done. */
    private boolean isUndone(long answer) {
        SettingsCard card = cards.get(answer);
        return card == null || card.state() != SettingsCard.State.APPLIED;
    }

    private void put(long answer, @NonNull LauncherStates.Back back) {
        SettingsCard card = cards.get(answer);
        if (card == null || card.kind != SettingsCard.Kind.CHANGES || back.unread) return;
        // All of it was changed again since, or nothing is saved of it any more: there is nothing left to undo.
        boolean none = back.back.isEmpty() && back.failed.isEmpty();
        if (!none && back.back.isEmpty()) return;
        cards.put(answer, SettingsCard.recorded(none ? SettingsCard.State.CHANGED_SINCE : SettingsCard.State.UNDONE, card.items, card.links,
            none ? Collections.emptyList() : idsOf(back.kept), idsOf(back.failed)));
    }

    /** The card's names for {@code entries} of a state. */
    @NonNull
    private static List<String> idsOf(@NonNull Collection<String> entries) {
        Collection<String> ids = new LinkedHashSet<>();
        for (String entry : entries) {
            String id = idOf(entry);
            ids.add(id == null ? OTHER : id);
        }
        return new ArrayList<>(ids);
    }

    /** What a whole state that was put back came to, in a sentence. */
    @NonNull
    public static String cameTo(@NonNull Context context, @NonNull LauncherStates.Back back) {
        if (back.unread) return context.getString(R.string.launcher_state_not_now);
        if (!back.failed.isEmpty()) return context.getString(R.string.launcher_state_not_back, names(context, back.failed));
        return context.getString(R.string.launcher_state_done) + (back.kept.isEmpty() ? "" : "\n" + context.getString(R.string.assistant_card_left, names(context, back.kept)));
    }

    @NonNull
    private static String names(@NonNull Context context, @NonNull Collection<String> entries) {
        Collection<String> names = new LinkedHashSet<>();
        for (String entry : entries) {
            String id = idOf(entry), title = "";
            for (SettingDeclaration each : SettingDeclarations.ALL) if (each.id.equals(id)) title = each.title;
            names.add(nameOf(context, id == null ? OTHER : id, title));
        }
        return String.join(", ", names);
    }

    /** What to tell the user where something did not go back that should have; null where all did, or stayed for what was changed since. */
    @Nullable
    public static String failed(@NonNull Context context, @NonNull LauncherStates.Back back) {
        if (back.unread) return context.getString(R.string.launcher_state_not_now);
        if (!back.failed.isEmpty()) return context.getString(R.string.launcher_state_not_back, names(context, back.failed));
        return back.back.isEmpty() && back.kept.isEmpty() ? context.getString(R.string.launcher_state_gone) : null;
    }

    /** Off the main thread, one after the other with what is put back. */
    public static void work(@NonNull Runnable work) {
        WORK.execute(work);
    }
}
