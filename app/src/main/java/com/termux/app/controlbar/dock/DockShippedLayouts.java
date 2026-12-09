package com.termux.app.controlbar.dock;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;
import com.termux.app.place.TerlHomeAz;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The layouts that ship, as today's settings say them (spec "Shipped layouts equal today's Dock"):
 * {@link DockLayoutDefaults} for the three flags, then the tool orders edit mode stored
 * ({@code bar.tools.*}) applied on top, so nobody's Dock changes until they edit the layouts.
 *
 * <p>A place's stored order says which tool actions its row carries and in what order. A place
 * with no stored order carries the shipped tools (New window and Mouse mode on Terminal and Linux
 * apps alike), so with nothing stored the result is exactly {@link DockLayoutDefaults#shipped}.
 * Linux apps is linked to Terminal while the two carry the same tools, else it is its own layout.
 * Pure: {@link #derive} takes the three flags and three stored orders; {@link #device} reads them.
 */
public final class DockShippedLayouts {

    /** Where the shipped layouts come from; the store asks when its inputs may have changed. */
    public interface Source {
        @NonNull
        DockLayouts layouts();

        /**
         * Runs {@code changed} (on the main thread) whenever a setting the layouts derive from
         * changes, for as long as this source lives. The default watches nothing.
         */
        default void watch(@NonNull Runnable changed) {}

        /**
         * Where status stands now ({@code StatusPlacement}); null when it cannot be told, which
         * leaves the saved layouts as they are (the store's one-time step waits for the next start).
         */
        @Nullable
        default String statusPlace() {
            return null;
        }

        /**
         * The readings the older per-reading switches left on ({@code bar.show_*}): the shipped
         * status row and an older layout's readings cluster hold these. Every one by default.
         */
        @NonNull
        default java.util.List<DockBlock> readingsShown() {
            return StatusItems.CLUSTER;
        }

        /**
         * The Drawer item and A-Z edge switches as they stand now; null when they cannot be told.
         * The store carries a switch flip into a Home layout the user already edited
         * ({@link DockSwitchPolicy}).
         */
        @Nullable
        default DockSwitchPolicy.Switches switches() {
            return null;
        }
    }

    /** The settings the shipped layouts derive from: a change of any of them derives them again. */
    private static final Set<String> INPUTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        TERMUX_APP.KEY_TERL_BAR_READING,
        TERMUX_APP.KEY_TERL_DRAWER_TOOL, TERMUX_APP.KEY_TERL_HOME_AZ_EDGE,
        TERMUX_APP.KEY_TERL_BAR_TOOLS_HOME, TERMUX_APP.KEY_TERL_BAR_TOOLS_TERMINAL,
        TERMUX_APP.KEY_TERL_BAR_TOOLS_LINUX)));

    /** The tools the shipped Terminal and Linux apps rows carry, in order. */
    private static final List<ControlBarTool> SHIPPED_TOOLS = Collections.unmodifiableList(
        Arrays.asList(ControlBarTool.NEW_TERMINAL, ControlBarTool.MOUSE_MODE));

    private DockShippedLayouts() {}

    /**
     * The shipped layouts for these flags and stored tool orders (null or blank: none stored).
     * Home always holds the status row: where status stands decides only which bar draws it
     * ({@code StatusRow}), so a layout saved under any place keeps the row's items.
     */
    @NonNull
    public static DockLayouts derive(boolean drawerTool, boolean azCarried,
                                     @Nullable String homeOrder, @Nullable String terminalOrder,
                                     @Nullable String linuxOrder) {
        DockLayouts base = DockLayoutDefaults.shipped(true, drawerTool, azCarried);
        DockLayout home = withHomeOrder(base.of(DockLayoutKind.HOME),
            ControlBarToolOrder.resolve(ControlBarToolOrder.Place.HOME, homeOrder, drawerTool));
        List<ControlBarTool> terminalTools = isStored(terminalOrder)
            ? ControlBarToolOrder.resolve(ControlBarToolOrder.Place.TERMINAL, terminalOrder, false)
            : SHIPPED_TOOLS;
        List<ControlBarTool> linuxTools = isStored(linuxOrder)
            ? ControlBarToolOrder.resolve(ControlBarToolOrder.Place.LINUX_APP, linuxOrder, false)
            : SHIPPED_TOOLS;
        DockLayout terminal = withTools(base.of(DockLayoutKind.TERMINAL), terminalTools);
        if (terminalTools.equals(linuxTools)) return DockLayouts.linked(home, terminal);
        return new DockLayouts(home, terminal, withTools(base.of(DockLayoutKind.TERMINAL), linuxTools),
            Collections.<String, DockButton>emptyMap());
    }

    /**
     * The shipped layouts as this device's settings say them, read afresh on every call; it
     * watches those settings, so the store derives them again when one changes.
     */
    @NonNull
    public static Source device(@NonNull Context context) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        return new DeviceSource(app);
    }

    /** {@link #device}: the app's settings, and a listener on them held as long as the source. */
    private static final class DeviceSource implements Source {
        @NonNull private final Context mApp;
        /** Held here: SharedPreferences keeps its listeners only weakly. */
        @Nullable private SharedPreferences.OnSharedPreferenceChangeListener mListener;

        DeviceSource(@NonNull Context app) {
            mApp = app;
        }

        @NonNull
        @Override
        public DockLayouts layouts() {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mApp, false);
            if (preferences == null) return DockLayoutDefaults.shipped(true, false, false);
            return derive(
                preferences.isTerlDrawerToolShown(),
                TerlHomeAz.edgeOf(preferences.getTerlHomeAzEdge()) == com.termux.app.place.PlaceLayout.Edge.BOTTOM,
                preferences.getTerlBarTools(TERMUX_APP.KEY_TERL_BAR_TOOLS_HOME),
                preferences.getTerlBarTools(TERMUX_APP.KEY_TERL_BAR_TOOLS_TERMINAL),
                preferences.getTerlBarTools(TERMUX_APP.KEY_TERL_BAR_TOOLS_LINUX));
        }

        @Nullable
        @Override
        public DockSwitchPolicy.Switches switches() {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mApp, false);
            if (preferences == null) return null;
            return new DockSwitchPolicy.Switches(preferences.isTerlDrawerToolShown(),
                TerlHomeAz.edgeOf(preferences.getTerlHomeAzEdge()) == com.termux.app.place.PlaceLayout.Edge.BOTTOM);
        }

        @Nullable
        @Override
        public String statusPlace() {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mApp, false);
            return preferences == null ? null : preferences.getTerlBarStatusPlace();
        }

        @NonNull
        @Override
        public java.util.List<DockBlock> readingsShown() {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mApp, false);
            if (preferences == null) return StatusItems.CLUSTER;
            java.util.Set<com.termux.app.controlbar.ReadingKind> off =
                com.termux.app.controlbar.BarReadingSwitches.off(preferences::isTerlBarReadingOn);
            java.util.List<DockBlock> shown = new java.util.ArrayList<>(StatusItems.CLUSTER);
            for (com.termux.app.controlbar.ReadingKind kind : off) shown.remove(StatusItems.blockOf(kind));
            return shown;
        }

        @Override
        public synchronized void watch(@NonNull Runnable changed) {
            if (mListener != null) return;
            mListener = (preferences, key) -> {
                if (key == null || INPUTS.contains(key)) changed.run();
            };
            mApp.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
                Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(mListener);
        }
    }

    private static boolean isStored(@Nullable String order) {
        return order != null && !order.trim().isEmpty();
    }

    /**
     * Home's apps row with the order the stored tools give: the Pinned apps block before the Drawer
     * action when it stands first, or gone when the order leaves it out, and the A-Z strip with it. An order that matches the
     * shipped row leaves the layout as it is.
     */
    @NonNull
    private static DockLayout withHomeOrder(@NonNull DockLayout home, @NonNull List<ControlBarTool> tools) {
        int rowIndex = -1;
        for (int i = 0; i < home.rows().size(); i++) {
            if (home.rows().get(i).holds(DockBlock.PINNED_APPS)) rowIndex = i;
        }
        if (rowIndex < 0) return home;
        DockRow row = home.rows().get(rowIndex);
        List<DockItem> items = new ArrayList<>(row.pages().get(0));
        DockItem apps = null;
        DockItem drawer = null;
        for (DockItem item : items) {
            if (item.isBlock() && item.block() == DockBlock.PINNED_APPS) apps = item;
            else if (isTool(item, ControlBarTool.DRAWER)) drawer = item;
        }
        if (apps == null) return home;
        int appsAt = tools.indexOf(ControlBarTool.PINNED_APPS);
        int drawerAt = tools.indexOf(ControlBarTool.DRAWER);
        boolean dropAz = false;
        if (appsAt < 0) {
            items.remove(apps);
            dropAz = true;
        } else if (drawer != null && drawerAt >= 0 && appsAt < drawerAt) {
            int first = drawer.first();
            items.set(items.indexOf(apps), apps.withFirst(first));
            items.set(items.indexOf(drawer), drawer.withFirst(first + apps.width()));
        } else {
            return home;
        }
        List<DockRow> rows = new ArrayList<>(home.rows());
        // The row keeps its groups: the Navigation and Search plate stands where it stood.
        rows.set(rowIndex, com.termux.app.controlbar.dock.edit.DockEdit.healed(row.withPage(0, items), 0, home.cells()));
        // The A-Z strip needs Pinned apps to show with it (DockLimits): it goes when they do.
        if (dropAz) {
            for (int i = rows.size() - 1; i >= 0; i--) if (rows.get(i).isAzStrip()) rows.remove(i);
        }
        return home.withRows(rows);
    }

    /**
     * Terminal's row with {@code tools} where the shipped row has New window and Mouse mode: the
     * tools follow the place chip, as one pill when there are two or more, and Navigation and
     * Search stay at the end. The shipped tools leave the layout as it is.
     */
    @NonNull
    private static DockLayout withTools(@NonNull DockLayout shipped, @NonNull List<ControlBarTool> tools) {
        if (tools.equals(SHIPPED_TOOLS) || shipped.rows().isEmpty()) return shipped;
        DockRow row = shipped.rows().get(0);
        List<DockItem> items = new ArrayList<>();
        int toolsFirst = 0;
        for (DockItem item : row.pages().get(0)) {
            if (isTool(item, ControlBarTool.NEW_TERMINAL) || isTool(item, ControlBarTool.MOUSE_MODE)) continue;
            items.add(item);
            if (item.isBlock() && item.block() == DockBlock.PLACE) toolsFirst = item.end();
        }
        boolean pill = tools.size() > 1;
        int first = toolsFirst;
        for (ControlBarTool tool : tools) {
            items.add(DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(tool))), first++, 1,
                pill ? 1 : DockItem.NO_PILL));
        }
        // The trailing pair is the row's other pill, or its first when the tools stand alone.
        for (int i = 0; i < items.size(); i++) {
            DockItem item = items.get(i);
            if (isTool(item, ControlBarTool.NAVIGATION) || isTool(item, ControlBarTool.SEARCH)) {
                items.set(i, item.withPill(pill ? 2 : 1));
            }
        }
        List<DockRow> rows = new ArrayList<>(shipped.rows());
        rows.set(0, DockRow.of(row.show(), row.everyPage(), items));
        return shipped.withRows(rows);
    }

    private static boolean isTool(@NonNull DockItem item, @NonNull ControlBarTool tool) {
        if (item.isBlock()) return false;
        DockAct tap = item.button().tap();
        return tap.kind() == DockAct.Kind.ACTION && tap.value().equals(ControlBarToolOrder.id(tool));
    }
}
