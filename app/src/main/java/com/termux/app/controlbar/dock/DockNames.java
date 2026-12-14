package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import com.termux.app.terminal.io.ExtraKeyEligibility;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.tools.ToolAliases;

import java.util.List;
import java.util.Locale;

/**
 * What the device knows by name, for {@link DockLayoutText#parse}: a key is a name the terminal
 * sends ({@code esc}, {@code f5}) or one character, and an action is a tool the launcher
 * classifies ({@code wall.go}). A word that is neither stays a problem, so a button used before it
 * is defined is refused instead of being read as a key.
 */
public final class DockNames implements DockLayoutText.Names {

    @NonNull public static final DockNames INSTANCE = new DockNames();

    private DockNames() {}

    /** The old strip's Paste and Scroll, which the key sender knows; they are keys, not actions. */
    public static final String PASTE = "paste";
    public static final String SCROLL = "scroll";

    @Override
    public boolean isKey(@NonNull String name) {
        if (name.isEmpty()) return false;
        if (PASTE.equals(name) || SCROLL.equals(name)) return true;
        if (name.codePointCount(0, name.length()) == 1) return true;
        return ExtraKeysConstants.PRIMARY_KEY_CODES_FOR_STRINGS.containsKey(name.toUpperCase(Locale.ROOT));
    }

    /** The ids of every launcher action {@link #isAction} accepts, in a stable (sorted) order. */
    @NonNull
    public List<String> actionIds() {
        return ExtraKeyEligibility.toolNames();
    }

    /**
     * A retired id is an action too: it is stored and read as its successor (ToolAliases). An id
     * may carry its value as the tool key's argument ({@code keyboard.set_form:form=split}).
     */
    @Override
    public boolean isAction(@NonNull String id) {
        // Only the value goes: an id written with the tool key's own prefix ("tool:drawer") is no action.
        int colon = id.indexOf(':');
        String now = ToolAliases.canonical(colon > 0 ? id.substring(0, colon) : id);
        return now != null && ExtraKeyEligibility.classifies(now);
    }
}
