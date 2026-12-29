package com.termux.app.fragments.settings.termux;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiFeaturePlan;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiTierPolicy;

import java.util.ArrayList;
import java.util.List;

/**
 * What a feature's page lists under "Runs on": Automatic with what it would use now, the models on
 * this phone that can run the feature, the online model once it is set up, and what the feature does
 * without a model. Dictation's list has Android's own speech service as one more choice and no
 * Automatic: its choice is a model or Android. One line is the one in use.
 *
 * <p>Which models qualify, and which is picked, is {@link TaiFunctionPickerModel}'s to say; this
 * turns it into the page's lines. Pure: {@link TaiRunsOn} draws them and stores a tap.
 */
final class TaiRunsOnLines {
    private TaiRunsOnLines() {}

    /** What a tap on a line stores. */
    enum Kind {
        /** {@link Line#value} with {@link com.termux.ai.TaiFunctionModels#set}. */
        PICK,
        /** Dictation by Android's speech service. */
        ANDROID
    }

    static final class Line {
        @NonNull final Kind kind;
        /** {@code ""} for Automatic, a model id, {@code remote/<id>} or {@code off}. */
        @NonNull final String value;
        @NonNull final String title;
        /** Where it is and how it fits; may be empty, may hold a second line. */
        @NonNull final String summary;
        final boolean picked;

        Line(@NonNull Kind kind, @NonNull String value, @NonNull String title, @NonNull String summary, boolean picked) {
            this.kind = kind;
            this.value = value;
            this.title = title;
            this.summary = summary;
            this.picked = picked;
        }
    }

    /** Android's speech service as a choice, for Dictation. */
    static final class Android {
        @NonNull final String title;
        @NonNull final String summary;
        /** Android's service takes dictation now. */
        final boolean inUse;

        Android(@NonNull String title, @NonNull String summary, boolean inUse) {
            this.title = title;
            this.summary = summary;
            this.inUse = inUse;
        }
    }

    /**
     * @param onlineTitle the online model as Settings › AI names it ("Groq · gpt-oss-120b"); null to
     *                    use the picker's own words
     * @param android     Android's speech service, for Dictation; null for every other feature
     * @param inUse       for Dictation, the speech model a dictation would load now; null when none
     */
    @NonNull
    static List<Line> of(@NonNull TaiFunctionPickerModel.Model model, @NonNull TaiFunctionRows.Labels labels,
                         @Nullable String onlineTitle, @Nullable Android android, @Nullable String inUse) {
        List<Line> out = new ArrayList<>();
        if (android == null) {
            for (TaiFunctionPickerModel.Entry entry : model.entries(TaiFunctionPickerModel.Section.AUTOMATIC)) {
                // With nothing to load, it says what is missing, in the words Settings › AI has for it.
                String loads = !entry.detail.isEmpty() ? entry.detail : labels.text(
                    model.function == TaiFunction.READ_ALOUD ? TaiFunctionRows.Msg.NEEDS_VOICE : TaiFunctionRows.Msg.NEEDS_MODEL);
                out.add(new Line(Kind.PICK, "", labels.text(TaiFunctionRows.Msg.AUTOMATIC_BARE), loads, entry.selected));
            }
        }
        for (TaiFunctionPickerModel.Entry entry : model.entries(TaiFunctionPickerModel.Section.ON_PHONE)) {
            String summary = labels.text(TaiFunctionRows.Msg.LOCAL);
            if (!entry.detail.isEmpty()) summary = summary + " · " + entry.detail;
            if (entry.warnBackground) summary = summary + "\n" + labels.text(TaiFunctionRows.Msg.BACKGROUND_WARNING);
            // Dictation has no Automatic to tick: the tick stands on the model a dictation loads.
            boolean picked = android == null ? entry.selected : !android.inUse && entry.value.equals(inUse);
            out.add(new Line(Kind.PICK, entry.value, entry.title, summary, picked));
        }
        for (TaiFunctionPickerModel.Entry entry : model.entries(TaiFunctionPickerModel.Section.REMOTE)) {
            out.add(new Line(Kind.PICK, entry.value, onlineTitle != null ? onlineTitle : entry.title,
                labels.text(TaiFunctionRows.Msg.ONLINE), entry.selected));
        }
        if (android != null) out.add(new Line(Kind.ANDROID, "", android.title, android.summary, android.inUse));
        for (TaiFunctionPickerModel.Entry entry : model.entries(TaiFunctionPickerModel.Section.WITHOUT)) {
            boolean rawText = model.function.withoutModel == TaiTierPolicy.WithoutModel.RAW_TEXT;
            out.add(new Line(Kind.PICK, entry.value, entry.title,
                rawText ? labels.text(TaiFunctionRows.Msg.RAW_TEXT_LINE) : "", entry.selected));
        }
        return out;
    }

    // ------------------------------------------------------------------------------- processor

    /**
     * The processors a chat feature's page offers: CPU and GPU where the phone has a GPU path, nothing
     * otherwise, as the CPU would be the only choice. There is no Auto to offer: an empty stored pick
     * means the tier's default, which the page shows as what it is.
     */
    @NonNull
    static List<String> processors(@NonNull TaiFunction function, @NonNull TaiFeaturePlan plan,
                                   @NonNull TaiTierPolicy.Env env) {
        List<String> values = new ArrayList<>(2);
        // A model of this phone's has to run the feature for the processor to have a say.
        if (!function.usesChatModel() || TaiFunctionRows.runsOn(plan) != TaiFunctionRows.RunsOn.LOCAL) return values;
        if (TaiTierPolicy.gpuOffered(env)) {
            values.add(TaiTierPolicy.ACCEL_CPU);
            values.add(TaiTierPolicy.ACCEL_GPU);
        }
        return values;
    }

    /** The processor to show as chosen: the plan's ({@code gpu} or {@code cpu}), else the tier's default. */
    @NonNull
    static String shownProcessor(@Nullable String planAccelerator, @NonNull TaiTierPolicy.Env env) {
        if (TaiTierPolicy.ACCEL_GPU.equals(planAccelerator) || TaiTierPolicy.ACCEL_CPU.equals(planAccelerator)) {
            return planAccelerator;
        }
        return TaiTierPolicy.defaultAccelerator(env);
    }
}
