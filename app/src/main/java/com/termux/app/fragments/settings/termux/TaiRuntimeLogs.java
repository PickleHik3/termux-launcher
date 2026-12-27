package com.termux.app.fragments.settings.termux;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.ai.TaiManager;
import com.termux.ai.TaiRemoteClient;
import com.termux.ai.TaiRemoteSettings;
import com.termux.ai.TaiSettings;
import com.termux.app.notice.AppNotice;
import com.termux.launcherctl.LauncherCtlApiServer;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.function.BooleanSupplier;

/**
 * The runtime logs dialog of Advanced: the runtime's report, then its whole status, keys and tokens
 * redacted. The dialog stays out of screenshots.
 */
final class TaiRuntimeLogs {

    private TaiRuntimeLogs() {}

    /** Reads the status through {@code worker} (it waits on the runtime's process), then shows it. */
    static void show(@NonNull Context context, @NonNull TaiRuntimePoll worker, @NonNull BooleanSupplier attached) {
        Context app = context.getApplicationContext();
        worker.run(() -> {
            String body = read(app);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (attached.getAsBoolean()) show(context, body);
            });
        });
    }

    @Nullable
    private static String read(@NonNull Context app) {
        try {
            JSONObject status = TaiManager.getInstance(app).runtimeStatus();
            return redact(app, TaiRuntimeStatusText.full(app, status) + "\n\n" + status.toString(2));
        } catch (JSONException | RuntimeException e) {
            return null;
        }
    }

    private static void show(@NonNull Context context, @Nullable String body) {
        if (body == null) {
            AppNotice.show(context, R.string.termux_ai_runtime_action_failed, true);
            return;
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.termux_ai_runtime_logs_title)
            .setMessage(body)
            .setPositiveButton(R.string.termux_ai_dialog_copy, (d, which) -> copy(context, body))
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        Window window = dialog.getWindow();
        if (window != null) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }

    private static void copy(@NonNull Context context, @NonNull String text) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("Trmx Launcher", text));
        AppNotice.show(context, R.string.termux_ai_runtime_logs_copied, false);
    }

    @NonNull
    private static String redact(@NonNull Context context, @NonNull String body) {
        String redacted = body;
        try {
            JSONObject endpoint = LauncherCtlApiServer.getInstance().endpointSettings(context);
            String token = endpoint.optString("token", "");
            if (!token.isEmpty()) redacted = redacted.replace(token, TaiSettings.redactToken(token));
        } catch (JSONException ignored) {
        }
        String hfToken = new TaiSettings(context).getHuggingFaceToken();
        if (!hfToken.trim().isEmpty()) redacted = redacted.replace(hfToken, TaiSettings.redactToken(hfToken));
        try {
            redacted = TaiRemoteClient.redact(redacted, new TaiRemoteSettings(context).apiKeyToHide());
        } catch (RuntimeException ignored) {
            // The keystore is unavailable; the key cannot be in the text either way.
        }
        return redacted;
    }
}
