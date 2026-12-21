package com.termux.app.launcher.drawer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.launcher.data.LauncherCategoryListStore;
import com.termux.app.launcher.data.LauncherCategoryMoves.Move;
import com.termux.app.launcher.data.LauncherCategoryMoves.Review;
import com.termux.app.launcher.data.LauncherCategoryReviewStore;
import com.termux.app.notice.AppNotice;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The moves a model proposed, each with a tick: "FiiO Control: Media → Audio". Every move starts
 * ticked, so one tap applies them all; Not now keeps them for later, and Don't move drops them.
 * Shown from the drawer and from the drawer's settings page.
 */
public final class AppDrawerCategoryMovesDialog {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "category-moves");
        thread.setDaemon(true);
        return thread;
    });

    private AppDrawerCategoryMovesDialog() {}

    /** Shows the waiting review, if any; {@code onApplied} runs on the main thread after a move. */
    public static void showPending(@NonNull Context context, @Nullable Runnable onApplied) {
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(context);
        Review review = store.pending();
        if (review == null) return;
        show(context, store, review, onApplied);
    }

    static void show(@NonNull Context context, @NonNull LauncherCategoryReviewStore store,
                     @NonNull Review review, @Nullable Runnable onApplied) {
        AppDrawerCategoryList list = new LauncherCategoryListStore(context).current();
        CharSequence[] rows = new CharSequence[review.moves.size()];
        boolean[] ticked = new boolean[review.moves.size()];
        for (int i = 0; i < rows.length; i++) {
            Move move = review.moves.get(i);
            rows[i] = context.getString(R.string.app_drawer_category_review_row, move.label,
                label(context, list, move.fromSlug), label(context, list, move.toSlug));
            ticked[i] = true;
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(title(context, list, review))
            .setMultiChoiceItems(rows, ticked, (d, which, isChecked) -> ticked[which] = isChecked)
            .setPositiveButton(R.string.app_drawer_category_review_apply, (d, which) -> {
                List<Move> accepted = new ArrayList<>();
                for (int i = 0; i < ticked.length; i++) if (ticked[i]) accepted.add(review.moves.get(i));
                apply(context, store, accepted, onApplied);
            })
            .setNegativeButton(R.string.app_drawer_category_review_discard, (d, which) -> store.clear())
            .setNeutralButton(R.string.app_drawer_category_review_later, null)
            .create();
        dialog.show();
    }

    private static void apply(@NonNull Context context, @NonNull LauncherCategoryReviewStore store,
                              @NonNull List<Move> accepted, @Nullable Runnable onApplied) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        IO.execute(() -> {
            boolean ok = true;
            try {
                store.apply(accepted);
            } catch (Exception e) {
                ok = false;
            }
            boolean done = ok;
            main.post(() -> {
                if (!done) {
                    AppNotice.show(app, app.getString(R.string.app_drawer_category_review_failed), false);
                    return;
                }
                if (onApplied != null) onApplied.run();
            });
        });
    }

    @NonNull
    private static String title(@NonNull Context context, @NonNull AppDrawerCategoryList list,
                                @NonNull Review review) {
        switch (review.reason) {
            case FILL:
                return context.getString(R.string.app_drawer_category_review_title_fill,
                    label(context, list, review.categorySlug));
            case RESORT:
                return context.getString(R.string.app_drawer_category_review_title_resort);
            default:
                return context.getString(R.string.app_drawer_category_review_title_list);
        }
    }

    @NonNull
    static String label(@NonNull Context context, @NonNull AppDrawerCategoryList list, @Nullable String slug) {
        if (slug == null) return "";
        AppDrawerCategory category = list.fromSlug(slug);
        if (category != null) return category.label(context.getResources());
        AppDrawerCategory builtIn = AppDrawerCategory.builtInFromSlug(slug);
        return builtIn != null ? builtIn.label(context.getResources()) : slug;
    }
}
