package com.termux.app.launcher.widget.builtin;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.launcher.widget.LauncherWidgetHostController;

import java.util.HashMap;
import java.util.Map;

/** The Terminal widgets among Home's widget records, each with its settings and state. */
public final class TerminalWidgetRecords {

    private TerminalWidgetRecords() {}

    /** Those of Terminal widget {@code widgetId}, or null when Home has no such widget. */
    @Nullable
    public static Bundle config(@Nullable LauncherWidgetHostController widgets, int widgetId) {
        LauncherWidgetRecord record = widgets == null ? null : widgets.repository().get(widgetId);
        return isTerminal(record) ? record.sizeOptions() : null;
    }

    /** Every one on Home, by id; empty before there is a Home. */
    @NonNull
    public static Map<Integer, Bundle> all(@Nullable LauncherWidgetHostController widgets) {
        Map<Integer, Bundle> out = new HashMap<>();
        if (widgets == null) return out;
        for (LauncherWidgetRecord record : widgets.repository().records()) {
            if (isTerminal(record)) out.put(record.appWidgetId, record.sizeOptions());
        }
        return out;
    }

    private static boolean isTerminal(@Nullable LauncherWidgetRecord record) {
        return record != null && BuiltinWidgetKind.TERMINAL.id.equals(record.builtinKind);
    }
}
