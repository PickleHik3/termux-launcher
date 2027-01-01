package com.termux.app.terminal;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.terminal.ClipboardReadRequest;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** How one activity puts {@link ClipboardReadConsent}'s question to the user; what it asks is the same in all. */
interface ClipboardReadQuestion {

    /** One line to tap. */
    final class Answer {
        @NonNull final String label;
        @NonNull final Runnable give;

        Answer(@NonNull String label, @NonNull Runnable give) {
            this.label = label;
            this.give = give;
        }
    }

    /** The shell the user is looking at, or null. */
    @Nullable TerminalSession frontShell();

    /** Asks; {@code gone} runs once it closed, however it closed. False when it cannot ask now. */
    boolean show(@NonNull String title, @NonNull List<Answer> answers, @NonNull Runnable gone);

    /** Closes the question this showed, if it is still there. */
    void close();

    @NonNull
    static ClipboardReadConsent consent(@NonNull Context context, @NonNull ClipboardReadQuestion question) {
        return new ClipboardReadConsent(new Ui(context, question),
            new ClipboardReadGrants(TermuxAppSharedPreferences.build(context, false)));
    }

    @NonNull
    static ClipboardReadConsent.Request request(@NonNull ClipboardReadRequest request) {
        return new ClipboardReadConsent.Request() {
            @Override public void allow(@Nullable String text) { request.allow(text); }
            @Override public void deny() { request.deny(); }
            @Override public boolean isPasted() { return request.isPasted(); }
            @Override public boolean isListingOnly() { return request.isListingOnly(); }
        };
    }

    final class Ui implements ClipboardReadConsent.Ui {
        /** Reads the name of the program that asks from /proc, off the main thread. */
        private static final ExecutorService NAMES = Executors.newSingleThreadExecutor(work -> {
            Thread thread = new Thread(work, "ClipboardReadProgramName");
            thread.setDaemon(true);
            return thread;
        });

        private final Handler mMain = new Handler(Looper.getMainLooper());
        @NonNull private final Context mContext;
        @NonNull private final ClipboardReadQuestion mQuestion;
        private boolean mOpen;

        private Ui(@NonNull Context context, @NonNull ClipboardReadQuestion question) {
            mContext = context;
            mQuestion = question;
        }

        @Override public boolean isReadSettingOn() {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mContext, false);
            return preferences != null && preferences.isOsc52ClipboardReadEnabled();
        }

        @Nullable @Override public Object frontSession() {
            return mQuestion.frontShell();
        }

        @Override public void resolveProgramName(@NonNull Object session, @NonNull ClipboardReadConsent.NameCallback done) {
            // The process group is taken now, so the name belongs to the program that asked.
            int pgid = ((TerminalSession) session).getForegroundProcessGroup();
            if (pgid <= 0) {
                done.onName(null);
                return;
            }
            NAMES.execute(() -> {
                String name = TerminalSession.programNameOf(pgid);
                mMain.post(() -> done.onName(name));
            });
        }

        @Nullable @Override public String readClipboard() {
            return ShareUtils.getTextStringFromClipboardIfSet(mContext, true);
        }

        @Override public boolean showSheet(@Nullable String programName, @NonNull ClipboardReadConsent.Callback callback) {
            List<Answer> answers = new ArrayList<>();
            answers.add(new Answer(mContext.getString(R.string.clipboard_read_deny), () -> callback.onChoice(ClipboardReadConsent.Choice.DENY)));
            answers.add(new Answer(mContext.getString(R.string.clipboard_read_once), () -> callback.onChoice(ClipboardReadConsent.Choice.ONCE)));
            answers.add(new Answer(mContext.getString(R.string.clipboard_read_session), () -> callback.onChoice(ClipboardReadConsent.Choice.SESSION)));
            if (programName != null) answers.add(new Answer(mContext.getString(R.string.clipboard_read_always, programName),
                () -> callback.onChoice(ClipboardReadConsent.Choice.ALWAYS)));
            String title = programName != null ? mContext.getString(R.string.clipboard_read_title, programName)
                : mContext.getString(R.string.clipboard_read_title_unnamed);
            mOpen = true;
            boolean shown = mQuestion.show(title, answers, () -> {
                mOpen = false;
                callback.onDismissed();
            });
            if (!shown) mOpen = false;
            return shown;
        }

        @Override public void closeSheet() {
            if (!mOpen) return;
            mOpen = false;
            mQuestion.close();
        }
    }
}
