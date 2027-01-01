package com.termux.app.terminal;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.TermuxService;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The home screen widget, for any launcher: the terminals that are open, each a tap away as a
 * separate terminal, and a new one.
 */
public final class OpenTerminalsWidget extends AppWidgetProvider {

    /** Several shells change at once, and a program may write its title many times a second. */
    private static final long SETTLE_MS = 700L;
    /** Below this only the button fits. */
    private static final int LIST_FROM_DP = 110;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Reads folders and programs from /proc. */
    private static final ExecutorService READER = Executors.newSingleThreadExecutor(work -> {
        Thread thread = new Thread(work, "OpenTerminalsWidget");
        thread.setDaemon(true);
        return thread;
    });
    private static final int REFRESH = 1;

    /** Held weakly: the widget outlives it. */
    @NonNull private static WeakReference<TermuxService> sService = new WeakReference<>(null);

    /** Whether one is placed: asked of Android once, then told by it. Null until then. */
    @Nullable private static Boolean sPlaced;

    /** Null until this process has made the list: the widget may still show an earlier one's. */
    @Nullable private static volatile List<Row> sRows;
    /** Shells of a Terminal widget or of nobody's list, by handle, as the launcher last had them. */
    @NonNull private static final Set<String> sUnlisted = new HashSet<>();

    /** One open terminal. */
    static final class Row {
        @NonNull final String handle;
        @NonNull final String name;
        @NonNull final String folder;

        Row(@NonNull String handle, @NonNull String name, @NonNull String folder) {
            this.handle = handle;
            this.name = name;
            this.folder = folder;
        }

        @Override public boolean equals(@Nullable Object other) {
            return other instanceof Row && handle.equals(((Row) other).handle)
                && name.equals(((Row) other).name) && folder.equals(((Row) other).folder);
        }

        @Override public int hashCode() {
            return Objects.hash(handle, name, folder);
        }
    }

    /** A terminal opened, closed or is called something else; cheap where no widget is placed. */
    public static void changed(@NonNull TermuxService service) {
        MAIN.post(() -> {
            if (sService.get() != service) sService = new WeakReference<>(service);
            if (Boolean.FALSE.equals(sPlaced) || MAIN.hasMessages(REFRESH)) return;
            Message refresh = Message.obtain(MAIN, () -> refresh(service));
            refresh.what = REFRESH;
            MAIN.sendMessageDelayed(refresh, SETTLE_MS);
        });
    }

    private static void refresh(@NonNull Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] widgets = manager == null ? new int[0]
            : manager.getAppWidgetIds(new ComponentName(context, OpenTerminalsWidget.class));
        sPlaced = widgets.length > 0;
        if (widgets.length > 0) list(rows -> {
            if (rows.equals(sRows)) return;
            sRows = rows;
            manager.notifyAppWidgetViewDataChanged(widgets, R.id.open_terminals_list);
        });
    }

    /**
     * The terminals a user would look for: those with a pane in the launcher and the separate ones.
     * With no launcher open the shells that had no pane while one was are left out. {@code done} hears
     * of them on another thread, where the folders and programs are read.
     */
    private static void list(@NonNull Consumer<List<Row>> done) {
        TermuxService service = sService.get();
        TermuxTerminalSessionActivityClient launcher = service == null ? null : service.launcher();
        if (launcher != null) sUnlisted.clear();
        Map<TerminalSession, String> names = new LinkedHashMap<>();
        // No service, no shell: they end with it.
        for (TermuxSession session : service == null ? new ArrayList<TermuxSession>() : new ArrayList<>(service.getTermuxSessions())) {
            TerminalSession shell = session.getTerminalSession();
            if (!shell.isRunning()) continue;
            String name = null;
            if (SeparateTerminals.shared().holds(shell.mHandle)) name = SeparateTerminalScreen.nameOf(shell);
            else if (launcher != null) {
                name = launcher.paneNameOf(shell);
                if (name == null) sUnlisted.add(shell.mHandle);
            } else if (!sUnlisted.contains(shell.mHandle) && !service.isAssistantShell(shell)
                && !TerminalPaneController.isScratchpadShellName(shell.mSessionName)) {
                name = SeparateTerminalScreen.nameOf(shell);
            }
            if (name != null) names.put(shell, name);
        }
        READER.execute(() -> {
            List<Row> rows = new ArrayList<>();
            for (Map.Entry<TerminalSession, String> entry : names.entrySet()) {
                TerminalSession shell = entry.getKey();
                String name = entry.getValue();
                int program = shell.getForegroundProcessGroup();
                if (name.isEmpty() && program > 0) name = TerminalSession.programNameOf(program);
                String folder = SeparateTerminalScreen.folderOf(shell);
                rows.add(new Row(shell.mHandle, name == null || name.isEmpty() ? folder : name, folder));
            }
            done.accept(rows);
        });
    }

    // --- The widget ---

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] widgets) {
        sPlaced = true;
        for (int widget : widgets) show(context, manager, widget, manager.getAppWidgetOptions(widget));
        list(rows -> {
            sRows = rows;
            manager.notifyAppWidgetViewDataChanged(widgets, R.id.open_terminals_list);
        });
    }

    /** The last one was taken off. */
    @Override
    public void onDisabled(Context context) {
        sPlaced = false;
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int widget, Bundle options) {
        show(context, manager, widget, options);
    }

    private static void show(@NonNull Context context, @NonNull AppWidgetManager manager, int widget, @Nullable Bundle options) {
        // The height it has with the phone upright; 0 from a launcher that does not say.
        int height = options == null ? 0 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        boolean small = height > 0 && height < LIST_FROM_DP;
        RemoteViews views = new RemoteViews(context.getPackageName(),
            small ? R.layout.widget_open_terminals_small : R.layout.widget_open_terminals);
        views.setOnClickPendingIntent(R.id.open_terminals_new, PendingIntent.getActivity(context, 0,
            SeparateTerminalActivity.intent(context, null), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        if (!small) {
            views.setRemoteAdapter(R.id.open_terminals_list, new Intent(context, Rows.class)
                .setData(Uri.parse("widget:" + widget)));
            views.setEmptyView(R.id.open_terminals_list, R.id.open_terminals_empty);
            // Each row fills in which terminal it opens, so this one has to stay open to that.
            views.setPendingIntentTemplate(R.id.open_terminals_list, PendingIntent.getActivity(context, 1,
                SeparateTerminalActivity.intent(context, null), PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0)));
        }
        manager.updateAppWidget(widget, views);
    }

    /** The rows, for the launcher the widget is in. */
    public static final class Rows extends RemoteViewsService {
        @Override
        public RemoteViewsFactory onGetViewFactory(Intent intent) {
            String app = getPackageName();
            return new RemoteViewsFactory() {
                @NonNull private List<Row> mRows = Collections.emptyList();

                @Override public void onCreate() { }

                @Override public void onDataSetChanged() {
                    List<Row> rows = sRows;
                    mRows = rows == null ? Collections.emptyList() : rows;
                }

                @Override public void onDestroy() { }

                @Override public int getCount() {
                    return mRows.size();
                }

                @Nullable @Override public RemoteViews getViewAt(int position) {
                    List<Row> rows = mRows;
                    if (position < 0 || position >= rows.size()) return null;
                    Row row = rows.get(position);
                    RemoteViews views = new RemoteViews(app, R.layout.widget_open_terminals_row);
                    views.setTextViewText(R.id.open_terminals_name, row.name);
                    views.setTextViewText(R.id.open_terminals_folder, row.folder);
                    views.setViewVisibility(R.id.open_terminals_folder, row.folder.equals(row.name) ? View.GONE : View.VISIBLE);
                    views.setOnClickFillInIntent(R.id.open_terminals_row,
                        new Intent().putExtra(SeparateTerminalActivity.EXTRA_SHELL, row.handle));
                    return views;
                }

                @Nullable @Override public RemoteViews getLoadingView() {
                    return null;
                }

                @Override public int getViewTypeCount() {
                    return 1;
                }

                @Override public long getItemId(int position) {
                    List<Row> rows = mRows;
                    return position < rows.size() ? rows.get(position).handle.hashCode() : position;
                }

                @Override public boolean hasStableIds() {
                    return true;
                }
            };
        }
    }
}
