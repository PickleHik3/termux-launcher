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
 * without a model. Dictation's list has Android's own speech service as one more choice, the online
 * model's service where that can turn speech into text, and no Automatic: its choice is a model,
 * the service or Android. One line is the one in use.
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
        ANDROID,
        /** Dictation by the online model's service: what is said is sent there. */
        ONLINE_SPEECH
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

    /** A speech service that is no model on the phone, as a choice for Dictation: Android's, or the online model's. */
    static final class Android {
        @NonNull final String title;
        @NonNull final String summary;
        /** This service takes dictation now. */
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
     * @param onlineSpeech the online model's service where it can take dictation; null where it cannot
     * @param inUse       for Dictation, the speech model a dictation would load now; null when none
     */
    @NonNull
    static List<Line> of(@NonNull TaiFunctionPickerModel.Model model, @NonNull TaiFunctionRows.Labels labels,
                         @Nullable String onlineTitle, @Nullable Android android, @Nullable Android onlineSpeech,
                         @Nullable String inUse) {
        boolean elsewhere = (android != null && android.inUse) || (onlineSpeech != null && onlineSpeech.inUse);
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
            boolean picked = android == null ? entry.selected : !elsewhere && entry.value.equals(inUse);
            out.add(new Line(Kind.PICK, entry.value, entry.title, summary, picked));
        }
        for (TaiFunctionPickerModel.Entry entry : model.entries(TaiFunctionPickerModel.Section.REMOTE)) {
            out.add(new Line(Kind.PICK, entry.value, onlineTitle != null ? onlineTitle : entry.title,
                labels.text(TaiFunctionRows.Msg.ONLINE), entry.selected));
        }
        if (onlineSpeech != null) {
            out.add(new Line(Kind.ONLINE_SPEECH, "", onlineSpeech.title, onlineSpeech.summary, onlineSpeech.inUse));
        }
        if (android != null) out.add(new Line(Kind.ANDROID, "", android.title, android.summary, android.inUse));
        for (TaiFunctionPickerModel.Entry entry : model.entries(TaiFunctionPickerModel.Section.WITHOUT)) {
            boolean rawText = model.function.withoutModel == TaiTierPolicy.WithoutModel.RAW_TEXT;
            out.add(new Line(Kind.PICK, entry.value, entry.title,
                rawText ? labels.text(TaiFunctionRows.Msg.RAW_TEXT_LINE) : "", entry.selected));
        }
        return out;
    }
}
