package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A Dock button's keys as the old extra-keys strip names them (ADR 0051), pure: a Dock key reaches
 * the pane in front through the strip's own sender, so Esc, Ctrl+C, Paste or Scroll do there
 * exactly what the strip's key of that name does. What a button sends is a list of keys sent in
 * turn: one for a key or a combination, one per part for a key sequence, one per character (and Enter) for text.
 */
final class DockKeys {

    /** The strip's prefix for a key that runs a launcher tool by its registry name: the strip's own. */
    static final String TOOL_KEY_PREFIX =
        com.termux.app.terminal.io.TermuxTerminalExtraKeys.LAUNCHER_TOOL_KEY_PREFIX;

    private DockKeys() {}

    /**
     * One key's extra-keys name: a character as itself, a word upper case with its alias resolved
     * ({@code escape} is {@code ESC}, {@code paste} is {@code PASTE}).
     */
    @NonNull
    static String name(@NonNull String key) {
        if (key.length() <= 1) return key;
        String upper = key.toUpperCase(Locale.ROOT);
        String alias = ExtraKeysConstants.CONTROL_CHARS_ALIASES.get(upper);
        return alias != null ? alias : upper;
    }

    /** Whether {@code value} is a {@code +} combination ({@code ctrl+c}), as its legend reads it. */
    static boolean isCombination(@NonNull String value) {
        return value.length() > 1 && value.indexOf('+') > 0 && !value.endsWith("+");
    }

    /**
     * A key's extra-keys spec: its name, or a combination as the strip's macro writes it, each part
     * by its name and a letter kept as typed ({@code ctrl+c} is {@code CTRL c}).
     */
    @NonNull
    static String spec(@NonNull String value) {
        if (!isCombination(value)) return name(value);
        StringBuilder out = new StringBuilder();
        for (String part : value.split("\\+")) {
            if (part.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(name(part));
        }
        return out.toString();
    }

    /**
     * The keys {@code act} sends, in turn, as the strip's buttons: a key or combination one, a text
     * each of its characters and then Enter when it asks for it. Anything else sends no key.
     */
    @NonNull
    static List<ExtraKeyButton> of(@Nullable DockAct act) {
        if (act == null) return Collections.emptyList();
        switch (act.kind()) {
            case KEY: {
                ExtraKeyButton key = button(spec(act.value()), isCombination(act.value()));
                return key == null ? Collections.<ExtraKeyButton>emptyList() : Collections.singletonList(key);
            }
            case KEYS: {
                List<String> parts = act.parts();
                List<ExtraKeyButton> keys = new ArrayList<>(parts.size());
                for (String part : parts) {
                    ExtraKeyButton key = button(spec(part), isCombination(part));
                    if (key != null) keys.add(key);
                }
                return keys;
            }
            case TEXT: {
                String text = act.value();
                List<ExtraKeyButton> keys = new ArrayList<>(text.length() + 1);
                for (int i = 0; i < text.length(); ) {
                    int codePoint = text.codePointAt(i);
                    int next = i + Character.charCount(codePoint);
                    // A character is a key of its own: never read as an alias or a named key.
                    ExtraKeyButton key = button(text.substring(i, next), false);
                    if (key != null) keys.add(key);
                    i = next;
                }
                if (act.enter()) {
                    ExtraKeyButton enter = button("ENTER", false);
                    if (enter != null) keys.add(enter);
                }
                return keys;
            }
            default:
                return Collections.emptyList();
        }
    }

    /** The strip's key for {@code spec}: a macro when it joins several; null when none reads. */
    @Nullable
    static ExtraKeyButton button(@NonNull String spec, boolean macro) {
        if (spec.isEmpty()) return null;
        try {
            JSONObject config = new JSONObject();
            config.put(macro ? ExtraKeyButton.KEY_MACRO : ExtraKeyButton.KEY_KEY_NAME, spec);
            return new ExtraKeyButton(config, ExtraKeysConstants.EXTRA_KEY_DISPLAY_MAPS.DEFAULT_CHAR_DISPLAY,
                ExtraKeysConstants.CONTROL_CHARS_ALIASES);
        } catch (JSONException | RuntimeException e) {
            return null;
        }
    }
}
