package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Which of the shipped editions is running, as far as its packages differ.
 *
 * <p>The applicationId is the only thing that differs between the edition branches at runtime —
 * they carry no build flag of their own, and a {@code BuildConfig} field added here would have to
 * be added to each branch's {@code app/build.gradle} by hand and would silently be wrong the first
 * time a merge took the other side. The package name cannot be wrong.
 */
public enum AppEdition {

    /**
     * {@code com.termux}: the Termux repositories and {@code pkg}. The Trmx edition is one of these:
     * it runs the same packages under its own name.
     */
    TERMUX,
    /** {@code com.termux.launcher.nix}: nixpkgs and the nix profile. */
    NIX,
    /** {@code io.vaj.tl}: the demo edition, on its own apt repository but still {@code pkg}. */
    VAJ;

    public static final String NIX_PACKAGE_NAME = "com.termux.launcher.nix";
    public static final String VAJ_PACKAGE_NAME = "io.vaj.tl";
    public static final String TRMX_PACKAGE_NAME = "io.trmx.tl";

    /** The edition that ships under {@code packageName}; anything unknown is treated as Termux. */
    @NonNull
    public static AppEdition of(@Nullable String packageName) {
        if (NIX_PACKAGE_NAME.equals(packageName)) return NIX;
        if (VAJ_PACKAGE_NAME.equals(packageName)) return VAJ;
        return TERMUX;
    }

    /** Whether this edition ends with version 2.0, the Trmx edition taking its place. */
    public boolean retires() {
        return this == NIX || this == VAJ;
    }

    /** What the release tags of the edition that ships under {@code packageName} begin with, before the {@code v}. */
    @NonNull
    public static String tagPrefix(@Nullable String packageName) {
        if (TRMX_PACKAGE_NAME.equals(packageName)) return "trmx-";
        switch (of(packageName)) {
            case NIX: return "nix-";
            case VAJ: return "vaj-";
            default: return "";
        }
    }
}
