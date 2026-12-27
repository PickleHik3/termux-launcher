package com.termux.app.onboarding;

import android.app.Activity;

import androidx.annotation.NonNull;

/**
 * The VAJ edition's old notice about its packages, which shows nothing any more: it sent people to
 * the Nix edition, and both retire with 2.0. {@code TrmxEditionCard} (2.0) introduces the Trmx
 * edition in its place. The call in {@code TermuxActivity} stays until the edition goes, since
 * taking it out here conflicts with 2.0's version of that file at every drop.
 */
public final class VajDemoNotice {

    private VajDemoNotice() {}

    public static void showIfNeeded(@NonNull Activity activity) {
    }
}
