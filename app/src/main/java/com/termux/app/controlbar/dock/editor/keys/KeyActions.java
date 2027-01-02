package com.termux.app.controlbar.dock.editor.keys;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.terminal.inappkeyboard.KeyEdits;

import juloo.keyboard2.KeyValue;

/**
 * What a key slot holds when the key card picks a Dock button: the keyboard's name for it. A
 * launcher action runs as a tool key; a Dock key or modifier is the keyboard's own key of that
 * name. Pure.
 */
public final class KeyActions {

    private KeyActions() {}

    /** The keyboard's name for {@code act} ({@code page_up}, {@code ctrl}, {@code tool:pane.split}); null when a key cannot hold it. */
    @Nullable
    public static String keyNameOf(@Nullable DockAct act) {
        if (act == null) return null;
        switch (act.kind()) {
            case ACTION:
                // The window menu opens over its own Dock button: a key has nowhere to open it.
                if (ControlBarToolOrder.tool(act.value())
                    == ControlBarTool.WINDOW_MENU) return null;
                return KeyEdits.toolKey(act.value());
            case MODIFIER:
                return act.value();
            case KEY:
                return keyName(act.value());
            default:
                return null;
        }
    }

    /** The keyboard's name for Dock key {@code key}; null for one it has no key for (Scroll, a combination). */
    @Nullable
    static String keyName(@NonNull String key) {
        switch (key) {
            case "pgup": return "page_up";
            case "pgdn": return "page_down";
            case "bksp": return "backspace";
            case "del": return "delete";
            case "ins": return "insert";
            case "esc": case "tab": case "up": case "down": case "left": case "right": case "home":
            case "end": case "enter": case "/": case "-": case "|": case "~":
                return key;
            default:
                return key.matches("f([1-9]|1[0-2])") ? key : null;
        }
    }

    /** The Dock action a slot's value runs, or null when it is not a launcher action. */
    @Nullable
    public static DockAct actionOf(@Nullable KeyValue value) {
        if (value == null || value.getKind() != KeyValue.Kind.Launcher_tool) return null;
        return DockAct.action(KeyEdits.dockAction(value.getLauncherTool().toolId));
    }
}
