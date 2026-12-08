package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.terminal.io.ExtraKeyActionLabels;
import com.termux.launcherctl.LauncherToolRegistry;

/**
 * What a launcher action looks and is called like on a Dock button (ADR 0051), one answer for the
 * button's face, its second key, its spoken name and the editor's chips. The eight Dock tools keep
 * their own glyph and name; every other action has the icon and the title the old extra-keys
 * editor shows for it. An id is never an answer: with no icon an action says its title, with no
 * title it says nothing.
 */
final class DockActionFace {

    private static final String ARGUMENT_SEPARATOR = " \u00b7 ";

    private DockActionFace() {}

    /**
     * The icon of {@code act} as a drawable resource, 0 for none: the catalogue's glyph for a button
     * the table offers, else a Dock tool's glyph (the Text field borrows the keyboard's), else the
     * extra-keys editor's icon, which a stored button the table no longer offers still wears. Only
     * an action has an icon of its own.
     */
    @DrawableRes
    static int icon(@NonNull DockAct act) {
        // The catalogue's glyph first: a button looks the same in the table and on the Dock.
        com.termux.app.controlbar.dock.DockCatalogue.Button listed = act.kind() == DockAct.Kind.ACTION
            ? com.termux.app.controlbar.dock.DockCatalogue.ofAction(act.value()) : null;
        if (listed != null && listed.glyph != 0) return listed.glyph;
        ControlBarTool tool = DockButtonLook.toolOf(act);
        if (tool != null) {
            int glyph = ControlBarView.toolGlyphRes(tool);
            if (glyph != 0) return glyph;
        }
        if (act.kind() != DockAct.Kind.ACTION) return 0;
        int own = ExtraKeyActionLabels.iconDrawable(baseOf(act.value()));
        return own != 0 ? own : dockOnlyIcon(baseOf(act.value()));
    }

    /** Actions the extra-keys editor draws no icon for, which the Dock still draws (Actions are glyph-only). */
    @DrawableRes
    private static int dockOnlyIcon(@NonNull String base) {
        switch (base) {
            case LauncherToolRegistry.TOOL_PANE_ROOT_SHELL: return R.drawable.ic_rl_lock;
            default: return 0;
        }
    }

    /**
     * The name of action {@code id}: a Dock tool's string, else the registry's title (with an
     * argument after {@code :} as the extra-keys editor writes it); null when there is none.
     */
    @Nullable
    static String name(@NonNull Context context, @NonNull String id) {
        String base = baseOf(id);
        String label = null;
        ControlBarTool tool = ControlBarToolOrder.tool(base);
        if (tool != null) {
            label = context.getString(ControlBarView.toolLabel(tool));
        } else {
            LauncherToolRegistry.ToolMetadata meta = LauncherToolRegistry.getInstance().getTool(base);
            if (meta != null && meta.titleRes != 0) label = context.getString(meta.titleRes);
        }
        if (label == null || label.isEmpty()) return null;
        int colon = id.indexOf(':');
        return colon < 0 || colon == id.length() - 1 ? label : label + ARGUMENT_SEPARATOR + id.substring(colon + 1);
    }

    @NonNull
    private static String baseOf(@NonNull String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(0, colon);
    }
}
