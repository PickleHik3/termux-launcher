package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.ViewCompat;
import androidx.core.widget.ImageViewCompat;

import com.termux.R;
import com.termux.ai.TaiModelNames;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * The models that can answer, in a raised card at the model's name: those of the online service, then
 * the two for the phone. A row has a second line only where there is something to say of the model.
 */
final class AssistantModelMenu {
    /** As many of a service's models stand here at first, and with all of them open; one with more is searched in Settings. */
    static final int FEW = 4, MOST = 40;
    private static final float WIDTH_DP = 288f, SIDE_DP = 20f, ROW_DP = 48f, ICON_DP = 20f;

    interface Host {
        @NonNull Map<String, AssistantModelPresenter.Failure> failures();

        void choose(@NonNull String modelId);

        /** {@code id}: as the service names it. */
        void chooseOnline(@NonNull String id);

        void download(@NonNull String modelId);

        void cancelDownload(@NonNull String modelId);

        void loadAgain(@NonNull String modelId);

        void freeUpSpace();

        /** The online service's page in Settings. */
        void openService();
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

        /** The models with a row of their own: the current one, those used before, then as the service lists them. */
        @NonNull
        List<String> shown(boolean whole) {
            LinkedHashSet<String> rows = new LinkedHashSet<>();
            if (!whole && !isShort()) {
                rows.add(current);
                // One the service has dropped would only fail.
                for (String id : used) if (all == null || all.isEmpty() || all.contains(id)) rows.add(id);
            }
            if (all != null) {
                for (String id : all) if (whole || isShort() || rows.size() < FEW) rows.add(id);
            }
            // Not listed, and in use: typed by hand.
            rows.add(current);
            return new ArrayList<>(rows);
        }

        /** Whether there are more than have a row, or may be. */
        boolean hasMore() {
            return all != null && !isShort();
        }

        /** One more row than the few takes the place of the line that would lead to it. */
        private boolean isShort() {
            return all != null && !all.isEmpty() && all.size() <= FEW + 1;
        }
    }

    @NonNull private final AssistantPopupCard card;
    @NonNull private final Host host;
    @Nullable private LinearLayout list;
    @Nullable private AssistantUi.Palette palette;
    @Nullable private AssistantModelStatus.Snapshot models;
    @Nullable private Online online;
    /** All of the service's models are shown. */
    private boolean whole;
    /** The rows' lines that count a download, by model; and what the rows were made for. */
    @NonNull private final Map<String, TextView> counts = new HashMap<>();
    @Nullable private AssistantModelStatus.Snapshot made;
    @NonNull private Map<String, AssistantModelPresenter.Failure> madeWith = Collections.emptyMap();

    AssistantModelMenu(@NonNull AssistantPopupCard card, @NonNull Host host) {
        this.card = card;
        this.host = host;
    }

    boolean isShowing() {
        return list != null;
    }

    void show(@NonNull Context context, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantModelStatus.Snapshot models, @NonNull Online online, @NonNull AssistantUi.Palette p) {
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, AssistantUi.dp(context, 8), 0, AssistantUi.dp(context, 8));
        palette = p;
        this.models = models;
        this.online = online;
        this.list = list;
        whole = false;
        fill();
        card.show(list, at, WIDTH_DP, context.getString(R.string.assistant_model_sheet_title), p, () -> {
            if (this.list == list) this.list = null;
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
        refill();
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
        TextView line = counts.get(model.modelId);
        if (line != null) line.setText(downloading(line.getContext(), model.state));
    }

    @NonNull
    private static String downloading(@NonNull Context c, @NonNull AssistantModelStatus.State state) {
        return state.percent < 0 ? c.getString(R.string.assistant_model_state_downloading_unknown)
            : c.getString(R.string.assistant_model_state_downloading, state.percent);
    }

    void onOnline(@NonNull Online online) {
        this.online = online;
        refill();
    }

    private void refill() {
        if (list == null) return;
        fill();
        card.refit();
    }

    private void fill() {
        Context c = list.getContext();
        list.removeAllViews();
        counts.clear();
        made = models;
        madeWith = new HashMap<>(host.failures());
        String chosen = models.defaultModel.modelId;
        boolean remote = AssistantModelPresenter.isRemote(chosen);
        heading(R.string.tai_answer_online);
        if (!online.ready) {
            row(c.getString(R.string.assistant_model_set_up_online), null, false, R.drawable.ic_assistant_arrow_end, 0, true, false, host::openService);
        } else {
            List<String> ids = online.shown(whole), names = TaiModelNames.of(ids);
            for (int i = 0; i < ids.size(); i++) {
                String id = ids.get(i);
                boolean on = remote && id.equals(online.current);
                row(names.get(i), null, false, on ? R.drawable.ic_rl_check : 0, 0, false, on, () -> host.chooseOnline(id));
            }
            if (online.all == null) row(c.getString(R.string.tai_remote_model_loading), null, false, 0, 0, true, false, null);
            else if (online.hasMore() && !whole) {
                boolean here = !online.all.isEmpty() && online.all.size() <= MOST;
                row(online.all.isEmpty() ? c.getString(R.string.assistant_model_all)
                        : c.getString(R.string.assistant_model_all_count, online.all.size()), null, false,
                    here ? R.drawable.ic_assistant_chevron : R.drawable.ic_assistant_arrow_end, here ? R.string.assistant_job_show : 0, true, false,
                    here ? () -> {
                        whole = true;
                        refill();
                    } : host::openService);
            }
        }
        View line = new View(c);
        line.setBackgroundColor(palette.outlineVariant);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(c, 1)));
        int side = AssistantUi.dp(c, SIDE_DP), over = AssistantUi.dp(c, 8);
        lp.setMargins(side, over, side, over);
        list.addView(line, lp);
        heading(R.string.tai_answer_local);
        local(models.gemmaE2b, !remote && AssistantModelStatus.sameModel(chosen, models.gemmaE2b.modelId), R.string.assistant_model_e2b_desc);
        local(models.gemmaE4b, !remote && AssistantModelStatus.sameModel(chosen, models.gemmaE4b.modelId), R.string.assistant_model_e4b_desc);
    }

    /** One of the phone's: a tap chooses it, or does what it needs first. */
    private void local(@NonNull AssistantModelStatus.Entry model, boolean chosen, int says) {
        Context c = list.getContext();
        String id = model.modelId, name = c.getString(AssistantModelPresenter.fullName(id));
        AssistantModelPresenter.Failure failure = host.failures().get(id);
        AssistantModelStatus.Kind kind = model.state.kind;
        if (failure != null && kind != AssistantModelStatus.Kind.DOWNLOADING && kind != AssistantModelStatus.Kind.READY) {
            switch (failure) {
                case DOWNLOAD_FAILED:
                    row(name, c.getString(R.string.assistant_model_failed), true, R.drawable.ic_assistant_refresh, R.string.assistant_try_again, false, chosen,
                        () -> host.download(id));
                    return;
                case NO_SPACE:
                    row(name, c.getString(R.string.assistant_model_no_space), true, R.drawable.ic_assistant_arrow_end, R.string.assistant_free_up_space, false,
                        chosen, host::freeUpSpace);
                    return;
                case NO_MEMORY:
                    row(name, c.getString(R.string.assistant_model_no_memory), true, R.drawable.ic_assistant_refresh, R.string.assistant_try_again, false, chosen,
                        () -> host.loadAgain(id));
                    return;
                default:
            }
        }
        if (kind == AssistantModelStatus.Kind.DOWNLOADING) {
            counts.put(id, row(name, downloading(c, model.state), false, R.drawable.ic_assistant_close, R.string.assistant_cancel, false, chosen,
                () -> host.cancelDownload(id)));
        } else if (AssistantModelPresenter.selectable(model.state)) {
            row(name, null, false, chosen ? R.drawable.ic_rl_check : 0, 0, false, chosen, () -> host.choose(id));
        } else {
            row(name, c.getString(says), false, R.drawable.ic_ms_download, R.string.assistant_download, false, chosen, () -> host.download(id));
        }
    }

    private void heading(int words) {
        TextView v = AssistantUi.text(list.getContext());
        AssistantUi.type(v, 13f, 18f, true, palette.onSurfaceVariant);
        v.setText(words);
        int side = AssistantUi.dp(v, SIDE_DP), over = AssistantUi.dp(v, 8);
        v.setPadding(side, over, side, AssistantUi.dp(v, 4));
        ViewCompat.setAccessibilityHeading(v, true);
        list.addView(v);
    }

    /**
     * @param told the second line, in the colour of an error for {@code wrong}
     * @param does what the icon at the end stands for, where that is what a tap does; 0 for nothing to say
     * @param quiet it is no model
     * @return the second line, null without one
     */
    @Nullable
    private TextView row(@NonNull String name, @Nullable String told, boolean wrong, @DrawableRes int icon, int does, boolean quiet, boolean chosen,
                     @Nullable Runnable tap) {
        Context c = list.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = AssistantUi.dp(c, SIDE_DP), over = AssistantUi.dp(c, 6);
        row.setPadding(side, over, side, over);
        row.setMinimumHeight(AssistantUi.dp(c, ROW_DP));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView title = AssistantUi.text(c);
        AssistantUi.body(title, quiet ? palette.onSurfaceVariant : palette.onSurface);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setText(name);
        words.addView(title);
        TextView second = told == null ? null : AssistantUi.text(c);
        if (second != null) {
            AssistantUi.bodySmall(second, wrong ? palette.error : palette.onSurfaceVariant);
            second.setText(told);
            words.addView(second);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (icon != 0) {
            ImageView at = new ImageView(c);
            at.setImageResource(icon);
            at.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ImageViewCompat.setImageTintList(at, ColorStateList.valueOf(chosen && does == 0 ? palette.primary : palette.onSurfaceVariant));
            int size = AssistantUi.dp(c, ICON_DP);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(size, size);
            ip.setMarginStart(AssistantUi.dp(c, 12));
            row.addView(at, ip);
        }
        row.setSelected(chosen);
        if (tap != null) {
            row.setBackground(androidx.appcompat.content.res.AppCompatResources.getDrawable(c, AssistantUi.selectable(c)));
            row.setOnClickListener(v -> {
                // What it needs first is followed here; a choice, or a way out, is done with it.
                boolean stays = does == R.string.assistant_download || does == R.string.assistant_cancel || does == R.string.assistant_try_again
                    || does == R.string.assistant_job_show;
                if (!stays) card.dismiss();
                tap.run();
            });
            if (does != 0) ViewCompat.replaceAccessibilityAction(row,
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK, c.getString(does), null);
        }
        list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return second;
    }
}
