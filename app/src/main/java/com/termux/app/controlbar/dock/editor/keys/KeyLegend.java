package com.termux.app.controlbar.dock.editor.keys;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.ControlBar;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.terminal.inappkeyboard.KeyEdits;
import com.termux.app.terminal.inappkeyboard.KeyboardSymbolIcons;

import java.util.Locale;

import juloo.keyboard2.KeyValue;

/** What a key slot's value is called on the key card, and the glyph it wears there. */
final class KeyLegend {

    private KeyLegend() {}

    /** {@code value}'s name: an action's, a letter itself, a key's in words; "Nothing" for none. */
    @NonNull
    static String name(@NonNull Context context, @Nullable KeyValue value) {
        if (value == null) return context.getString(R.string.key_card_nothing);
        switch (value.getKind()) {
            case Launcher_tool: {
                String action = KeyEdits.dockAction(value.getLauncherTool().toolId);
                String name = ControlBar.actionName(context, DockAct.actionId(action));
                return name != null ? name : action;
            }
            case Char:
            case String:
                return value.getString();
            case Modifier:
                return words(value.getModifier().name());
            case Keyevent:
                return words(KeyEvent.keyCodeToString(value.getKeyevent()).replace("KEYCODE_", ""));
            case Editing:
                return words(value.getEditing().name());
            case Event:
                return words(value.getEvent().name());
            default: {
                String shown = value.getString();
                return shown.isEmpty() ? words(value.getKind().name()) : shown;
            }
        }
    }

    /** The glyph {@code value} wears: an action's Dock glyph, else the keyboard's own icon; null to show its name. */
    @Nullable
    static Drawable glyph(@NonNull Context context, @Nullable KeyValue value) {
        if (value == null) return null;
        DockAct action = KeyActions.actionOf(value);
        if (action != null) return ControlBar.toolGlyph(context, action);
        Drawable icon = new KeyboardSymbolIcons(context).iconFor(value.getString(),
            value.hasFlagsAny(KeyValue.FLAG_KEY_FONT));
        return icon == null ? null : icon.mutate();
    }

    /** {@code SWITCH_NUMERIC} as "Switch numeric". */
    @NonNull
    static String words(@NonNull String constant) {
        String spaced = constant.replace('_', ' ').toLowerCase(Locale.ROOT).trim();
        if (spaced.isEmpty()) return constant;
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
