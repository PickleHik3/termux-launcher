package com.termux.app.launcher.drawer;

import android.content.Context;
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
import com.termux.app.launcher.data.LauncherCategoryEdits;
import com.termux.app.launcher.data.LauncherCategoryListStore;
import com.termux.app.launcher.data.LauncherCategoryOverrideStore;
import com.termux.app.launcher.data.LauncherCategorySortService;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.notice.AppNotice;

import java.util.ArrayList;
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
        AppNotice.show(context, context.getString(R.string.app_drawer_category_fill_started), false);
        CategorySortNow.propose(context,
            intent -> intent.putExtra(LauncherCategorySortService.EXTRA_FILL, category.slug));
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
                CategorySortNow.propose(app, intent -> intent
                    .putExtra(LauncherCategorySortService.EXTRA_RESORT, resort.toArray(new String[0]))
                    .putExtra(LauncherCategorySortService.EXTRA_DELETED, category.slug), started -> {});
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

    /** Takes the AI category or turns it down for good; the apps that move are named first. */
    void offerAi(@NonNull List<LauncherAppEntry> apps) {
        List<String> names = new ArrayList<>();
        for (LauncherAppEntry app : apps) names.add(String.valueOf(app.label));
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.app_drawer_category_ai_title)
            .setMessage(context.getString(R.string.app_drawer_category_ai_body, String.join(", ", names)))
            .setPositiveButton(R.string.app_drawer_category_ai_add, (d, which) -> addAi(apps))
            .setNegativeButton(R.string.app_drawer_category_ai_decline, (d, which) ->
                list.write(list.current().declining(AppDrawerCategory.AI.slug)))
            .show();
    }

    /**
     * Takes the AI category and files the apps the person was shown under it: a model's older
     * answer in the file would otherwise keep them where they were.
     */
    private void addAi(@NonNull List<LauncherAppEntry> apps) {
        list.write(list.current().adopting(AppDrawerCategory.AI.slug));
        host.reclassify();
        List<com.termux.app.launcher.data.LauncherCategoryMoves.Move> moves = new ArrayList<>();
        for (LauncherAppEntry app : apps)
            moves.add(new com.termux.app.launcher.data.LauncherCategoryMoves.Move(app.appRef.packageName,
                String.valueOf(app.label), AppDrawerCategory.OTHER.slug, AppDrawerCategory.AI.slug));
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                new com.termux.app.launcher.data.LauncherCategoryReviewStore(app).file(moves);
            } catch (Exception ignored) {
                // The rules already place the curated AI apps; a file that cannot be written leaves
                // only a model's older answers where they were.
            }
            main.post(host::reclassify);
        });
    }

    /** Shows the moves waiting for review, if any. */
    void review() {
        AppDrawerCategoryMovesDialog.showPending(context, host::reclassify);
    }
}
