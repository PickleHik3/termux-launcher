package com.termux.app.terminal;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.notice.AppNotice;
import com.termux.shared.android.PackageUtils;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import java.io.File;

/**
 * Says so when a command failed because it was written for the Termux app, and offers it again
 * through {@code as-termux}. That runs most of these by itself ({@code repath/as-termux-hook.c});
 * this is for the ones nobody could see coming, such as a path typed at the prompt. Only the
 * edition that ships {@code as-termux} in its prefix has anything to offer.
 */
final class MadeForTermuxNotice {

    enum Offer { NONE, RUN_AS_TERMUX, REPORT }

    /** What {@code as-termux} prints as it starts. */
    static final String RUNNING = "Running as Termux";

    /** Enough of the end of a long output to hold its error. */
    private static final int ROWS_READ = 200;
    private static final int LINES_REPORTED = 40;
    private static final int SIGINT_STATUS = 130;
    @VisibleForTesting static File sAsTermux = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "as-termux");
    private static final String REPORT_URL = "https://github.com/PickleHik3/termux-launcher/issues/new"
        + "?title=as-termux:%20&body=The%20details%20were%20copied.%20Paste%20them%20here,%20and%20say%20which%20guide%20or%20script%20it%20was.";

    private MadeForTermuxNotice() {}

    /** @param shown the command as it stands on screen, from its prompt to the end of its output */
    @NonNull
    static Offer offerFor(int exitCode, @NonNull String shown) {
        if (exitCode <= 0 || exitCode == SIGINT_STATUS) return Offer.NONE;
        if (shown.contains(RUNNING)) return Offer.REPORT;
        return shown.contains("/data/data/com.termux") || shown.contains("/data/user/0/com.termux")
            ? Offer.RUN_AS_TERMUX : Offer.NONE;
    }

    /** Once the turn that ended the command has been drawn, prompt and all. Main thread. */
    static void onCommandFinished(@NonNull Context context, @NonNull TerminalSession session, int exitCode) {
        if (exitCode <= 0 || !sAsTermux.isFile()) return;
        TerminalEmulator emulator = session.getEmulator();
        if (emulator == null || emulator.isShellIntegrationCommandRunning()) return;
        String shown = lastCommand(emulator);
        switch (offerFor(exitCode, shown)) {
            case RUN_AS_TERMUX:
                AppNotice.offer(context, context.getString(R.string.made_for_termux_title),
                    context.getString(R.string.made_for_termux_run_again), R.drawable.ic_rl_refresh, () -> {
                        // Not into a program started since. Ctrl+U first: whatever is typed so far goes.
                        if (!emulator.isShellIntegrationCommandRunning()) session.write("\u0015as-termux\r");
                    });
                break;
            case REPORT:
                AppNotice.offer(context, context.getString(R.string.made_for_termux_failed_title),
                    context.getString(R.string.made_for_termux_report), R.drawable.ic_rl_copy, () -> {
                        ShareUtils.copyTextToClipboard(context, report(context, exitCode, shown));
                        ShareUtils.openUrl(context, REPORT_URL);
                    });
                break;
            default:
                break;
        }
    }

    /** From the prompt before the one that has just come up, to that one. */
    @NonNull
    private static String lastCommand(@NonNull TerminalEmulator emulator) {
        int end = emulator.findPromptRow(emulator.getCursorRow() + 1, true);
        if (end == Integer.MIN_VALUE) return "";
        int first = Math.max(end - ROWS_READ, -emulator.getContent().historyRows());
        int start = Math.max(emulator.findPromptRow(end, true), first);
        return end <= start ? "" : emulator.getContent().text(0, start, emulator.mColumns, end - 1);
    }

    @NonNull
    private static String report(@NonNull Context context, int exitCode, @NonNull String shown) {
        String[] lines = shown.trim().split("\n");
        StringBuilder text = new StringBuilder("as-termux: exit ").append(exitCode)
            .append("\n").append(context.getPackageName()).append(' ').append(PackageUtils.getVersionNameForPackage(context))
            .append(", Android ").append(Build.VERSION.RELEASE).append(", ").append(Build.SUPPORTED_ABIS[0]).append("\n\n```\n");
        for (int i = Math.max(0, lines.length - LINES_REPORTED); i < lines.length; i++) text.append(lines[i]).append('\n');
        return text.append("```\n").toString();
    }
}
