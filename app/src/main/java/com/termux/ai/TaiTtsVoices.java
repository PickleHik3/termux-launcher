package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The voices of one speech-output model ({@link #KITTEN}, {@link #PHONON}; {@link #of} finds a model's)
 * and the rules for naming one in a request. Each model offers four and remembers the user's pick
 * under a key of its own, so going from one model to the other and back changes neither. OpenAI's
 * voice names are accepted as aliases, because OpenAI clients send {@code alloy} when the caller never
 * picked a voice, and refusing that would make every stock client fail on its first request.
 *
 * <p>KittenTTS nano 0.8's {@code voices.npz} holds eight voices; the other four (Bella, Luna, Kiki,
 * Leo) are deliberately not offered, so a request that names them is refused like any other unknown
 * voice. Phonon's come from Gradium's catalogue of some forty English ones.
 */
public final class TaiTtsVoices {
    static final String BRUNO = "Bruno";
    static final String HUGO = "Hugo";
    static final String JASPER = "Jasper";
    static final String ROSIE = "Rosie";
    static final String EDWIN = "Edwin";
    static final String FREYA = "Freya";
    static final String HARPER = "Harper";
    static final String MILES = "Miles";

    public static final TaiTtsVoices KITTEN = new TaiTtsVoices(TaiSettings.KEY_TTS_VOICE, JASPER,
        new String[] {BRUNO, HUGO, JASPER, ROSIE}, JASPER, BRUNO, HUGO, ROSIE);
    public static final TaiTtsVoices PHONON = new TaiTtsVoices(TaiSettings.KEY_TTS_VOICE_PHONON, FREYA,
        new String[] {EDWIN, FREYA, HARPER, MILES}, FREYA, MILES, EDWIN, HARPER);

    public static final float DEFAULT_SPEED = 1.0f;
    public static final float MIN_SPEED = 0.5f;
    public static final float MAX_SPEED = 2.0f;

    private static final Map<String, String> NPY_KEYS;

    static {
        HashMap<String, String> keys = new HashMap<>();
        keys.put(JASPER, "expr-voice-2-m");
        keys.put(BRUNO, "expr-voice-3-m");
        keys.put(HUGO, "expr-voice-4-m");
        keys.put(ROSIE, "expr-voice-4-f");
        NPY_KEYS = Collections.unmodifiableMap(keys);
    }

    /** Where {@link TaiSettings} keeps the voice picked for this model. */
    @NonNull final String settingKey;
    /** The voice until the user picks one. */
    @NonNull public final String defaultVoice;
    private final String[] names;
    private final Map<String, String> openAiAliases;

    /** The last four are the voices OpenAI's neutral, deep, British and female names mean here. */
    private TaiTtsVoices(@NonNull String settingKey, @NonNull String defaultVoice, @NonNull String[] names,
                         @NonNull String neutral, @NonNull String deep, @NonNull String british, @NonNull String female) {
        this.settingKey = settingKey;
        this.defaultVoice = defaultVoice;
        this.names = names;
        HashMap<String, String> aliases = new HashMap<>();
        for (String name : new String[] {"alloy", "sage", "verse"}) aliases.put(name, neutral);
        for (String name : new String[] {"echo", "onyx", "ballad"}) aliases.put(name, deep);
        for (String name : new String[] {"fable", "ash"}) aliases.put(name, british);
        for (String name : new String[] {"nova", "shimmer", "coral"}) aliases.put(name, female);
        openAiAliases = Collections.unmodifiableMap(aliases);
    }

    /** The voices {@code model} speaks with; KittenTTS's for none, the model a first download gets. */
    @NonNull
    public static TaiTtsVoices of(@Nullable TaiModelSpec model) {
        return model != null && PhononTtsRuntime.ARCHITECTURE.equalsIgnoreCase(model.architecture) ? PHONON : KITTEN;
    }

    /** The names, in the order they are listed in. */
    @NonNull
    public String[] names() {
        return names.clone();
    }

    /** "Bruno, Hugo, Jasper or Rosie". */
    @NonNull
    String sentence() {
        StringBuilder out = new StringBuilder(names[0]);
        for (int i = 1; i < names.length; i++) out.append(i == names.length - 1 ? " or " : ", ").append(names[i]);
        return out.toString();
    }

    /**
     * The voice a request names: one of {@link #names} in any case, an OpenAI alias, or
     * {@code fallback} when the request names none. {@code null} means this model has no such voice.
     */
    @Nullable
    public String resolve(@Nullable String requested, @NonNull String fallback) {
        if (requested == null || requested.trim().isEmpty()) {
            String stored = canonical(fallback);
            return stored != null ? stored : defaultVoice;
        }
        String canonical = canonical(requested);
        if (canonical != null) return canonical;
        return openAiAliases.get(requested.trim().toLowerCase(Locale.ROOT));
    }

    /** One of the offered voices by name, case-insensitively; {@code null} otherwise. */
    @Nullable
    public String canonical(@Nullable String name) {
        if (name == null) return null;
        String wanted = name.trim();
        for (String voice : names) {
            if (voice.equalsIgnoreCase(wanted)) return voice;
        }
        return null;
    }

    /** KittenTTS: the entry in {@code voices.npz} (without {@code .npy}) that holds this voice's style rows. */
    @NonNull
    static String npyKey(@NonNull String voice) {
        String key = NPY_KEYS.get(voice);
        if (key == null) throw new IllegalArgumentException("Not an offered voice: " + voice);
        return key;
    }

    /**
     * KittenTTS: the voice's speed prior from the model repo's {@code say.py}. The model was tuned to
     * speak at {@code 0.8} (Hugo {@code 0.9}) of its raw rate, and the user's speed multiplies that
     * rather than replacing it, so 1.0 always means "the voice as its authors meant it".
     */
    static float speedPrior(@NonNull String voice) {
        return HUGO.equals(voice) ? 0.9f : 0.8f;
    }

    /** A requested speed inside what the model can say intelligibly; NaN and non-positive read as normal. */
    public static float clampSpeed(double speed) {
        if (Double.isNaN(speed) || speed <= 0.0) return DEFAULT_SPEED;
        return (float) Math.max(MIN_SPEED, Math.min(MAX_SPEED, speed));
    }
}
