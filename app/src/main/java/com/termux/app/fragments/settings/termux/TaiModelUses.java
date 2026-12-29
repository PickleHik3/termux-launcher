package com.termux.app.fragments.settings.termux;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiFunctionModels.ModelInfo;
import com.termux.ai.TaiFunctionModels.Resolution;

import java.util.ArrayList;
import java.util.List;

/**
 * "Used for" on a model's own page: one switch per feature the model can serve. Pure rules; the page
 * draws them and writes a tap.
 *
 * <p>A switch is on when the user chose this model for the feature. A feature that runs on the model
 * because Automatic picked it is off and says so ({@link Use#automatic}): turning it on makes the
 * choice the user's, and nothing can be switched off that was never chosen. Dictation has no
 * Automatic: its switch is on while this model takes dictation, and off hands dictation to Android.
 */
final class TaiModelUses {
    private TaiModelUses() {}

    static final class Use {
        @NonNull final TaiFunction function;
        /** The user's choice for the feature is this model. */
        final boolean on;
        /** Not chosen, yet in use: Automatic loads this model for the feature now. */
        final boolean automatic;

        Use(@NonNull TaiFunction function, boolean on, boolean automatic) {
            this.function = function;
            this.on = on;
            this.automatic = automatic;
        }
    }

    /**
     * @param dictationModel the speech model a dictation loads now; null while Android's speech service
     *                       takes dictation, or no speech model is here
     */
    @NonNull
    static List<Use> of(@NonNull TaiFunctionModels models, @NonNull ModelInfo info, @Nullable String dictationModel) {
        List<Use> out = new ArrayList<>();
        String id = TaiFunctionRows.stripVision(info.id);
        for (TaiFunction function : TaiFunctionRows.servedBy(models.env(), info)) {
            if (function == TaiFunction.VOICE_TYPING) {
                out.add(new Use(function, id.equals(dictationModel), false));
                continue;
            }
            Resolution resolution = models.resolve(function);
            boolean here = resolution.modelId != null && id.equals(TaiFunctionRows.stripVision(resolution.modelId));
            boolean picked = here && resolution.source == TaiFunctionModels.Source.PICK;
            out.add(new Use(function, picked, here && !picked));
        }
        return out;
    }

    /**
     * What a tap on a feature's switch stores with {@link TaiFunctionModels#set}: this model when it
     * turns on, {@code ""} (Automatic) when it turns off. Not for Dictation, whose off is Android.
     */
    @NonNull
    static String pickAfterTap(@NonNull Use use, @NonNull String modelId) {
        return use.on ? "" : TaiFunctionRows.stripVision(modelId);
    }
}
