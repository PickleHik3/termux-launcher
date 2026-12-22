package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;

import org.json.JSONObject;

/**
 * What the screen says when an AI action fails. The runtime answers with a code and an English
 * message made for the {@code tai} command and the API; the failures a person can do something
 * about are said here in the app's language, and any other keeps the runtime's own message.
 */
public final class TaiFailureText {

    private TaiFailureText() {
    }

    /** The failure in {@code result}; {@code fallback} when it is null or has nothing to say. */
    @NonNull
    public static String of(@NonNull Context context, @Nullable JSONObject result, @StringRes int fallback) {
        if (result == null) return context.getString(fallback);
        String said = of(context, result.optString("error", ""), result.optString("message", ""));
        return said.isEmpty() ? context.getString(fallback) : said;
    }

    /** The failure called {@code code}, or {@code message} for a code with no words of its own. */
    @NonNull
    public static String of(@NonNull Context context, @NonNull String code, @NonNull String message) {
        int text = textOf(code);
        return text == 0 ? message : context.getString(text);
    }

    @StringRes
    private static int textOf(@NonNull String code) {
        switch (code) {
            case "insufficient_memory": return R.string.tai_failure_memory;
            case "insufficient_storage": return R.string.termux_ai_import_err_storage_unknown;
            case "model_file_missing":
            case "model_file_not_readable": return R.string.tai_failure_file;
            case "generation_active":
            case "load_in_progress":
            case "runtime_busy":
            case "image_generation_active": return R.string.tai_failure_busy;
            case "model_load_cancelled": return R.string.tai_failure_load_stopped;
            case "gated_model_requires_auth": return R.string.tai_centre_gated_note;
            case "runtime_client_unavailable":
            case "tai_runtime_unavailable": return R.string.tai_failure_no_answer;
            default: return 0;
        }
    }
}
