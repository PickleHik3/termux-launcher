package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.launcher.home.HomeGestures;
import com.termux.app.leader.Leader;
import com.termux.app.terminal.TerminalKeyBindingResolver;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Map;

/**
 * Getting around, from Settings: practice on the launcher itself, where the everyday things are, then
 * how to move about, in rows that open one at a time.
 */
final class GettingAroundSection implements SetupSection {

    @Nullable private FlowRows.Group mGroup;

    @Override
    public int nameRes() {
        return R.string.first_launch_getting_around_name;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        FlowRows.Group group = new FlowRows.Group();
        mGroup = group;
        LinearLayout page = FlowRows.page(context);
        SetupState.Actions actions = state.actions();
        boolean practice = actions != null && actions.canPractise();
        FlowRows.heading(page, R.string.first_launch_getting_around_name, 0);
        if (practice) FlowRows.choice(FlowRows.row(FlowRows.section(page, 0), R.string.practice_start,
            R.string.practice_line), context.getString(R.string.practice_go), actions::practise);
        addEveryday(context, page, state);
        for (GettingAroundRows.Section section : GettingAroundRows.forLayout(state.useAs())) {
            LinearLayout container = FlowRows.section(page, section.name);
            for (GettingAroundRows.Row spec : section.rows) {
                FlowRows.Row row = FlowRows.row(container, spec.title, spec.line);
                for (int i = 0; i < spec.lines.length; i++)
                    FlowRows.body(row.inside, context.getString(spec.lines[i]), i == 0 ? 2 : 6);
                row.expandable(group);
            }
        }
        return page;
    }

    /** Whether a tap somewhere on this Dock, or on the top bar, is {@code tool}. */
    static boolean hasTool(@NonNull DockLayout workspace, @NonNull ControlBarTool tool) {
        return workspace.taps(DockAct.action(ControlBarToolOrder.id(tool)), true);
    }

    @Nullable
    private static String paneKey() {
        return paneKey(TerminalKeyBindingResolver.getInstance().holdersByStoredStroke());
    }

    /**
     * New pane's key after the leader, from the bindings as stored: there every leader is spelled
     * alike. Null when nothing is one key after it.
     */
    @Nullable
    static String paneKey(@NonNull Map<String, TerminalKeyBindingResolver.Hint> stored) {
        for (Map.Entry<String, TerminalKeyBindingResolver.Hint> entry : stored.entrySet()) {
            String stroke = entry.getKey();
            if (!"pane.new".equals(entry.getValue().toolName)
                || !stroke.startsWith(Leader.CANONICAL_PREFIX)) continue;
            String key = stroke.substring(Leader.CANONICAL_PREFIX.length());
            // Shift is all the Trmx key takes beside its key.
            if ((key.startsWith("shift+") ? key.substring(6) : key).indexOf('+') < 0) return key;
        }
        return null;
    }

    @NonNull
    private static String leaderLine(@NonNull Context context, @NonNull String paneKey) {
        Leader leader = TerminalKeyBindingResolver.getInstance().leader();
        String key = TerminalKeyBindingResolver.displaySequence(paneKey);
        if (leader.kind == Leader.Kind.TRMX_KEY)
            return context.getString(R.string.everyday_terminal_line_key, key);
        return context.getString(R.string.everyday_terminal_line_keys, TerminalKeyBindingResolver
            .displaySequence(leader.chord == null ? "ctrl+alt" : leader.chord.spec()), key);
    }

    /** Where the everyday things are, for this layout. */
    private static void addEveryday(@NonNull Context context, @NonNull LinearLayout page,
                                    @NonNull SetupState state) {
        LinearLayout rows = FlowRows.section(page, R.string.everyday_section);
        boolean home = GettingAroundRows.hasHome(state.useAs());
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        HomeGestures.Gesture up = HomeGestures.Gesture.SWIPE_UP;
        if (home && prefs != null && HomeGestures.parse(up,
                prefs.getSharedPreferences().getString(up.key, null)) == HomeGestures.Action.DRAWER)
            FlowRows.row(rows, R.string.everyday_apps, R.string.everyday_apps_line);
        DockLayout workspace = FlowDock.layout(context, state.useAs(), DockLayoutKind.TERMINAL);
        if (hasTool(workspace, ControlBarTool.KEYBOARD))
            FlowRows.row(rows, R.string.everyday_keyboard, R.string.everyday_keyboard_line);
        String paneKey = paneKey();
        if (hasTool(workspace, ControlBarTool.NEW_TERMINAL))
            FlowRows.row(rows, R.string.everyday_terminal, R.string.everyday_terminal_line);
        else if (paneKey != null)
            FlowRows.row(rows, context.getString(R.string.everyday_terminal),
                leaderLine(context, paneKey));
        if (home || hasTool(workspace, ControlBarTool.SEARCH))
            FlowRows.row(rows, R.string.everyday_settings, home ? R.string.everyday_settings_line
                : R.string.everyday_settings_line_terminal);
    }

    @Override
    public void onHidden() {
        if (mGroup != null) mGroup.closeAll();
    }
}
