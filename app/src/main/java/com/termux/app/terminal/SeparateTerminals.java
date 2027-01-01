package com.termux.app.terminal;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.TermuxService;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The shells that stand in a {@link SeparateTerminalActivity} rather than in a Workspace. Android
 * may destroy such an activity while its card stays in Recents, so this, not the activity, says
 * whose a shell is. In memory only: the shells end with the process too. Main thread only.
 */
public final class SeparateTerminals {

    private static final SeparateTerminals SHARED = new SeparateTerminals();

    /** One shell and the task it stands in. */
    private static final class Held {
        int task;
        /** It came out of a pane; false for one that was opened in a separate terminal. */
        boolean fromPane;
        @Nullable String name;
    }

    private final Map<String, Held> mHeld = new LinkedHashMap<>();

    @NonNull
    public static SeparateTerminals shared() {
        return SHARED;
    }

    public boolean holds(@Nullable String shell) {
        return shell != null && mHeld.containsKey(shell);
    }

    /** What the user called the pane the shell {@code handle} names came out of; null for no name, or no pane. */
    @Nullable
    String paneNameOf(@Nullable String handle) {
        Held held = handle == null ? null : mHeld.get(handle);
        return held == null ? null : held.name;
    }

    /** Opens a separate terminal: for the shell {@code handle} names, or with a new shell for null. */
    public static void open(@NonNull Context context, @Nullable String handle) {
        context.startActivity(SeparateTerminalActivity.intent(context, handle)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** Brings the separate terminal of the shell {@code handle} names to the front; false when it stands in none. */
    public boolean show(@NonNull Context context, @Nullable String handle) {
        Held held = handle == null ? null : mHeld.get(handle);
        if (held == null) return false;
        for (ActivityManager.AppTask task : tasks(context)) {
            if (idOf(task) != held.task) continue;
            task.moveToFront();
            return true;
        }
        return false;
    }

    /** {@code task} shows the shell {@code handle} names, from now or again. */
    void hold(@NonNull String handle, int task) {
        Held held = mHeld.get(handle);
        if (held == null) mHeld.put(handle, held = new Held());
        held.task = task;
    }

    /** It came out of a pane the user called {@code name}, null for no name: it goes back to one. */
    void cameFromPane(@NonNull String handle, @Nullable String name) {
        Held held = mHeld.get(handle);
        if (held == null) return;
        held.fromPane = true;
        held.name = name;
    }

    void forget(@Nullable String handle) {
        if (handle != null) mHeld.remove(handle);
    }

    /**
     * The user closed the separate terminal of {@code handle}. Its shell goes to a pane of the
     * Workspace, so nothing at work is lost; one opened there that only waits at its prompt ends.
     */
    void close(@NonNull TermuxService service, @NonNull String handle) {
        Held held = mHeld.remove(handle);
        TerminalSession shell = service.getTerminalSessionForHandle(handle);
        if (held == null || shell == null || !shell.isRunning()) return;
        if (held.fromPane) {
            toPane(service, shell, held.name);
            return;
        }
        int pid = shell.getPid();
        Handler main = new Handler(Looper.getMainLooper());
        // Reads every process of the app.
        new Thread(() -> {
            boolean waits = Boolean.TRUE.equals(ShellForeground.isIdle(pid)) && !ShellForeground.hasChildren(pid, 0);
            main.post(() -> {
                if (holds(handle) || !shell.isRunning()) return;
                if (waits) service.killTermuxSession(shell);
                else toPane(service, shell, null);
            });
        }, "SeparateTerminalClose").start();
    }

    /** With no launcher open it waits: the launcher takes in every shell that stands nowhere when it starts. */
    private static void toPane(@NonNull TermuxService service, @NonNull TerminalSession shell, @Nullable String name) {
        TermuxTerminalSessionActivityClient launcher = service.launcher();
        if (launcher != null) launcher.takeIn(shell, name);
    }

    /** A card was swiped out of Recents: one whose activity Android had destroyed already closes here. */
    public void closeThoseGone(@NonNull TermuxService service) {
        Set<Integer> there = new HashSet<>();
        for (ActivityManager.AppTask task : tasks(service)) there.add(idOf(task));
        List<String> gone = new ArrayList<>();
        for (Map.Entry<String, Held> entry : mHeld.entrySet())
            if (!there.contains(entry.getValue().task)) gone.add(entry.getKey());
        for (String handle : gone) close(service, handle);
    }

    @NonNull
    private static List<ActivityManager.AppTask> tasks(@NonNull Context context) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        return manager == null ? new ArrayList<>() : manager.getAppTasks();
    }

    private static int idOf(@NonNull ActivityManager.AppTask task) {
        try {
            ActivityManager.RecentTaskInfo info = task.getTaskInfo();
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? info.taskId : info.persistentId;
        } catch (IllegalArgumentException gone) {
            // It went between the list and the look.
            return -1;
        }
    }
}
