package com.termux.app.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.knowledge.ProjectTrust;
import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.assistant.usage.UsageLedger;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Assistant's chats, in an app-private SQLite file that nothing outside the app process can
 * read (model requests never see it). Same shape as the notification store: a raw database opened
 * lazily, no open helper. It is opened with a write-ahead log, so saving an answer as it comes costs the
 * phone little; what a power cut can lose is the last moment of it.
 *
 * <p>A message left {@code streaming} by a process that died is {@code stopped} the next time the
 * file is opened, keeping whatever text had been saved. A {@code waiting} answer (a question held
 * for the model) stays waiting.
 */
public final class AssistantChatStore implements Conversation.Store, ProjectTrust.Store {
    private static final String LOG_TAG = "AssistantChatStore";
    static final String DB_NAME = "assistant_chats.db";
    static final int DB_VERSION = 10;
    /** A row longer than this cannot be read: Android's cursor window holds 2 MB, and throws past it. */
    private static final int ROW_BYTES = 1_800_000;
    /** The most of what a chat's extensions kept that is read at once, the newest of it. */
    private static final int EXTENSION_CHARS = 4 * 1024 * 1024;
    /** How long an install that starts today keeps what the tools printed in a chat nobody uses. */
    static final int KEEP_DAYS = 30;
    /** Longest chat title, ellipsis included. */
    public static final int TITLE_MAX_CHARS = 60;

    private static final String COLUMNS = "id, chat_id, role, text, state, error_code, created_ms, duration_ms, ttft_ms, "
        + "output_tokens, thinking, thinking_ms, card, guide, job, images";

    private static AssistantChatStore sInstance;

    private final File dbFile;
    private SQLiteDatabase db;

    public AssistantChatStore(@NonNull File dbFile) {
        this.dbFile = dbFile;
    }

    public static synchronized AssistantChatStore getInstance(@NonNull Context context) {
        if (sInstance == null) {
            sInstance = new AssistantChatStore(context.getApplicationContext().getDatabasePath(DB_NAME));
        }
        return sInstance;
    }

    public synchronized void close() {
        if (db != null) {
            try {
                db.close();
            } catch (RuntimeException ignored) {
            }
            db = null;
        }
    }

    private final UsageLedger usage = new UsageLedger(this, this::getDb);

    @Nullable
    private synchronized SQLiteDatabase getDb() {
        if (db != null && db.isOpen()) return db;
        try {
            File parent = dbFile.getParentFile();
            if (parent != null && !parent.isDirectory()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            SQLiteDatabase opened = SQLiteDatabase.openDatabase(dbFile.getPath(), null,
                SQLiteDatabase.CREATE_IF_NECESSARY | SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING);
            // Not a PRAGMA: with the log there are several connections, and one would reach only its own.
            opened.setForeignKeyConstraintsEnabled(true);
            boolean first = opened.getVersion() < 1;
            // Nothing reads mood_tag any more; the builds before this one do, on a store they may open again.
            if (first) {
                opened.execSQL("CREATE TABLE IF NOT EXISTS chats ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL DEFAULT '', "
                    + "created_ms INTEGER NOT NULL, updated_ms INTEGER NOT NULL, folder TEXT, sandbox INTEGER)");
                opened.execSQL("CREATE TABLE IF NOT EXISTS messages ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "chat_id INTEGER NOT NULL REFERENCES chats(id) ON DELETE CASCADE, "
                    + "role TEXT NOT NULL, text TEXT NOT NULL DEFAULT '', state TEXT NOT NULL, "
                    + "error_code TEXT, created_ms INTEGER NOT NULL, "
                    + "duration_ms INTEGER, ttft_ms INTEGER, output_tokens INTEGER, thinking TEXT, thinking_ms INTEGER, card TEXT, mood_tag TEXT, guide TEXT, job TEXT, images TEXT)");
                opened.execSQL("CREATE INDEX IF NOT EXISTS messages_chat ON messages(chat_id, id)");
                opened.execSQL("CREATE INDEX IF NOT EXISTS chats_updated ON chats(updated_ms)");
                opened.setVersion(DB_VERSION);
            } else {
                if (opened.getVersion() < 2) {
                    addColumn(opened, "messages", "duration_ms", "INTEGER");
                    addColumn(opened, "messages", "ttft_ms", "INTEGER");
                    addColumn(opened, "messages", "output_tokens", "INTEGER");
                }
                if (opened.getVersion() < 3) {
                    addColumn(opened, "messages", "thinking", "TEXT");
                    addColumn(opened, "messages", "thinking_ms", "INTEGER");
                }
                if (opened.getVersion() < 4) {
                    addColumn(opened, "messages", "card", "TEXT");
                }
                if (opened.getVersion() < 5) {
                    addColumn(opened, "messages", "mood_tag", "TEXT");
                }
                if (opened.getVersion() < 6) {
                    addColumn(opened, "messages", "guide", "TEXT");
                }
                if (opened.getVersion() < 7) {
                    addColumn(opened, "messages", "job", "TEXT");
                }
                if (opened.getVersion() < 8) {
                    addColumn(opened, "messages", "images", "TEXT");
                }
                if (opened.getVersion() < 9) {
                    addColumn(opened, "chats", "folder", "TEXT");
                }
                if (opened.getVersion() < 10) {
                    addColumn(opened, "chats", "sandbox", "INTEGER");
                }
                opened.setVersion(DB_VERSION);
            }
            // Its own table, made whenever it is missing: an older build's visit leaves it alone.
            opened.execSQL("CREATE TABLE IF NOT EXISTS agent_steps ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, chat_id INTEGER NOT NULL, message_id INTEGER NOT NULL, json TEXT NOT NULL)");
            opened.execSQL("CREATE INDEX IF NOT EXISTS agent_steps_chat ON agent_steps(chat_id, id)");
            // What each chat was given of the memory, and the folders the user trusts. Tables of their own, as above.
            opened.execSQL("CREATE TABLE IF NOT EXISTS chat_memory (chat_id INTEGER PRIMARY KEY, memory TEXT NOT NULL)");
            opened.execSQL("CREATE TABLE IF NOT EXISTS project_trust (folder TEXT PRIMARY KEY, trusted INTEGER NOT NULL)");
            // What the chat's extensions keep (ADR 0081), beside the steps and made like them.
            opened.execSQL("CREATE TABLE IF NOT EXISTS extension_entries ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, chat_id INTEGER NOT NULL, message_id INTEGER NOT NULL, json TEXT NOT NULL)");
            opened.execSQL("CREATE INDEX IF NOT EXISTS extension_entries_chat ON extension_entries(chat_id, id)");
            // An older build's delete knew nothing of these tables, and a chat deleted keeps nothing.
            for (String table : new String[] {"agent_steps", "chat_memory", "extension_entries"}) {
                opened.execSQL("DELETE FROM " + table + " WHERE chat_id NOT IN (SELECT id FROM chats)");
            }
            UsageLedger.create(opened);
            opened.execSQL("CREATE TABLE IF NOT EXISTS steers ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, chat_id INTEGER NOT NULL, text TEXT NOT NULL, images TEXT, created_ms INTEGER NOT NULL)");
            // Whether an extension's input hook has seen it (ADR 0081).
            addColumn(opened, "steers", "passed", "INTEGER");
            // The stored questions that hook has yet to see: held ones, and one it is looking at.
            opened.execSQL("CREATE TABLE IF NOT EXISTS input_due (message_id INTEGER PRIMARY KEY, chat_id INTEGER NOT NULL)");
            opened.execSQL("DELETE FROM input_due WHERE chat_id NOT IN (SELECT id FROM chats)");
            // The harness's own switches, one a row; a switch nobody turned has none.
            opened.execSQL("CREATE TABLE IF NOT EXISTS harness_switches (name TEXT PRIMARY KEY, turned_on INTEGER NOT NULL)");
            // A phone that had chats before this was there keeps everything until its user says otherwise.
            if (first) opened.execSQL("INSERT OR IGNORE INTO harness_switches (name, turned_on) VALUES ('keep_days', " + KEEP_DAYS + ")");
            // How a chat's last answer ended, until its user looks at the chat (ADR 0085).
            opened.execSQL("CREATE TABLE IF NOT EXISTS ends (chat_id INTEGER PRIMARY KEY REFERENCES chats(id) ON DELETE CASCADE, "
                + "state TEXT NOT NULL, ended_ms INTEGER NOT NULL, later_ms INTEGER NOT NULL DEFAULT 0)");
            // The coding agents that work in a chat of their own, and whether who started one has yet to hear how it ended (ADR 0091).
            opened.execSQL("CREATE TABLE IF NOT EXISTS agent_runs (chat_id INTEGER PRIMARY KEY REFERENCES chats(id) ON DELETE CASCADE, "
                + "kind TEXT NOT NULL, name TEXT NOT NULL, model TEXT, session TEXT, parent INTEGER NOT NULL DEFAULT 0, news INTEGER NOT NULL DEFAULT 0)");
            opened.execSQL("CREATE INDEX IF NOT EXISTS agent_runs_parent ON agent_runs(parent)");
            // How hard it is to think (ADR 0098).
            addColumn(opened, "agent_runs", "effort", "TEXT");
            // Which chats have their own folder in ~/chats; those from before it was there have it where it was.
            try (Cursor c = opened.rawQuery("SELECT 1 FROM sqlite_master WHERE name = 'chat_folders'", null)) {
                boolean there = c.moveToFirst();
                opened.execSQL("CREATE TABLE IF NOT EXISTS chat_folders (chat_id INTEGER PRIMARY KEY, in_home INTEGER NOT NULL)");
                if (!there) opened.execSQL("INSERT INTO chat_folders (chat_id, in_home) SELECT id, 0 FROM chats");
            }
            try (Cursor c = opened.rawQuery("SELECT chat_id, in_home FROM chat_folders", null)) {
                while (c.moveToNext()) folders.put(c.getLong(0), c.getInt(1) != 0);
            }
            // The number that is kept for the user's next new chat: one row at most.
            opened.execSQL("CREATE TABLE IF NOT EXISTS next_chat (id INTEGER PRIMARY KEY)");
            // What an agent was to do next does not begin by itself in another run of the launcher.
            String cut = "(state = '" + AssistantMessage.STATE_STREAMING + "' OR state = '" + AssistantMessage.STATE_WAITING
                + "' AND chat_id IN (SELECT chat_id FROM agent_runs))";
            opened.execSQL("UPDATE agent_runs SET news = 1 WHERE chat_id IN (SELECT chat_id FROM messages WHERE " + cut + ")");
            // The launcher's process went while these were written.
            opened.execSQL("INSERT OR REPLACE INTO ends (chat_id, state, ended_ms) SELECT m.chat_id, '" + AssistantMessage.STATE_STOPPED
                + "', c.updated_ms FROM messages m JOIN chats c ON c.id = m.chat_id WHERE " + cut);
            ContentValues stopped = new ContentValues();
            stopped.put("state", AssistantMessage.STATE_STOPPED);
            opened.update("messages", stopped, cut, null);
            holdUndelivered(opened);
            db = opened;
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "Could not open the chat database: " + e.getMessage());
            db = null;
        }
        return db;
    }

    /** What the Assistant's online requests took. It is kept beside the chats and outlives them. */
    @NonNull
    public UsageLedger usage() {
        return usage;
    }

    /** Where the chats' own folders are, in home; and where those of older chats are. */
    static final String CHATS = "chats", CHATS_BEFORE = ".assistant/chats";

    /** By chat: whether its own folder is in {@link #CHATS}. */
    private final Map<Long, Boolean> folders = new java.util.concurrent.ConcurrentHashMap<>();
    private File home = new File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH);

    @androidx.annotation.VisibleForTesting
    void setHome(@NonNull File home) {
        this.home = home;
    }

    /**
     * The chat's own folder in {@code home}; made by the first tool that needs it. Decided once for each number: one that
     * is a file or folder of the user's in {@code ~/chats} by then is left to them, and the chat has the older place.
     */
    @NonNull
    File folder(@NonNull File home, long chatId) {
        Boolean decided = folders.get(chatId);
        return new File(home, (decided != null ? decided : decideFolder(chatId)) ? CHATS + "/" + chatId : CHATS_BEFORE + "/" + chatId);
    }

    private synchronized boolean decideFolder(long chatId) {
        SQLiteDatabase database = getDb();
        Boolean decided = folders.get(chatId);
        if (decided != null) return decided;
        java.nio.file.Path all = new File(home, CHATS).toPath(), its = all.resolve(String.valueOf(chatId));
        java.nio.file.LinkOption asIs = java.nio.file.LinkOption.NOFOLLOW_LINKS;
        boolean free = !java.nio.file.Files.exists(its, asIs) && !new File(home, CHATS_BEFORE + "/" + chatId).exists()
            && (!java.nio.file.Files.exists(all, asIs) || java.nio.file.Files.isDirectory(all, asIs));
        ContentValues values = new ContentValues();
        values.put("chat_id", chatId);
        values.put("in_home", free);
        try {
            // Not kept, it would be taken for the user's when the chat is deleted: then it is not there either.
            free &= database != null && chatId > 0L && database.insertWithOnConflict("chat_folders", null, values, SQLiteDatabase.CONFLICT_REPLACE) >= 0L;
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "No folder kept: " + e.getMessage());
            free = false;
        }
        folders.put(chatId, free);
        return free;
    }

    /** The chats there ever were with a folder in {@link #CHATS}: every other one there is the user's. */
    @NonNull
    java.util.Set<Long> inHome() {
        getDb();
        java.util.Set<Long> out = new java.util.TreeSet<>();
        folders.forEach((chat, in) -> {
            if (in) out.add(chat);
        });
        return out;
    }

    /** Makes the user's new, empty chat, under the number of {@link #nextChatId}; its title comes from the first user message. Returns its id, or -1. */
    public synchronized long createChat(long nowMs) {
        SQLiteDatabase database = getDb();
        long id = database == null ? -1L : database.insert("chats", null, emptyChat(nowMs, takeNext(database)));
        if (id > 0L) folder(home, id);
        return id;
    }

    /** {@code id} 0 for the next free one. */
    private static ContentValues emptyChat(long nowMs, long id) {
        ContentValues values = new ContentValues();
        if (id > 0L) values.put("id", id);
        values.put("title", "");
        values.put("created_ms", nowMs);
        values.put("updated_ms", nowMs);
        return values;
    }

    /**
     * The number the user's next new chat will have, so that its folder is known before its first question. It is that
     * chat's alone: one made another way in the meantime has a later number. -1 when it cannot be kept.
     */
    @Override
    public synchronized long nextChatId() {
        SQLiteDatabase database = getDb();
        if (database == null) return -1L;
        long kept = next(database);
        if (kept > 0L) {
            folder(home, kept);
            return kept;
        }
        long[] made = {-1L};
        try {
            atOnce(db -> {
                // The table counts on from a row that is gone again, so the number is given to no other.
                long id = db.insertOrThrow("chats", null, emptyChat(0L, 0L));
                db.delete("chats", "id = ?", new String[]{String.valueOf(id)});
                ContentValues values = new ContentValues();
                values.put("id", id);
                db.insertOrThrow("next_chat", null, values);
                made[0] = id;
            });
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "No number kept: " + e.getMessage());
            return -1L;
        }
        // Here, and not first where the page is drawn.
        folder(home, made[0]);
        return made[0];
    }

    /** Whether there was ever a chat here, deleted ones too. */
    synchronized boolean wasUsed() {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        try (Cursor c = database.rawQuery("SELECT seq FROM sqlite_sequence WHERE name = 'chats'", null)) {
            long last = c.moveToFirst() ? c.getLong(0) : 0L;
            // The first number is kept for a chat to come.
            return last > 1L || last == 1L && next(database) != 1L;
        }
    }

    private static long next(@NonNull SQLiteDatabase database) {
        try (Cursor c = database.rawQuery("SELECT MAX(id) FROM next_chat WHERE id NOT IN (SELECT id FROM chats)", null)) {
            return c.moveToFirst() ? c.getLong(0) : 0L;
        }
    }

    /** The kept number for a chat that is being made; 0 when none is kept. */
    private static long takeNext(@NonNull SQLiteDatabase database) {
        long id = next(database);
        database.delete("next_chat", null, null);
        return id;
    }

    @Nullable
    public synchronized AssistantChat chat(long id) {
        SQLiteDatabase database = getDb();
        if (database == null) return null;
        try (Cursor c = database.rawQuery(
            "SELECT id, title, created_ms, updated_ms FROM chats WHERE id = ?",
            new String[]{String.valueOf(id)})) {
            return c.moveToFirst() ? readChat(c) : null;
        }
    }

    /**
     * Chats newest-updated first. With a query, only those whose title or any message contains it,
     * ignoring case. Without one, an agent's that another chat started is left out: it is reached from there.
     */
    @NonNull
    public synchronized List<AssistantChat> listChats(@Nullable String query) {
        return listChats(query, Integer.MAX_VALUE);
    }

    @NonNull
    public synchronized List<AssistantChat> latestChats(int n) {
        return listChats(null, n);
    }

    /** Every chat, the agents' too, newest-updated first. */
    @NonNull
    @Override
    public synchronized List<AssistantChat> allChats() {
        List<AssistantChat> out = new ArrayList<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery("SELECT id, title, created_ms, updated_ms FROM chats ORDER BY updated_ms DESC, id DESC", null)) {
            while (c.moveToNext()) out.add(readChat(c));
        }
        return out;
    }

    @NonNull
    private List<AssistantChat> listChats(@Nullable String query, int limit) {
        List<AssistantChat> out = new ArrayList<>();
        SQLiteDatabase database = getDb();
        if (database == null || limit <= 0) return out;
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Set<Long> inMessages = new HashSet<>();
        if (!needle.isEmpty()) {
            // Matched here rather than with LIKE, which only folds ASCII case.
            try (Cursor c = database.rawQuery("SELECT chat_id, text FROM messages", null)) {
                while (c.moveToNext()) {
                    if (c.getString(1).toLowerCase(Locale.ROOT).contains(needle)) {
                        inMessages.add(c.getLong(0));
                    }
                }
            }
        }
        try (Cursor c = database.rawQuery(
            "SELECT id, title, created_ms, updated_ms FROM chats"
                + (needle.isEmpty() ? " WHERE id NOT IN (SELECT chat_id FROM agent_runs WHERE parent IN (SELECT id FROM chats))" : "")
                + " ORDER BY updated_ms DESC, id DESC", null)) {
            while (c.moveToNext() && out.size() < limit) {
                AssistantChat chat = readChat(c);
                if (!needle.isEmpty() && !chat.title.toLowerCase(Locale.ROOT).contains(needle)
                    && !inMessages.contains(chat.id)) continue;
                out.add(chat);
            }
        }
        return out;
    }

    @NonNull
    public synchronized List<AssistantMessage> messages(long chatId) {
        List<AssistantMessage> out = new ArrayList<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery(
            "SELECT " + COLUMNS + " FROM messages "
                + "WHERE chat_id = ? ORDER BY id", new String[]{String.valueOf(chatId)})) {
            while (c.moveToNext()) out.add(readMessage(c));
        }
        return out;
    }

    /** What the user asked last in the chat; "" for nothing. */
    @NonNull
    synchronized String lastAsked(long chatId) {
        return newest("text", AssistantMessage.ROLE_USER, chatId);
    }

    /** The code of what the chat's newest answer broke off with; "" for one that did not. */
    @NonNull
    synchronized String lastError(long chatId) {
        return newest("error_code", AssistantMessage.ROLE_ASSISTANT, chatId);
    }

    @NonNull
    private String newest(@NonNull String column, @NonNull String role, long chatId) {
        SQLiteDatabase database = getDb();
        if (database == null) return "";
        try (Cursor c = database.rawQuery("SELECT " + column + " FROM messages WHERE chat_id = ? AND role = ? ORDER BY id DESC LIMIT 1",
            new String[]{String.valueOf(chatId), role})) {
            return c.moveToFirst() && !c.isNull(0) ? c.getString(0) : "";
        }
    }

    /** The answers that wait for a model or their turn, oldest first. */
    @NonNull
    public synchronized List<AssistantMessage> waiting() {
        List<AssistantMessage> out = new ArrayList<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery(
            "SELECT " + COLUMNS + " FROM messages "
                + "WHERE state = ? ORDER BY id", new String[]{AssistantMessage.STATE_WAITING})) {
            while (c.moveToNext()) out.add(readMessage(c));
        }
        return out;
    }

    @Nullable
    public synchronized AssistantMessage message(long messageId) {
        SQLiteDatabase database = getDb();
        if (database == null) return null;
        try (Cursor c = database.rawQuery(
            "SELECT " + COLUMNS + " FROM messages WHERE id = ?",
            new String[]{String.valueOf(messageId)})) {
            return c.moveToFirst() ? readMessage(c) : null;
        }
    }

    /**
     * Adds a message to a chat and bumps the chat to the top. The first user message of an untitled
     * chat becomes its title. Returns the message id, or -1 when the chat is gone.
     */
    public synchronized long appendMessage(long chatId, @NonNull String role, @NonNull String text,
                                           @NonNull String state, long nowMs) {
        SQLiteDatabase database = getDb();
        AssistantChat chat = chat(chatId);
        if (database == null || chat == null) return -1L;
        ContentValues values = new ContentValues();
        values.put("chat_id", chatId);
        values.put("role", role);
        values.put("text", text);
        values.put("state", state);
        values.put("created_ms", nowMs);
        long id = database.insert("messages", null, values);
        if (id < 0) return -1L;
        ContentValues chatValues = new ContentValues();
        chatValues.put("updated_ms", nowMs);
        if (AssistantMessage.ROLE_USER.equals(role) && chat.title.isEmpty()) {
            chatValues.put("title", titleFrom(text));
        }
        database.update("chats", chatValues, "id = ?", new String[]{String.valueOf(chatId)});
        return id;
    }

    /** Sets a message's text, state and error code, and bumps its chat. */
    public synchronized boolean updateMessage(long messageId, @NonNull String text,
                                              @NonNull String state, @Nullable String errorCode,
                                              long nowMs) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        ContentValues values = new ContentValues();
        values.put("text", text);
        values.put("state", state);
        if (errorCode == null) values.putNull("error_code");
        else values.put("error_code", errorCode);
        return updateWithChat(database, values, messageId, "id = ?", new String[]{String.valueOf(messageId)}, nowMs);
    }

    /** Sets {@code values} of a message and bumps its chat, in one write. False when no message was {@code where}. */
    private static boolean updateWithChat(SQLiteDatabase database, ContentValues values, long messageId, String where,
                                          String[] args, long nowMs) {
        database.beginTransaction();
        try {
            if (database.update("messages", values, where, args) == 0) return false;
            database.execSQL("UPDATE chats SET updated_ms = ? WHERE id = "
                + "(SELECT chat_id FROM messages WHERE id = ?)", new Object[]{nowMs, messageId});
            database.setTransactionSuccessful();
            return true;
        } finally {
            database.endTransaction();
        }
    }

    /** Keeps what an answer has said so far; one that has ended, by a Stop say, stays as it ended. */
    public synchronized void updateStreaming(long messageId, @NonNull String text, long nowMs) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        ContentValues values = new ContentValues();
        values.put("text", text);
        updateWithChat(database, values, messageId, "id = ? AND state = ?",
            new String[]{String.valueOf(messageId), AssistantMessage.STATE_STREAMING}, nowMs);
    }

    /**
     * Like {@link #updateMessage(long, String, String, String, long)}, and sets the answer's speed
     * numbers too (null clears them).
     */
    public synchronized boolean updateMessage(long messageId, @NonNull String text,
                                              @NonNull String state, @Nullable String errorCode,
                                              long nowMs, @Nullable Long durationMs,
                                              @Nullable Long ttftMs, @Nullable Integer outputTokens) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        ContentValues values = new ContentValues();
        values.put("text", text);
        values.put("state", state);
        if (errorCode == null) values.putNull("error_code");
        else values.put("error_code", errorCode);
        if (durationMs == null) values.putNull("duration_ms");
        else values.put("duration_ms", durationMs);
        if (ttftMs == null) values.putNull("ttft_ms");
        else values.put("ttft_ms", ttftMs);
        if (outputTokens == null) values.putNull("output_tokens");
        else values.put("output_tokens", outputTokens);
        return updateWithChat(database, values, messageId, "id = ?", new String[]{String.valueOf(messageId)}, nowMs);
    }

    /** Sets what the model thought and for how long (null clears each). */
    public synchronized boolean setThinking(long messageId, @Nullable String thinking, @Nullable Long thinkingMs) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        ContentValues values = new ContentValues();
        if (thinking == null || thinking.isEmpty()) values.putNull("thinking");
        else values.put("thinking", thinking);
        if (thinkingMs == null) values.putNull("thinking_ms");
        else values.put("thinking_ms", thinkingMs);
        return database.update("messages", values, "id = ?", new String[]{String.valueOf(messageId)}) > 0;
    }

    /** Sets the settings card stored with an answer, as JSON (null or empty clears it). */
    public synchronized boolean setCard(long messageId, @Nullable String cardJson) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        ContentValues values = new ContentValues();
        if (cardJson == null || cardJson.isEmpty()) values.putNull("card");
        else values.put("card", cardJson);
        return database.update("messages", values, "id = ?", new String[]{String.valueOf(messageId)}) > 0;
    }

    /**
     * Sets the guide sections a question was sent with (null or empty clears them). Only history
     * sent back to the model reads them ({@link ContextFitter}); no page does.
     */
    public synchronized boolean setGuide(long messageId, @Nullable String guide) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        ContentValues values = new ContentValues();
        if (guide == null || guide.isEmpty()) values.putNull("guide");
        else values.put("guide", guide);
        return database.update("messages", values, "id = ?", new String[]{String.valueOf(messageId)}) > 0;
    }

    /** Sets what an answer did in the Assistant's terminal, as JSON ({@link AssistantJob}); null clears it. */
    public synchronized boolean setJob(long messageId, @Nullable String jobJson) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        ContentValues values = new ContentValues();
        if (jobJson == null || jobJson.isEmpty()) values.putNull("job");
        else values.put("job", jobJson);
        return database.update("messages", values, "id = ?", new String[]{String.valueOf(messageId)}) > 0;
    }

    /**
     * Keeps one message of what an agent's answer did (a step with its calls, a call's result, its last
     * words), as it was sent or will be sent again ({@code AgentTranscript}). Added in the order made.
     */
    public synchronized boolean appendAgentStep(long chatId, long messageId, @NonNull String json) {
        SQLiteDatabase database = getDb();
        // A call that ends after its chat was deleted leaves nothing of it behind.
        if (database == null || chat(chatId) == null) return false;
        ContentValues values = new ContentValues();
        values.put("chat_id", chatId);
        values.put("message_id", messageId);
        values.put("json", json);
        return database.insert("agent_steps", null, values) >= 0;
    }

    /** What the agent's answers of a chat did, by answer, each in the order made; empty for a chat with none. */
    @NonNull
    public synchronized java.util.Map<Long, List<String>> agentSteps(long chatId) {
        java.util.Map<Long, List<String>> out = new java.util.HashMap<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery(
            "SELECT message_id, json FROM agent_steps WHERE chat_id = ? AND length(CAST(json AS BLOB)) <= " + ROW_BYTES + " ORDER BY id",
            new String[]{String.valueOf(chatId)})) {
            while (c.moveToNext()) out.computeIfAbsent(c.getLong(0), id -> new ArrayList<>()).add(c.getString(1));
        }
        return out;
    }

    /** An answer is made again: what the one before it did is no part of the chat any more. */
    public synchronized void deleteAgentSteps(long messageId) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        database.delete("agent_steps", "message_id = ?", new String[]{String.valueOf(messageId)});
        database.delete("extension_entries", "message_id = ?", new String[]{String.valueOf(messageId)});
    }

    /** One thing an extension had kept, and the message it was kept at. */
    public static final class ExtensionEntry {
        public final long id;
        public final long messageId;
        @NonNull public final String json;

        public ExtensionEntry(long id, long messageId, @NonNull String json) {
            this.id = id;
            this.messageId = messageId;
            this.json = json;
        }
    }

    public synchronized void appendExtensionEntry(long chatId, long messageId, @NonNull String json) {
        SQLiteDatabase database = getDb();
        // A chat deleted meanwhile keeps nothing.
        if (database == null || chat(chatId) == null) return;
        ContentValues values = new ContentValues();
        values.put("chat_id", chatId);
        values.put("message_id", messageId);
        values.put("json", json);
        database.insert("extension_entries", null, values);
    }

    /** The chat's, in the order made: the newest, as far as they can be read and held at once. */
    @NonNull
    public synchronized List<ExtensionEntry> extensionEntries(long chatId) {
        List<ExtensionEntry> out = new ArrayList<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery("SELECT id, message_id, json FROM extension_entries WHERE chat_id = ? "
            + "AND length(CAST(json AS BLOB)) <= " + ROW_BYTES + " ORDER BY id DESC", new String[]{String.valueOf(chatId)})) {
            long chars = 0;
            while (chars < EXTENSION_CHARS && c.moveToNext()) {
                String json = c.getString(2);
                chars += json.length();
                out.add(new ExtensionEntry(c.getLong(0), c.getLong(1), json));
            }
        }
        java.util.Collections.reverse(out);
        return out;
    }

    public synchronized void deleteExtensionEntry(long id) {
        SQLiteDatabase database = getDb();
        if (database != null) database.delete("extension_entries", "id = ?", new String[]{String.valueOf(id)});
    }

    /** The name an extension gave the chat. */
    public synchronized void renameChat(long chatId, @NonNull String title) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        ContentValues values = new ContentValues();
        values.put("title", titleFrom(title));
        database.update("chats", values, "id = ?", new String[]{String.valueOf(chatId)});
    }

    /** The folder of the user's the chat was given to work in; null for its own. */
    @Nullable
    public synchronized String folder(long chatId) {
        SQLiteDatabase database = getDb();
        if (database == null) return null;
        try (Cursor c = database.rawQuery("SELECT folder FROM chats WHERE id = ?", new String[]{String.valueOf(chatId)})) {
            return c.moveToFirst() && !c.isNull(0) ? c.getString(0) : null;
        }
    }

    /** The folders the user gave chats to work in, the one of the newest chat first. That of an agent they did not choose themselves is none. */
    @NonNull
    synchronized List<String> folders() {
        List<String> out = new ArrayList<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery("SELECT folder FROM chats WHERE folder IS NOT NULL AND id NOT IN (SELECT chat_id FROM agent_runs WHERE name <> '')"
            + " GROUP BY folder ORDER BY MAX(updated_ms) DESC", null)) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    public synchronized boolean setFolder(long chatId, @Nullable String folder) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        ContentValues values = new ContentValues();
        values.put("folder", folder);
        return database.update("chats", values, "id = ?", new String[]{String.valueOf(chatId)}) > 0;
    }

    /**
     * A new chat for the agent {@code name}, which works in {@code folder}. {@code parent}: the chat that starts it, 0 for none.
     * One without a name is the user's own to talk with, and its chat is called by their first question. Returns it, or null.
     */
    @Nullable
    synchronized StartedAgent startAgent(@NonNull AgentPick pick, @NonNull String name, long parent, @Nullable String folder, long nowMs) {
        long[] made = {-1L};
        atOnce(database -> {
            ContentValues chat = new ContentValues();
            chat.put("title", name.isEmpty() ? "" : titleFrom(StartedAgent.title(pick.kind, name)));
            chat.put("created_ms", nowMs);
            chat.put("updated_ms", nowMs);
            chat.put("folder", folder);
            long next = parent == 0L && name.isEmpty() ? takeNext(database) : 0L;
            if (next > 0L) chat.put("id", next);
            long id = database.insertOrThrow("chats", null, chat);
            ContentValues run = new ContentValues();
            run.put("chat_id", id);
            run.put("kind", pick.kind.program);
            run.put("name", name);
            run.put("model", pick.model);
            run.put("effort", pick.effort);
            run.put("parent", parent);
            database.insertOrThrow("agent_runs", null, run);
            made[0] = id;
        });
        return made[0] < 0L ? null : new StartedAgent(made[0], pick.kind, name, pick.model, pick.effort, null, parent);
    }

    /** The agent whose chat it is; null for a chat of the Assistant's. */
    @Nullable
    synchronized StartedAgent agentOf(long chatId) {
        List<StartedAgent> found = agents("chat_id = ?", chatId);
        return found.isEmpty() ? null : found.get(0);
    }

    /** The agents chat {@code parent} started, the first one first. */
    @NonNull
    synchronized List<StartedAgent> agentsStartedBy(long parent) {
        return parent <= 0L ? new ArrayList<>() : agents("parent = ?", parent);
    }

    @NonNull
    @Override
    public java.util.Set<Long> withAgents(@NonNull java.util.Collection<Long> chats) {
        java.util.Set<Long> out = new java.util.LinkedHashSet<>(chats);
        for (long chat : chats) for (StartedAgent each : agentsStartedBy(chat)) out.add(each.chatId);
        return out;
    }

    /** How the last answer of each of them stands here ({@link AssistantMessage#state}), by its chat. */
    @NonNull
    synchronized java.util.Map<Long, String> agentStates(long parent) {
        java.util.Map<Long, String> out = new java.util.HashMap<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery("SELECT r.chat_id, m.state FROM agent_runs r JOIN messages m"
            + " ON m.id = (SELECT MAX(id) FROM messages WHERE chat_id = r.chat_id) WHERE r.parent = ?", new String[]{String.valueOf(parent)})) {
            while (c.moveToNext()) out.put(c.getLong(0), c.getString(1));
        }
        return out;
    }

    /** Those of them it has yet to hear of. */
    @NonNull
    synchronized List<StartedAgent> agentsWithNews(long parent) {
        return parent <= 0L ? new ArrayList<>() : agents("news = 1 AND parent = ?", parent);
    }

    @NonNull
    private List<StartedAgent> agents(@NonNull String which, long id) {
        List<StartedAgent> out = new ArrayList<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery("SELECT chat_id, kind, name, model, effort, session, parent FROM agent_runs WHERE " + which + " ORDER BY chat_id",
            new String[]{String.valueOf(id)})) {
            while (c.moveToNext()) {
                CodingAgent kind = CodingAgent.of(c.getString(1));
                if (kind != null) out.add(new StartedAgent(c.getLong(0), kind, c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getLong(6)));
            }
        }
        return out;
    }

    /** What the chat's agent answers with, from its next turn on. The agent itself stays. */
    synchronized void setAgentPick(long chatId, @NonNull AgentPick pick) {
        ContentValues values = new ContentValues();
        values.put("model", pick.model);
        values.put("effort", pick.effort);
        updateAgent(chatId, values);
    }

    /** The agent of the chat calls their conversation {@code session}. */
    synchronized void setAgentSession(long chatId, @NonNull String session) {
        ContentValues values = new ContentValues();
        values.put("session", session);
        updateAgent(chatId, values);
    }

    /** Whether who started the chat's agent has yet to hear how it ended. */
    synchronized void setAgentNews(long chatId, boolean news) {
        ContentValues values = new ContentValues();
        values.put("news", news ? 1 : 0);
        updateAgent(chatId, values);
    }

    private void updateAgent(long chatId, ContentValues values) {
        SQLiteDatabase database = getDb();
        if (database != null) database.update("agent_runs", values, "chat_id = ?", new String[]{String.valueOf(chatId)});
    }

    /** Whether the chat's commands run in the separate Linux folder ({@link AssistantSandbox}). */
    synchronized boolean inSandbox(long chatId) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        try (Cursor c = database.rawQuery("SELECT sandbox FROM chats WHERE id = ?", new String[]{String.valueOf(chatId)})) {
            return c.moveToFirst() && c.getInt(0) != 0;
        }
    }

    synchronized boolean setInSandbox(long chatId, boolean in) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        ContentValues values = new ContentValues();
        values.put("sandbox", in ? 1 : null);
        return database.update("chats", values, "id = ?", new String[]{String.valueOf(chatId)}) > 0;
    }

    /** Sets the pictures a question was sent with, as JSON (null or empty clears them). */
    public synchronized boolean setImages(long messageId, @Nullable String imagesJson) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        ContentValues values = new ContentValues();
        if (imagesJson == null || imagesJson.isEmpty()) values.putNull("images");
        else values.put("images", imagesJson);
        return database.update("messages", values, "id = ?", new String[]{String.valueOf(messageId)}) > 0;
    }

    /** Keeps a question sent into the chat's running answer until the model has it. Returns its row, or -1. */
    public synchronized long addSteer(long chatId, @NonNull String text, @Nullable String imagesJson, long nowMs) {
        SQLiteDatabase database = getDb();
        if (database == null) return -1L;
        ContentValues values = new ContentValues();
        values.put("chat_id", chatId);
        values.put("text", text);
        values.put("images", imagesJson);
        values.put("created_ms", nowMs);
        return database.insert("steers", null, values);
    }

    /** What the input hook made of a waiting question; it has seen it now. */
    public synchronized void passedSteer(long row, @NonNull String text) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        ContentValues values = new ContentValues();
        values.put("text", text);
        values.put("passed", 1);
        database.update("steers", values, "id = ?", new String[]{String.valueOf(row)});
    }

    /** The stored question is still to be shown to the input hook. */
    public synchronized void setInputDue(long messageId) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        database.execSQL("INSERT OR IGNORE INTO input_due (message_id, chat_id) SELECT id, chat_id FROM messages WHERE id = ?",
            new Object[]{messageId});
    }

    public synchronized boolean inputDue(long messageId) {
        SQLiteDatabase database = getDb();
        if (database == null) return false;
        try (Cursor c = database.rawQuery("SELECT 1 FROM input_due WHERE message_id = ?", new String[]{String.valueOf(messageId)})) {
            return c.moveToFirst();
        }
    }

    public synchronized void clearInputDue(long messageId) {
        SQLiteDatabase database = getDb();
        if (database != null) database.delete("input_due", "message_id = ?", new String[]{String.valueOf(messageId)});
    }

    /** Puts {@code text} in a question's place; a title made of the old words is made of the new ones. */
    public synchronized void rewriteQuestion(long messageId, @NonNull String text) {
        SQLiteDatabase database = getDb();
        AssistantMessage question = message(messageId);
        if (database == null || question == null) return;
        ContentValues values = new ContentValues();
        values.put("text", text);
        database.update("messages", values, "id = ?", new String[]{String.valueOf(messageId)});
        retitle(database, question, titleFrom(text));
    }

    /** Takes out a question that is none after all, with its answer; a title made of it goes too. */
    public synchronized void removeQuestion(long questionId, long answerId) {
        SQLiteDatabase database = getDb();
        AssistantMessage question = message(questionId);
        if (database == null || question == null) return;
        database.beginTransaction();
        try {
            for (long id : new long[] {questionId, answerId}) {
                deleteAgentSteps(id);
                clearInputDue(id);
                database.delete("messages", "id = ?", new String[]{String.valueOf(id)});
            }
            if (messages(question.chatId).isEmpty()) retitle(database, question, "");
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    private void retitle(SQLiteDatabase database, AssistantMessage question, String title) {
        ContentValues values = new ContentValues();
        values.put("title", title);
        database.update("chats", values, "id = ? AND title = ?",
            new String[]{String.valueOf(question.chatId), titleFrom(question.text)});
    }

    /** Whether the memory is switched on; it is until the user turns it off. */
    public boolean memoryOn() {
        return harnessValue("memory", 1) != 0;
    }

    public void setMemoryOn(boolean on) {
        setHarnessValue("memory", on ? 1 : 0);
    }

    /**
     * How many days what the tools printed is kept in a chat after its last use; 0 for as long as the chat. With 0
     * nothing the Assistant keeps goes by itself.
     */
    public int keepDays() {
        return harnessValue("keep_days", 0);
    }

    public void setKeepDays(int days) {
        setHarnessValue("keep_days", days);
    }

    /**
     * What each chat takes, in bytes, and how much of that its agents' steps are: a chat with nothing in it has no
     * entry. It reads beside whoever writes: an answer being saved does not wait for it.
     */
    @NonNull
    Map<Long, long[]> sizes() {
        Map<Long, long[]> out = new HashMap<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        StringBuilder message = new StringBuilder("0");
        for (String column : new String[] {"text", "thinking", "card", "guide", "job", "images"}) {
            message.append(" + ifnull(length(CAST(").append(column).append(" AS BLOB)), 0)");
        }
        String json = "length(CAST(json AS BLOB))";
        try (Cursor c = database.rawQuery("SELECT chat_id, SUM(bytes), SUM(steps) FROM ("
            + "SELECT chat_id, " + message + " AS bytes, 0 AS steps FROM messages"
            + " UNION ALL SELECT chat_id, " + json + ", " + json + " FROM agent_steps"
            + " UNION ALL SELECT chat_id, " + json + ", 0 FROM extension_entries"
            + " UNION ALL SELECT chat_id, length(CAST(memory AS BLOB)), 0 FROM chat_memory) GROUP BY chat_id", null)) {
            while (c.moveToNext()) out.put(c.getLong(0), new long[] {c.getLong(1), c.getLong(2)});
        }
        return out;
    }

    /** The chats nobody used since {@code beforeMs} with a step longer than {@code chars}, oldest first. */
    @NonNull
    synchronized List<Long> longSteps(long beforeMs, int chars) {
        List<Long> out = new ArrayList<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery("SELECT id FROM chats WHERE updated_ms < ? AND EXISTS "
                // Not an argument: those are text, and a length is never more than a text.
                + "(SELECT 1 FROM agent_steps WHERE chat_id = chats.id AND length(json) > " + chars + ") ORDER BY id",
            new String[]{String.valueOf(beforeMs)})) {
            while (c.moveToNext()) out.add(c.getLong(0));
        }
        return out;
    }

    /**
     * Has the chat's steps be what {@code of} makes of them, a list as long with null for one that stays, or null for
     * none changed; unless the chat was used since {@code beforeMs}.
     */
    synchronized void rewriteSteps(long chatId, long beforeMs, @NonNull java.util.function.UnaryOperator<List<String>> of) {
        SQLiteDatabase database = getDb();
        AssistantChat chat = chat(chatId);
        if (database == null || chat == null || chat.updatedMs >= beforeMs) return;
        List<Long> ids = new ArrayList<>();
        List<String> steps = new ArrayList<>();
        try (Cursor c = database.rawQuery("SELECT id, json FROM agent_steps WHERE chat_id = ? AND length(CAST(json AS BLOB)) <= "
            + ROW_BYTES + " ORDER BY id", new String[]{String.valueOf(chatId)})) {
            while (c.moveToNext()) {
                ids.add(c.getLong(0));
                steps.add(c.getString(1));
            }
        }
        List<String> made = of.apply(steps);
        if (made == null) return;
        database.beginTransaction();
        try {
            for (int i = 0; i < ids.size(); i++) {
                if (made.get(i) == null) continue;
                ContentValues values = new ContentValues();
                values.put("json", made.get(i));
                database.update("agent_steps", values, "id = ?", new String[]{String.valueOf(ids.get(i))});
            }
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    /** Gives the phone at once the room of what was deleted: until then it also stands in the write-ahead log. */
    synchronized void compact() {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        try (Cursor c = database.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)) {
            c.moveToFirst();
        } catch (RuntimeException e) {
            // Somebody reads: the next save does it.
            Log.i(LOG_TAG, "The log stays for now: " + e.getMessage());
        }
    }

    private synchronized int harnessValue(String name, int otherwise) {
        SQLiteDatabase database = getDb();
        if (database == null) return otherwise;
        try (Cursor c = database.rawQuery("SELECT turned_on FROM harness_switches WHERE name = ?", new String[]{name})) {
            return c.moveToFirst() ? c.getInt(0) : otherwise;
        }
    }

    private synchronized void setHarnessValue(String name, int value) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        ContentValues values = new ContentValues();
        values.put("name", name);
        values.put("turned_on", value);
        database.insertWithOnConflict("harness_switches", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** Such a question waits no longer: the user took it back. */
    public synchronized void removeSteer(long row) {
        SQLiteDatabase database = getDb();
        if (database != null) database.delete("steers", "id = ?", new String[]{String.valueOf(row)});
    }

    /** The model has it: it leaves the queue and joins the answer's steps at once, or not at all. */
    public synchronized void deliverSteer(long row, long chatId, long messageId, @NonNull String json) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        database.beginTransaction();
        try {
            removeSteer(row);
            appendAgentStep(chatId, messageId, json);
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    /**
     * The model said nothing to it: the question kept as {@code json} leaves the answer's steps and waits again, or
     * neither. Its row; -1 when the answer has no such step.
     */
    public synchronized long takeSteerBack(long chatId, long messageId, @NonNull String json, @NonNull String text,
                                           @Nullable String imagesJson, long nowMs) {
        SQLiteDatabase database = getDb();
        if (database == null) return -1L;
        database.beginTransaction();
        try {
            int taken = database.delete("agent_steps",
                "id = (SELECT MAX(id) FROM agent_steps WHERE message_id = CAST(? AS INTEGER) AND json = ?)", new String[]{String.valueOf(messageId), json});
            if (taken == 0) return -1L;
            long row = addSteer(chatId, text, imagesJson, nowMs);
            if (row < 0L) return -1L;
            passedSteer(row, text);
            database.setTransactionSuccessful();
            return row;
        } finally {
            database.endTransaction();
        }
    }

    /** The memory as the chat's first answer had it; null before that. */
    @Nullable
    public synchronized String chatMemory(long chatId) {
        SQLiteDatabase database = getDb();
        if (database == null) return null;
        try (Cursor c = database.rawQuery("SELECT memory FROM chat_memory WHERE chat_id = ?", new String[]{String.valueOf(chatId)})) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    /** Keeps {@code memory} as the chat's, unless it has one already. */
    public synchronized void keepChatMemory(long chatId, @NonNull String memory) {
        SQLiteDatabase database = getDb();
        if (database == null || chat(chatId) == null) return;
        ContentValues values = new ContentValues();
        values.put("chat_id", chatId);
        values.put("memory", memory);
        database.insertWithOnConflict("chat_memory", null, values, SQLiteDatabase.CONFLICT_IGNORE);
    }

    @Nullable
    @Override
    public synchronized Boolean projectTrust(@NonNull String folder) {
        SQLiteDatabase database = getDb();
        if (database == null) return null;
        try (Cursor c = database.rawQuery("SELECT trusted FROM project_trust WHERE folder = ?", new String[]{folder})) {
            return c.moveToFirst() ? c.getInt(0) != 0 : null;
        }
    }

    @NonNull
    @Override
    public synchronized Map<String, Boolean> projectTrusts() {
        Map<String, Boolean> out = new HashMap<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery("SELECT folder, trusted FROM project_trust", null)) {
            while (c.moveToNext()) out.put(c.getString(0), c.getInt(1) != 0);
        }
        return out;
    }

    @Override
    public synchronized void setProjectTrust(@NonNull String folder, @Nullable Boolean trusted) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        if (trusted == null) {
            database.delete("project_trust", "folder = ?", new String[]{folder});
            return;
        }
        ContentValues values = new ContentValues();
        values.put("folder", folder);
        values.put("trusted", trusted ? 1 : 0);
        database.insertWithOnConflict("project_trust", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /**
     * The answer ended before the model had it: it is a held question now, answered in its turn. Returns the
     * waiting answer's id, or -1 when the chat is gone.
     */
    public synchronized long holdSteer(long row, long chatId, @NonNull String text, @Nullable String imagesJson, boolean passed,
                                       long nowMs) {
        SQLiteDatabase database = getDb();
        if (database == null) return -1L;
        database.beginTransaction();
        try {
            removeSteer(row);
            long asked = appendMessage(chatId, AssistantMessage.ROLE_USER, text, AssistantMessage.STATE_COMPLETE, nowMs);
            if (asked >= 0) setImages(asked, imagesJson);
            if (asked >= 0 && !passed) setInputDue(asked);
            long waiting = asked < 0 ? -1L
                : appendMessage(chatId, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_WAITING, nowMs);
            database.setTransactionSuccessful();
            return waiting;
        } finally {
            database.endTransaction();
        }
    }

    /** A process that ended left questions on their way: they are held ones now. */
    private static void holdUndelivered(@NonNull SQLiteDatabase database) {
        database.beginTransaction();
        try {
            try (Cursor c = database.rawQuery(
                "SELECT chat_id, text, created_ms, images, passed FROM steers WHERE chat_id IN (SELECT id FROM chats) ORDER BY id", null)) {
                while (c.moveToNext()) {
                    ContentValues values = new ContentValues();
                    values.put("chat_id", c.getLong(0));
                    values.put("role", AssistantMessage.ROLE_USER);
                    values.put("text", c.getString(1));
                    values.put("state", AssistantMessage.STATE_COMPLETE);
                    values.put("created_ms", c.getLong(2));
                    values.put("images", c.getString(3));
                    long asked = database.insert("messages", null, values);
                    if (asked >= 0 && c.getInt(4) == 0) {
                        database.execSQL("INSERT OR IGNORE INTO input_due (message_id, chat_id) VALUES (?, ?)",
                            new Object[]{asked, c.getLong(0)});
                    }
                    values.remove("images");
                    values.put("role", AssistantMessage.ROLE_ASSISTANT);
                    values.put("text", "");
                    values.put("state", AssistantMessage.STATE_WAITING);
                    database.insert("messages", null, values);
                }
            }
            database.delete("steers", null, null);
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    /**
     * Adds a column to a table unless it is there: a store an older build opened after a newer
     * one has its version put back while keeping the newer columns.
     */
    private static void addColumn(@NonNull SQLiteDatabase database, @NonNull String table, @NonNull String name, @NonNull String type) {
        try (Cursor c = database.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            int nameIndex = c.getColumnIndex("name");
            while (c.moveToNext()) {
                if (name.equals(c.getString(nameIndex))) return;
            }
        }
        database.execSQL("ALTER TABLE " + table + " ADD COLUMN " + name + " " + type);
    }

    /**
     * A new chat with what chat {@code chatId} holds before message {@code beforeId}, its title, folder, sandbox and
     * agents' steps; {@code pictures}, told the new chat's id, gives the stored pictures of a message copies of that chat's. An answer that
     * waited or was being written is a stopped one there. Returns the new chat's id, or -1.
     */
    public synchronized long copyChat(long chatId, long beforeId, long nowMs,
                                      @NonNull java.util.function.LongFunction<java.util.function.UnaryOperator<String>> pictures) {
        SQLiteDatabase database = getDb();
        AssistantChat from = chat(chatId);
        if (database == null || from == null) return -1L;
        database.beginTransaction();
        try {
            long copy = database.insert("chats", null, emptyChat(nowMs, 0L));
            if (copy < 0) return -1L;
            setFolder(copy, folder(chatId));
            if (inSandbox(chatId)) setInSandbox(copy, true);
            List<ContentValues> messages = rows(database, "SELECT * FROM messages WHERE chat_id = ? AND id < ? ORDER BY id", chatId, beforeId);
            java.util.Map<Long, List<String>> steps = agentSteps(chatId);
            // It goes on with the prompt it had, and with what its extensions knew by then.
            String memory = chatMemory(chatId);
            if (memory != null && !messages.isEmpty()) keepChatMemory(copy, memory);
            // What extensions kept before the first message.
            copyExtensionEntries(database, chatId, 0L, copy, 0L);
            for (ContentValues message : messages) {
                long old = message.getAsLong("id");
                message.remove("id");
                message.put("chat_id", copy);
                String state = message.getAsString("state");
                if (AssistantMessage.STATE_STREAMING.equals(state) || AssistantMessage.STATE_WAITING.equals(state)) {
                    message.put("state", AssistantMessage.STATE_STOPPED);
                }
                String images = message.getAsString("images");
                if (images != null) message.put("images", pictures.apply(copy).apply(images));
                long id = database.insert("messages", null, message);
                if (id < 0) return -1L;
                List<String> kept = steps.get(old);
                if (kept != null) for (String json : kept) if (!appendAgentStep(copy, id, withPictures(json, pictures.apply(copy)))) return -1L;
                copyExtensionEntries(database, chatId, old, copy, id);
                if (inputDue(old)) setInputDue(id);
            }
            if (!messages.isEmpty()) {
                ContentValues title = new ContentValues();
                title.put("title", from.title);
                database.update("chats", title, "id = ?", new String[]{String.valueOf(copy)});
            }
            database.setTransactionSuccessful();
            return copy;
        } finally {
            database.endTransaction();
        }
    }

    private static void copyExtensionEntries(SQLiteDatabase database, long chatId, long messageId, long copy, long copiedId) {
        database.execSQL("INSERT INTO extension_entries (chat_id, message_id, json) "
            + "SELECT ?, ?, json FROM extension_entries WHERE chat_id = ? AND message_id = ? ORDER BY id",
            new Object[]{copy, copiedId, chatId, messageId});
    }

    private static List<ContentValues> rows(SQLiteDatabase database, String query, long first, long second) {
        List<ContentValues> out = new ArrayList<>();
        try (Cursor c = database.rawQuery(query, new String[]{String.valueOf(first), String.valueOf(second)})) {
            while (c.moveToNext()) {
                ContentValues row = new ContentValues();
                android.database.DatabaseUtils.cursorRowToContentValues(c, row);
                out.add(row);
            }
        }
        return out;
    }

    private static String withPictures(String json, java.util.function.UnaryOperator<String> pictures) {
        try {
            org.json.JSONObject step = new org.json.JSONObject(json);
            org.json.JSONArray images = step.optJSONArray("_tai_images");
            if (images == null) return json;
            return step.put("_tai_images", new org.json.JSONArray(pictures.apply(images.toString()))).toString();
        } catch (org.json.JSONException e) {
            return json;
        }
    }

    /** Removes a chat and its messages. */
    public synchronized void deleteChat(long chatId) {
        // Explicit, so it does not depend on foreign keys being enforced.
        String[] chat = {String.valueOf(chatId)};
        atOnce(database -> {
            for (String table : OF_A_CHAT) database.delete(table, "chat_id = ?", chat);
            database.delete("chats", "id = ?", chat);
        });
    }

    /** Removes every chat. */
    public synchronized void deleteAllChats() {
        atOnce(database -> {
            for (String table : OF_A_CHAT) database.delete(table, null, null);
            database.delete("chats", null, null);
        });
    }

    private static final String[] OF_A_CHAT = {"messages", "agent_steps", "steers", "chat_memory", "extension_entries", "input_due", "ends", "agent_runs"};

    /** All of it or nothing: with no room left halfway, a chat keeps its words. */
    private void atOnce(@NonNull java.util.function.Consumer<SQLiteDatabase> work) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        database.beginTransaction();
        try {
            work.accept(database);
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    /** How a chat's last answer ended, which its user has not seen. */
    static final class End {
        final long chatId;
        /** {@link AssistantMessage#STATE_COMPLETE}, {@code STATE_ERROR}, or {@code STATE_STOPPED} with the launcher's process. */
        @NonNull final String state;
        final long endedMs;
        /** The list does not show it before then. */
        final long laterMs;

        End(long chatId, @NonNull String state, long endedMs, long laterMs) {
            this.chatId = chatId;
            this.state = state;
            this.endedMs = endedMs;
            this.laterMs = laterMs;
        }

        @NonNull
        End later(long untilMs) {
            return new End(chatId, state, endedMs, untilMs);
        }
    }

    /** Takes the place of the chat's last one; a chat that is gone gets none. */
    synchronized void addEnd(@NonNull End end) {
        writeEnd("REPLACE", end);
    }

    /** The same, unless the chat has one again. */
    synchronized void restoreEnd(@NonNull End end) {
        writeEnd("IGNORE", end);
    }

    private void writeEnd(@NonNull String or, @NonNull End end) {
        SQLiteDatabase database = getDb();
        if (database == null) return;
        database.execSQL("INSERT OR " + or + " INTO ends (chat_id, state, ended_ms, later_ms) SELECT id, ?, ?, ? FROM chats WHERE id = ?",
            new Object[] {end.state, end.endedMs, end.laterMs, end.chatId});
    }

    synchronized void removeEnd(long chatId) {
        SQLiteDatabase database = getDb();
        if (database != null) database.delete("ends", "chat_id = ?", new String[]{String.valueOf(chatId)});
    }

    @Override
    @NonNull
    public synchronized List<End> ends() {
        List<End> out = new ArrayList<>();
        SQLiteDatabase database = getDb();
        if (database == null) return out;
        try (Cursor c = database.rawQuery("SELECT chat_id, state, ended_ms, later_ms FROM ends ORDER BY ended_ms DESC", null)) {
            while (c.moveToNext()) out.add(new End(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3)));
        }
        return out;
    }

    /** First line of the text, whitespace collapsed, at most {@link #TITLE_MAX_CHARS} characters. */
    @NonNull
    static String titleFrom(@NonNull String text) {
        String line = text.trim();
        int newline = line.indexOf('\n');
        if (newline >= 0) line = line.substring(0, newline);
        line = line.replaceAll("\\s+", " ").trim();
        if (line.length() <= TITLE_MAX_CHARS) return line;
        int end = TITLE_MAX_CHARS - 1;
        if (Character.isHighSurrogate(line.charAt(end - 1))) end--;
        return line.substring(0, end).trim() + "…";
    }

    @NonNull
    private static AssistantChat readChat(@NonNull Cursor c) {
        return new AssistantChat(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3));
    }

    @NonNull
    private static AssistantMessage readMessage(@NonNull Cursor c) {
        return new AssistantMessage(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3),
            c.getString(4), c.isNull(5) ? null : c.getString(5), c.getLong(6),
            c.isNull(7) ? null : c.getLong(7), c.isNull(8) ? null : c.getLong(8),
            c.isNull(9) ? null : c.getInt(9), c.isNull(10) ? null : c.getString(10),
            c.isNull(11) ? null : c.getLong(11), c.isNull(12) ? null : c.getString(12), c.isNull(13) ? null : c.getString(13),
            c.isNull(14) ? null : c.getString(14), c.isNull(15) ? null : c.getString(15));
    }
}
