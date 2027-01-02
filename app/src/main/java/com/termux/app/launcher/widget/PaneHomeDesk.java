package com.termux.app.launcher.widget;

import android.appwidget.AppWidgetProviderInfo;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetHost;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetKind;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetView;

import java.util.List;

/** {@link HomeDesk} over the Home that {@link WidgetPaneController} shows. */
final class PaneHomeDesk extends HomeDesk {
    @NonNull private final WidgetPaneController home;
    @NonNull private final WidgetPaneView pane;
    @NonNull private final LauncherWidgetHostController widgets;
    @NonNull private final BuiltinWidgetHost builtins;
    @NonNull private final WidgetPaneController.Host host;

    PaneHomeDesk(@NonNull WidgetPaneController home, @NonNull WidgetPaneView pane, @NonNull LauncherWidgetHostController widgets,
                 @NonNull BuiltinWidgetHost builtins, @NonNull WidgetPaneController.Host host) {
        this.home = home;
        this.pane = pane;
        this.widgets = widgets;
        this.builtins = builtins;
        this.host = host;
        opened(this);
    }

    @NonNull @Override
    public HomeArrangement now() {
        return HomeArrangement.of(widgets.repository());
    }

    @Nullable @Override
    public String refuses(@NonNull HomeArrangement next) {
        String taken = home.takenBy();
        if (taken != null) return taken;
        for (LauncherWidgetRecord now : widgets.repository().records()) {
            LauncherWidgetRecord then = next.items().get(now.appWidgetId);
            if (!now.isBuiltin() || then != null && HomeArrangement.isSame(now, then) || !host.widgetRuns(now.appWidgetId)) continue;
            return "The terminal on Home (" + now.appWidgetId + ") is running something, which would end. Only the user can remove it.";
        }
        return null;
    }

    @Override
    public boolean put(@NonNull HomeArrangement next) {
        if (refuses(next) != null) return false;
        // A state that goes back may have changed the grid just before, and what is put on it is to fit.
        host.syncWidgetGrid();
        if (!widgets.arrange(next)) return false;
        home.arranged();
        return true;
    }

    @Override
    public int freeKey() {
        return widgets.repository().allocateBuiltinId();
    }

    @NonNull @Override
    public List<WidgetProviderItem> ownWidgets() {
        return builtins.group(pane.grid().metrics()).providers;
    }

    @NonNull @Override
    public List<BuiltinWidgetView.ConfigField> settingsOf(@NonNull LauncherWidgetRecord item) {
        return builtins.configFields(item);
    }

    @Nullable @Override
    public Bundle holdsAtFirst(@NonNull String kind) {
        return builtins.initialConfig(kind);
    }

    @Nullable @Override
    public String refusesSize(@NonNull LauncherWidgetRecord item, int columns, int rows) {
        int wide = item.cell.columnSpan(), high = item.cell.rowSpan();
        if (columns == wide && rows == high) return null;
        WidgetGridMetrics metrics = pane.grid().metrics();
        if (item.isBuiltin()) {
            BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(item.builtinKind);
            if (kind == null) return "can't be resized";
            WidgetGridMetrics.Span least = WidgetEditPolicy.builtinMinimum(metrics, kind.minSpan, pane.getResources().getDisplayMetrics().density,
                metrics.definition().columns, metrics.definition().rows);
            int leastWide = Math.min(least.columns, wide), leastHigh = Math.min(least.rows, high);
            return columns < leastWide || rows < leastHigh ? "is at least " + leastWide + " × " + leastHigh + " here" : null;
        }
        AppWidgetProviderInfo info = item.hasPlatformId() ? widgets.providerInfo(item.appWidgetId) : null;
        if (info == null) return "can't be resized";
        if (columns != wide && (info.resizeMode & AppWidgetProviderInfo.RESIZE_HORIZONTAL) == 0) return "can't be made wider or narrower";
        if (rows != high && (info.resizeMode & AppWidgetProviderInfo.RESIZE_VERTICAL) == 0) return "can't be made higher or lower";
        WidgetGridMetrics.Span least = metrics.spanForPixels(Math.max(1, info.minResizeWidth), Math.max(1, info.minResizeHeight));
        // 0 is more than the grid has: then it is as small as it can be.
        int leastWide = least.columns > 0 ? Math.min(least.columns, wide) : wide, leastHigh = least.rows > 0 ? Math.min(least.rows, high) : high;
        if (columns < leastWide || rows < leastHigh) return "is at least " + leastWide + " × " + leastHigh + " here";
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        WidgetGridMetrics.Span most = metrics.largestSpanWithin(Math.max(0, info.maxResizeWidth), Math.max(0, info.maxResizeHeight));
        return most.columns > 0 && columns > Math.max(most.columns, wide) || most.rows > 0 && rows > Math.max(most.rows, high)
            ? "is at most " + most.columns + " × " + most.rows + " here" : null;
    }

    @NonNull @Override
    public String nameOf(@NonNull LauncherWidgetRecord item) {
        AppWidgetProviderInfo info = item.hasPlatformId() ? widgets.providerInfo(item.appWidgetId) : null;
        CharSequence label = info == null ? null : info.loadLabel(pane.getContext().getPackageManager());
        return label == null ? item.provider.getPackageName() : label.toString();
    }
}
