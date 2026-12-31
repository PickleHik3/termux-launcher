package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.ai.TaiModelNames;
import com.termux.app.assistant.link.AgentModel;
import com.termux.app.assistant.link.CodingAgent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A raised card at the model's name (ADR 0098): how full the open chat is, with the way to the AI settings; how hard the model
 * in use thinks; and every model that can answer, in one list with a search under it. The ones used last come first, then those
 * of the coding agents the user is signed in with, the phone's own, and those of the online service. At the end of each row a
 * glyph says where its model comes from. A row has a second line only where there is something to say of the model.
 */
final class AssistantModelMenu {
    private static final float WIDTH_DP = 288f, SIDE_DP = 20f, ROW_DP = 48f, ICON_DP = 20f, TOUCH_DP = 48f, INSET_DP = 10f, MOST_DP = 560f;
    /** What an online model can be told, as the Assistant's own setting has it. */
    private static final List<String> ONLINE_LEVELS = Arrays.asList("low", "medium", "high");

    interface Host {
        @NonNull Map<String, AssistantModelPresenter.Failure> failures();

        void choose(@NonNull String modelId);

        /** The chat goes on with it where that is one of the same agent; else a new one is held with it. */
        void chooseAgent(@NonNull AgentPick pick);

        /** The models chosen last, as {@link UsedModels} names them. */
        @NonNull List<String> used();

        /** How hard an online model is to think; null for its own choice. */
        @Nullable String thinking();

        /** The model in use is to think as hard as {@code level} says; null for its own choice. */
        void setThinking(@Nullable String level);

        /** The search took or lost the focus, or was tapped again: the launcher's keyboard follows. */
        void searches(boolean focused);

        /** Whether that point of the screen is on the launcher's keyboard. */
        boolean onKeyboard(float rawX, float rawY);

        /** {@code id}: as the service names it. */
        void chooseOnline(@NonNull String id);

        void download(@NonNull String modelId);

        void cancelDownload(@NonNull String modelId);

        void loadAgain(@NonNull String modelId);

        void freeUpSpace();

        /** The online service's page in Settings. */
        void openService();

        /** The first page of Settings' AI. */
        void openAiSettings();
    }

    /** The online service as the menu shows it. */
    static final class Online {
        /** A service, and a model of it, are set up; its name for a model that is. */
        final boolean ready;
        @NonNull final String current;
        /** What was used before, newest first. */
        @NonNull final List<String> used;
        /** All it has; null while it is being asked. Empty when it does not say. */
        @Nullable final List<String> all;

        Online(boolean ready, @NonNull String current, @NonNull List<String> used, @Nullable List<String> all) {
            this.ready = ready;
            this.current = current;
            this.used = used;
            this.all = all;
        }

        /** The models with a row: all of the service's, in its order. Until it says, or when it does not, those that were used. */
        @NonNull
        List<String> shown() {
            LinkedHashSet<String> rows = new LinkedHashSet<>();
            if (all != null && !all.isEmpty()) {
                rows.addAll(all);
                // Not listed, and in use: typed by hand.
                rows.add(current);
            } else {
                rows.add(current);
                rows.addAll(used);
            }
            return new ArrayList<>(rows);
        }

        /** The service was asked and does not say what it has: another model is typed in Settings. */
        boolean saysNothing() {
            return all != null && all.isEmpty();
        }
    }

    /** The coding agents whose models can answer, and what does when it is one of them; none where they are switched off. */
    static final class Agents {
        static final Agents NONE = new Agents(Collections.emptyList(), null, Collections.emptySet(), Collections.emptyMap());

        @NonNull final List<CodingAgent> all;
        @Nullable final AgentPick chosen;
        /** Those that say the user is not signed in. */
        @NonNull final Set<CodingAgent> signedOut;
        /** What each has said of its models; nothing of one that has not. */
        @NonNull final Map<CodingAgent, List<AgentModel>> models;

        Agents(@NonNull List<CodingAgent> all, @Nullable AgentPick chosen, @NonNull Set<CodingAgent> signedOut,
               @NonNull Map<CodingAgent, List<AgentModel>> models) {
            this.all = all;
            this.chosen = chosen;
            this.signedOut = signedOut;
            this.models = models;
        }

        /** The models of {@code agent} that get a row each; none where the agent has one for all of it. */
        @NonNull
        List<AgentModel> of(@NonNull CodingAgent agent) {
            List<AgentModel> its = signedOut.contains(agent) ? null : models.get(agent);
            return its == null ? Collections.emptyList() : its;
        }

        /** How hard the chosen one can be told to think. */
        @NonNull
        List<String> levels() {
            if (chosen != null) for (AgentModel each : of(chosen.kind)) if (each.id.equals(chosen.model)) return each.efforts;
            return Collections.emptyList();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Agents && all.equals(((Agents) other).all) && java.util.Objects.equals(chosen, ((Agents) other).chosen)
                && signedOut.equals(((Agents) other).signedOut) && models.equals(((Agents) other).models);
        }

        @Override
        public int hashCode() {
            return all.hashCode();
        }
    }

    /** What stands in one row of the list. */
    private static final class Row {
        @NonNull final String name;
        /** The second line, in the colour of an error for {@code wrong}. */
        @Nullable String told;
        boolean wrong;
        @DrawableRes int icon;
        /** Where the model comes from, and what TalkBack says of that; 0 and "" for no model. */
        @DrawableRes int origin;
        @NonNull String from = "";
        /** What it was chosen as ({@link UsedModels}), and what a search finds it by besides its name. */
        @NonNull String key = "", id = "";
        /** What the icon at the end stands for, where that is what a tap does; 0 for nothing to say. */
        int does;
        /** It is no model; it is the heading over them. */
        boolean quiet, heading;
        boolean chosen;
        /** One of the phone's own, by its id. */
        @Nullable String local;
        @Nullable Runnable tap;

        Row(@NonNull String name) {
            this.name = name;
        }
    }

    @NonNull private final AssistantPopupCard card;
    @NonNull private final Host host;
    /** What the card holds while it is open, and the list in it. */
    @Nullable private LinearLayout content;
    @Nullable private RecyclerView list;
    @Nullable private AssistantUi.Palette palette;
    @Nullable private AssistantModelStatus.Snapshot models;
    @Nullable private Online online;
    @NonNull private Agents agents = Agents.NONE;
    /** All there are, and those the list has now: what the search leaves of them. */
    @NonNull private List<Row> all = Collections.emptyList(), rows = Collections.emptyList();
    @Nullable private AssistantSearchBox search;
    /** What stands over the models and scrolls with them. */
    @Nullable private View head;
    @Nullable private AssistantLevels levels;
    @Nullable private TextView title;
    /** The search is typed into, or has words: the list is all there is. */
    private boolean finding;
    /** What the rows were made for. */
    @Nullable private AssistantModelStatus.Snapshot made;
    @NonNull private Map<String, AssistantModelPresenter.Failure> madeWith = Collections.emptyMap();
    /** The open chat's numbers; null while nothing is known of it. */
    @Nullable private AssistantChatMeter.Reading chat;
    private LinearLayout numbers, words;
    private Bar bar;
    private TextView taken, cost;

    AssistantModelMenu(@NonNull AssistantPopupCard card, @NonNull Host host) {
        this.card = card;
        this.host = host;
    }

    boolean isShowing() {
        return content != null;
    }

    @VisibleForTesting
    @Nullable
    RecyclerView listForTest() {
        return list;
    }

    /** The search while it is typed into; null else. */
    @Nullable
    EditText typing() {
        return search != null && search.field.hasFocus() ? search.field : null;
    }

    /** {@code about}: what there is to say and do about the agent that answers in the open chat; null for none. */
    void show(@NonNull Context context, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantModelStatus.Snapshot models, @NonNull Online online,
              @NonNull Agents agents, @Nullable View about, @Nullable AssistantChatMeter.Reading chat, @NonNull AssistantUi.Palette p) {
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        // The card's focus is its own to begin with: a search nobody tapped would bring the keyboard over the list.
        content.setFocusableInTouchMode(true);
        content.setDefaultFocusHighlightEnabled(false);
        palette = p;
        this.models = models;
        this.online = online;
        this.agents = agents;
        this.chat = chat;
        finding = false;
        head = head(context, about);
        RecyclerView list = (RecyclerView) LayoutInflater.from(context).inflate(R.layout.assistant_model_list, content, false);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setItemAnimator(null);
        all = rows = rows(context);
        list.setAdapter(new Rows());
        content.addView(list);
        // A list the two of the phone are all of needs none.
        AssistantSearchBox search = online.ready || !agents.all.isEmpty() ? searchBox(context, p) : null;
        if (search != null) content.addView(search);
        this.content = content;
        this.list = list;
        this.search = search;
        showNumbers();
        showLevels();
        card.showTyping(content, at, WIDTH_DP, MOST_DP, context.getString(R.string.assistant_model_sheet_title), p, host::onKeyboard, () -> {
            if (this.content != content) return;
            this.content = null;
            this.list = null;
            this.search = null;
            head = null;
        });
    }

    @NonNull
    private AssistantSearchBox searchBox(@NonNull Context c, @NonNull AssistantUi.Palette p) {
        AssistantSearchBox box = new AssistantSearchBox(c, p, R.string.assistant_model_search, this::find, focused -> {
            host.searches(focused);
            find();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AssistantUi.dp(c, AssistantSearchBox.HIGH_DP));
        int inset = AssistantUi.dp(c, INSET_DP);
        lp.setMargins(inset, AssistantUi.dp(c, 6), inset, inset);
        box.setLayoutParams(lp);
        return box;
    }

    /** What is typed leaves of the list what has all its words. */
    private void find() {
        if (list == null || search == null) return;
        boolean was = finding;
        finding = search.field.hasFocus() || !search.words().isEmpty();
        List<Row> found = found(list.getContext());
        if (finding == was && found.equals(rows)) return;
        rows = found;
        list.getAdapter().notifyDataSetChanged();
        list.scrollToPosition(0);
        card.refit();
    }

    @NonNull
    private List<Row> found(@NonNull Context c) {
        if (!finding) return all;
        String[] words = search.words().toLowerCase(Locale.ROOT).split("\\s+");
        List<Row> out = new ArrayList<>();
        for (Row row : all) {
            if (row.quiet || row.heading) continue;
            String its = (row.name + " " + row.id + " " + row.from).toLowerCase(Locale.ROOT);
            boolean has = true;
            for (String word : words) has &= its.contains(word);
            if (has) out.add(row);
        }
        if (out.isEmpty()) {
            Row none = new Row(c.getString(R.string.assistant_model_none));
            none.quiet = true;
            out.add(none);
        }
        return out;
    }

    /** The phone's models, or what went wrong with one, have changed. */
    void onModels(@NonNull AssistantModelStatus.Snapshot models) {
        this.models = models;
        // A download counts every second: the rows stay, under a finger and under TalkBack.
        if (list != null && made != null && countsOnly(made, models) && madeWith.equals(host.failures())) {
            made = models;
            count(models.gemmaE2b);
            count(models.gemmaE4b);
            return;
        }
        remake();
    }

    /** Whether nothing but how far a download is differs. */
    @VisibleForTesting
    static boolean countsOnly(@NonNull AssistantModelStatus.Snapshot before, @NonNull AssistantModelStatus.Snapshot now) {
        return alike(before.defaultModel, now.defaultModel) && alike(before.gemmaE2b, now.gemmaE2b) && alike(before.gemmaE4b, now.gemmaE4b);
    }

    private static boolean alike(@NonNull AssistantModelStatus.Entry a, @NonNull AssistantModelStatus.Entry b) {
        return a.modelId.equals(b.modelId) && a.state.kind == b.state.kind;
    }

    private void count(@NonNull AssistantModelStatus.Entry model) {
        if (model.state.kind != AssistantModelStatus.Kind.DOWNLOADING) return;
        for (int i = 0; i < rows.size(); i++) {
            if (!model.modelId.equals(rows.get(i).local)) continue;
            rows.get(i).told = downloading(list.getContext(), model.state);
            // The payload keeps the row's view.
            list.getAdapter().notifyItemChanged(i + over(), model);
        }
    }

    @NonNull
    private static String downloading(@NonNull Context c, @NonNull AssistantModelStatus.State state) {
        return state.percent < 0 ? c.getString(R.string.assistant_model_state_downloading_unknown)
            : c.getString(R.string.assistant_model_state_downloading, state.percent);
    }

    void onAgents(@NonNull Agents agents) {
        if (this.agents.equals(agents)) return;
        this.agents = agents;
        remake();
    }

    void onOnline(@NonNull Online online) {
        this.online = online;
        remake();
    }

    void onChat(@Nullable AssistantChatMeter.Reading chat) {
        if (chat == this.chat) return;
        this.chat = chat;
        if (content == null) return;
        showNumbers();
        card.refit();
    }

    private void remake() {
        if (list == null) return;
        all = rows(list.getContext());
        rows = found(list.getContext());
        title();
        showLevels();
        list.getAdapter().notifyDataSetChanged();
        card.refit();
    }

    // ------------------------------------------------------------------------------- over the list

    @NonNull
    private View head(@NonNull Context c, @Nullable View about) {
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.VERTICAL);
        head.addView(context(c));
        if (about != null) head.addView(about);
        LinearLayout thinks = new LinearLayout(c);
        thinks.setOrientation(LinearLayout.VERTICAL);
        thinks.addView(heading(c, R.string.assistant_set_thinking_title, 12));
        levels = new AssistantLevels(c, palette, at -> {
            List<String> has = levels();
            if (at <= has.size()) host.setThinking(at == 0 ? null : has.get(at - 1));
            showLevels();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int inset = AssistantUi.dp(c, INSET_DP);
        lp.setMargins(inset, 0, inset, 0);
        thinks.addView(levels, lp);
        head.addView(thinks);
        return head;
    }

    /** How hard the model in use can be told to think, in its own words; empty where nothing can be said to it. */
    @NonNull
    private List<String> levels() {
        if (agents.chosen != null) return agents.levels();
        return online.ready && AssistantModelPresenter.isRemote(models.defaultModel.modelId) ? ONLINE_LEVELS : Collections.emptyList();
    }

    private void showLevels() {
        if (levels == null) return;
        List<String> has = levels(), names = new ArrayList<>();
        AssistantUi.setVisible((View) levels.getParent(), !has.isEmpty());
        if (has.isEmpty()) return;
        Context c = levels.getContext();
        names.add(c.getString(R.string.assistant_set_default));
        for (String each : has) names.add(levelName(c, each));
        String chosen = agents.chosen != null ? agents.chosen.effort : host.thinking();
        levels.show(names, 1 + has.indexOf(chosen));
    }

    /** What {@code level}, an agent's word, is called. */
    @NonNull
    static String levelName(@NonNull Context c, @NonNull String level) {
        switch (level) {
            case "off": case "none": return c.getString(R.string.assistant_effort_off);
            case "minimal": return c.getString(R.string.assistant_effort_minimal);
            case "low": return c.getString(R.string.assistant_set_thinking_low);
            case "medium": return c.getString(R.string.assistant_set_thinking_medium);
            case "high": return c.getString(R.string.assistant_set_thinking_high);
            case "xhigh": return c.getString(R.string.assistant_effort_xhigh);
            case "max": return c.getString(R.string.assistant_effort_max);
            // One of its own.
            default: return level.isEmpty() ? level : level.substring(0, 1).toUpperCase(Locale.ROOT) + level.substring(1);
        }
    }

    @NonNull
    private TextView heading(@NonNull Context c, int words, int overDp) {
        TextView name = AssistantUi.text(c);
        AssistantUi.type(name, 13f, 18f, true, palette.onSurfaceVariant);
        int side = AssistantUi.dp(c, SIDE_DP);
        name.setPadding(side, AssistantUi.dp(c, overDp), side, AssistantUi.dp(c, 4));
        name.setText(words);
        ViewCompat.setAccessibilityHeading(name, true);
        return name;
    }

    /** The heading with the way to the AI settings; under it how full the chat is, what that is in tokens, and its cost. */
    @NonNull
    private View context(@NonNull Context c) {
        int side = AssistantUi.dp(c, SIDE_DP);
        LinearLayout block = new LinearLayout(c);
        block.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        title = AssistantUi.text(c);
        AssistantUi.typeWeight(title, 16f, 22f, 600, palette.onSurface);
        title();
        ViewCompat.setAccessibilityHeading(title, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(side);
        top.addView(title, tp);
        ImageButton settings = AssistantUi.iconButton(c, R.drawable.ic_rl_settings, R.string.assistant_ai_settings, palette.onSurfaceVariant,
            ICON_DP, TOUCH_DP);
        settings.setOnClickListener(v -> {
            card.dismiss();
            host.openAiSettings();
        });
        // Its picture ends where those of the rows do.
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMarginEnd(AssistantUi.dp(c, SIDE_DP - (TOUCH_DP - ICON_DP) / 2f));
        top.addView(settings, sp);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.topMargin = AssistantUi.dp(c, 4);
        block.addView(top, op);

        numbers = new LinearLayout(c);
        numbers.setOrientation(LinearLayout.VERTICAL);
        numbers.setPadding(side, 0, side, AssistantUi.dp(c, 4));
        // The line under it says the same in words.
        bar = new Bar(c, palette.primary, quietFill());
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AssistantUi.dp(c, 4));
        bp.bottomMargin = AssistantUi.dp(c, 8);
        numbers.addView(bar, bp);
        words = new LinearLayout(c);
        taken = AssistantUi.text(c);
        AssistantUi.bodySmall(taken, palette.onSurfaceVariant);
        words.addView(taken);
        cost = AssistantUi.text(c);
        AssistantUi.bodySmall(cost, palette.onSurfaceVariant);
        words.addView(cost);
        numbers.addView(words);
        block.addView(numbers);
        return block;
    }

    private void title() {
        if (title != null) title.setText(agents.chosen != null ? agents.chosen.kind.title : title.getContext().getString(R.string.assistant_context));
    }

    private void showNumbers() {
        AssistantUi.setVisible(numbers, chat != null);
        if (chat == null) return;
        Context c = numbers.getContext();
        java.util.Locale locale = c.getResources().getConfiguration().getLocales().get(0);
        bar.set(chat.context.percent() / 100f);
        AssistantUi.setText(taken, c.getString(R.string.assistant_context_of, AssistantChatMeter.tokens(chat.context.usedTokens, locale),
            AssistantChatMeter.tokens(chat.context.windowTokens, locale)));
        String spent = AssistantChatMeter.cost(chat.spent, locale);
        AssistantUi.setVisible(cost, spent != null);
        // Not all of it has a price that is known, or its tokens were guessed.
        if (spent != null) AssistantUi.setText(cost, chat.spent.unpriced > 0 ? c.getString(R.string.assistant_cost_least, spent)
            : chat.spent.estimated > 0 ? c.getString(R.string.assistant_cost_about, spent) : spent);
        // One row, the cost at its end; in large text, where that is too narrow, one under the other.
        float both = taken.getPaint().measureText(taken.getText().toString())
            + (spent == null ? 0f : AssistantUi.dp(c, 12) + cost.getPaint().measureText(cost.getText().toString()));
        boolean row = both <= AssistantUi.dp(c, WIDTH_DP - 2 * SIDE_DP);
        words.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        taken.setLayoutParams(row ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** For what lies under words or a line without being one. */
    private int quietFill() {
        return ColorUtils.setAlphaComponent(palette.onSurface, 40);
    }

    @NonNull
    private View line(@NonNull Context c) {
        View line = new View(c);
        line.setBackgroundColor(palette.outlineVariant);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(c, 1)));
        int side = AssistantUi.dp(c, SIDE_DP);
        lp.setMargins(side, AssistantUi.dp(c, 8), side, 0);
        line.setLayoutParams(lp);
        return line;
    }

    // ------------------------------------------------------------------------------- the models

    @NonNull
    private List<Row> rows(@NonNull Context c) {
        made = models;
        madeWith = new HashMap<>(host.failures());
        String chosen = agents.chosen != null ? "" : models.defaultModel.modelId;
        boolean remote = AssistantModelPresenter.isRemote(chosen);
        List<Row> rows = new ArrayList<>(), last = new ArrayList<>();
        for (CodingAgent agent : agents.all) agent(c, agent, rows);
        rows.add(local(c, models.gemmaE2b, !remote && AssistantModelStatus.sameModel(chosen, models.gemmaE2b.modelId), R.string.assistant_model_e2b_desc));
        rows.add(local(c, models.gemmaE4b, !remote && AssistantModelStatus.sameModel(chosen, models.gemmaE4b.modelId), R.string.assistant_model_e4b_desc));
        if (!online.ready) {
            last.add(leads(c.getString(R.string.assistant_model_set_up_online)));
        } else {
            List<String> ids = online.shown(), names = named(ids);
            for (int i = 0; i < ids.size(); i++) {
                String id = ids.get(i);
                Row row = from(new Row(names.get(i)), R.drawable.ic_ms_key, c.getString(R.string.tai_answer_online), UsedModels.online(id), id);
                row.chosen = remote && id.equals(online.current);
                if (row.chosen) row.icon = R.drawable.ic_rl_check;
                row.tap = () -> host.chooseOnline(id);
                rows.add(row);
            }
            if (online.all == null) {
                Row loading = new Row(c.getString(R.string.tai_remote_model_loading));
                loading.quiet = true;
                last.add(loading);
            } else if (online.saysNothing()) {
                last.add(leads(c.getString(R.string.assistant_model_all)));
            }
        }
        List<Row> out = usedFirst(rows, host.used());
        Row heading = new Row(c.getString(R.string.tai_sources_header));
        heading.heading = true;
        out.add(0, heading);
        out.addAll(last);
        return out;
    }

    /** The models of {@code agent}, a row each. One row for the agent where there are none to name, and for its own choice while that is in use. */
    private void agent(@NonNull Context c, @NonNull CodingAgent agent, @NonNull List<Row> rows) {
        AgentPick chosen = agents.chosen != null && agents.chosen.kind == agent ? agents.chosen : null;
        List<AgentModel> models = agents.of(agent);
        boolean listed = false;
        for (AgentModel each : models) listed |= chosen != null && each.id.equals(chosen.model);
        if (models.isEmpty() || chosen != null && !listed) {
            String model = chosen == null ? null : chosen.model;
            Row row = from(new Row(model == null ? agent.title : TaiModelNames.of(model)), glyph(agent), agent.title,
                model == null ? "" : UsedModels.of(agent, model), agent.title);
            row.chosen = chosen != null;
            if (row.chosen) row.icon = R.drawable.ic_rl_check;
            // One that says it has none has no account that brings any.
            if (agents.signedOut.contains(agent) || models.isEmpty() && this.agents.models.containsKey(agent)) {
                row.told = c.getString(R.string.assistant_agent_not_signed_in);
            }
            row.tap = () -> host.chooseAgent(chosen != null ? chosen : new AgentPick(agent, null, null));
            rows.add(row);
        }
        for (AgentModel each : models) {
            Row row = from(new Row(each.name), glyph(agent), agent.title, UsedModels.of(agent, each.id), each.id);
            row.chosen = chosen != null && each.id.equals(chosen.model);
            if (row.chosen) row.icon = R.drawable.ic_rl_check;
            row.tap = () -> {
                // How hard the one before was told to think holds for it too, where it knows that word.
                String effort = agents.chosen != null && each.efforts.contains(agents.chosen.effort) ? agents.chosen.effort : null;
                host.chooseAgent(new AgentPick(agent, each.id, effort));
            };
            rows.add(row);
        }
    }

    @DrawableRes
    private static int glyph(@NonNull CodingAgent agent) {
        switch (agent) {
            case CLAUDE: return R.drawable.ic_agent_claude;
            case CODEX: return R.drawable.ic_agent_codex;
            case OPENCODE: return R.drawable.ic_agent_opencode;
            default: return R.drawable.ic_agent_pi;
        }
    }

    @NonNull
    private static Row from(@NonNull Row row, @DrawableRes int origin, @NonNull String from, @NonNull String key, @NonNull String id) {
        row.origin = origin;
        row.from = from;
        row.key = key;
        row.id = id;
        return row;
    }

    /** The one in use, those used last with the newest first, and the others in the order they had. */
    @NonNull
    private static List<Row> usedFirst(@NonNull List<Row> rows, @NonNull List<String> used) {
        LinkedHashSet<Row> out = new LinkedHashSet<>();
        for (Row each : rows) if (each.chosen) out.add(each);
        for (String key : used) for (Row each : rows) if (key.equals(each.key)) out.add(each);
        out.addAll(rows);
        return new ArrayList<>(out);
    }

    /** What models were last called, in the order they were asked for. */
    private static final class Named {
        final List<String> ids, names;

        Named(@NonNull List<String> ids, @NonNull List<String> names) {
            this.ids = ids;
            this.names = names;
        }
    }

    @Nullable private volatile Named named;

    /** Off the main thread, before {@link #onOnline}: naming the hundreds of models some services have takes several frames. */
    void name(@NonNull Online online) {
        named(online.shown());
    }

    @NonNull
    private List<String> named(@NonNull List<String> ids) {
        Named last = named;
        if (last == null || !last.ids.equals(ids)) named = last = new Named(ids, TaiModelNames.of(ids));
        return last.names;
    }

    /** No model, but the way to the service's page. */
    @NonNull
    private Row leads(@NonNull String name) {
        Row row = new Row(name);
        row.quiet = true;
        row.icon = R.drawable.ic_assistant_arrow_end;
        row.tap = host::openService;
        return row;
    }

    /** One of the phone's: a tap chooses it, or does what it needs first. */
    @NonNull
    private Row local(@NonNull Context c, @NonNull AssistantModelStatus.Entry model, boolean chosen, int says) {
        String id = model.modelId;
        Row row = from(new Row(c.getString(AssistantModelPresenter.fullName(id))), R.drawable.ic_symbol_phone_portrait,
            c.getString(R.string.tai_answer_local), UsedModels.local(id), id);
        row.local = id;
        row.chosen = chosen;
        AssistantModelPresenter.Failure failure = host.failures().get(id);
        AssistantModelStatus.Kind kind = model.state.kind;
        if (failure != null && kind != AssistantModelStatus.Kind.DOWNLOADING && kind != AssistantModelStatus.Kind.READY) {
            switch (failure) {
                case DOWNLOAD_FAILED:
                    return failed(row, c.getString(R.string.assistant_model_failed), R.drawable.ic_assistant_refresh, R.string.assistant_try_again,
                        () -> host.download(id));
                case NO_SPACE:
                    return failed(row, c.getString(R.string.assistant_model_no_space), R.drawable.ic_assistant_arrow_end, R.string.assistant_free_up_space,
                        host::freeUpSpace);
                case NO_MEMORY:
                    return failed(row, c.getString(R.string.assistant_model_no_memory), R.drawable.ic_assistant_refresh, R.string.assistant_try_again,
                        () -> host.loadAgain(id));
                default:
            }
        }
        if (kind == AssistantModelStatus.Kind.DOWNLOADING) {
            row.told = downloading(c, model.state);
            row.icon = R.drawable.ic_assistant_close;
            row.does = R.string.assistant_cancel;
            row.tap = () -> host.cancelDownload(id);
        } else if (AssistantModelPresenter.selectable(model.state)) {
            if (chosen) row.icon = R.drawable.ic_rl_check;
            row.tap = () -> host.choose(id);
        } else {
            row.told = c.getString(says);
            row.icon = R.drawable.ic_ms_download;
            row.does = R.string.assistant_download;
            row.tap = () -> host.download(id);
        }
        return row;
    }

    @NonNull
    private static Row failed(@NonNull Row row, @NonNull String told, @DrawableRes int icon, int does, @NonNull Runnable tap) {
        row.told = told;
        row.wrong = true;
        row.icon = icon;
        row.does = does;
        row.tap = tap;
        return row;
    }

    /** How many places of the list are before the first of {@link #rows}. */
    private int over() {
        return finding ? 0 : 1;
    }

    private final class Rows extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int ROW = 0, HEADING = 1, HEAD = 2;

        @Override
        public int getItemCount() {
            return rows.size() + over();
        }

        @Override
        public int getItemViewType(int position) {
            return position < over() ? HEAD : rows.get(position - over()).heading ? HEADING : ROW;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context c = parent.getContext();
            if (type == ROW) return new Line(c);
            View view = type == HEADING ? new Heading(c) : new android.widget.FrameLayout(c);
            view.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerView.ViewHolder(view) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof Line) {
                ((Line) holder).show(rows.get(position - over()));
            } else if (holder.itemView instanceof Heading) {
                ((Heading) holder.itemView).show(rows.get(position - over()).name);
            } else if (head != null && head.getParent() != holder.itemView) {
                // The one there is goes from view to view of the list's.
                if (head.getParent() != null) ((ViewGroup) head.getParent()).removeView(head);
                ((ViewGroup) holder.itemView).addView(head);
            }
        }
    }

    /** The name over the models, under a line. */
    private final class Heading extends LinearLayout {
        private final TextView name;

        Heading(@NonNull Context c) {
            super(c);
            setOrientation(VERTICAL);
            addView(line(c));
            name = heading(c, R.string.tai_sources_header, 16);
            addView(name);
        }

        void show(@NonNull String words) {
            name.setText(words);
        }
    }

    /** The view of a model's row: its name, a second line, what a tap does or that it is in use, and where it comes from. */
    private final class Line extends RecyclerView.ViewHolder {
        private final TextView name, second;
        private final ImageView icon, origin;

        Line(@NonNull Context c) {
            super(new LinearLayout(c));
            LinearLayout row = (LinearLayout) itemView;
            row.setGravity(Gravity.CENTER_VERTICAL);
            int side = AssistantUi.dp(c, SIDE_DP), over = AssistantUi.dp(c, 6);
            row.setPadding(side, over, side, over);
            row.setMinimumHeight(AssistantUi.dp(c, ROW_DP));
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout words = new LinearLayout(c);
            words.setOrientation(LinearLayout.VERTICAL);
            name = AssistantUi.text(c);
            // In large text one line would cut two models down to the same word.
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(name);
            second = AssistantUi.text(c);
            words.addView(second);
            row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            icon = glyph(c, row);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            origin = glyph(c, row);
        }

        @NonNull
        private ImageView glyph(@NonNull Context c, @NonNull LinearLayout row) {
            ImageView view = new ImageView(c);
            int side = AssistantUi.dp(c, ICON_DP);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side, side);
            lp.setMarginStart(AssistantUi.dp(c, 12));
            row.addView(view, lp);
            return view;
        }

        void show(@NonNull Row row) {
            Context c = itemView.getContext();
            AssistantUi.body(name, row.quiet ? palette.onSurfaceVariant : palette.onSurface);
            AssistantUi.setText(name, row.name);
            AssistantUi.setVisible(second, row.told != null);
            if (row.told != null) {
                AssistantUi.bodySmall(second, row.wrong ? palette.error : palette.onSurfaceVariant);
                AssistantUi.setText(second, row.told);
            }
            AssistantUi.setVisible(origin, row.origin != 0);
            if (row.origin != 0) {
                origin.setImageResource(row.origin);
                origin.setContentDescription(row.from);
                ImageViewCompat.setImageTintList(origin, ColorStateList.valueOf(palette.onSurfaceVariant));
            }
            AssistantUi.setVisible(icon, row.icon != 0);
            if (row.icon != 0) {
                icon.setImageResource(row.icon);
                ImageViewCompat.setImageTintList(icon,
                    ColorStateList.valueOf(row.chosen && row.does == 0 ? palette.primary : palette.onSurfaceVariant));
            }
            itemView.setSelected(row.chosen);
            itemView.setBackground(row.tap == null ? null
                : androidx.appcompat.content.res.AppCompatResources.getDrawable(c, AssistantUi.selectable(c)));
            itemView.setOnClickListener(row.tap == null ? null : v -> {
                // What it needs first is followed here; a choice, or a way out, is done with it.
                boolean stays = row.does == R.string.assistant_download || row.does == R.string.assistant_cancel || row.does == R.string.assistant_try_again;
                if (!stays) card.dismiss();
                row.tap.run();
            });
            itemView.setClickable(row.tap != null);
            ViewCompat.replaceAccessibilityAction(itemView, AccessibilityActionCompat.ACTION_CLICK, row.does == 0 ? null : c.getString(row.does), null);
        }
    }

    /** A line that is full from its start as far as {@code part}. */
    private static final class Bar extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int full, track;
        private float part;

        Bar(@NonNull Context context, int full, int track) {
            super(context);
            this.full = full;
            this.track = track;
        }

        void set(float part) {
            this.part = Math.max(0f, Math.min(1f, part));
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull android.graphics.Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            paint.setColor(track);
            canvas.drawRoundRect(0f, 0f, w, h, r, r, paint);
            if (part <= 0f) return;
            // Never less than its own round ends.
            float end = Math.max(h, w * part);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            paint.setColor(full);
            canvas.drawRoundRect(rtl ? w - end : 0f, 0f, rtl ? w : end, h, r, r, paint);
        }
    }
}
