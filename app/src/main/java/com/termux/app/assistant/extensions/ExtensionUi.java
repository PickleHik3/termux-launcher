package com.termux.app.assistant.extensions;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * What extensions want of the screen, as plain data: dialogs that wait for the user, notices, and what
 * each chat's extensions show (status, widgets, title, text for the message box). A page attaches and
 * answers; while none is attached, a dialog is cancelled at once. None of it can answer an approval card.
 */
@Keep
public final class ExtensionUi {
    /** A question of an extension: {@code method} is select, confirm, input or editor. */
    @Keep
    public static final class Dialog {
        public final int id;
        public final long chatId;
        @NonNull public final String method;
        @NonNull public final String title;
        @NonNull public final String message;
        @NonNull public final List<String> options;
        @NonNull public final String placeholder;
        @NonNull public final String prefill;

        Dialog(int id, long chatId, @NonNull JSONObject asked) {
            this.id = id;
            this.chatId = chatId;
            method = asked.optString("method");
            title = cut(asked.optString("title"), LINE_CHARS);
            message = cut(asked.optString("message"), TEXT_CHARS);
            placeholder = cut(asked.optString("placeholder"), LINE_CHARS);
            prefill = asked.optString("prefill");
            List<String> list = new ArrayList<>();
            JSONArray array = asked.optJSONArray("options");
            for (int i = 0; array != null && i < array.length(); i++) list.add(array.optString(i));
            options = Collections.unmodifiableList(list);
        }
    }

    /** A notice: {@code level} is info, warning or error. */
    @Keep
    public static final class Notice {
        public final long chatId;
        @NonNull public final String message;
        @NonNull public final String level;

        Notice(long chatId, @NonNull String message, @NonNull String level) {
            this.chatId = chatId;
            this.message = message;
            this.level = level;
        }
    }

    /** What one chat's extensions show. */
    @Keep
    public static final class Shown {
        @NonNull public final Map<String, String> status = new LinkedHashMap<>();
        @NonNull public final Map<String, List<String>> widgets = new LinkedHashMap<>();
        @Nullable public String title;
        /** Text an extension wants in the message box; null for none. */
        @Nullable public String editorText;
    }

    /** A page that shows all this. Called on the host's thread. */
    @Keep
    public interface Page {
        /** The dialogs, notices or shown things of {@code chatId} changed. */
        void onExtensionUi(long chatId);
    }

    private static final int NOTICES_KEPT = 50;
    // All of it is held in the home screen's process, whatever an extension sends.
    private static final int LINE_CHARS = 2000;
    private static final int TEXT_CHARS = 64 * 1024;
    private static final int KEYS_MOST = 20;
    private static final int LINES_MOST = 100;
    private static final int DIALOGS_MOST = 20;
    private static final int CHATS_MOST = 100;

    private final Object lock = new Object();
    private final Map<Integer, Dialog> waiting = new LinkedHashMap<>();
    private final Map<Long, Shown> shown = new LinkedHashMap<Long, Shown>() {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Shown> eldest) {
            return size() > CHATS_MOST;
        }
    };
    private final List<Notice> notices = new ArrayList<>();
    @Nullable private Page page;
    @NonNull private Consumer<JSONObject> answers = message -> { };

    /** Where answers go: the running host. */
    void answering(@NonNull Consumer<JSONObject> answers) {
        synchronized (lock) {
            this.answers = answers;
        }
    }

    public void attach(@NonNull Page page) {
        synchronized (lock) {
            this.page = page;
        }
    }

    /** The page is gone: what waits for it is cancelled. */
    public void detach(@NonNull Page page) {
        synchronized (lock) {
            if (this.page != page) return;
            this.page = null;
        }
        cancelAll();
    }

    @NonNull
    public List<Dialog> dialogs() {
        synchronized (lock) {
            return new ArrayList<>(waiting.values());
        }
    }

    boolean waits(long chatId) {
        synchronized (lock) {
            for (Dialog dialog : waiting.values()) if (dialog.chatId == chatId) return true;
            return false;
        }
    }

    /** The newest notices, oldest first. */
    @NonNull
    public List<Notice> notices() {
        synchronized (lock) {
            return new ArrayList<>(notices);
        }
    }

    /** What the chat's extensions show; a copy. */
    @NonNull
    public Shown shown(long chatId) {
        synchronized (lock) {
            Shown now = shown.get(chatId);
            Shown copy = new Shown();
            if (now == null) return copy;
            copy.status.putAll(now.status);
            copy.widgets.putAll(now.widgets);
            copy.title = now.title;
            copy.editorText = now.editorText;
            return copy;
        }
    }

    /** The answer to a select, input or editor. */
    public boolean answer(int id, @NonNull String value) {
        return reply(id, "value", value);
    }

    public boolean confirm(int id, boolean confirmed) {
        return reply(id, "confirmed", confirmed);
    }

    public boolean cancel(int id) {
        return reply(id, "cancelled", true);
    }

    private boolean reply(int id, String key, Object value) {
        Dialog dialog;
        Consumer<JSONObject> to;
        synchronized (lock) {
            dialog = waiting.remove(id);
            to = answers;
        }
        if (dialog == null) return false;
        send(to, id, key, value);
        changed(dialog.chatId);
        return true;
    }

    private static void send(Consumer<JSONObject> to, int id, String key, Object value) {
        try {
            to.accept(new JSONObject().put("type", "ui_response").put("ui", id).put(key, value));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A {@code ui} or {@code ui_cancel} line of the host. */
    void receive(@NonNull JSONObject message) {
        long chatId = message.optLong("chat");
        int id = message.optInt("ui");
        if (message.optString("type").equals("ui_cancel")) {
            Dialog gone;
            synchronized (lock) {
                gone = waiting.remove(id);
            }
            if (gone != null) changed(gone.chatId);
            return;
        }
        String method = message.optString("method");
        Consumer<JSONObject> unanswered = null;
        synchronized (lock) {
            switch (method) {
                case "select":
                case "confirm":
                case "input":
                case "editor":
                    if (page == null || waiting.size() >= DIALOGS_MOST || tooLarge(message)) unanswered = answers;
                    else waiting.put(id, new Dialog(id, chatId, message));
                    break;
                case "notify":
                    notices.add(new Notice(chatId, cut(message.optString("message"), LINE_CHARS), cut(message.optString("level", "info"), 16)));
                    if (notices.size() > NOTICES_KEPT) notices.remove(0);
                    break;
                case "setStatus":
                    put(of(chatId).status, cut(message.optString("key"), LINE_CHARS),
                        message.isNull("text") ? null : cut(message.optString("text"), LINE_CHARS));
                    break;
                case "setWidget": {
                    JSONArray lines = message.optJSONArray("lines");
                    List<String> list = lines == null ? null : new ArrayList<>();
                    for (int i = 0; lines != null && i < lines.length() && i < LINES_MOST; i++) {
                        list.add(cut(lines.optString(i), LINE_CHARS));
                    }
                    put(of(chatId).widgets, cut(message.optString("key"), LINE_CHARS), list);
                    break;
                }
                case "setTitle":
                    of(chatId).title = cut(message.optString("title"), LINE_CHARS);
                    break;
                case "setEditorText":
                    of(chatId).editorText = cut(message.optString("text"), TEXT_CHARS);
                    break;
                default:
                    return;
            }
        }
        if (unanswered != null) send(unanswered, id, "cancelled", true);
        else changed(chatId);
    }

    /**
     * An option or a prefill cut short would be answered as something the extension never offered, so a
     * dialog with more than is held is cancelled instead.
     */
    private static boolean tooLarge(JSONObject asked) {
        JSONArray options = asked.optJSONArray("options");
        if (asked.optString("prefill").length() > TEXT_CHARS || options != null && options.length() > LINES_MOST) return true;
        for (int i = 0; options != null && i < options.length(); i++) if (options.optString(i).length() > LINE_CHARS) return true;
        return false;
    }

    private static String cut(String text, int most) {
        return text.length() <= most ? text : text.substring(0, most);
    }

    private static <T> void put(Map<String, T> into, String key, @Nullable T value) {
        if (value == null) into.remove(key);
        else if (into.size() < KEYS_MOST || into.containsKey(key)) into.put(key, value);
    }

    private Shown of(long chatId) {
        return shown.computeIfAbsent(chatId, id -> new Shown());
    }

    /** Stop, or the chat is gone: its dialogs are cancelled. */
    void cancel(long chatId, boolean forget) {
        for (Dialog dialog : dialogs()) if (dialog.chatId == chatId) cancel(dialog.id);
        if (!forget) return;
        synchronized (lock) {
            shown.remove(chatId);
            notices.removeIf(notice -> notice.chatId == chatId);
        }
    }

    void cancelAll() {
        for (Dialog dialog : dialogs()) cancel(dialog.id);
    }

    private void changed(long chatId) {
        Page now;
        synchronized (lock) {
            now = page;
        }
        if (now != null) now.onExtensionUi(chatId);
    }
}
