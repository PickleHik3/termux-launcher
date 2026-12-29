package com.termux.app.assistant.usage;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Every online request the Assistant made, with its tokens and what it cost at the price of that day. It holds numbers
 * and the model's name, no word of a chat, so it stays when the chat is deleted: the money was spent all the same.
 * {@link #clear} empties it. Off the main thread.
 */
public final class UsageLedger {
    /** What a request was for. */
    public enum Purpose { ANSWER, SUMMARY, MISSED }

    /** What {@link #by} puts together. */
    public enum Group {
        /** {@code 2026-12-29}, where the phone is. */
        DAY("date(at_ms / 1000, 'unixepoch', 'localtime')"),
        MODEL("model"),
        /** The service's host. */
        SERVICE("service"),
        PURPOSE("purpose");

        private final String column;

        Group(String column) {
            this.column = column;
        }
    }

    private static final String SUMS = "COUNT(*), COALESCE(SUM(input), 0), COALESCE(SUM(cache_read), 0), COALESCE(SUM(cache_write), 0), "
        + "COALESCE(SUM(output), 0), COALESCE(SUM(reasoning), 0), COALESCE(SUM(cost), 0), COALESCE(SUM(cost IS NULL), 0), COALESCE(SUM(estimated), 0)";

    /** Also the lock its database is guarded by. */
    private final Object lock;
    private final Supplier<SQLiteDatabase> database;

    public UsageLedger(@NonNull Object lock, @NonNull Supplier<SQLiteDatabase> database) {
        this.lock = lock;
        this.database = database;
    }

    /** Makes the table where it is missing; an older build's visit leaves it alone. */
    public static void create(@NonNull SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS usage (id INTEGER PRIMARY KEY AUTOINCREMENT, chat_id INTEGER NOT NULL, message_id INTEGER NOT NULL, "
            + "at_ms INTEGER NOT NULL, purpose TEXT NOT NULL, service TEXT NOT NULL, model TEXT NOT NULL, input INTEGER NOT NULL, "
            + "cache_read INTEGER NOT NULL, cache_write INTEGER NOT NULL, output INTEGER NOT NULL, reasoning INTEGER NOT NULL, "
            + "estimated INTEGER NOT NULL, cost REAL, cost_reported INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS usage_chat ON usage(chat_id)");
        db.execSQL("CREATE INDEX IF NOT EXISTS usage_at ON usage(at_ms)");
    }

    /** {@code address}: the service's. What the service says it cost counts before the listed {@code price}. */
    public void add(long chatId, long messageId, long atMs, @NonNull Purpose purpose, @NonNull String address, @NonNull String model,
                    @NonNull TokenUsage usage, @Nullable ModelPrices.Price price) {
        ContentValues values = new ContentValues();
        values.put("chat_id", chatId);
        values.put("message_id", messageId);
        values.put("at_ms", atMs);
        values.put("purpose", purpose.name());
        values.put("service", ModelPrices.host(address));
        values.put("model", model);
        values.put("input", usage.input);
        values.put("cache_read", usage.cacheRead);
        values.put("cache_write", usage.cacheWrite);
        values.put("output", usage.output);
        values.put("reasoning", usage.reasoning);
        values.put("estimated", usage.estimated ? 1 : 0);
        if (usage.reportedCost != null) values.put("cost", usage.reportedCost);
        else if (price != null) values.put("cost", price.of(usage));
        else values.putNull("cost");
        values.put("cost_reported", usage.reportedCost != null ? 1 : 0);
        synchronized (lock) {
            SQLiteDatabase db = database.get();
            if (db != null) db.insert("usage", null, values);
        }
    }

    /** What one answer took, its summaries and earlier tries included. */
    @NonNull
    public UsageTotals ofAnswer(long messageId) {
        return sum("message_id = ?", messageId);
    }

    @NonNull
    public UsageTotals ofChat(long chatId) {
        return sum("chat_id = ?", chatId);
    }

    /** From {@code fromMs} until before {@code toMs}. */
    @NonNull
    public UsageTotals between(long fromMs, long toMs) {
        return sum("at_ms >= ? AND at_ms < ?", fromMs, toMs);
    }

    private UsageTotals sum(String where, long... args) {
        for (UsageTotals only : query("''", where, args).values()) return only;
        return new UsageTotals(0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    /** The same time in groups: days oldest first, the others the dearest first. */
    @NonNull
    public Map<String, UsageTotals> by(@NonNull Group group, long fromMs, long toMs) {
        return query(group.column, "at_ms >= ? AND at_ms < ?", fromMs, toMs);
    }

    private Map<String, UsageTotals> query(String column, String where, long... args) {
        Map<String, UsageTotals> out = new LinkedHashMap<>();
        String[] texts = new String[args.length];
        for (int i = 0; i < args.length; i++) texts[i] = String.valueOf(args[i]);
        synchronized (lock) {
            SQLiteDatabase db = database.get();
            if (db == null) return out;
            String order = column.equals(Group.DAY.column) ? "1" : "SUM(cost) DESC, SUM(input + cache_read + cache_write + output) DESC";
            try (Cursor c = db.rawQuery("SELECT " + column + ", " + SUMS + " FROM usage WHERE " + where + " GROUP BY 1 ORDER BY " + order, texts)) {
                while (c.moveToNext()) {
                    out.put(c.getString(0), new UsageTotals(c.getInt(1), c.getLong(2), c.getLong(3), c.getLong(4), c.getLong(5), c.getLong(6),
                        c.getDouble(7), c.getInt(8), c.getInt(9)));
                }
            }
        }
        return out;
    }

    public void clear() {
        synchronized (lock) {
            SQLiteDatabase db = database.get();
            if (db != null) db.delete("usage", null, null);
        }
    }
}
