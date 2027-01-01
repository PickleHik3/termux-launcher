package com.termux.app.assistant;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;

/** The Assistant page's rest (ADR 0030 section 1), computed from plain booleans. */
public final class AssistantRest {

    private AssistantRest() {}

    /**
     * The keyboard is as in the place the page was come to from, and then as you have it there. With the launcher's keyboard off the phone's is the
     * only one. The bar shows its own set and the chips show; the page wears the Terminal's look.
     */
    @NonNull
    public static Rest of(@NonNull Rest.Inputs in) {
        return new Rest(in.keyboardRemembered, PageKind.ASSISTANT, !in.inAppKeyboard,
            PageKind.TERMINAL);
    }
}
