package com.termux.app.launcher.widget;

import android.content.Context;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.wallpaper.BehindLayer;
import com.termux.app.chrome.wallpaper.BehindWidget;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetFactory;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetHost;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetKind;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetView;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Makes the views {@link BehindLayer} stands behind the subject (ADR 0064): one of the launcher's
 * own widgets with Home's data and style, drawn Bare (§3), sized to the cells its box would take on
 * Home; or an app's widget from {@link BehindAppWidgets}. Main thread.
 */
public final class BehindWidgetViews implements BehindLayer.Widgets {

    @NonNull private final Context mContext;
    @NonNull private final Supplier<WidgetPaneController> mPane;
    @NonNull private final BehindAppWidgets mApps;
    /** The launcher widget on the stage, and its kind, made once per widget that stands. */
    @Nullable private BuiltinWidgetView mBuiltin;

    public BehindWidgetViews(@NonNull Context context, @NonNull Supplier<WidgetPaneController> pane,
                             @NonNull BehindAppWidgets apps) {
        mContext = context;
        mPane = pane;
        mApps = apps;
    }

    @MainThread
    @Nullable
    @Override
    public View viewFor(@NonNull BehindWidget widget, int widthPx, int heightPx) {
        if (!widget.isBuiltin()) return mApps.view(widget.appWidgetId, widthPx, heightPx);
        BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(widget.builtinKind);
        WidgetPaneController pane = mPane.get();
        if (kind == null || pane == null) return null;
        BuiltinWidgetHost builtins = pane.builtins();
        BuiltinWidgetView view = mBuiltin;
        if (view == null || view.kind() != kind) {
            view = BuiltinWidgetFactory.create(mContext, kind, builtins.services(), builtins.style());
            mBuiltin = view;
        }
        WidgetGridMetrics.Span span = pane.gridMetrics().spanForPixels(widthPx, heightPx);
        view.setCells(Math.max(1, span.columns), Math.max(1, span.rows));
        view.setBehindSubject(true);
        view.bind(bareSettings(widget.settings));
        return view;
    }

    @MainThread
    @Override
    public void released(@NonNull BehindWidget widget) {
        if (widget.isBuiltin()) {
            mBuiltin = null;
        } else {
            mApps.dropView(widget.appWidgetId);
        }
    }

    /** {@code settings} as a launcher widget's bundle, its Glass choice Bare whatever it was. */
    @NonNull
    static Bundle bareSettings(@NonNull Map<String, String> settings) {
        Bundle bundle = new Bundle();
        for (Map.Entry<String, String> entry : settings.entrySet()) bundle.putString(entry.getKey(), entry.getValue());
        bundle.putString(BuiltinWidgetGlass.CONFIG_KEY, BuiltinWidgetGlass.BARE);
        return bundle;
    }
}
