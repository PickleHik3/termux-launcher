package com.termux.app.launcher.drawer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.launcher.data.LauncherCategoryListStore;
import com.termux.app.launcher.data.LauncherCategoryMoves.Move;
import com.termux.app.launcher.data.LauncherCategoryProposal;
import com.termux.app.notice.AppNotice;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The moves a model proposed, on a dialog of the drawer's settings page: what the drawer's own card holds
 * ({@link AppDrawerCategoryMovesView}). Every move starts ticked, so one tap applies them all, except the
 * doubtful ones, which wait for the person's own tick. Closing it keeps them for later, and Don't move drops
 * them.
 */
public final class AppDrawerCategoryMovesDialog {

    /** The corner of Material's dialogs. */
    private static final float CORNER_DP = 28f;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "category-moves");
        thread.setDaemon(true);
        return thread;
    });

    private AppDrawerCategoryMovesDialog() {}

    /** Every move starts ticked but the ones the built-in rules speak against. */
    @NonNull
    public static boolean[] firstTicks(@NonNull List<Move> moves) {
        boolean[] ticked = new boolean[moves.size()];
        for (int i = 0; i < ticked.length; i++) ticked[i] = !moves.get(i).doubtful;
        return ticked;
    }

    /**
     * Shows {@code proposal}. {@code ticked} is the caller's, so a page made again by a rotation can
     * show it as it was left; {@code onClosed} runs when the person ends it, by any button or by stepping
     * back.
     */
    @NonNull
    public static AlertDialog show(@NonNull Context context, @NonNull LauncherCategoryProposal proposal,
                                   @NonNull boolean[] ticked, @NonNull Runnable onClosed) {
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setOnCancelListener(d -> onClosed.run())
            .create();
        AppDrawerCategoryMovesView view = new AppDrawerCategoryMovesView(context,
            new LauncherCategoryListStore(context).current(), proposal, ticked,
            CORNER_DP * context.getResources().getDisplayMetrics().density,
            new AppDrawerCategoryMovesView.Answers() {
                @Override public void move() {
                    later();
                    accept(context, proposal, ticked);
                }

                @Override public void discard() {
                    later();
                    proposal.decline(context.getApplicationContext());
                }

                @Override public void later() {
                    dialog.dismiss();
                    onClosed.run();
                }
            });
        dialog.setView(view);
        dialog.show();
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
        if (list != null) list.setAdapter(new WholeRows(list.getAdapter()));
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

    private static void accept(@NonNull Context context, @NonNull LauncherCategoryProposal proposal,
                               @NonNull boolean[] ticked) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        IO.execute(() -> {
            try {
                proposal.accept(app, ticked);
            } catch (Exception e) {
                main.post(() -> AppNotice.show(app, app.getString(R.string.app_drawer_category_review_failed), false));
            }
        });
    }
}
