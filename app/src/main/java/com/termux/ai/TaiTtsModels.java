package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * The speech-output models on the phone and which one speaks. Everything goes by the
 * {@code text_to_speech} capability, never by name, the way {@link TaiSpeechModels} does for
 * speech-to-text. The one that speaks is the pick on the Read aloud page; without one, KittenTTS when
 * it is installed, else what is.
 */
public final class TaiTtsModels {
    private TaiTtsModels() {}

    public static boolean isTtsModel(@NonNull TaiModelSpec spec) {
        return spec.capabilities.contains(TaiModelSpec.CAPABILITY_TEXT_TO_SPEECH);
    }

    /** Every readable speech-output model, downloads first then the registry (which wins on a shared id). */
    @NonNull
    public static List<TaiModelSpec> installed(@NonNull TaiModelStore store) {
        Map<String, TaiModelSpec> models = ModelAvailability.get(store.context()).models();
        List<TaiModelSpec> tts = new ArrayList<>();
        for (TaiModelSpec spec : models.values()) {
            if (isTtsModel(spec)) tts.add(spec);
        }
        return tts;
    }

    /** The model that speaks: the catalogue's KittenTTS entry when installed, else the first installed one. */
    @Nullable
    public static TaiModelSpec chooseActive(@NonNull Collection<TaiModelSpec> installed) {
        for (TaiModelSpec spec : installed) {
            if (TaiModelCatalog.KITTEN_TTS_NANO_ID.equals(spec.id)) return spec;
        }
        for (TaiModelSpec spec : installed) return spec;
        return null;
    }

    /**
     * The model that speaks: read aloud's {@link TaiFeaturePlan} (on the CPU, as every voice model
     * runs), and when it names none installed the {@link #chooseActive} rule over what is.
     */
    @Nullable
    public static TaiModelSpec resolveActive(@NonNull android.content.Context context, @NonNull TaiModelStore store) {
        List<TaiModelSpec> installed = installed(store);
        String resolved = TaiFeaturePlans.forContext(context).plan(TaiFunction.READ_ALOUD).modelId;
        if (resolved != null) {
            for (TaiModelSpec spec : installed) {
                if (resolved.equals(spec.id)) return spec;
            }
        }
        return chooseActive(installed);
    }

    /**
     * The model for a request that names {@code voice} and no model: the one that speaks, unless only
     * another installed one has that voice. So a script that asks for Rosie keeps hearing Rosie after
     * the user picks another model. An OpenAI alias is every model's, and stays with the one that speaks.
     */
    @Nullable
    static TaiModelSpec speaking(@NonNull android.content.Context context, @NonNull TaiModelStore store, @NonNull String voice) {
        return withVoice(resolveActive(context, store), installed(store), voice);
    }

    @Nullable
    static TaiModelSpec withVoice(@Nullable TaiModelSpec active, @NonNull Collection<TaiModelSpec> installed, @NonNull String voice) {
        if (active == null || voice.isEmpty() || TaiTtsVoices.of(active).canonical(voice) != null) return active;
        for (TaiModelSpec spec : installed) {
            if (TaiTtsVoices.of(spec).canonical(voice) != null) return spec;
        }
        return active;
    }
}
