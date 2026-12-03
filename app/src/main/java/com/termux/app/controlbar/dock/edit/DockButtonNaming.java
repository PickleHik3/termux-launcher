package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.DockRow;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Gives a button the name the model asks for: a button with typed text, a second key, a label or an
 * action of its own must be a named button. The rule is the one {@code DockExtraKeysImport} applies
 * to imported buttons (a name from the label, else from the act, numbered until free); that class
 * keeps its helper private, so this is the editor's one place for it, and it asks the model's own
 * {@link DockLimits} whether a name is needed rather than re-deriving the row-line rules.
 */
final class DockButtonNaming {

    private static final String FALLBACK_NAME = "key";
    private static final int MAX_NAME_LENGTH = 24;

    private DockButtonNaming() {}

    /** The button to place and the layouts that define it. */
    static final class Named {
        @NonNull final DockLayouts layouts;
        @NonNull final DockButton button;

        Named(@NonNull DockLayouts layouts, @NonNull DockButton button) {
            this.layouts = layouts;
            this.button = button;
        }
    }

    /**
     * {@code given} as it is placed: itself without a name when a bare word can say it, else the
     * definition that already does the same, else a new definition under a free name. Any name
     * {@code given} carries is ignored: it is a new button, not an edit of a shared one.
     */
    @NonNull
    static Named named(@NonNull DockLayouts layouts, @NonNull DockButton given) {
        DockButton plain = given.withName(null);
        if (!needsName(plain, layouts.buttons())) return new Named(layouts, plain);
        for (DockButton existing : layouts.buttons().values()) {
            if (existing.withName(null).equals(plain)) return new Named(layouts, existing);
        }
        DockButton named = plain.withName(freeName(plain, layouts.buttons()));
        return new Named(layouts.withButton(named), named);
    }

    /** Whether {@code plain}, with {@code defined} as the named buttons, is refused as unnamed. */
    private static boolean needsName(@NonNull DockButton plain, @NonNull Map<String, DockButton> defined) {
        DockLayout trial = DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(DockItem.button(plain, 0)))));
        DockLayouts layouts = new DockLayouts(trial, trial, null, defined);
        for (DockLimits.Problem problem : DockLimits.all(layouts)) {
            if (problem.reason() == DockLimits.Reason.UNNAMED_BUTTON) return true;
        }
        return false;
    }

    @NonNull
    private static String freeName(@NonNull DockButton button, @NonNull Map<String, DockButton> defined) {
        String base = slug(button.label());
        if (base.isEmpty()) base = slug(button.tap().value());
        if (base.isEmpty()) base = FALLBACK_NAME;
        String name = base;
        for (int n = 2; !isFree(name, defined); n++) name = base + n;
        return name;
    }

    private static boolean isFree(@NonNull String name, @NonNull Map<String, DockButton> defined) {
        if (!DockButton.isValidName(name) || defined.containsKey(name)) return false;
        if (DockNames.INSTANCE.isKey(name) || DockNames.INSTANCE.isAction(name)) return false;
        // The name must not read as something else as a bare row word.
        return !needsName(DockButton.of(DockAct.key(name)), new HashMap<String, DockButton>());
    }

    /** Lower case letters and digits, other runs of characters one {@code -}; empty when none is left. */
    @NonNull
    private static String slug(@Nullable String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder();
        for (char c : text.toLowerCase(Locale.ROOT).toCharArray()) {
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
            if (ok) {
                out.append(c);
            } else if (out.length() > 0 && out.charAt(out.length() - 1) != '-') {
                out.append('-');
            }
        }
        while (out.length() > 0 && out.charAt(out.length() - 1) == '-') out.setLength(out.length() - 1);
        if (out.length() > MAX_NAME_LENGTH) out.setLength(MAX_NAME_LENGTH);
        return out.toString();
    }
}
