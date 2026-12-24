package com.termux.app.launcher.home;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;

/** Home's rest (ADR 0030 section 1), computed from plain booleans. */
public final class HomeRest {

    private HomeRest() {}

    /**
     * The keyboard is up while Home's always-on setting holds it or it was left up. The bar shows a
     * focused float's keys or Home's own. Home owns the phone's keyboard and the page wears Home's
     * look.
     */
    @NonNull
    public static Rest of(@NonNull Rest.Inputs in) {
        return new Rest(in.homeAlwaysOn || in.keyboardRemembered,
            in.floatFocused ? PageKind.TERMINAL : PageKind.HOME, true, PageKind.HOME);
    }
}
