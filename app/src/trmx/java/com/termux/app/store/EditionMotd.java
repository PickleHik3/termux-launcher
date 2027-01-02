package com.termux.app.store;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;

/** What the terminal's welcome says in this edition alone: where a guide for Termux is explained. */
final class EditionMotd {

    private static final String GUIDE =
        "https://github.com/PickleHik3/termux-launcher/blob/trmx-edition/docs/en/Termux_Guides.md";

    private EditionMotd() {}

    /** Lines of {@code motd.sh}. A prefix without {@code as-termux} has nothing to explain. */
    @NonNull
    static String lines(@NonNull Context context) {
        return "if command -v as-termux >/dev/null 2>&1; then\n  say "
            + MotdScript.quoted("<" + context.getString(R.string.motd_termux_guides) + ">")
            + " " + MotdScript.quoted(GUIDE) + "\nfi";
    }
}
