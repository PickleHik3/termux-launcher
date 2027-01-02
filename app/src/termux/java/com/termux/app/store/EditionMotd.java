package com.termux.app.store;

import android.content.Context;

import androidx.annotation.NonNull;

/** What the terminal's welcome says in this edition alone: nothing. */
final class EditionMotd {

    private EditionMotd() {}

    @NonNull
    static String lines(@NonNull Context context) {
        return "";
    }
}
