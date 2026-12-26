package com.termux.app.terminal;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;

/** The Terminal page's rest (ADR 0030 section 1), computed from plain booleans. */
public final class TerminalRest {

    private TerminalRest() {}

    /**
     * The keyboard is as the page was left. With the launcher's keyboard off the phone's is the
     * only one. The bar shows the Terminal's set and the chips show; the page wears the
     * Terminal's look.
     */
    @NonNull
    public static Rest of(@NonNull Rest.Inputs in) {
        return new Rest(in.keyboardRemembered, PageKind.TERMINAL, !in.inAppKeyboard,
            PageKind.TERMINAL);
    }
}
