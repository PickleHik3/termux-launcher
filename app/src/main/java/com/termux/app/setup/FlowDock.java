package com.termux.app.setup;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.DockActionFace;
import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockShippedLayouts;
import com.termux.app.controlbar.dock.DockSwitchPolicy;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.page.UseAs;
import com.termux.app.settings.UseAsSetting;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** The Docks the draft would give: the ones there are now, or the ones that come with its Use as. */
final class FlowDock {

    private FlowDock() {}

    /** The Docks {@code useAs} would have: the ones there are now, or the ones that come with it. */
    @NonNull
    static DockLayout layout(@NonNull Context context, @NonNull UseAs useAs, @NonNull DockLayoutKind kind) {
        DockLayoutStore store = DockLayoutStore.shared(context);
        // A Dock someone arranged stays theirs whatever the layout.
        if (useAs == UseAsSetting.read(context) || store.isStored(kind)) return store.current().of(kind);
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        String place = prefs == null ? StatusPlacement.TOP : StatusPlacement.of(prefs.getTrmxBarStatusPlace());
        DockSwitchPolicy.Switches switches = DockShippedLayouts.device(context).switches();
        DockLayouts shipped = DockShippedLayouts.derive(DockShippedLayouts.adoptedSets(context), useAs, place,
            switches != null && switches.drawerItem, false);
        return shipped.of(kind);
    }

    /** Whether the pinned apps stand anywhere in this draft's Docks. */
    static boolean holdsPins(@NonNull Context context, @NonNull UseAs useAs) {
        return useAs.showsHomePage() || layout(context, useAs, DockLayoutKind.TERMINAL).holds(DockBlock.PINNED_APPS);
    }
}
