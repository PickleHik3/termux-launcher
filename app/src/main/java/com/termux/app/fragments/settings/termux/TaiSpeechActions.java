package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.ai.TaiModelCatalog;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiSpeechModels;
import com.termux.ai.TinyAsrLanguages;
import com.termux.app.notice.AppNotice;

import java.util.List;

/**
 * What the two speech-model screens share: the Model centre (which installs and deletes) and the
 * Dictation page (which chooses). Both describe a model the same way, so the wording lives once, here.
 */
final class TaiSpeechActions {
    private static final long BYTES_PER_GIB = 1024L * 1024L * 1024L;
    /** Small is recommended only on phones with this much RAM; below it the row says so. */
    static final long SMALL_MIN_MEMORY_BYTES = 8L * BYTES_PER_GIB;

    private TaiSpeechActions() {}

    static boolean isWhisper(@NonNull String modelId) {
        return modelId.startsWith("whisper-");
    }

    /** The Whisper Base model that runs on the GPU at full precision. */
    static boolean isGpuModel(@NonNull String modelId) {
        return com.termux.ai.TaiModelCatalog.WHISPER_BASE_GPU_ID.equals(modelId);
    }

    /** The one line the GPU model carries on this phone. */
    @NonNull
    static String gpuAdviceLine(@NonNull Context context, @NonNull com.termux.ai.TaiSpeechGpuAdvice.Advice advice) {
        switch (advice) {
            case NO_GPU: return context.getString(R.string.speech_gpu_advice_no_gpu);
            case RECOMMENDED: return context.getString(R.string.speech_gpu_advice_recommended);
            case SLOWER: return context.getString(R.string.speech_gpu_advice_slower);
            default: return context.getString(R.string.speech_gpu_advice_try);
        }
    }

    static boolean isSmall(@NonNull String modelId) {
        return modelId.startsWith("whisper-acft-small");
    }

    /**
     * The warning under Parakeet ({@code modelId}) on a phone below the entry's RAM tier (the same threshold
     * {@link com.termux.ai.TaiDeviceCapabilities#checkModelCapability} warns on), or null when the
     * phone is fine or its memory is unknown.
     */
    @Nullable
    static String parakeetRamWarning(@NonNull Context context, @NonNull String modelId, long deviceMemoryBytes) {
        TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(modelId);
        if (entry == null || entry.recommendedRamGb <= 0 || deviceMemoryBytes <= 0L) return null;
        if (deviceMemoryBytes >= entry.recommendedRamGb * BYTES_PER_GIB) return null;
        return context.getString(R.string.speech_model_engine_parakeet_ram_warning,
            TaiModelCentreRows.formatBytes(deviceMemoryBytes));
    }

    /** The first installed model other than {@code spec}: the one voice input falls back to. */
    @Nullable
    static TaiModelSpec nextAfter(@NonNull TaiModelSpec spec, @NonNull List<TaiModelSpec> installed) {
        for (TaiModelSpec other : installed) {
            if (!other.id.equals(spec.id)) return other;
        }
        return null;
    }

    /** What a finished download decided, as a one-line notice; nothing while it runs or when nothing was pending. */
    static void announce(@NonNull Context context, @NonNull TaiSpeechModels.Settlement settlement) {
        TaiSpeechModels.PendingDownload pending = settlement.pending;
        if (pending == null) return;
        TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(pending.modelId);
        String name = TaiSpeechModels.plainName(pending.modelId, entry == null ? pending.modelId : entry.displayName, null);
        switch (settlement.outcome) {
            case ACTIVATED:
                AppNotice.show(context, context.getString(R.string.speech_model_ready, name), false);
                break;
            case LANGUAGES_ADDED:
                AppNotice.show(context, context.getString(R.string.speech_languages_added,
                    TaiSpeechLanguagesSheet.names(context, TinyAsrLanguages.chosen(context))), false);
                break;
            case FAILED:
                AppNotice.show(context, context.getString(R.string.speech_model_failed_notice, name), true);
                break;
            case LANGUAGES_KEPT:
                AppNotice.show(context, context.getString(R.string.speech_languages_kept,
                    TaiSpeechLanguagesSheet.names(context, TinyAsrLanguages.chosen(context))), true);
                break;
            default:
                break;
        }
    }
}
