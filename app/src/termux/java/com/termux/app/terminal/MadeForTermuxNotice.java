package com.termux.app.terminal;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.terminal.TerminalSession;

/** What is made for Termux runs in this edition. {@code src/trmx/} has the one with something to offer. */
final class MadeForTermuxNotice {

    private MadeForTermuxNotice() {}

    static void onCommandFinished(@NonNull Context context, @NonNull TerminalSession session, int exitCode) {}
}
