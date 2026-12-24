package com.termux.app.launcher.widget.builtin;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Small pieces the Notifications and Command widgets share beyond {@link BuiltinWidgetUi}. */
final class SignalsWidgetKit {
    private SignalsWidgetKit() { }

    /** Starts {@code intent} as a new task; false when nothing can open it. */
    static boolean start(@NonNull Context context, @Nullable Intent intent) {
        if (intent == null) return false;
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

}
