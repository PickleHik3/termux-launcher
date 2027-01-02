package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Gives a button the name the model asks for: a button with typed text, a second key, a label or an
 * action of its own must be a named button. The rule is the one {@code DockExtraKeysImport} applies
 * to imported buttons (a name from the label, else from the act, numbered until free); that class
 * keeps its helper private, so this is the editor's one place for it, and it asks the model's own
 * {@link DockLimits} whether a name is needed rather than re-deriving the row-line rules.
 */
public final class DockButtonNaming {

    private static final String FALLBACK_NAME = "key";
    private static final int MAX_NAME_LENGTH = 24;

    private DockButtonNaming() {}

    /** The button to place and the layouts that define it. */
    public static final class Named {
        @NonNull public final DockLayouts layouts;
        @NonNull public final DockButton button;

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
    public static Named named(@NonNull DockLayouts layouts, @NonNull DockButton given) {
        DockButton plain = given.withName(null);
        if (!needsName(plain, layouts.buttons().keySet())) return new Named(layouts, plain);
        for (DockButton existing : layouts.buttons().values()) {
            if (existing.withName(null).equals(plain)) return new Named(layouts, existing);
        }
        DockButton named = plain.withName(freeName(plain, layouts.buttons().keySet()));
        return new Named(layouts.withButton(named), named);
    }

    /** Whether {@code plain}, with {@code defined} as the named buttons, cannot be said by a bare row word. */
    public static boolean needsName(@NonNull DockButton plain, @NonNull Set<String> defined) {
        return DockLayoutText.bareToken(plain, defined) == null;
    }

    /** A valid name no button has and no row word reads as something else, from the label or the act. */
    @NonNull
    public static String freeName(@NonNull DockButton button, @NonNull Set<String> taken) {
        String base = slug(button.label());
        if (base.isEmpty()) base = slug(button.tap().value());
        if (base.isEmpty()) base = FALLBACK_NAME;
        String name = base;
        for (int n = 2; !isFree(name, taken); n++) name = base + n;
        return name;
    }

    private static boolean isFree(@NonNull String name, @NonNull Set<String> taken) {
        if (!DockButton.isValidName(name) || taken.contains(name)) return false;
        if (DockNames.INSTANCE.isKey(name) || DockNames.INSTANCE.isAction(name)) return false;
        // The name must not read as something else as a bare row word.
        return !needsName(DockButton.of(DockAct.key(name)), new HashSet<String>());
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
