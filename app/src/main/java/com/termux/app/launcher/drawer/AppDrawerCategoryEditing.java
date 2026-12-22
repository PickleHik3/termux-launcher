package com.termux.app.launcher.drawer;

import android.content.Context;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.SuggestionBarView;
import com.termux.app.fragments.settings.termux.CategorySortNow;
import com.termux.app.launcher.data.LauncherCategoryAsk;
import com.termux.app.launcher.data.LauncherCategoryEdits;
import com.termux.app.launcher.data.LauncherCategoryFile;
import com.termux.app.launcher.data.LauncherCategoryListStore;
import com.termux.app.launcher.data.LauncherCategoryMoves;
import com.termux.app.launcher.data.LauncherCategoryOverrideStore;
import com.termux.app.launcher.data.LauncherCategoryPendingApps;
import com.termux.app.launcher.data.LauncherCategoryReviewStore;
import com.termux.app.launcher.data.LauncherCategorySortService;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.notice.AppNotice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The drawer's side of making categories your own: the app menu's Category picker (with New
 * category…), and the actions held from an open category's name (Rename, Fill with matching apps,
 * Delete). Each change goes through {@link LauncherCategoryEdits}; a model's answers come back as
 * moves to review ({@link AppDrawerCategoryMovesDialog}), never applied unseen.
 */
final class AppDrawerCategoryEditing {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "category-edits");
        thread.setDaemon(true);
        return thread;
    });

    /** What the drawer lends the editing. */
    interface Host {
        @Nullable SuggestionBarView dock();

        /** The drawer's catalogue as it stands. */
        @NonNull List<LauncherAppEntry> catalogue();

        /** A name field is about to ask for the system keyboard. */
        void beforeTyping();

        /** The categories or a placement changed: classify again and rebind. */
        void reclassify();

        /** What waits for the person changed: read the row above the categories again. */
        void noticeChanged();
    }

    @NonNull private final Context context;
    @NonNull private final Host host;
    @NonNull private final LauncherCategoryListStore list;
    @NonNull private final LauncherCategoryOverrideStore overrides;
    @NonNull private final LauncherCategoryEdits edits;
    @NonNull private final Handler main = new Handler(Looper.getMainLooper());

    AppDrawerCategoryEditing(@NonNull Context context, @NonNull Host host,
                             @NonNull LauncherCategoryListStore list,
                             @NonNull LauncherCategoryOverrideStore overrides,
                             @NonNull LauncherCategoryEdits edits) {
        this.context = context;
        this.host = host;
        this.list = list;
        this.overrides = overrides;
        this.edits = edits;
    }

    /** The app menu's Category row: pick a category, go back to automatic, or make a new one. */
    void pick(@NonNull LauncherAppEntry entry, @NonNull View anchor) {
        SuggestionBarView dock = host.dock();
        if (dock == null) return;
        AppDrawerCategoryList current = list.current();
        dock.showCategoryPickerPopup(entry, anchor, current.assignable(),
            current.fromSlug(overrides.get(entry.appRef.packageName)), picked -> {
                if (picked == null) overrides.clear(entry.appRef.packageName);
                else overrides.set(entry.appRef.packageName, picked.slug);
                host.reclassify();
            }, () -> askName(context.getString(R.string.app_drawer_category_new_title), null,
                R.string.app_drawer_category_new_confirm, name -> {
                    AppDrawerCategory made = edits.create(name);
                    if (made == null) return;
                    overrides.set(entry.appRef.packageName, made.slug);
                    host.reclassify();
                    offerFill(made);
                }));
    }

    /** Held from an open category's name: its own actions, for a category the person may change. */
    void hold(@NonNull AppDrawerCategory category, @NonNull View anchor) {
        SuggestionBarView dock = host.dock();
        AppDrawerCategory named = list.current().fromSlug(category.slug);
        if (dock == null || named == null || named.fixed) return;
        String label = named.label(context.getResources());
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(context.getString(R.string.app_drawer_category_rename));
        actions.add(() -> askName(context.getString(R.string.app_drawer_category_rename_title, label),
            label, R.string.app_drawer_category_rename_confirm, name -> {
                edits.rename(named.slug, name);
                host.reclassify();
            }));
        labels.add(context.getString(R.string.app_drawer_category_fill));
        actions.add(() -> fill(named));
        labels.add(context.getString(R.string.app_drawer_category_delete));
        actions.add(() -> confirmDelete(named, label));
        dock.showCategoryActionsPopup(label, anchor, labels, actions);
    }

    /** A new category is offered the apps that belong in it, which then wait as moves to review. */
    private void offerFill(@NonNull AppDrawerCategory category) {
        String label = category.label(context.getResources());
        new MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.app_drawer_category_fill_offer_title, label))
            .setMessage(R.string.app_drawer_category_fill_offer_body)
            .setPositiveButton(R.string.app_drawer_category_fill_offer_confirm, (d, which) -> fill(category))
            .setNegativeButton(R.string.app_drawer_category_review_later, null)
            .show();
    }

    private void fill(@NonNull AppDrawerCategory category) {
        CategorySortNow.propose(context, LauncherCategoryAsk.fill(category.slug), outcome -> {
            if (outcome == CategorySortNow.Proposed.STARTED)
                AppNotice.show(context, context.getString(R.string.app_drawer_category_fill_started), false);
            else if (outcome == CategorySortNow.Proposed.NO_MODEL)
                com.termux.app.activities.SettingsActivity.openAppDrawerSettings(context);
        });
    }

    private void confirmDelete(@NonNull AppDrawerCategory category, @NonNull String label) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.app_drawer_category_delete_title, label))
            .setMessage(R.string.app_drawer_category_delete_body)
            .setPositiveButton(R.string.app_drawer_category_delete, (d, which) -> delete(category))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * Deletes at once, so its apps fall to the drawer's own rules; the model then sorts them again,
     * and what it would change waits as moves to review.
     */
    private void delete(@NonNull AppDrawerCategory category) {
        List<LauncherAppEntry> catalogue = new ArrayList<>(host.catalogue());
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            List<String> were;
            try {
                were = edits.delete(category.slug, catalogue);
            } catch (Exception e) {
                were = null;
            }
            List<String> resort = were;
            main.post(() -> {
                if (resort == null) {
                    AppNotice.show(app, app.getString(R.string.app_drawer_category_delete_failed), false);
                    return;
                }
                host.reclassify();
                if (resort.isEmpty()) return;
                // With no model to ask, the drawer's own rules have already placed the apps.
                CategorySortNow.propose(app, LauncherCategoryAsk.deleted(category.slug, resort), outcome -> {});
            });
        });
    }

    /** A name field titled {@code title}; {@code onName} gets what is typed, trimmed, if not empty. */
    private void askName(@NonNull String title, @Nullable String initial, @StringRes int confirm,
                         @NonNull Consumer<String> onName) {
        float density = context.getResources().getDisplayMetrics().density;
        EditText input = new EditText(context);
        input.setSingleLine();
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setHint(R.string.app_drawer_category_name_hint);
        if (initial != null) {
            input.setText(initial);
            input.setSelection(initial.length());
        }
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        int side = Math.round(24 * density);
        box.setPadding(side, Math.round(8 * density), side, 0);
        box.addView(input);
        Supplier<String> typed = () -> input.getText().toString().trim();
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(confirm, (d, which) -> {
                if (!typed.get().isEmpty()) onName.accept(typed.get());
            })
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        input.setOnEditorActionListener((v, action, event) -> {
            dialog.dismiss();
            if (!typed.get().isEmpty()) onName.accept(typed.get());
            return true;
        });
        host.beforeTyping();
        dialog.show();
        input.requestFocus();
        if (dialog.getWindow() != null)
            dialog.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }

    /**
     * Puts what waits for the person in the row above the categories: a sort at work, moves to
     * review, a sort to ask again, or the AI category. The row stays until it is answered.
     *
     * @return what the row says now
     */
    @NonNull
    AppDrawerCategoryNotice showNotice(@NonNull AppDrawerCategoryView view) {
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(context);
        LauncherCategoryMoves.Review review = store.pending();
        LauncherCategoryAsk ask = store.asked();
        int aiApps = aiOnOffer() ? aiMoves.size() : 0;
        AppDrawerCategoryNotice notice = AppDrawerCategoryNotice.of(LauncherCategorySortService.isProposing(),
            LauncherCategorySortService.isRunning(), review != null, ask != null, aiApps);
        Resources resources = context.getResources();
        switch (notice) {
            case SORTING:
                view.setNotice(resources.getString(R.string.app_drawer_category_notice_sorting), null, null);
                break;
            case REVIEW:
                int moves = review == null ? 0 : review.moves.size();
                view.setNotice(resources.getQuantityString(R.plurals.app_drawer_category_review_notice, moves, moves),
                    resources.getString(R.string.app_drawer_category_notice_review), this::review);
                break;
            case UNFINISHED:
                view.setNotice(resources.getString(R.string.app_drawer_category_notice_unfinished),
                    resources.getString(R.string.app_drawer_category_notice_try_again), this::offerAgain);
                break;
            case AI_CATEGORY:
                view.setNotice(resources.getQuantityString(R.plurals.app_drawer_category_ai_notice, aiApps, aiApps),
                    resources.getString(R.string.app_drawer_category_notice_review), this::offerAi);
                break;
            default:
                view.setNotice(null, null, null);
                break;
        }
        return notice;
    }

    /** The sort that did not finish, with its reason: ask it again, or let it go. */
    private void offerAgain() {
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(context);
        LauncherCategoryAsk ask = store.asked();
        if (ask == null) return;
        String why = ask.error == null || ask.error.trim().isEmpty()
            ? context.getString(R.string.app_drawer_category_unfinished_body) : ask.error;
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.app_drawer_category_unfinished_title)
            .setMessage(why)
            .setPositiveButton(R.string.app_drawer_category_notice_try_again,
                (d, which) -> CategorySortNow.propose(context, ask))
            .setNegativeButton(R.string.app_drawer_category_unfinished_dismiss, (d, which) -> store.dropAsked(ask))
            .show();
    }

    // ------------------------------------------------------------------ the AI category

    /** The apps, by id, and the file's state {@link #aiMoves} was worked out for; null to do it again. */
    @Nullable private List<String> aiCheckedIds;
    /** What the AI category would take on a phone from before it, each from where it is now. */
    @NonNull private List<LauncherCategoryMoves.Move> aiMoves = Collections.emptyList();

    /** This phone has no AI category and has not turned it down. */
    private boolean aiOnOffer() {
        return list.current().pending().contains(AppDrawerCategory.AI.slug);
    }

    /** A category or a placement changed: which apps the AI category would take is out of date. */
    void categoriesChanged() {
        aiCheckedIds = null;
        lookForAiApps();
    }

    /**
     * Works out what the AI category would take, off the main thread, when it is on offer and the
     * apps are not the ones already looked at; the drawer hears when that is known.
     */
    void lookForAiApps() {
        if (!aiOnOffer()) return;
        List<LauncherAppEntry> catalogue = new ArrayList<>(host.catalogue());
        // Keyed on the apps, not the list: the provider hands out a new list when any app is hidden.
        List<String> ids = new ArrayList<>(catalogue.size());
        for (LauncherAppEntry entry : catalogue) ids.add(entry.appRef.stableId());
        // A sort or a review writes the file, from Settings too, and moves where the apps are now.
        java.io.File file = LauncherCategoryFile.defaultFile();
        ids.add(file.lastModified() + ":" + file.length());
        if (ids.equals(aiCheckedIds)) return;
        aiCheckedIds = ids;
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            List<LauncherCategoryMoves.Move> found;
            try {
                found = LauncherCategoryPendingApps.movesInto(app, catalogue, AppDrawerCategory.AI);
            } catch (RuntimeException e) {
                found = Collections.emptyList();
            }
            List<LauncherCategoryMoves.Move> moves = found;
            main.post(() -> {
                if (aiCheckedIds != ids) return;
                aiMoves = moves;
                host.noticeChanged();
            });
        });
    }

    /** Takes the AI category or turns it down for good; each app is shown with where it is now. */
    private void offerAi() {
        List<LauncherCategoryMoves.Move> moves = aiMoves;
        boolean[] ticked = AppDrawerCategoryMovesDialog.firstTicks(moves);
        AppDrawerCategoryMovesDialog.moves(context, list.current().adopting(AppDrawerCategory.AI.slug),
                context.getString(R.string.app_drawer_category_ai_title), moves, ticked)
            .setPositiveButton(R.string.app_drawer_category_ai_add, (d, which) -> addAi(moves, ticked))
            .setNegativeButton(R.string.app_drawer_category_ai_decline, (d, which) -> {
                list.write(list.current().declining(AppDrawerCategory.AI.slug));
                host.noticeChanged();
            })
            .setNeutralButton(R.string.app_drawer_category_review_later, null)
            .show();
    }

    /**
     * Takes the AI category and files each app the person was shown: a ticked one under it (a
     * model's older answer in the file would keep it where it was), the others where they are (the
     * drawer's rules would move them now that the category exists).
     */
    private void addAi(@NonNull List<LauncherCategoryMoves.Move> shown, @NonNull boolean[] ticked) {
        List<LauncherCategoryMoves.Move> filed = new ArrayList<>();
        for (int i = 0; i < ticked.length; i++) {
            LauncherCategoryMoves.Move move = shown.get(i);
            filed.add(ticked[i] ? move : new LauncherCategoryMoves.Move(move.packageName, move.label,
                move.fromSlug, move.fromSlug));
        }
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                new LauncherCategoryReviewStore(app).file(filed);
            } catch (Exception ignored) {
                // The rules already place the curated AI apps; a file that cannot be written leaves
                // only a model's older answers where they were.
            }
            main.post(() -> {
                list.write(list.current().adopting(AppDrawerCategory.AI.slug));
                host.reclassify();
                host.noticeChanged();
            });
        });
    }

    /** Shows the moves waiting for review, if any. */
    void review() {
        AppDrawerCategoryMovesDialog.showPending(context, host::reclassify);
    }
}
