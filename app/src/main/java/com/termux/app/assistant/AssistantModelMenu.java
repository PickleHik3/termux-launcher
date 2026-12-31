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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;

/**
 * A raised card at the model's name: how full the open chat is, with the way to the AI settings, and under it
 * the models that can answer, in one list. Those of the online service stand as it lists them, then the two for
 * the phone. A row has a second line only where there is something to say of the model.
 */
final class AssistantModelMenu {
    private static final float WIDTH_DP = 288f, SIDE_DP = 20f, ROW_DP = 48f, ICON_DP = 20f, TOUCH_DP = 48f;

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
        /** It is no model; it is the heading over them. */
        boolean quiet, heading;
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
        content.addView(line(context));
        RecyclerView list = (RecyclerView) LayoutInflater.from(context).inflate(R.layout.assistant_model_list, content, false);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setItemAnimator(null);
        rows = rows(context);
        list.setAdapter(new Rows());
        content.addView(list);
        this.content = content;
        this.list = list;
        showNumbers();
        card.showScrolling(content, at, WIDTH_DP, context.getString(R.string.assistant_model_sheet_title), p, () -> {
            if (this.content != content) return;
            this.content = null;
            this.list = null;
        });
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
        list.getAdapter().notifyDataSetChanged();
        card.refit();
    }

    // ------------------------------------------------------------------------------- the chat

    /** The heading with the way to the AI settings; under it how full the chat is, what that is in tokens, and its cost. */
    @NonNull
    private View context(@NonNull Context c) {
        int side = AssistantUi.dp(c, SIDE_DP);
        LinearLayout block = new LinearLayout(c);
        block.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = AssistantUi.text(c);
        AssistantUi.typeWeight(title, 16f, 22f, 600, palette.onSurface);
        if (agents.chosen != null) title.setText(agents.chosen.title);
        else title.setText(R.string.assistant_context);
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
        List<Row> rows = new ArrayList<>();
        if (!agents.all.isEmpty()) {
            Row over = new Row(c.getString(R.string.assistant_agents_header));
            over.heading = true;
            rows.add(over);
        }
        for (CodingAgent agent : agents.all) {
            Row row = new Row(agent.title);
            row.chosen = agent == agents.chosen;
            if (row.chosen) row.icon = R.drawable.ic_rl_check;
            if (agents.signedOut.contains(agent)) row.told = c.getString(R.string.assistant_agent_not_signed_in);
            row.tap = () -> host.chooseAgent(agent);
            rows.add(row);
        }
        Row heading = new Row(c.getString(R.string.tai_sources_header));
        heading.heading = true;
        rows.add(heading);
        if (!online.ready) {
            rows.add(leads(c.getString(R.string.assistant_model_set_up_online)));
        } else {
            List<String> ids = online.shown(), names = named(ids);
            for (int i = 0; i < ids.size(); i++) {
                String id = ids.get(i);
                Row row = new Row(names.get(i));
                row.online = id;
                row.chosen = remote && id.equals(online.current);
                if (row.chosen) row.icon = R.drawable.ic_rl_check;
                row.tap = () -> host.chooseOnline(id);
                rows.add(row);
            }
            if (online.all == null) {
                Row loading = new Row(c.getString(R.string.tai_remote_model_loading));
                loading.quiet = true;
                rows.add(loading);
            } else if (online.saysNothing()) {
                rows.add(leads(c.getString(R.string.assistant_model_all)));
            }
        }
        rows.add(local(c, models.gemmaE2b, !remote && AssistantModelStatus.sameModel(chosen, models.gemmaE2b.modelId), R.string.assistant_model_e2b_desc));
        rows.add(local(c, models.gemmaE4b, !remote && AssistantModelStatus.sameModel(chosen, models.gemmaE4b.modelId), R.string.assistant_model_e4b_desc));
        if (!agents.all.isEmpty()) usedFirst(rows, rows.indexOf(heading) + 1);
        return rows;
    }

    /**
     * Under the agents the model in use, or that was before an agent was, is the first one, from {@code from} on. In its place
     * among a service's hundreds the list would go to it once the service has said what it has: away from the agents, and under
     * a finger that is on one.
     */
    private void usedFirst(@NonNull List<Row> rows, int from) {
        String used = models.defaultModel.modelId;
        boolean remote = AssistantModelPresenter.isRemote(used);
        for (int i = from; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (remote ? !online.current.equals(row.online) : row.local == null || !AssistantModelStatus.sameModel(used, row.local)) continue;
            rows.add(from, rows.remove(i));
            return;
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
            return rows.get(position).heading ? 1 : 0;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return type == 1 ? new RecyclerView.ViewHolder(new Heading(parent.getContext())) { } : new Line(parent.getContext());
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof Line) ((Line) holder).show(rows.get(position));
            else ((Heading) holder.itemView).show(rows.get(position).name, position > 0);
        }
    }

    /** The name over a group, under a line where another group stands before it. */
    private final class Heading extends LinearLayout {
        private final View line;
        private final TextView name;

        Heading(@NonNull Context c) {
            super(c);
            setOrientation(VERTICAL);
            line = line(c);
            addView(line);
            name = AssistantUi.text(c);
            AssistantUi.type(name, 13f, 18f, true, palette.onSurfaceVariant);
            int side = AssistantUi.dp(c, SIDE_DP);
            name.setPadding(side, AssistantUi.dp(c, 16), side, AssistantUi.dp(c, 4));
            ViewCompat.setAccessibilityHeading(name, true);
            addView(name);
            setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void show(@NonNull String words, boolean after) {
            AssistantUi.setVisible(line, after);
            name.setText(words);
        }
    }

    /** The view of a model's row: its name, whether it is one of the phone's, a second line, and an icon at the end. */
    private final class Line extends RecyclerView.ViewHolder {
        private final TextView name, second, local;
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
            // As wide as the two are: only a name too long for the row gives way to the capsule.
            LinearLayout named = new LinearLayout(c);
            named.setGravity(Gravity.CENTER_VERTICAL);
            named.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            local = AssistantUi.text(c);
            AssistantUi.meta(local, palette.onSurfaceVariant);
            local.setText(R.string.tai_answer_local);
            local.setSingleLine(true);
            local.setBackground(AssistantUi.fill(quietFill(), AssistantUi.dp(c, 100)));
            int in = AssistantUi.dp(c, 8), thin = AssistantUi.dp(c, 2);
            local.setPadding(in, thin, in, thin);
            named.addView(local, after(c, 8));
            words.addView(named, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            second = AssistantUi.text(c);
            words.addView(second);
            row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
            AssistantUi.body(name, row.quiet ? palette.onSurfaceVariant : palette.onSurface);
            AssistantUi.setText(name, row.name);
            AssistantUi.setVisible(second, row.told != null);
            if (row.told != null) {
                AssistantUi.bodySmall(second, row.wrong ? palette.error : palette.onSurfaceVariant);
                AssistantUi.setText(second, row.told);
            }
            AssistantUi.setVisible(local, row.local != null);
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
