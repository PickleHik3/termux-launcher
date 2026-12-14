package com.termux.app.controlbar.dock.editor;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockRefusal;
import com.termux.app.controlbar.dock.edit.DockEdit;

/**
 * The Dock model's refusals ({@code DockEdit}, {@code DockLimits}) in the user's language: each
 * {@link DockRefusal} names its own string, and the arguments the model gave fill it.
 */
public final class DockRefusals {

    private DockRefusals() {}

    /** {@code reason} in the user's language. */
    @NonNull
    public static String say(@NonNull Context context, @NonNull DockRefusal reason, @NonNull Object... args) {
        try {
            return context.getString(reason.res, reason.wordsArgs(args));
        } catch (RuntimeException wrongArgs) {
            // A refusal given the wrong arguments is a model bug; mid-drag it must not take the home screen down.
            return context.getString(com.termux.R.string.dock_editor_not_allowed);
        }
    }

    /** The refusal {@code result} holds in the user's language ({@code result} is refused). */
    @NonNull
    public static String say(@NonNull Context context, @NonNull DockEdit.Result result) {
        if (result.isOk()) return "";
        DockRefusal reason = result.reason();
        return reason == null ? context.getString(com.termux.R.string.dock_editor_not_allowed)
            : say(context, reason, result.args());
    }
}
