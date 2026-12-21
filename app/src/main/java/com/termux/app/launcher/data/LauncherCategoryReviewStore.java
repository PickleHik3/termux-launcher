package com.termux.app.launcher.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.data.LauncherCategoryMoves.Move;
import com.termux.app.launcher.data.LauncherCategoryMoves.Review;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Keeps the one set of moves waiting to be reviewed (a newer one replaces it), and applies the moves
 * the person ticks. The drawer and the drawer's settings page both offer the review; whichever is
 * in front when the moves arrive hears of it through {@link #setReadyListener}.
 */
public final class LauncherCategoryReviewStore {

    static final String PREFS_KEY_REVIEW_V1 = "app_launcher_category_review_v1";

    /** Weak: the drawer that listens holds its own listener, and a dead activity is not kept. */
    @Nullable private static java.lang.ref.WeakReference<Runnable> sReadyListener;

    private final Context context;
    private final SharedPreferences preferences;

    public LauncherCategoryReviewStore(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.preferences = this.context.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE);
    }

    /** The waiting review, or null. */
    @Nullable
    public Review pending() {
        String raw;
        try {
            raw = preferences.getString(PREFS_KEY_REVIEW_V1, null);
        } catch (ClassCastException e) {
            return null;
        }
        Review review = LauncherCategoryMoves.decode(raw);
        return review == null || review.moves.isEmpty() ? null : review;
    }

    /** Keeps {@code review} for the person and tells whoever listens; an empty one clears instead. */
    public void offer(@NonNull Review review) {
        if (review.moves.isEmpty()) {
            clear();
            return;
        }
        preferences.edit().putString(PREFS_KEY_REVIEW_V1, LauncherCategoryMoves.encode(review)).apply();
        new Handler(Looper.getMainLooper()).post(() -> {
            java.lang.ref.WeakReference<Runnable> held = sReadyListener;
            Runnable listener = held == null ? null : held.get();
            if (listener != null) listener.run();
        });
    }

    public void clear() {
        preferences.edit().remove(PREFS_KEY_REVIEW_V1).apply();
    }

    /**
     * Writes the ticked moves into {@code app-categories.conf} and drops the review. Blocking: the
     * file.
     */
    @WorkerThread
    public void apply(@NonNull List<Move> accepted) throws IOException {
        // A category deleted since the moves were proposed takes no apps: its section would bring
        // it back.
        com.termux.app.launcher.drawer.AppDrawerCategoryList list = new LauncherCategoryListStore(context).current();
        List<Move> standing = new java.util.ArrayList<>();
        for (Move move : accepted) if (list.fromSlug(move.toSlug) != null) standing.add(move);
        apply(LauncherCategoryFile.defaultFile(), standing);
        clear();
        LauncherAppDataProvider.getInstance(context).invalidate();
    }

    /**
     * Files moves the person accepted outside a review (the AI offer named them), leaving any
     * review that waits as it is.
     */
    @androidx.annotation.WorkerThread
    public void file(@NonNull List<Move> accepted) throws IOException {
        apply(LauncherCategoryFile.defaultFile(), accepted);
        LauncherAppDataProvider.getInstance(context).invalidate();
    }

    static void apply(@NonNull File file, @NonNull List<Move> accepted) throws IOException {
        if (accepted.isEmpty()) return;
        LauncherCategoryFile existing;
        try {
            existing = LauncherCategoryFile.parse(file);
        } catch (IOException | RuntimeException e) {
            existing = LauncherCategoryFile.empty();
        }
        LauncherCategoryFile.of(LauncherCategoryMoves.applied(existing, accepted)).write(file);
    }

    /** Who to tell, on the main thread, when moves arrive; null to stop. One listener at a time. */
    public static void setReadyListener(@Nullable Runnable listener) {
        sReadyListener = listener == null ? null : new java.lang.ref.WeakReference<>(listener);
    }
}
