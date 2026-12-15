package com.termux.app.launcher.widget;

import android.view.View;
import android.widget.EditText;

import androidx.annotation.Nullable;

import com.termux.view.TerminalView;

/**
 * Which focused views inside a widget cell are a provider's text input, the ones that take the
 * system keyboard through the editor seam ({@code onWidgetEditorFocused}). The launcher's own
 * terminal, hosted in the Terminal widget, answers {@code onCheckIsTextEditor()} like an editor
 * but is no provider field: it is fed by the in-app keyboard, or takes the system one through the
 * terminal's own path, so the seam must never stand the in-app keyboard down for it.
 */
public final class WidgetTextInputs {

    private WidgetTextInputs() {}

    /** Whether {@code focused}, a view inside a widget cell, is a provider's text input. */
    public static boolean isProviderTextInput(@Nullable View focused) {
        if (focused == null || focused instanceof TerminalView) return false;
        return focused instanceof EditText || focused.onCheckIsTextEditor();
    }
}
