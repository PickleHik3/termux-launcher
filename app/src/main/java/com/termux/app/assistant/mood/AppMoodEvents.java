package com.termux.app.assistant.mood;

import static com.termux.app.assistant.mood.MoodChemicals.ADRENALINE;
import static com.termux.app.assistant.mood.MoodChemicals.CORTISOL;
import static com.termux.app.assistant.mood.MoodChemicals.DOPAMINE;
import static com.termux.app.assistant.mood.MoodChemicals.ENDORPHINS;
import static com.termux.app.assistant.mood.MoodChemicals.SEROTONIN;

/**
 * What the app does moves the chemistry: each event is a small instant impulse with its own
 * source id, so repeats saturate. Events with no impulse (first word, stop, undo, not now) are
 * not listed. The caller advances the engine to now before applying an event.
 */
public final class AppMoodEvents {

    public static final int SEND = 0;
    public static final int ANSWER_DONE = 1;
    public static final int ERROR = 2;
    public static final int SETTING_APPLIED = 3;
    /** No matching setting, or the apply failed. */
    public static final int SETTING_FAILED = 4;

    // Per event: chemical, delta pairs. The event number is the saturation source id.
    private static final int[][] CHEMICALS = {
        {ADRENALINE},
        {DOPAMINE, ENDORPHINS},
        {CORTISOL, DOPAMINE, SEROTONIN},
        {DOPAMINE, ENDORPHINS},
        {CORTISOL, DOPAMINE, SEROTONIN},
    };

    private static final float[][] DELTAS = {
        {0.05f},
        {0.08f, 0.05f},
        // Enough to show as concern, and faded away within a few minutes on the page's clock.
        {0.30f, -0.15f, -0.15f},
        {0.25f, 0.15f},
        {0.20f, -0.10f, -0.10f},
    };

    private AppMoodEvents() {
    }

    /** Applies the event's impulses to the engine; an unknown event does nothing. */
    public static void apply(MoodEngine engine, int event) {
        if (event < 0 || event >= CHEMICALS.length) {
            return;
        }
        int[] chemicals = CHEMICALS[event];
        float[] deltas = DELTAS[event];
        double factor = engine.saturate(event);
        for (int i = 0; i < chemicals.length; i++) {
            engine.impulse(chemicals[i], (float) (deltas[i] * factor), 0f, MoodEngine.NO_SOURCE);
        }
    }
}
