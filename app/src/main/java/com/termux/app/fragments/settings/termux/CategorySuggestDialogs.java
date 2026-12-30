package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.termux.R;
import com.termux.ai.FeatureRequest;
import com.termux.ai.TaiCallerRequests;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiManager;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherCategoryAsk;
import com.termux.app.launcher.data.LauncherCategoryCatalogue;
import com.termux.app.launcher.data.LauncherCategoryEdits;
import com.termux.app.launcher.data.LauncherCategoryListStore;
import com.termux.app.launcher.data.LauncherCategoryOrderStore;
import com.termux.app.launcher.data.LauncherCategoryOverrideStore;
import com.termux.app.launcher.data.LauncherCategoryMoves;
import com.termux.app.launcher.data.LauncherCategoryPendingApps;
import com.termux.app.launcher.data.LauncherCategoryProposal;
import com.termux.app.launcher.data.LauncherCategoryReviewStore;
import com.termux.app.launcher.data.LauncherCategorySortPrompt;
import com.termux.app.launcher.drawer.AppDrawerCategoryMovesDialog;
import com.termux.app.launcher.data.LauncherCategorySortPlan;
import com.termux.app.launcher.data.LauncherCategorySortService;
import com.termux.app.launcher.data.LauncherCategorySuggestions;
import com.termux.app.launcher.data.LauncherCategorySuggestions.Change;
import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.notice.AppNotice;
import com.termux.shared.interact.ShareUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Suggest categories for my apps", from the sort chooser: the ways to ask (an online model, an AI
 * chat through the clipboard; the on-device model shown but not offered yet), and the review of
 * what came back, one tick per change. Accepting changes the list at once, then the apps are sorted
 * again and what would move waits for review in the drawer.
 */
final class CategorySuggestDialogs {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "category-suggest");
        thread.setDaemon(true);
        return thread;
    });
    /** A whole drawer's suggestions from a free-plan model: give it time. */
    private static final long REMOTE_TIMEOUT_MS = 180_000L;
    private static final int REPLY_MAX_TOKENS = 4096;

    private CategorySuggestDialogs() {}

    // ------------------------------------------------------------------ the page they stand on

    /** One dialog of the flow, opened on whichever page is in front with what it held so far. */
    private interface Step {
        @NonNull AlertDialog open(@NonNull Context context);
    }

    /** The settings page in front, or null; its rotation makes a new one. */
    @Nullable private static Context sPage;
    /** Where the flow is, or null when none is under way. It outlives the page a rotation ends. */
    @Nullable private static Step sStep;
    @Nullable private static AlertDialog sDialog;
    /** The apps are being sorted into categories kept on this page: it shows the moves itself. */
    private static boolean sAwaitingMoves;
    /** The moves that already waited when that sort began: not its answer. */
    @Nullable private static List<LauncherCategoryMoves.Move> sOlderMoves;
    private static final Runnable MOVES_LISTENER = CategorySuggestDialogs::onMovesChanged;

    /** The page is in front: shows the step the flow had reached before a rotation, if any. */
    static void attach(@NonNull Context page) {
        sPage = page;
        LauncherCategoryReviewStore.setListener(MOVES_LISTENER);
        if (sStep != null && sDialog == null) sDialog = sStep.open(page);
        onMovesChanged();
    }

    /** The page is going: its dialog with it, and the flow too unless the page comes back rotated. */
    static void detach(@NonNull Context page, boolean comesBack) {
        if (sPage != page) return;
        sPage = null;
        LauncherCategoryReviewStore.removeListener(MOVES_LISTENER);
        AlertDialog dialog = sDialog;
        sDialog = null;
        if (dialog != null) dialog.dismiss();
        if (comesBack) return;
        sStep = null;
        sAwaitingMoves = false;
    }

    /** Moves the flow on to {@code step}, or ends it with null. */
    private static void go(@Nullable Step step) {
        AlertDialog before = sDialog;
        sDialog = null;
        sStep = step;
        if (before != null) before.dismiss();
        Context page = sPage;
        if (step != null && page != null) sDialog = step.open(page);
    }

    private static void onMovesChanged() {
        Context page = sPage;
        if (!sAwaitingMoves || page == null || LauncherCategorySortService.isRunning()) return;
        sAwaitingMoves = false;
        // What did not finish is in the page's own sort row, and waits in the drawer.
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(page);
        LauncherCategoryMoves.Review review = store.pending();
        List<LauncherCategoryMoves.Move> older = sOlderMoves;
        sOlderMoves = null;
        if (review != null && !review.moves.equals(older)) showMoves(review);
    }

    private static void showMoves(@NonNull LauncherCategoryMoves.Review review) {
        Context page = sPage;
        // The categories on offer were part of what was just kept: the moves are all there is to ask.
        LauncherCategoryProposal proposal = page == null ? null
            : LauncherCategoryProposal.of(review, null, new LauncherCategoryListStore(page).current());
        if (proposal == null) return;
        boolean[] ticked = AppDrawerCategoryMovesDialog.firstTicks(proposal.moves);
        go(context -> AppDrawerCategoryMovesDialog.show(context, proposal, ticked, () -> go(null)));
    }

    /** The ways to ask, as the sort chooser's cards. */
    static void showRoutes(@NonNull LauncherCategorySortPlan plan) {
        go(context -> routes(context, plan));
    }

    @NonNull
    private static AlertDialog routes(@NonNull Context context, @NonNull LauncherCategorySortPlan plan) {
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        int padH = Math.round(20 * density);
        container.setPadding(padH, Math.round(4 * density), padH, Math.round(4 * density));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(container);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.app_drawer_category_suggest_title)
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel, (d, which) -> go(null))
            .setOnCancelListener(d -> go(null))
            .create();

        boolean online = plan.remote && plan.hasModel();
        container.addView(CategorySortDialogs.buildRow(context, R.drawable.ic_symbol_ai_star,
            online ? context.getString(R.string.app_drawer_category_suggest_online, plan.displayId())
                : context.getString(R.string.app_drawer_category_suggest_online_none),
            context.getString(online ? R.string.app_drawer_category_suggest_online_summary
                : R.string.app_drawer_category_suggest_online_none_summary),
            online ? context.getString(R.string.settings_app_drawer_category_sort_paste_warning) : null,
            online, () -> askOnline(context, plan)));
        container.addView(CategorySortDialogs.buildRow(context, R.drawable.ic_symbol_content_copy,
            context.getString(R.string.settings_app_drawer_category_sort_paste),
            context.getString(R.string.settings_app_drawer_category_sort_paste_summary),
            context.getString(R.string.settings_app_drawer_category_sort_paste_warning),
            true, () -> {
                go(null);
                askByPaste(context);
            }));
        // Shown, not offered: the on-device model's suggestions are not proven yet.
        container.addView(CategorySortDialogs.buildRow(context, R.drawable.ic_symbol_smart_toy,
            context.getString(R.string.settings_app_drawer_category_sort_on_device),
            context.getString(R.string.app_drawer_category_suggest_on_device_later),
            null, false, () -> {}));
        dialog.show();
        return dialog;
    }

    /** What a prompt is built from, read off the main thread. */
    private static final class Snapshot {
        final AppDrawerCategoryList list;
        final Map<String, List<String>> appsBySlug;
        final Map<String, String> labelBySlug;
        final String prompt;

        Snapshot(@NonNull AppDrawerCategoryList list, @NonNull Map<String, List<String>> appsBySlug,
                 @NonNull Map<String, String> labelBySlug, @NonNull String prompt) {
            this.list = list;
            this.appsBySlug = appsBySlug;
            this.labelBySlug = labelBySlug;
            this.prompt = prompt;
        }

        /** The changes {@code reply} proposes, or null when it cannot be read. */
        @Nullable
        List<Change> read(@Nullable String reply) {
            return LauncherCategorySuggestions.parse(reply, list, appsBySlug, labelBySlug);
        }
    }

    /** The categories and the names of the apps in each, as the drawer files them now. Blocking. */
    @WorkerThread
    @NonNull
    private static Snapshot snapshot(@NonNull Context context) {
        AppDrawerCategoryList list = new LauncherCategoryListStore(context).current();
        List<LauncherAppEntry> catalogue = LauncherAppDataProvider.getInstance(context).getAllAppsBlocking();
        LinkedHashMap<String, String> labels = LauncherCategoryCatalogue.labelByPackage(catalogue);
        Map<String, List<String>> appsBySlug = new LinkedHashMap<>();
        for (Map.Entry<String, String> now : LauncherCategoryPendingApps.categoryNow(context, catalogue).entrySet()) {
            String label = labels.get(now.getKey());
            if (label == null) continue;
            appsBySlug.computeIfAbsent(now.getValue(), slug -> new ArrayList<>()).add(label);
        }
        Map<String, String> labelBySlug = new HashMap<>();
        Resources resources = context.getResources();
        for (AppDrawerCategory category : list.all()) labelBySlug.put(category.slug, category.label(resources));
        for (String slug : list.pending()) {
            AppDrawerCategory pending = AppDrawerCategory.builtInFromSlug(slug);
            if (pending != null) labelBySlug.put(slug, pending.label(resources));
        }
        String language = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH);
        return new Snapshot(list, appsBySlug, labelBySlug, LauncherCategorySuggestions.prompt(list, appsBySlug, labelBySlug,
            language.isEmpty() ? "English" : language));
    }

    private static void askOnline(@NonNull Context page, @NonNull LauncherCategorySortPlan plan) {
        Context context = page.getApplicationContext();
        Step asking = shown -> {
            AlertDialog waiting = new MaterialAlertDialogBuilder(shown)
                .setTitle(R.string.app_drawer_category_suggest_title)
                .setMessage(shown.getString(R.string.app_drawer_category_suggest_asking, plan.displayId()))
                .setNegativeButton(android.R.string.cancel, (d, which) -> go(null))
                .setOnCancelListener(d -> go(null))
                .create();
            waiting.show();
            return waiting;
        };
        go(asking);
        IO.execute(() -> {
            String error = null;
            List<Change> changes = null;
            AppDrawerCategoryList list = null;
            try {
                Snapshot snapshot = snapshot(context);
                list = snapshot.list;
                FeatureRequest.Result response = FeatureRequest.get(context).collect(
                    FeatureRequest.Call.chat(TaiFunction.APP_CATEGORIES,
                            TaiCallerRequests.categoryBody(plan.model, snapshot.prompt, REPLY_MAX_TOKENS))
                        .priority(FeatureRequest.Priority.NORMAL)
                        .timeoutMs(Math.max(REMOTE_TIMEOUT_MS, TaiManager.DEFAULT_CHAT_TIMEOUT_MS)));
                if (response.ok()) changes = snapshot.read(response.text);
                else error = response.errorMessage == null ? "" : response.errorMessage;
            } catch (Exception e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String failed = error;
            AppDrawerCategoryList read = list;
            List<Change> found = changes;
            MAIN.post(() -> {
                // Cancelled, or the page was left: a rotation keeps the step.
                if (sStep != asking) return;
                go(null);
                if (failed != null || read == null) say(failed);
                else if (found == null) say(context.getString(R.string.app_drawer_category_suggest_unreadable));
                else showReview(read, onOffer(context, read), found);
            });
        });
    }

    private static void askByPaste(@NonNull Context from) {
        // The answer's step outlives the page it was asked from.
        Context context = from.getApplicationContext();
        IO.execute(() -> {
            Snapshot snapshot;
            try {
                snapshot = snapshot(context);
            } catch (RuntimeException e) {
                MAIN.post(() -> say(e.getMessage()));
                return;
            }
            MAIN.post(() -> {
                Context page = sPage;
                if (page == null) return;
                copy(page, snapshot.prompt, false);
                showPasteBack(snapshot.prompt, R.string.app_drawer_category_suggest_title, reply -> {
                    List<Change> found = snapshot.read(reply);
                    if (found != null) showReview(snapshot.list, onOffer(context, snapshot.list), found);
                    else say(context.getString(R.string.app_drawer_category_suggest_unreadable));
                });
            });
        });
    }

    /** Why there are no suggestions, on the page in front. */
    private static void say(@Nullable String why) {
        Context page = sPage;
        if (page == null) return;
        AppNotice.show(page, page.getString(R.string.app_drawer_category_suggest_failed, why == null ? "" : why), true);
    }

    /** What a re-sort by the AI chat is asked about and measured against, read off the main thread. */
    private static final class Resort {
        final AppDrawerCategoryList list;
        final List<LauncherCategorySortPrompt.AppEntry> apps;
        final Map<String, String> now;
        final Map<String, String> labels;
        final java.util.Set<String> dragged;
        /** Where the built-in rules are sure an app belongs. */
        final Map<String, String> sure;

        Resort(@NonNull AppDrawerCategoryList list, @NonNull List<LauncherCategorySortPrompt.AppEntry> apps,
               @NonNull Map<String, String> now, @NonNull Map<String, String> labels,
               @NonNull java.util.Set<String> dragged, @NonNull Map<String, String> sure) {
            this.list = list;
            this.apps = apps;
            this.now = now;
            this.labels = labels;
            this.dragged = dragged;
            this.sure = sure;
        }
    }

    /**
     * The categories changed and no model can run: the AI chat sorts the apps not placed by hand
     * again, and what its answer would move is shown as moves to review, here.
     */
    private static void resortByPaste(@NonNull Context context) {
        IO.execute(() -> {
            Resort resort;
            try {
                AppDrawerCategoryList list = new LauncherCategoryListStore(context).current();
                List<LauncherAppEntry> catalogue = LauncherAppDataProvider.getInstance(context).getAllAppsBlocking();
                Map<String, String> labels = LauncherCategoryCatalogue.labelByPackage(catalogue);
                Map<String, String> now = LauncherCategoryPendingApps.categoryNow(context, catalogue);
                java.util.Set<String> dragged = new LauncherCategoryOverrideStore(context).packages();
                List<LauncherCategorySortPrompt.AppEntry> apps = new ArrayList<>();
                for (Map.Entry<String, String> app : now.entrySet()) {
                    if (dragged.contains(app.getKey().toLowerCase(Locale.US))) continue;
                    String label = labels.get(app.getKey());
                    apps.add(new LauncherCategorySortPrompt.AppEntry(app.getKey(), label == null ? app.getKey() : label));
                }
                resort = new Resort(list, apps, now, labels, dragged,
                    LauncherCategoryPendingApps.sure(catalogue, LauncherCategoryPendingApps.placement(context)));
            } catch (RuntimeException e) {
                MAIN.post(() -> say(e.getMessage()));
                return;
            }
            MAIN.post(() -> {
                Context page = sPage;
                if (page == null || resort.apps.isEmpty()) return;
                String prompt = LauncherCategorySortPrompt.pasteablePrompt(resort.list, resort.apps);
                copy(page, prompt, false);
                showPasteBack(prompt, R.string.app_drawer_category_suggest_resort_title, reply -> {
                    java.util.Set<String> asked = new java.util.HashSet<>();
                    for (LauncherCategorySortPrompt.AppEntry app : resort.apps) asked.add(app.packageName);
                    Map<String, String> answers = LauncherCategorySortPrompt.parsePastedReply(resort.list, reply, asked);
                    List<LauncherCategoryMoves.Move> moves = LauncherCategoryMoves.plan(resort.now, answers,
                        resort.labels, resort.dragged, resort.list, resort.sure);
                    if (moves.isEmpty()) {
                        AppNotice.show(context, R.string.app_drawer_category_review_none, false);
                        return;
                    }
                    LauncherCategoryMoves.Review review =
                        new LauncherCategoryMoves.Review(LauncherCategoryMoves.Reason.LIST, null, moves);
                    new LauncherCategoryReviewStore(context).offer(review);
                    showMoves(review);
                });
            });
        });
    }

    private static void copy(@NonNull Context context, @NonNull String prompt, boolean toast) {
        ShareUtils.copyTextToClipboard(context, "Trmx Launcher category suggestions", prompt, null);
        if (toast) AppNotice.show(context, R.string.settings_app_drawer_category_sort_paste_copied, false);
    }

    private static void showPasteBack(@NonNull String prompt, @androidx.annotation.StringRes int title,
                                      @NonNull java.util.function.Consumer<String> onReply) {
        String[] typed = {""};
        go(context -> pasteBack(context, prompt, title, typed, onReply));
    }

    /** @param typed what is in the field so far, kept by the caller */
    @NonNull
    private static AlertDialog pasteBack(@NonNull Context context, @NonNull String prompt,
                                         @androidx.annotation.StringRes int title, @NonNull String[] typed,
                                         @NonNull java.util.function.Consumer<String> onReply) {
        float density = context.getResources().getDisplayMetrics().density;
        TextInputLayout inputLayout = new TextInputLayout(context);
        inputLayout.setHint(context.getString(R.string.settings_app_drawer_category_sort_paste_input_hint));
        TextInputEditText input = new TextInputEditText(inputLayout.getContext());
        inputLayout.addView(input, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setSingleLine(false);
        input.setMinLines(6);
        input.setMaxLines(12);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setText(typed[0]);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}

            @Override public void afterTextChanged(Editable text) {
                typed[0] = text.toString();
            }
        });
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padH = Math.round(24 * density);
        layout.setPadding(padH, Math.round(8 * density), padH, 0);
        layout.addView(inputLayout, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(R.string.settings_app_drawer_category_sort_paste_dialog_body)
            .setView(layout)
            .setPositiveButton(R.string.settings_app_drawer_category_sort_paste_apply, (d, which) -> {
                go(null);
                onReply.accept(typed[0]);
            })
            .setNeutralButton(R.string.settings_app_drawer_category_sort_paste_copy_again, null)
            .setNegativeButton(android.R.string.cancel, (d, which) -> go(null))
            .setOnCancelListener(d -> go(null))
            .create();
        dialog.show();
        View copyButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (copyButton != null) copyButton.setOnClickListener(v -> copy(context, prompt, true));
        return dialog;
    }

    /**
     * One tick per change, all ticked; the defaults on offer come first. Accepting writes the new
     * list, then asks the model where the apps go now.
     */
    static void showReview(@NonNull AppDrawerCategoryList list, @NonNull List<AppDrawerCategory> onOffer,
                           @NonNull List<Change> suggested) {
        List<Change> changes = new ArrayList<>();
        for (AppDrawerCategory category : onOffer) changes.add(Change.adopt(category.slug));
        changes.addAll(suggested);
        boolean[] ticked = new boolean[changes.size()];
        java.util.Arrays.fill(ticked, true);
        go(context -> review(context, list, changes, ticked));
    }

    @NonNull
    private static List<AppDrawerCategory> onOffer(@NonNull Context context, @NonNull AppDrawerCategoryList list) {
        return list.onOffer(category -> category.label(context.getResources()));
    }

    /** @param ticked the ticks so far, kept by the caller */
    @NonNull
    private static AlertDialog review(@NonNull Context context, @NonNull AppDrawerCategoryList list,
                                      @NonNull List<Change> changes, @NonNull boolean[] ticked) {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context)
            .setOnCancelListener(d -> go(null));
        if (changes.isEmpty()) {
            return builder
                .setTitle(R.string.app_drawer_category_suggest_title)
                .setMessage(R.string.app_drawer_category_suggest_none)
                .setPositiveButton(android.R.string.ok, (d, which) -> go(null))
                .show();
        }
        CharSequence[] rows = new CharSequence[changes.size()];
        for (int i = 0; i < rows.length; i++) rows[i] = describe(context, list, changes.get(i));
        AlertDialog dialog = builder
            .setTitle(R.string.app_drawer_category_suggest_review_title)
            .setMultiChoiceItems(rows, ticked, (d, which, isChecked) -> ticked[which] = isChecked)
            .setPositiveButton(R.string.app_drawer_category_suggest_apply, (d, which) -> {
                go(null);
                List<Change> accepted = new ArrayList<>();
                for (int i = 0; i < ticked.length; i++) if (ticked[i]) accepted.add(changes.get(i));
                apply(context, accepted);
            })
            .setNegativeButton(android.R.string.cancel, (d, which) -> go(null))
            .show();
        AppDrawerCategoryMovesDialog.keepWhole(dialog);
        return dialog;
    }

    private static void apply(@NonNull Context context, @NonNull List<Change> accepted) {
        if (accepted.isEmpty()) return;
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            boolean ok = true;
            try {
                LauncherCategoryListStore list = new LauncherCategoryListStore(app);
                // A change turned down this time is offered again; a default the person unticked is not.
                AppDrawerCategoryList current = list.current();
                for (AppDrawerCategory offered : onOffer(app, current)) {
                    boolean taken = false;
                    for (Change change : accepted)
                        if (change.type == Change.Type.ADOPT && offered.slug.equals(change.slug)) taken = true;
                    if (!taken) current = current.declining(offered.slug);
                }
                list.write(current);
                new LauncherCategoryEdits(app, list, new LauncherCategoryOrderStore(app),
                    new LauncherCategoryOverrideStore(app))
                    .apply(LauncherCategorySuggestions.apply(list.current(), accepted));
            } catch (Exception e) {
                ok = false;
            }
            boolean done = ok;
            MAIN.post(() -> {
                if (!done) {
                    AppNotice.show(app, app.getString(R.string.app_drawer_category_suggest_failed, ""), false);
                    return;
                }
                CategorySortNow.propose(app, LauncherCategoryAsk.everyApp(), outcome -> {
                    if (outcome == CategorySortNow.Proposed.NO_MODEL) {
                        resortByPaste(app);
                        return;
                    }
                    // Behind another sort the question waits in the drawer instead.
                    if (outcome != CategorySortNow.Proposed.STARTED) return;
                    LauncherCategoryMoves.Review waiting = new LauncherCategoryReviewStore(app).pending();
                    sOlderMoves = waiting == null ? null : waiting.moves;
                    sAwaitingMoves = sPage != null;
                    AppNotice.show(app, app.getString(R.string.app_drawer_category_suggest_sorting), false);
                });
            });
        });
    }

    @NonNull
    static String describe(@NonNull Context context, @NonNull AppDrawerCategoryList list, @NonNull Change change) {
        switch (change.type) {
            case ADOPT:
                return context.getString(R.string.app_drawer_category_suggest_add, label(context, list, change.slug));
            case ADD:
                return change.description == null
                    ? context.getString(R.string.app_drawer_category_suggest_add, change.name)
                    : context.getString(R.string.app_drawer_category_suggest_add_described, change.name,
                        change.description);
            case SPLIT: {
                List<String> names = new ArrayList<>();
                for (LauncherCategorySuggestions.Part part : change.parts) names.add(part.name);
                return context.getString(R.string.app_drawer_category_suggest_split,
                    label(context, list, change.slug), String.join(", ", names));
            }
            case RENAME:
                return context.getString(R.string.app_drawer_category_suggest_rename,
                    label(context, list, change.slug), change.name);
            case MERGE:
            default:
                AppDrawerCategory into = change.into == null ? null : list.fromSlug(change.into);
                return context.getString(R.string.app_drawer_category_suggest_merge,
                    label(context, list, change.slug),
                    into != null ? into.label(context.getResources()) : String.valueOf(change.into));
        }
    }

    @NonNull
    private static String label(@NonNull Context context, @NonNull AppDrawerCategoryList list, @Nullable String slug) {
        if (slug == null) return "";
        AppDrawerCategory category = list.fromSlug(slug);
        if (category == null) category = AppDrawerCategory.builtInFromSlug(slug);
        return category == null ? slug : category.label(context.getResources());
    }
}
