package com.termux.launcherctl;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.Callable;
import java.util.regex.Pattern;

/**
 * The saved states of the launcher, listed, saved and put back ({@code launcherctl state}), and which of the other routes may
 * change the launcher, so that it is saved before (ADR 0107).
 */
public final class StateRoutes {
    public static final String PATH = "/v1/state", RESTORE = PATH + "/restore";
    /** The header launcherctl says in who runs it. */
    static final String CALLER = "x-launcherctl-caller";
    /** What only reads, as launcherctl writes it. */
    private static final Pattern READS = Pattern.compile("^\\s*\\{\\s*\"op\"\\s*:\\s*\"(get|list|find|export|picture|widgets)\"");

    public static final String NOT_NOW = "Nothing was changed: the launcher is busy and could not be saved first. Try again in a moment.";

    /** The launcher could not be saved, so what would have changed it was not done. */
    public static final class NotNow extends Exception {
        public NotNow(@NonNull Throwable cause) {
            super(NOT_NOW, cause);
        }
    }

    /** Who keeps the states: the Assistant, as it knows which chat a caller works for. */
    public interface Answers {
        /**
         * Does {@code work}, which may change the launcher, for {@code caller}; throws {@link NotNow} where the launcher could not be
         * saved before. {@code pictures}: it may set a wallpaper.
         */
        @WorkerThread <T> T changes(@NonNull Context context, @Nullable String caller, boolean pictures, @NonNull Callable<T> work) throws Exception;
        /** The states as lines: an id, when, and what it is, tab separated. */
        @WorkerThread @NonNull String text(@NonNull Context context);
        @WorkerThread @NonNull JSONObject answer(@NonNull Context context, @NonNull String method, @NonNull String path, @Nullable String body) throws JSONException;
    }

    @Nullable private static volatile Answers answers;

    private StateRoutes() {
    }

    public static void answeredBy(@NonNull Answers by) {
        answers = by;
    }

    static boolean handles(@NonNull String method, @NonNull String path) {
        return path.equals(PATH) && ("GET".equals(method) || "POST".equals(method)) || path.equals(RESTORE) && "POST".equals(method);
    }

    @WorkerThread
    @NonNull
    static String text(@NonNull Context context) {
        Answers by = answers;
        return by == null ? "" : by.text(context);
    }

    @WorkerThread
    @NonNull
    static JSONObject handle(@NonNull Context context, @NonNull String method, @NonNull String path, @Nullable String body) throws JSONException {
        Answers by = answers;
        return by == null ? new JSONObject().put("ok", false).put("error", "unavailable").put("message", "The launcher keeps no states here.").put("_statusCode", 503)
            : by.answer(context, method, path, body);
    }

    /** Does {@code work}, the answer to a request, and has what it changes of the launcher known for {@code caller}'s doing. */
    @WorkerThread
    static <T> T around(@NonNull Context context, @NonNull String method, @NonNull String path, @Nullable String body, @Nullable String caller,
                        @NonNull Callable<T> work) throws Exception {
        Answers by = answers;
        if (by == null || caller == null || caller.isEmpty() || !mayChange(method, path, body)) return work.call();
        return by.changes(context, caller, path.equals("/v1/wallpaper") || path.equals(RESTORE) || path.startsWith("/v1/ai/layered/"), work);
    }

    /** Whether a request may change the launcher; one that only reads goes straight on. */
    static boolean mayChange(@NonNull String method, @NonNull String path, @Nullable String body) {
        if (!method.equals("POST")) return false;
        switch (path) {
            case "/v1/config":
            case "/v1/look":
            case "/v1/layout":
            case "/v1/home":
                return body == null || !READS.matcher(body).find();
            case "/v1/wallpaper":
            case RESTORE:
            case "/v1/actions/run":
            case "/v1/ai/layered/apply":
            case "/v1/ai/layered/clear":
            case "/v1/ai/layered/remove":
                return true;
            default:
                return false;
        }
    }
}
