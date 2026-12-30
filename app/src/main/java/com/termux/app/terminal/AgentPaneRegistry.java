package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which panes were opened through the local API (by an agent or a script) rather than by the
 * user, keyed by the shell's {@link com.termux.terminal.TerminalSession#mHandle}.
 *
 * <p>This is the boundary the pane API enforces: a caller may list and focus any pane, but it may
 * only type into, read from and close panes it opened itself. The user's own shells stay out of
 * reach of anything holding the token. Records are dropped lazily, whenever the caller prunes
 * against the shells that still exist, so a pane the user closed by hand does not linger here.
 */
public final class AgentPaneRegistry {

    /** What is remembered about an API-opened pane. */
    public static final class Record {
        @NonNull public final String handle;
        /** Free-form label the opener chose (its agent name, a task id); may be empty. */
        @NonNull public final String tag;
        /** The argv the pane was opened with; empty for a plain shell. */
        @NonNull public final List<String> command;
        public final long openedAtEpochMs;

        Record(@NonNull String handle, @NonNull String tag, @NonNull List<String> command,
               long openedAtEpochMs) {
            this.handle = handle;
            this.tag = tag;
            this.command = Collections.unmodifiableList(new ArrayList<>(command));
            this.openedAtEpochMs = openedAtEpochMs;
        }
    }

    private static final AgentPaneRegistry INSTANCE = new AgentPaneRegistry();

    private static final int MAX_NOTED = 200;

    private final Map<String, Record> records = new LinkedHashMap<>();
    /** Who opened which pane, by the pane, in the order they were opened. */
    private final Map<String, String> opened = new LinkedHashMap<>();

    private AgentPaneRegistry() {}

    @NonNull
    public static AgentPaneRegistry getInstance() {
        return INSTANCE;
    }

    /**
     * Remember a pane the API just opened, for {@code caller}: a pane's id, or the name of a program that
     * has none (a chat); null when it did not say.
     */
    @NonNull
    public synchronized Record register(@NonNull String handle, @Nullable String tag,
                                        @Nullable List<String> command, @Nullable String caller) {
        Record record = new Record(handle, tag == null ? "" : tag,
            command == null ? Collections.<String>emptyList() : command, System.currentTimeMillis());
        records.put(handle, record);
        if (caller != null) note(caller, handle);
        return record;
    }

    /**
     * Remember that {@code caller} opened the shell {@code handle} by another way than the API: what it
     * opens next goes to the same Workspace, and while no pane shows that shell, what is opened from it is
     * the caller's. The API may not drive the shell for it.
     */
    public synchronized void note(@NonNull String caller, @NonNull String handle) {
        opened.remove(handle);
        opened.put(handle, caller);
        // Shells that ended are left out by whoever asks; what is kept of them stays small.
        if (opened.size() > MAX_NOTED) opened.remove(opened.keySet().iterator().next());
    }

    /** Who opened the shell {@code handle}, or null when nobody said. */
    @Nullable
    synchronized String openerOf(@NonNull String handle) {
        return opened.get(handle);
    }

    /** The panes {@code caller} opened, the last one last, closed ones among them. */
    @NonNull
    synchronized List<String> openedBy(@NonNull String caller) {
        List<String> handles = new ArrayList<>();
        for (Map.Entry<String, String> each : opened.entrySet()) {
            if (caller.equals(each.getValue())) handles.add(each.getKey());
        }
        return handles;
    }

    @Nullable
    public synchronized Record get(@Nullable String handle) {
        return handle == null ? null : records.get(handle);
    }

    /** True when the API opened this pane, so the API may also drive and close it. */
    public synchronized boolean isOwned(@Nullable String handle) {
        return handle != null && records.containsKey(handle);
    }

    public synchronized void forget(@Nullable String handle) {
        if (handle != null) records.remove(handle);
    }

    /** Drop every record whose shell is no longer among {@code liveHandles}. */
    public synchronized void prune(@NonNull Collection<String> liveHandles) {
        Set<String> live = new HashSet<>(liveHandles);
        records.keySet().retainAll(live);
    }

    public synchronized int size() {
        return records.size();
    }

    /** Test hook: forget everything. */
    public synchronized void clear() {
        records.clear();
        opened.clear();
    }
}
