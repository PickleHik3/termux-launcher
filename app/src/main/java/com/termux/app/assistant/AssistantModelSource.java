package com.termux.app.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.ModelAvailability;
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiFunction;

/**
 * The real {@link AssistantModelStatus.Source}: a thin view over {@link ModelAvailability}, which
 * owns the downloaded list, the runtime presence and the download records. It keeps no cache.
 * Read from the poller's thread, never the main one.
 */
final class AssistantModelSource implements AssistantModelStatus.Source {
    private final ModelAvailability availability;

    AssistantModelSource(@NonNull Context context) {
        availability = ModelAvailability.get(context.getApplicationContext());
    }

    @NonNull
    @Override
    public String defaultModelId() {
        return availability.defaultModelId();
    }

    @Nullable
    @Override
    public AssistantModelStatus.RemotePick remote() {
        ModelAvailability.FeatureModel model = availability.forFeature(TaiFunction.ASSISTANT);
        boolean ready = model.state == ModelAvailability.State.REMOTE_READY;
        if (!ready && model.state != ModelAvailability.State.REMOTE_NOT_SET_UP) return null;
        return new AssistantModelStatus.RemotePick(model.modelId == null ? "" : model.modelId, ready);
    }

    @NonNull
    @Override
    public ModelAvailability.State stateOf(@NonNull String modelId) {
        return availability.stateOf(modelId);
    }

    @Nullable
    @Override
    public AssistantModelStatus.Download download(@NonNull String modelId) {
        TaiDownloadHub.Snapshot record = availability.download(modelId);
        if (record == null) return null;
        return new AssistantModelStatus.Download(record.isLive() || record.isPaused(), record.bytesRead,
            record.totalBytes, waitsForUser(record.isPaused(), record.pausedReason));
    }

    /**
     * A paused download that goes on only when the user acts: paused by them, or for want of room.
     * A pause for the network, the app closing or another download's turn resumes by itself.
     */
    static boolean waitsForUser(boolean paused, @Nullable String reason) {
        return paused && (com.termux.ai.TaiModelStore.PAUSED_USER.equals(reason)
            || com.termux.ai.TaiModelStore.PAUSED_NO_SPACE.equals(reason));
    }

    @NonNull
    @Override
    public Runnable subscribe(@NonNull Runnable onChange) {
        // addListener and removeListener belong to the main thread; the poller's caller may not be on it.
        final ModelAvailability.Listener listener = onChange::run;
        final Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> availability.addListener(listener));
        return () -> main.post(() -> availability.removeListener(listener));
    }
}
