package com.termux.app;

import android.content.Context;

import androidx.annotation.NonNull;

import java.io.File;

/**
 * This edition has Termux's own id, so Termux's packages run in it as they are. The Trmx edition's
 * RepathTool, in {@code src/trmx/}, rewrites them for another id.
 */
final class RepathTool {

    private RepathTool() {}

    @NonNull
    static String moved(@NonNull String target, @NonNull String packageName) {
        return target;
    }

    static void moveBootstrap(@NonNull Context context, @NonNull File staging, @NonNull String prefixPath) {}

    static void recordChecksums(@NonNull String prefixPath) {}

    static void refreshAtStart(@NonNull Context context) {}
}
