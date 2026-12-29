package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.termux.R;
import com.termux.ai.SttAcceleratorChoices;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiSpeechModels;
import com.termux.app.fragments.settings.SegmentedPillPreference;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dictation page's rows about the speech model in use, under Advanced: the processor it runs on,
 * and how long it stays loaded (its window is set on the model's own page). Which model
 * that is, is chosen under "Runs on" ({@link TaiRunsOn}); these rows show only while a speech model
 * of this phone's takes dictation, and not while Android's service does.
 */
final class VoiceSpeechModelRows {
    static final String KEY_ACCELERATOR = "speech_model_accelerator";
    static final String KEY_IDLE_UNLOAD = "speech_model_idle_unload";

    private final PreferenceFragmentCompat fragment;

    VoiceSpeechModelRows(@NonNull PreferenceFragmentCompat fragment) {
        this.fragment = fragment;
    }

    /** Wires the rows; the page calls {@link #refresh} now and on every resume. */
    void bind(@NonNull Context context) {
        ListPreference idleUnload = fragment.findPreference(KEY_IDLE_UNLOAD);
        // A number of minutes the list does not offer (set through the API) still reads as what it is.
        if (idleUnload != null) idleUnload.setSummaryProvider(row -> idleUnloadLabel(((ListPreference) row).getValue()));
        refresh(context);
    }

    /** Applies whatever a finished download decided, then redraws the rows from the stored state. */
    void refresh(@NonNull Context context) {
        TaiSpeechActions.announce(context, TaiSpeechModels.settlePending(context));
        TaiModelSpec active = TaiSpeechModels.resolveActive(context);
        // A service (Android's, or the online model's) has no processor to choose and nothing to unload.
        boolean here = active != null && TaiSpeechModels.dictatesHere(context.getApplicationContext());
        SegmentedPillPreference accelerator = fragment.findPreference(KEY_ACCELERATOR);
        if (accelerator != null) {
            if (accelerator.isVisible() != here) accelerator.setVisible(here);
            if (here) bindAccelerator(context, accelerator, active);
        }
        Preference idleUnload = fragment.findPreference(KEY_IDLE_UNLOAD);
        if (idleUnload != null && idleUnload.isVisible() != here) idleUnload.setVisible(here);
    }

    // ---- processor ----

    /**
     * Offers the segments the model in use can run on (GPU only when {@link SttAcceleratorChoices}
     * says so) and re-reads the pill's value, which is the model's own pick.
     */
    private void bindAccelerator(@NonNull Context context, @NonNull SegmentedPillPreference pill, @NonNull TaiModelSpec active) {
        List<String> offered = SttAcceleratorChoices.options(SttAcceleratorChoices.deviceSupportsGpu(context),
            SttAcceleratorChoices.gpuFailure(context, active));
        String[] labels = fragment.getResources().getStringArray(R.array.speech_model_accelerator_entries);
        String[] values = fragment.getResources().getStringArray(R.array.speech_model_accelerator_values);
        List<String> shownValues = new ArrayList<>(values.length);
        List<CharSequence> shownLabels = new ArrayList<>(values.length);
        for (int i = 0; i < values.length && i < labels.length; i++) {
            if (!offered.contains(values[i])) continue;
            shownValues.add(values[i]);
            shownLabels.add(labels[i]);
        }
        pill.setSegments(shownValues.toArray(new String[0]), shownLabels.toArray(new CharSequence[0]));
        boolean gpu = shownValues.contains("gpu");
        // The GPU model is built for the GPU, so "may be slower" would be wrong for it.
        int hint = TaiSpeechActions.isGpuModel(active.id)
            ? R.string.speech_model_accelerator_hint_gpu_model : R.string.speech_model_accelerator_hint;
        pill.setSummary(gpu ? fragment.getString(hint) : null);
    }

    // ---- idle unload ----

    /** How long an idle speech model stays loaded, as the list words it; 0 keeps it until memory pressure evicts it. */
    @NonNull
    private String idleUnloadLabel(@Nullable String minutes) {
        String[] labels = fragment.getResources().getStringArray(R.array.termux_ai_stt_idle_unload_entries);
        String[] values = fragment.getResources().getStringArray(R.array.termux_ai_stt_idle_unload_values);
        for (int i = 0; i < values.length && i < labels.length; i++) {
            if (values[i].equals(minutes)) return labels[i];
        }
        boolean off = minutes == null || minutes.isEmpty() || "0".equals(minutes);
        return off ? fragment.getString(R.string.termux_ai_disabled) : fragment.getString(R.string.tai_override_minutes, minutes);
    }
}
