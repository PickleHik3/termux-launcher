package com.termux.app.terminal;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.termux.terminal.TerminalSession;

import java.util.function.Supplier;

/** What is said of a command that failed in the terminal the user looks at, in the launcher and in a separate terminal. */
final class FailedCommandNotice {

    /** Between a command's end and its prompt being on screen. */
    private static final long SETTLE_MS = 250L;

    private final Handler mMain = new Handler(Looper.getMainLooper());
    @NonNull private final Context mContext;
    @NonNull private final Supplier<TerminalSession> mInSight;

    /** @param inSight the terminal the user looks at now, or null */
    FailedCommandNotice(@NonNull Context context, @NonNull Supplier<TerminalSession> inSight) {
        mContext = context;
        mInSight = inSight;
    }

    /** Posted: the screen is read once this turn's output, the next prompt included, is on it. */
    void onCommandFinished(@NonNull TerminalSession session, int exitCode) {
        if (exitCode <= 0) return;
        mMain.postDelayed(() -> {
            if (session == mInSight.get()) MadeForTermuxNotice.onCommandFinished(mContext, session, exitCode);
        }, SETTLE_MS);
    }
}
