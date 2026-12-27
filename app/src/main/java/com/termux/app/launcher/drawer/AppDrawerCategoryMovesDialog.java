package com.termux.app.launcher.drawer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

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
 * ticked, so one tap applies them all, except the doubtful ones, which come first under "Check
 * these" and wait for the person's own tick. Not now keeps them for later, and Don't move drops them.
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
    static void showPending(@NonNull Context context, @Nullable Runnable onApplied) {
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(context);
        Review review = store.pending();
        if (review != null) show(context, review, firstTicks(review.moves), onApplied, () -> {});
    }

    /** Every move starts ticked but the ones the built-in rules speak against. */
    @NonNull
    public static boolean[] firstTicks(@NonNull List<Move> moves) {
        boolean[] ticked = new boolean[moves.size()];
        for (int i = 0; i < ticked.length; i++) ticked[i] = !moves.get(i).doubtful;
        return ticked;
    }

    /**
     * Shows {@code review}. {@code ticked} is the caller's, so a page made again by a rotation can
     * show the review as it was left; {@code onClosed} runs when the person ends it, by any button
     * or by stepping back.
     */
    @NonNull
    public static AlertDialog show(@NonNull Context context, @NonNull Review review, @NonNull boolean[] ticked,
                                   @Nullable Runnable onApplied, @NonNull Runnable onClosed) {
        LauncherCategoryReviewStore store = new LauncherCategoryReviewStore(context);
        AppDrawerCategoryList list = new LauncherCategoryListStore(context).current();
        Rows rows = new Rows(context, list, review.moves);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(title(context, list, review))
            .setAdapter(rows, null)
            .setPositiveButton(R.string.app_drawer_category_review_apply, (d, which) -> {
                onClosed.run();
                List<Move> accepted = new ArrayList<>();
                for (int i = 0; i < ticked.length; i++) if (ticked[i]) accepted.add(review.moves.get(i));
                apply(context, store, accepted, onApplied);
            })
            .setNegativeButton(R.string.app_drawer_category_review_discard, (d, which) -> {
                onClosed.run();
                store.clear();
            })
            .setNeutralButton(R.string.app_drawer_category_review_later, (d, which) -> onClosed.run())
            .setOnCancelListener(d -> onClosed.run())
            .create();
        ListView view = dialog.getListView();
        view.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        view.setDivider(null);
        view.setOnItemClickListener((parent, row, position, id) -> {
            ticked[rows.moveAt(position)] = view.isItemChecked(position);
            offerMove(dialog, ticked);
        });
        dialog.show();
        // Showing attaches the rows, which drops any tick set before.
        for (int i = 0; i < rows.getCount(); i++)
            if (rows.isEnabled(i)) view.setItemChecked(i, ticked[rows.moveAt(i)]);
        offerMove(dialog, ticked);
        keepWhole(dialog);
        return dialog;
    }

    /**
     * Keeps the last row and the last button of a dialog with ticks in sight.
     *
     * <p>A long list leaves stacked buttons (long words, large text) a strip that hides the last one: the
     * panel they scroll in is told their whole height, and the list scrolls instead. Told again when the
     * dialog is laid out anew, as after a turn. Call right after {@code show}.
     */
    public static void keepWhole(@NonNull AlertDialog dialog) {
        ListView list = dialog.getListView();
        if (list != null && !(list.getAdapter() instanceof Rows)) list.setAdapter(new WholeRows(list.getAdapter()));
        Button last = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (last == null) return;
        LinearLayout bar = (LinearLayout) last.getParent();
        View panel = (View) bar.getParent();
        Runnable tell = () -> {
            // Never so much that a low screen has no room for the list.
            int most = bar.getResources().getDisplayMetrics().heightPixels / 3;
            int whole = bar.getOrientation() == LinearLayout.VERTICAL ? Math.min(bar.getHeight(), most) : 0;
            if (panel.getMinimumHeight() == whole) return;
            panel.setMinimumHeight(whole);
            panel.requestLayout();
        };
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> bar.post(tell));
        bar.post(tell);
    }

    /** Move is there to press once something is ticked: every move may be a doubtful one. */
    private static void offerMove(@NonNull AlertDialog dialog, @NonNull boolean[] ticked) {
        boolean any = false;
        for (boolean tick : ticked) any |= tick;
        Button move = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (move != null) move.setEnabled(any);
    }

    /**
     * A row leaves room for its tick only once it knows its direction, which it asks its parent. The list
     * measures rows that have none yet, so one that wraps for the tick counted as a line less, and the
     * last row was cut.
     */
    @NonNull
    private static View measuredWhole(@NonNull View row, @NonNull ViewGroup parent) {
        row.setLayoutDirection(parent.getLayoutDirection());
        return row;
    }

    /** The dialog's own rows with ticks, each {@link #measuredWhole}. */
    private static final class WholeRows extends BaseAdapter {
        private final ListAdapter rows;

        WholeRows(@NonNull ListAdapter rows) {
            this.rows = rows;
        }

        @Override public int getCount() {
            return rows.getCount();
        }

        @Override public Object getItem(int position) {
            return rows.getItem(position);
        }

        @Override public long getItemId(int position) {
            return rows.getItemId(position);
        }

        @Override public View getView(int position, @Nullable View reused, @NonNull ViewGroup parent) {
            return measuredWhole(rows.getView(position, reused, parent), parent);
        }
    }

    /** A review's rows: the doubtful moves under "Check these", then the rest; no headings without doubt. */
    private static final class Rows extends BaseAdapter {
        private final LayoutInflater inflater;
        private final AppDrawerCategoryList list;
        private final List<Move> moves;
        /** Each row's move, or a heading's string as a negative number. */
        private final List<Integer> rows = new ArrayList<>();

        Rows(@NonNull Context context, @NonNull AppDrawerCategoryList list, @NonNull List<Move> moves) {
            this.inflater = LayoutInflater.from(context);
            this.list = list;
            this.moves = moves;
            for (int i = 0; i < moves.size(); i++) if (moves.get(i).doubtful) rows.add(i);
            int doubtful = rows.size();
            if (doubtful > 0) rows.add(0, -R.string.app_drawer_category_review_check);
            if (doubtful > 0 && doubtful < moves.size()) rows.add(-R.string.app_drawer_category_review_rest);
            for (int i = 0; i < moves.size(); i++) if (!moves.get(i).doubtful) rows.add(i);
        }

        int moveAt(int position) {
            return rows.get(position);
        }

        @Override public int getCount() {
            return rows.size();
        }

        @Override public Object getItem(int position) {
            return rows.get(position);
        }

        @Override public long getItemId(int position) {
            return position;
        }

        @Override public boolean areAllItemsEnabled() {
            return false;
        }

        @Override public boolean isEnabled(int position) {
            return rows.get(position) >= 0;
        }

        @Override public int getViewTypeCount() {
            return 2;
        }

        @Override public int getItemViewType(int position) {
            return isEnabled(position) ? 0 : 1;
        }

        // The row every other dialog with ticks gets from Material.
        @SuppressLint("PrivateResource")
        @Override public View getView(int position, @Nullable View reused, @NonNull ViewGroup parent) {
            int row = rows.get(position);
            TextView view = (TextView) (reused != null ? reused : inflater.inflate(row < 0
                ? R.layout.category_moves_heading
                : com.google.android.material.R.layout.mtrl_alert_select_dialog_multichoice, parent, false));
            if (row < 0) view.setText(-row);
            else view.setText(describe(parent.getContext(), list, moves.get(row)));
            return measuredWhole(view, parent);
        }
    }

    @NonNull
    private static String describe(@NonNull Context context, @NonNull AppDrawerCategoryList list, @NonNull Move move) {
        return context.getString(R.string.app_drawer_category_review_row, move.label,
            label(context, list, move.fromSlug), label(context, list, move.toSlug));
    }

    /** A dialog of moves, one tick each: "FiiO Control: Media → Audio". The buttons are the caller's. */
    @NonNull
    static MaterialAlertDialogBuilder moves(@NonNull Context context, @NonNull AppDrawerCategoryList list,
                                            @NonNull String title, @NonNull List<Move> moves,
                                            @NonNull boolean[] ticked) {
        CharSequence[] rows = new CharSequence[moves.size()];
        for (int i = 0; i < rows.length; i++) rows[i] = describe(context, list, moves.get(i));
        return new MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMultiChoiceItems(rows, ticked, (d, which, isChecked) -> ticked[which] = isChecked);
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
