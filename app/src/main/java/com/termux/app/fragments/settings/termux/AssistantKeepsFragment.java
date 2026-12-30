package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.termux.R;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SettingsFootnotePreference;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.notice.AppNotice;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A page of what the Assistant uses (its memory, skills, extensions, projects): rows made in code from
 * {@code T}, which is read off the main thread each time the page comes to the front, and after a change.
 */
abstract class AssistantKeepsFragment<T> extends MaterialPreferenceFragment {
    private static final String LOG_TAG = "AssistantKeepsFragment";

    /** A change of what the page shows; what it throws is said as "couldn't be saved". */
    interface Change {
        @WorkerThread
        void run() throws IOException;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    @StringRes
    abstract int title();

    /** The words that open the page; 0 for none. */
    @StringRes
    int lede() {
        return 0;
    }

    @WorkerThread
    @NonNull
    abstract T read(@NonNull Context app);

    @MainThread
    abstract void show(@NonNull Context context, @NonNull PreferenceScreen screen, @NonNull T read);

    @Override
    protected boolean wantsSectionChips() {
        return false;
    }

    @Override
    public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
        Context context = getContext();
        if (context == null) return;
        setPreferenceScreen(getPreferenceManager().createPreferenceScreen(context));
        open(context, getPreferenceScreen());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(title());
        refresh();
    }

    @Override
    public void onDestroy() {
        // A change that was asked for is still made.
        worker.shutdown();
        super.onDestroy();
    }

    private void open(@NonNull Context context, @NonNull PreferenceScreen screen) {
        screen.removeAll();
        if (lede() != 0) screen.addPreference(note(context, getString(lede())));
    }

    @MainThread
    final void refresh() {
        change(null);
    }

    /** Makes {@code change} off the main thread, then shows what stands. */
    @MainThread
    final void change(@Nullable Change change) {
        Context context = getContext();
        if (context == null || worker.isShutdown()) return;
        Context app = context.getApplicationContext();
        worker.execute(() -> {
            boolean failed = false;
            try {
                if (change != null) change.run();
            } catch (IOException | RuntimeException e) {
                Logger.logWarn(LOG_TAG, "A change was not made: " + e.getMessage());
                failed = true;
            }
            boolean refused = failed;
            T read = read(app);
            handler.post(() -> {
                Context now = getContext();
                PreferenceScreen screen = getPreferenceScreen();
                if (now == null || screen == null || !isAdded()) return;
                if (refused) AppNotice.show(now, R.string.assistant_keeps_not_saved, false);
                open(now, screen);
                show(now, screen, read);
                SettingsLayoutUtils.applyScreenLayout(this);
            });
        });
    }

    @NonNull
    static Preference note(@NonNull Context context, @NonNull CharSequence text) {
        SettingsFootnotePreference note = new SettingsFootnotePreference(context, null);
        note.setSummary(text);
        return note;
    }

    @NonNull
    static Preference row(@NonNull Context context, @NonNull CharSequence title, @Nullable CharSequence summary,
                          @NonNull Runnable tapped) {
        Preference row = new Preference(context);
        row.setPersistent(false);
        row.setTitle(title);
        row.setSummary(summary);
        row.setOnPreferenceClickListener(p -> {
            tapped.run();
            return true;
        });
        return row;
    }

    /** {@code path} as a user writes it: from {@code ~} where it lies in the home folder. */
    @NonNull
    static String shown(@NonNull String path) {
        return path.replace(TermuxConstants.TERMUX_HOME_DIR_PATH, "~");
    }
}
