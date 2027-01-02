package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayoutText;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;

/**
 * The Dock editor's two small forms, judged by the model: "New text…" (text, whether it ends with
 * Enter, a label) and "Combination…" (a combination like {@code ctrl+c} or a sequence like
 * {@code ctrl+b d}, a label). Each answers a button or the model's own words on what is wrong.
 */
public final class DockEditorForms {

    /** A form's answer: a button, or why not. */
    public static final class Answer {
        @Nullable public final DockButton button;
        @Nullable public final String message;

        private Answer(@Nullable DockButton button, @Nullable String message) {
            this.button = button;
            this.message = message;
        }

        public boolean ok() {
            return button != null;
        }
    }

    /** The name the combination is read under; never stored. */
    private static final String FORM_NAME = "editor_form";

    private DockEditorForms() {}

    /**
     * A Text button: {@code text} typed, then Enter when {@code enter}; a blank label is none.
     * {@code refused} is said when the text cannot be stored (DockAct's rule: one line, not empty).
     */
    @NonNull
    public static Answer text(@Nullable String text, boolean enter, @Nullable String label, @NonNull String refused) {
        DockAct act = DockAct.text(text == null ? "" : text, enter);
        if (!act.isValid()) return new Answer(null, refused);
        return new Answer(labelled(DockButton.of(act), label), null);
    }

    /**
     * A Key button from what was typed: one combination ({@code ctrl+c}) is a key, words separated
     * by spaces ({@code ctrl+b d}) a sequence. The line reader of {@code terl.conf} judges it, so
     * the editor says exactly what the file would; {@code notAKey} (one {@code %s} for what was
     * typed) is said when the reader gave no words of its own.
     */
    @NonNull
    public static Answer combination(@Nullable String keys, @Nullable String label, @NonNull DockLayouts layouts,
                                     @NonNull String notAKey) {
        String typed = keys == null ? "" : keys.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        String line = (typed.indexOf(' ') >= 0 ? "keys " : "key ") + typed;
        Map<String, String> lines = Collections.singletonMap("bar.button." + FORM_NAME, line);
        DockLayoutText.Result read = DockLayoutText.parse(lines, layouts, DockNames.INSTANCE);
        DockLayouts parsed = read.layouts();
        DockButton found = parsed == null ? null : parsed.buttons().get(FORM_NAME);
        if (found == null) {
            String why = read.problems().isEmpty() ? null : read.problems().get(0).message();
            return new Answer(null, why != null ? why : String.format(Locale.ROOT, notAKey, typed));
        }
        return new Answer(labelled(DockButton.of(found.tap()), label), null);
    }

    @NonNull
    private static DockButton labelled(@NonNull DockButton button, @Nullable String label) {
        String trimmed = label == null ? "" : label.trim();
        return trimmed.isEmpty() ? button : button.withLabel(trimmed);
    }
}
