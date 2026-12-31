package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.page.ModelMark;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;

/**
 * The card at the model's name: how full the open chat is, with the way to the AI settings; under it who can answer, in one
 * list; and at its foot how long an online model thinks. First stand the models that were used, then the coding agents and
 * the phone's own, and under a line the rest of what the online service has, which may be hundreds. A row has a second line
 * only where there is something to say of the model.
 */
final class AssistantModelMenu {
    private static final float WIDTH_DP = 300f, SIDE_DP = 20f, ROW_DP = 50f, ICON_DP = 20f, TOUCH_DP = 48f;
    /** As many of the used models stand over the agents. */
    private static final int USED = 4;

    interface Host {
        @NonNull Map<String, AssistantModelPresenter.Failure> failures();

        void choose(@NonNull String modelId);

        /** New chats are held with it. */
        void chooseAgent(@NonNull CodingAgent agent);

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

        /** How long an online model thinks, as the setting has it ({@code assistant.thinking}). */
        @NonNull String thinking();

        void setThinking(@NonNull String value);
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

        /** Those over the agents: the one in use, if {@code chosen}, and those used before, while the service has them. */
        @NonNull
        List<String> first(boolean chosen) {
            LinkedHashSet<String> rows = new LinkedHashSet<>();
            if (chosen || used.isEmpty()) rows.add(current);
            for (String id : used) if (rows.size() < USED && (all == null || all.isEmpty() || all.contains(id))) rows.add(id);
            rows.remove("");
            return new ArrayList<>(rows);
        }

        /** The service was asked and does not say what it has: another model is typed in Settings. */
        boolean saysNothing() {
            return all != null && all.isEmpty();
        }
    }

    /** The coding agents that can answer instead of a model, and the one that does; none where they are switched off. */
    static final class Agents {
        static final Agents NONE = new Agents(Collections.emptyList(), null, Collections.emptySet());

        @NonNull final List<CodingAgent> all;
        @Nullable final CodingAgent chosen;
        /** Those that say the user is not signed in. */
        @NonNull final Set<CodingAgent> signedOut;

        Agents(@NonNull List<CodingAgent> all, @Nullable CodingAgent chosen, @NonNull Set<CodingAgent> signedOut) {
            this.all = all;
            this.chosen = chosen;
            this.signedOut = signedOut;
        }
    }

    /** What stands in one row of the list. */
    private static final class Row {
        @NonNull final String name;
        /** The second line, in the colour of an error for {@code wrong}. */
        @Nullable String told;
        boolean wrong;
        @DrawableRes int icon;
        /** What the icon at the end stands for, where that is what a tap does; 0 for nothing to say. */
        int does;
        /** It is no model; it is the line between two groups. */
        boolean quiet, line;
        /** Whose it is, said at its end: an agent, or the phone's own. */
        int whose;
        boolean chosen;
        /** One of the phone's own, by its id. */
        @Nullable String local;
        /** One of the service's, by its id. */
        @Nullable String online;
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
    @NonNull private List<Row> rows = Collections.emptyList();
    /** What the rows were made for. */
    @Nullable private AssistantModelStatus.Snapshot made;
    @NonNull private Map<String, AssistantModelPresenter.Failure> madeWith = Collections.emptyMap();
    /** The open chat's numbers; null while nothing is known of it. */
    @Nullable private AssistantChatMeter.Reading chat;
    private LinearLayout numbers;
    private LinearLayout thinks;
    @Nullable private ModelMark ring;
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

    /** {@code about}: what there is to say and do about the agent that answers in the open chat; null for none. */
    void show(@NonNull Context context, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantModelStatus.Snapshot models, @NonNull Online online,
              @NonNull Agents agents, @Nullable View about, @Nullable AssistantChatMeter.Reading chat, @NonNull AssistantUi.Palette p) {
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        palette = p;
        this.models = models;
        this.online = online;
        this.agents = agents;
        this.chat = chat;
        content.addView(context(context));
        if (about != null) content.addView(about);
        content.addView(line(context), under(context));
        RecyclerView list = (RecyclerView) LayoutInflater.from(context).inflate(R.layout.assistant_model_list, content, false);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setItemAnimator(null);
        rows = rows(context);
        list.setAdapter(new Rows());
        content.addView(list);
        thinks = thinking(context);
        content.addView(thinks);
        this.content = content;
        this.list = list;
        showNumbers();
        AssistantUi.setVisible(thinks, thinksOnline());
        card.show(new AssistantPopupCard.Card(content, at, WIDTH_DP, context.getString(R.string.assistant_model_sheet_title), p).scrolls().gone(() -> {
            if (this.content != content) return;
            this.content = null;
            this.list = null;
        }));
        showChosen();
    }

    /** Once it is laid out, and before it is drawn: the list goes to the model in use, where that is further down than the card shows. */
    private void showChosen() {
        RecyclerView list = this.list;
        if (list == null) return;
        // What a view asks for in its own layout is forgotten at the end of that: its parent is listened to.
        View around = content;
        around.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom, int wasLeft, int wasTop, int wasRight, int wasBottom) {
                around.removeOnLayoutChangeListener(this);
                LinearLayoutManager lines = (LinearLayoutManager) list.getLayoutManager();
                int at = 0;
                while (at < rows.size() && !rows.get(at).chosen) at++;
                if (at == rows.size() || at <= lines.findLastCompletelyVisibleItemPosition()) return;
                lines.scrollToPositionWithOffset(at, (list.getHeight() - AssistantUi.dp(list, ROW_DP)) / 2);
            }
        });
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
            list.getAdapter().notifyItemChanged(i, model);
        }
    }

    @NonNull
    private static String downloading(@NonNull Context c, @NonNull AssistantModelStatus.State state) {
        return state.percent < 0 ? c.getString(R.string.assistant_model_state_downloading_unknown)
            : c.getString(R.string.assistant_model_state_downloading, state.percent);
    }

    void onAgents(@NonNull Agents agents) {
        if (this.agents.all.equals(agents.all) && this.agents.chosen == agents.chosen && this.agents.signedOut.equals(agents.signedOut)) return;
        this.agents = agents;
        remake();
    }

    void onOnline(@NonNull Online online) {
        // One that was there already stays where it is.
        boolean known = this.online != null && this.online.all != null && !this.online.all.isEmpty();
        boolean first = !known && list != null && !list.canScrollVertically(-1);
        this.online = online;
        remake();
        if (first) showChosen();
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
        rows = rows(list.getContext());
        AssistantUi.setVisible(thinks, thinksOnline());
        list.getAdapter().notifyDataSetChanged();
        card.refit();
    }

    // ------------------------------------------------------------------------------- the chat

    /** How full the chat is, in tokens, with what it cost under that, and the way to the AI settings. */
    @NonNull
    private View context(@NonNull Context c) {
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int side = AssistantUi.dp(c, SIDE_DP);
        // The settings' picture ends where those of the rows do.
        top.setPaddingRelative(side, AssistantUi.dp(c, 6), AssistantUi.dp(c, SIDE_DP - (TOUCH_DP - ICON_DP) / 2f), 0);
        numbers = new LinearLayout(c);
        numbers.setOrientation(LinearLayout.VERTICAL);
        taken = AssistantUi.text(c);
        AssistantUi.rowSmall(taken, palette.onSurfaceVariant);
        taken.setGravity(Gravity.CENTER_VERTICAL);
        taken.setCompoundDrawablePadding(AssistantUi.dp(c, 9));
        ring = new ModelMark(c);
        ring.setBounds(0, 0, ring.getIntrinsicWidth(), ring.getIntrinsicHeight());
        numbers.addView(taken);
        cost = AssistantUi.text(c);
        AssistantUi.rowSmall(cost, palette.onSurfaceVariant);
        cost.setPaddingRelative(ring.getIntrinsicWidth() + taken.getCompoundDrawablePadding(), 0, 0, 0);
        numbers.addView(cost);
        top.addView(numbers, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageButton settings = AssistantUi.iconButton(c, R.drawable.ic_rl_settings, R.string.assistant_ai_settings, palette.onSurface, ICON_DP, TOUCH_DP);
        settings.setOnClickListener(v -> {
            card.dismiss();
            host.openAiSettings();
        });
        top.addView(settings);
        return top;
    }

    private void showNumbers() {
        Context c = numbers.getContext();
        // With no numbers it says whose card it is.
        boolean known = chat != null;
        taken.setCompoundDrawablesRelative(known ? ring : null, null, null, null);
        AssistantUi.setVisible(cost, known && AssistantChatMeter.cost(chat.spent, c.getResources().getConfiguration().getLocales().get(0)) != null);
        if (!known) {
            AssistantUi.setText(taken, agents.chosen != null ? agents.chosen.title : c.getString(R.string.assistant_model_sheet_title));
            return;
        }
        java.util.Locale locale = c.getResources().getConfiguration().getLocales().get(0);
        ring.set(com.termux.app.page.PageDock.Model.READY, Math.round(chat.context.percent()), palette.onSurface, palette.primary);
        AssistantUi.setText(taken, c.getString(R.string.assistant_context_of, AssistantChatMeter.tokens(chat.context.usedTokens, locale),
            AssistantChatMeter.tokens(chat.context.windowTokens, locale)));
        String spent = AssistantChatMeter.cost(chat.spent, locale);
        // Not all of it has a price that is known, or its tokens were guessed.
        if (spent != null) AssistantUi.setText(cost, chat.spent.unpriced > 0 ? c.getString(R.string.assistant_cost_least, spent)
            : chat.spent.estimated > 0 ? c.getString(R.string.assistant_cost_about, spent) : spent);
    }

    @NonNull
    private View line(@NonNull Context c) {
        View line = new View(c);
        line.setBackgroundColor(palette.hair());
        return line;
    }

    @NonNull
    private static LinearLayout.LayoutParams under(@NonNull Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(c, 1)));
        int side = AssistantUi.dp(c, SIDE_DP);
        lp.setMargins(side, AssistantUi.dp(c, 4), side, AssistantUi.dp(c, 4));
        return lp;
    }

    // ------------------------------------------------------------------------------- how long it thinks

    /** An online model answers: how long it thinks is the user's to say. */
    private boolean thinksOnline() {
        return online != null && online.ready && agents.chosen == null && models != null && AssistantModelPresenter.isRemote(models.defaultModel.modelId);
    }

    @NonNull
    private LinearLayout thinking(@NonNull Context c) {
        LinearLayout block = new LinearLayout(c);
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(line(c), under(c));
        LinearLayout top = new LinearLayout(c);
        int side = AssistantUi.dp(c, SIDE_DP);
        top.setPadding(side, AssistantUi.dp(c, 8), side, 0);
        TextView name = AssistantUi.text(c), value = AssistantUi.text(c);
        AssistantUi.rowSmall(name, palette.onSurfaceVariant);
        AssistantUi.rowSmall(value, palette.onSurface);
        name.setText(R.string.assistant_set_thinking_title);
        top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(value);
        block.addView(top);
        List<String> values = java.util.Arrays.asList(c.getResources().getStringArray(R.array.assistant_set_thinking_values));
        String[] words = c.getResources().getStringArray(R.array.assistant_set_thinking_entries);
        AssistantStepSlider slider = new AssistantStepSlider(c, palette, c.getString(R.string.assistant_set_thinking_title), words);
        slider.setStep(Math.max(0, values.indexOf(host.thinking())));
        value.setText(words[slider.getProgress()]);
        slider.setOnStep(step -> {
            value.setText(words[step]);
            host.setThinking(values.get(step));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AssistantUi.dp(c, 46));
        lp.bottomMargin = AssistantUi.dp(c, 6);
        block.addView(slider, lp);
        return block;
    }

    // ------------------------------------------------------------------------------- the models

    @NonNull
    private List<Row> rows(@NonNull Context c) {
        made = models;
        madeWith = new HashMap<>(host.failures());
        String chosen = agents.chosen != null ? "" : models.defaultModel.modelId;
        boolean remote = AssistantModelPresenter.isRemote(chosen);
        List<Row> rows = new ArrayList<>();
        List<String> first = online.ready ? online.first(remote) : Collections.emptyList();
        if (online.ready) addOnline(rows, first, remote);
        else rows.add(leads(c.getString(R.string.assistant_model_set_up_online)));
        for (CodingAgent agent : agents.all) {
            Row row = new Row(agent.title);
            row.whose = R.string.assistant_whose_agent;
            row.chosen = agent == agents.chosen;
            if (row.chosen) row.icon = R.drawable.ic_rl_check;
            if (agents.signedOut.contains(agent)) row.told = c.getString(R.string.assistant_agent_not_signed_in);
            row.tap = () -> host.chooseAgent(agent);
            rows.add(row);
        }
        rows.add(local(c, models.gemmaE2b, !remote && AssistantModelStatus.sameModel(chosen, models.gemmaE2b.modelId), R.string.assistant_model_e2b_desc));
        rows.add(local(c, models.gemmaE4b, !remote && AssistantModelStatus.sameModel(chosen, models.gemmaE4b.modelId), R.string.assistant_model_e4b_desc));
        if (!online.ready) return rows;
        List<String> rest = online.shown();
        rest.removeAll(new java.util.HashSet<>(first));
        if (!rest.isEmpty() || online.all == null || online.saysNothing()) {
            Row line = new Row("");
            line.line = true;
            rows.add(line);
        }
        addOnline(rows, rest, remote);
        if (online.all == null) {
            Row loading = new Row(c.getString(R.string.tai_remote_model_loading));
            loading.quiet = true;
            rows.add(loading);
        } else if (online.saysNothing()) {
            rows.add(leads(c.getString(R.string.assistant_model_all)));
        }
        return rows;
    }

    private void addOnline(@NonNull List<Row> rows, @NonNull List<String> ids, boolean remote) {
        // Named with all the others, once: some services have hundreds.
        List<String> all = online.shown(), names = named(all);
        for (String id : ids) {
            int at = all.indexOf(id);
            Row row = new Row(at < 0 ? com.termux.ai.TaiModelNames.of(Collections.singletonList(id)).get(0) : names.get(at));
            row.chosen = remote && id.equals(online.current);
            if (row.chosen) row.icon = R.drawable.ic_rl_check;
            row.tap = () -> host.chooseOnline(id);
            rows.add(row);
        }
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
        Row row = new Row(c.getString(AssistantModelPresenter.fullName(id)));
        row.local = id;
        row.whose = R.string.tai_answer_local;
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

    private final class Rows extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemCount() {
            return rows.size();
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position).line ? 1 : 0;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            if (type == 0) return new Line(parent.getContext());
            View line = line(parent.getContext());
            line.setLayoutParams(new RecyclerView.LayoutParams(under(parent.getContext())));
            return new RecyclerView.ViewHolder(line) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof Line) ((Line) holder).show(rows.get(position));
        }
    }

    /** The view of a row: its name over a second line, whose it is, and an icon at the end. */
    private final class Line extends RecyclerView.ViewHolder {
        private final TextView name, second, whose;
        private final ImageView icon;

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
            whose = AssistantUi.text(c);
            AssistantUi.rowSmall(whose, palette.onSurfaceVariant);
            whose.setSingleLine(true);
            row.addView(whose, after(c, 12));
            icon = new ImageView(c);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams ip = after(c, 12);
            ip.width = ip.height = AssistantUi.dp(c, ICON_DP);
            row.addView(icon, ip);
        }

        @NonNull
        private LinearLayout.LayoutParams after(@NonNull Context c, float gapDp) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginStart(AssistantUi.dp(c, gapDp));
            return lp;
        }

        void show(@NonNull Row row) {
            Context c = itemView.getContext();
            AssistantUi.row(name, row.quiet ? palette.onSurfaceVariant : palette.onSurface);
            AssistantUi.setText(name, row.name);
            AssistantUi.setVisible(second, row.told != null);
            if (row.told != null) {
                AssistantUi.rowSmall(second, row.wrong ? palette.error : palette.onSurfaceVariant);
                AssistantUi.setText(second, row.told);
            }
            AssistantUi.setVisible(whose, row.whose != 0);
            if (row.whose != 0) whose.setText(row.whose);
            AssistantUi.setVisible(icon, row.icon != 0);
            if (row.icon != 0) {
                icon.setImageResource(row.icon);
                ImageViewCompat.setImageTintList(icon,
                    ColorStateList.valueOf(row.chosen && row.does == 0 ? palette.success : palette.onSurfaceVariant));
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
}
