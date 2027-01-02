package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.models.LauncherToolRegistry;
import com.termux.app.terminal.io.ExtraKeyActionLabels;

/**
 * What a launcher action looks and is called like on a Dock button (ADR 0051), one answer for the
 * button's face, its second key, its spoken name and the editor's chips. The eight Dock tools keep
 * their own glyph and name; every other action has the icon and the title the old extra-keys
 * editor shows for it. An id is never an answer: with no icon an action says its title, with no
 * title it says nothing.
 */
public final class DockActionFace {

    private static final String ARGUMENT_SEPARATOR = " \u00b7 ";

    private DockActionFace() {}

    /**
     * The icon of {@code act} as a drawable resource, 0 for none: the catalogue's glyph for a button
     * the table offers (the Text field's own), else a Dock tool's glyph, else the
     * extra-keys editor's icon, which a stored button the table no longer offers still wears. Only
     * an action has an icon of its own.
     */
    @DrawableRes
    public static int icon(@NonNull DockAct act) {
        // The catalogue's glyph first: a button looks the same in the table and on the Dock.
        com.termux.app.controlbar.dock.DockCatalogue.Button listed = act.kind() == DockAct.Kind.ACTION
            ? com.termux.app.controlbar.dock.DockCatalogue.ofAction(act.value()) : null;
        // The Text field is no longer offered; one already placed keeps its glyph.
        if (act.kind() == DockAct.Kind.TEXT_FIELD) return com.termux.R.drawable.ic_dk_text_field;
        if (listed != null && listed.glyph != 0) return listed.glyph;
        // The table offers the model as an item that says it; as a button, from a file, it has that item's glyph.
        if (act.kind() == DockAct.Kind.ACTION && ControlBarView.MODEL_ACTION.equals(act.value())) return com.termux.R.drawable.ic_ms_smart_toy;
        ControlBarTool tool = DockButtonLook.toolOf(act);
        if (tool != null) {
            int glyph = ControlBarView.toolGlyphRes(tool);
            if (glyph != 0) return glyph;
        }
        if (act.kind() != DockAct.Kind.ACTION) return 0;
        return ExtraKeyActionLabels.iconDrawable(baseOf(act.value()));
    }

    /**
     * The name of action {@code id}: a Dock tool's string, else the registry's title (with an
     * argument after {@code :} as the extra-keys editor writes it); null when there is none.
     */
    @Nullable
    static String name(@NonNull Context context, @NonNull String id) {
        String base = baseOf(id);
        String label = null;
        com.termux.app.controlbar.dock.DockCatalogue.Button listed =
            com.termux.app.controlbar.dock.DockCatalogue.ofAction(base);
        ControlBarTool tool = ControlBarToolOrder.tool(base);
        if (listed != null && listed.name != 0) {
            // The Dock's own name, where it differs from the palette's (Go to Workspace, App drawer).
            label = context.getString(listed.name);
        } else if (tool != null) {
            label = context.getString(ControlBarView.toolLabel(tool));
        } else {
            LauncherToolRegistry.ToolMetadata meta = LauncherToolRegistry.getInstance().getTool(base);
            if (meta != null && meta.titleRes != 0) label = context.getString(meta.titleRes);
        }
        if (label == null || label.isEmpty()) return null;
        String chosen = listed == null ? null : listed.valueIn(id);
        if (chosen != null) return label + ARGUMENT_SEPARATOR + valueName(context, listed, chosen);
        if (listed != null && listed.argument() != null) return label;
        int colon = id.indexOf(':');
        return colon < 0 || colon == id.length() - 1 ? label : label + ARGUMENT_SEPARATOR + id.substring(colon + 1);
    }

    /**
     * The word under action {@code id}'s icon: a short one where its name is too long to stand there
     * in some language, else its name. Hints, the editor and a screen reader say the name.
     */
    @Nullable
    static String caption(@NonNull Context context, @NonNull String id) {
        int brief = briefOf(baseOf(id));
        return brief != 0 ? context.getString(brief) : name(context, id);
    }

    /** The word under {@code tool}'s icon, as {@link #caption(Context, String)}. */
    @NonNull
    static String caption(@NonNull Context context, @NonNull ControlBarTool tool) {
        int brief = briefOf(ControlBarToolOrder.id(tool));
        return context.getString(brief != 0 ? brief : ControlBarView.toolLabel(tool));
    }

    @androidx.annotation.StringRes
    private static int briefOf(@NonNull String base) {
        if (base.equals(ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL))) {
            return com.termux.R.string.dock_caption_new_terminal;
        }
        if (base.equals(LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL)) return com.termux.R.string.assistant_add_title;
        return base.equals("pane.float") ? com.termux.R.string.dock_caption_float : 0;
    }

    /** A carried value as the button's card says it: the layout's name, the keyboard type's word. */
    @NonNull
    public static String valueName(@NonNull Context context, @NonNull com.termux.app.controlbar.dock.DockCatalogue.Button listed,
                                   @NonNull String chosen) {
        switch (listed.value) {
            case LAYOUT:
                // The launcher's own layout by its short name: the settings list's long one names a file.
                if (com.termux.app.terminal.inappkeyboard.LauncherKeyboardLayouts.LAYOUT_MAIN.equals(chosen)) {
                    return context.getString(com.termux.R.string.settings_keyboard_layout_main_short);
                }
                return com.termux.app.terminal.inappkeyboard.LauncherKeyboardLayouts.labelFor(context.getResources(), chosen);
            case FORM:
                switch (chosen) {
                    // A button saved for the split keyboard of 1.x gives the docked one, and says so.
                    case "split":
                    case "docked": return context.getString(com.termux.R.string.appearance_form_docked);
                    case "floating": return context.getString(com.termux.R.string.appearance_form_floating);
                    default: return chosen;
                }
            default:
                return chosen;
        }
    }

    @NonNull
    private static String baseOf(@NonNull String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(0, colon);
    }
}
