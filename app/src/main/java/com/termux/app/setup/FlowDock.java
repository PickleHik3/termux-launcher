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
import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockCatalogue;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.DockShippedLayouts;
import com.termux.app.controlbar.dock.DockSwitchPolicy;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.settings.UseAsSetting;
import com.termux.app.wall.UseAs;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dock the draft would give, drawn from the same layout the real one is: which rows, which
 * items and where, with the draft's pins in the pinned apps' place.
 */
final class FlowDock {

    private static final int ROW_DP = 52;
    private static final int LETTERS_DP = 26;
    private static final int STATUS_DP = 36;
    /** The most pins drawn: a sixth of a phone's width each is the least that reads as an app. */
    static final int MOST_PINS = 6;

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
        DockLayouts shipped = DockShippedLayouts.derive(useAs, place,
            switches != null && switches.drawerItem, false);
        return shipped.of(kind);
    }

    /** Whether the pinned apps stand anywhere in this draft's Docks. */
    static boolean holdsPins(@NonNull Context context, @NonNull UseAs useAs) {
        return useAs.showsHomePage() || layout(context, useAs, DockLayoutKind.TERMINAL).holds(DockBlock.PINNED_APPS);
    }

    /** Fills {@code dock} with the rows shown while nothing is typed, the top bar's left out. */
    static void fill(@NonNull LinearLayout dock, @NonNull DockLayout layout, @Nullable List<PinnedItem> pins) {
        dock.removeAllViews();
        for (DockRow row : layout.rows())
            if (!row.isTop() && !row.isSide() && row.shows(false)) add(dock, row, pins);
    }

    /** The top bar's row, where the layout stands the status there; null when it has none. */
    @Nullable
    static View top(@NonNull Context context, @NonNull DockLayout layout) {
        for (DockRow row : layout.rows()) {
            if (!row.isTop()) continue;
            LinearLayout bar = new LinearLayout(context);
            bar.setOrientation(LinearLayout.VERTICAL);
            add(bar, row, null);
            return bar;
        }
        return null;
    }

    private static void add(@NonNull LinearLayout dock, @NonNull DockRow row, @Nullable List<PinnedItem> pins) {
        Context context = dock.getContext();
        LinearLayout line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setBaselineAligned(false);
        line.setWeightSum(DockLayout.UNITS);
        int at = 0;
        for (DockItem item : row.itemsOf(0)) {
            if (item.first() < at) continue;
            if (item.first() > at) line.addView(new View(context), across(item.first() - at));
            line.addView(item(line, item, pins), across(item.width()));
            at = item.end();
        }
        int height = row.holdsOnlyAz() ? LETTERS_DP : row.isTop() ? STATUS_DP : ROW_DP;
        dock.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            SetupUi.dp(context, height)));
    }

    @NonNull
    private static View item(@NonNull LinearLayout line, @NonNull DockItem item, @Nullable List<PinnedItem> pins) {
        Context context = line.getContext();
        if (!item.isBlock()) {
            DockAct tap = item.button().tap();
            DockCatalogue.Button known = tap.kind() == DockAct.Kind.ACTION
                ? DockCatalogue.ofAction(tap.value()) : null;
            return glyph(context, line, known == null ? 0 : known.glyph);
        }
        switch (item.block()) {
            case PINNED_APPS: return pins(context, line, pins);
            case AZ: {
                TextView letters = SetupUi.text(context, 11f, false, SetupUi.onSurfaceVariant(line));
                // A picture of the row, not text to read: it keeps its size at any font scale.
                letters.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11f);
                letters.setText(R.string.flow_dock_letters);
                letters.setSingleLine(true);
                letters.setGravity(Gravity.CENTER);
                return quiet(letters);
            }
            case PLACE: {
                TextView number = SetupUi.text(context, 15f, true, SetupUi.onSurface(line));
                number.setText("1");
                number.setGravity(Gravity.CENTER);
                return quiet(number);
            }
            default: return glyph(context, line, item.block().glyphRes());
        }
    }

    /** The pins in order; the row stays empty with none, as the Dock's does. */
    @NonNull
    private static View pins(@NonNull Context context, @NonNull View ink, @Nullable List<PinnedItem> pins) {
        LinearLayout icons = new LinearLayout(context);
        icons.setGravity(Gravity.CENTER);
        if (pins == null || pins.isEmpty()) return icons;
        List<PinnedItem> first = new ArrayList<>(pins.subList(0, Math.min(MOST_PINS, pins.size())));
        List<ImageView> views = new ArrayList<>();
        for (int i = 0; i < first.size(); i++) {
            ImageView icon = new ImageView(context);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = SetupUi.dp(context, 5);
            icon.setPadding(pad, pad, pad, pad);
            icons.addView(icon, new LinearLayout.LayoutParams(0, SetupUi.dp(context, 48), 1f));
            views.add(icon);
        }
        FlowPins.show(context, first, shown -> {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < views.size() && i < shown.size(); i++) {
                FlowPins.Shown pin = shown.get(i);
                ImageView view = views.get(i);
                pin.into(view, SetupUi.onSurface(ink));
                if (names.length() > 0) names.append(", ");
                names.append(pin.label);
            }
            icons.setContentDescription(names);
        });
        icons.setFocusable(false);
        icons.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        return icons;
    }

    @NonNull
    private static View glyph(@NonNull Context context, @NonNull View ink, @DrawableRes int drawable) {
        ImageView glyph = new ImageView(context);
        if (drawable != 0) glyph.setImageResource(drawable);
        glyph.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = SetupUi.dp(context, 6);
        glyph.setPadding(0, pad, 0, pad);
        glyph.setColorFilter(SetupUi.onSurface(ink));
        return quiet(glyph);
    }

    @NonNull
    private static View quiet(@NonNull View view) {
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    @NonNull
    private static LinearLayout.LayoutParams across(int units) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, units);
    }
}
