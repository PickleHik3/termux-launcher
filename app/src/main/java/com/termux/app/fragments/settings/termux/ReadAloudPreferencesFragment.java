package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.termux.R;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiModelStore;
import com.termux.ai.TaiReadAloud;
import com.termux.ai.TaiSettings;
import com.termux.ai.TaiTtsModels;
import com.termux.ai.TaiTtsVoices;
import com.termux.app.notice.AppNotice;

/**
 * Settings › AI › Read aloud: the voice model it runs on, then the voice and speed Read aloud,
 * {@code tai speak} and the API use when a request names none, and a sample to hear them. A voice
 * model is added from the list's "Add a model".
 */
@Keep
public class ReadAloudPreferencesFragment extends TaiFeaturePageFragment {
    private static final String KEY_OUTPUT_VOICE = "speech_output_voice";
    private static final String KEY_OUTPUT_SPEED = "speech_output_speed";
    private static final String KEY_OUTPUT_SAMPLE = "speech_output_sample";
    /** The speeds offered: a few steps either side of the voice's own pace, inside what stays clear. */
    private static final float[] OUTPUT_SPEEDS = {0.75f, 0.9f, 1.0f, 1.15f, 1.3f, 1.5f, 1.75f};

    /** Whether the sample this screen started is still playing, so the row can offer to stop it. */
    private boolean samplePlaying;

    @NonNull
    @Override
    protected TaiFunction feature() {
        return TaiFunction.READ_ALOUD;
    }

    @Override
    protected int xml() {
        return R.xml.read_aloud_preferences;
    }

    @Override
    protected int titleRes() {
        return R.string.read_aloud_title;
    }

    @Override
    protected void bind(@NonNull Context context) {
        ListPreference voice = findPreference(KEY_OUTPUT_VOICE);
        if (voice != null) {
            voice.setOnPreferenceChangeListener((row, value) -> {
                new TaiSettings(context).setTtsVoice(voices(context), String.valueOf(value));
                return true;
            });
        }
        ListPreference speed = findPreference(KEY_OUTPUT_SPEED);
        if (speed != null) {
            String[] labels = new String[OUTPUT_SPEEDS.length];
            String[] values = new String[OUTPUT_SPEEDS.length];
            for (int i = 0; i < OUTPUT_SPEEDS.length; i++) {
                values[i] = speedLabel(OUTPUT_SPEEDS[i]);
                labels[i] = getString(R.string.tai_fn_speed_value, values[i]);
            }
            speed.setEntries(labels);
            speed.setEntryValues(values);
            speed.setOnPreferenceChangeListener((row, value) -> {
                new TaiSettings(context).setTtsSpeed(Float.parseFloat(String.valueOf(value)));
                return true;
            });
        }
        Preference sample = findPreference(KEY_OUTPUT_SAMPLE);
        if (sample != null) sample.setOnPreferenceClickListener(preference -> {
            toggleSample(context);
            return true;
        });
    }

    /** Redraws the rows from the stored voice and speed and whether a voice model is installed. */
    @Override
    protected void refresh(@NonNull Context context) {
        TaiSettings settings = new TaiSettings(context);
        ListPreference voice = findPreference(KEY_OUTPUT_VOICE);
        if (voice != null) {
            // Which ones there are goes by the model picked above.
            TaiTtsVoices voices = voices(context);
            voice.setEntries(voices.names());
            voice.setEntryValues(voices.names());
            voice.setValue(settings.getTtsVoice(voices));
        }
        ListPreference speed = findPreference(KEY_OUTPUT_SPEED);
        if (speed != null) speed.setValue(speedLabel(nearestSpeed(settings.getTtsSpeed())));
        Preference sample = findPreference(KEY_OUTPUT_SAMPLE);
        if (sample != null) {
            // Without a voice model there is nothing to hear: the row says so and adds one.
            boolean installed = TaiTtsModels.resolveActive(context, new TaiModelStore(context)) != null;
            sample.setSummary(samplePlaying ? R.string.speech_output_sample_playing
                : installed ? R.string.speech_output_sample_summary : R.string.speech_output_missing_summary);
        }
    }

    /** The voices of the model Read aloud runs on now. */
    @NonNull
    private static TaiTtsVoices voices(@NonNull Context context) {
        return TaiTtsVoices.of(TaiTtsModels.resolveActive(context, new TaiModelStore(context)));
    }

    /** The offered speed closest to a stored one, which a request or an older version may have set freely. */
    private static float nearestSpeed(float stored) {
        float nearest = OUTPUT_SPEEDS[0];
        for (float each : OUTPUT_SPEEDS) {
            if (Math.abs(each - stored) < Math.abs(nearest - stored)) nearest = each;
        }
        return nearest;
    }

    /** Plays the sample in the chosen voice and speed, or stops the one playing. */
    private void toggleSample(@NonNull Context context) {
        if (samplePlaying) {
            TaiReadAloud.stop(context);
            return;
        }
        if (TaiTtsModels.resolveActive(context, new TaiModelStore(context)) == null) {
            TaiModelCentreFragment.open(getActivity(), TaiModelCentreFragment.SEGMENT_GET);
            return;
        }
        TaiSettings settings = new TaiSettings(context);
        String voice = settings.getTtsVoice(voices(context));
        samplePlaying = true;
        refresh(context);
        TaiReadAloud.speak(context, getString(R.string.speech_output_sample_text, voice), voice, settings.getTtsSpeed(), error -> {
            samplePlaying = false;
            Context current = getContext();
            if (current == null || !isAdded()) return;
            if (error != null) AppNotice.show(current, error, true);
            refresh(current);
        });
    }

    @NonNull
    private static String speedLabel(float speed) {
        String text = String.format(java.util.Locale.US, "%.2f", speed);
        while (text.endsWith("0")) text = text.substring(0, text.length() - 1);
        return text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
    }
}
