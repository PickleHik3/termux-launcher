package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.ai.TaiFailureText;
import com.termux.ai.TaiManager;
import com.termux.app.notice.AppNotice;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * The model in memory, for the Local model page's card: what it is doing, and the one action that
 * applies now, Stop (a load or a reply under way) or Unload. The status is an IPC to the runtime's
 * process, so it is asked for only while {@link #follow} was told a model is there.
 */
final class TaiLoadedModel {

    /** What the card shows; null while no model is in memory. */
    static final class Card {
        @NonNull final String modelId;
        /** "Model loaded · GPU · Unloads in 9m 40s". */
        @NonNull final String line;
        final boolean stop;
        /** False for the moment a stop is under way. */
        final boolean enabled;

        Card(@NonNull String modelId, @NonNull String line, boolean stop, boolean enabled) {
            this.modelId = modelId;
            this.line = line;
            this.stop = stop;
            this.enabled = enabled;
        }

        @NonNull
        String signature() {
            return modelId + "|" + line + "|" + stop + "|" + enabled;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TaiRuntimePoll poll;
    private final Runnable onChanged;
    @Nullable private String followed;
    @Nullable private Card card;

    TaiLoadedModel(@NonNull BooleanSupplier isAttached, @NonNull Runnable onChanged) {
        this.poll = new TaiRuntimePoll(isAttached);
        this.onChanged = onChanged;
    }

    @Nullable
    Card card() {
        return card;
    }

    /** {@code modelId} is in memory now, or null for none. */
    void follow(@NonNull Context context, @Nullable String modelId) {
        // A card kept from before stop() may be about a model that has left since.
        if (Objects.equals(modelId, followed) && (card != null) == (modelId != null)) return;
        followed = modelId;
        if (modelId == null) {
            poll.stop();
            show(null);
            return;
        }
        Context app = context.getApplicationContext();
        poll.start(app, status -> show(TaiRuntimeStatusText.card(app, status, modelId)));
    }

    /** The page is out of sight. */
    void stop() {
        followed = null;
        poll.stop();
    }

    void shutdown() {
        poll.shutdown();
    }

    @VisibleForTesting
    void show(@Nullable Card next) {
        if (Objects.equals(next == null ? null : next.signature(), card == null ? null : card.signature())) return;
        card = next;
        onChanged.run();
    }

    /** The card's button. */
    void act(@NonNull Context context) {
        Card now = card;
        if (now == null || !now.enabled) return;
        Context app = context.getApplicationContext();
        boolean stop = now.stop;
        poll.run(() -> {
            JSONObject result = null;
            try {
                result = stop ? TaiManager.getInstance(app).cancelRuntime() : TaiManager.getInstance(app).unloadModel();
            } catch (JSONException | RuntimeException ignored) {
                // Said as a failure below.
            }
            JSONObject answer = result;
            handler.post(() -> {
                say(context, answer, stop ? R.string.termux_ai_runtime_cancel_requested : R.string.termux_ai_runtime_unloaded);
                poll.refreshNow();
            });
        });
    }

    private static void say(@NonNull Context context, @Nullable JSONObject result, @StringRes int done) {
        if (result != null && result.optBoolean("loadCancellationRequested", false)) {
            AppNotice.show(context, R.string.termux_ai_runtime_cancel_requested, true);
        } else if (result != null && result.optBoolean("ok", false)) {
            AppNotice.show(context, done, false);
        } else {
            AppNotice.show(context, TaiFailureText.of(context, result, R.string.termux_ai_runtime_action_failed), true);
        }
    }
}
