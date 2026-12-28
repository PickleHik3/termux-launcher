package com.termux.app.assistant.mood;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * The mood the model wrote at the end of its answer: up to two (emotion, strength) pairs from
 * {@code [[mood: happiness 0.6, calm 0.3]]}. Parsing is tolerant and never throws; a tag with no
 * valid pair is {@link #isEmpty() empty}. Pure; the emotion index is {@link #EMOTIONS}' order,
 * which is Kindalive's emotion order.
 */
public final class MoodTag {
    public static final int HAPPINESS = 0;
    public static final int EXCITEMENT = 1;
    public static final int ANGER = 2;
    public static final int CALM = 3;
    public static final int BONDING = 4;
    public static final int ANXIETY = 5;
    public static final int SADNESS = 6;
    public static final int EUPHORIA = 7;

    /** The emotion words, by index. */
    public static final String[] EMOTIONS = {
        "happiness", "excitement", "anger", "calm", "bonding", "anxiety", "sadness", "euphoria"};

    public static final int MAX_PAIRS = 2;
    /** The strength of a pair written without one. */
    public static final float DEFAULT_STRENGTH = 0.5f;

    static final String OPEN = "[[mood:";
    static final String CLOSE = "]]";

    public static final MoodTag NONE = new MoodTag(0, 0, 0f, 0, 0f);

    /** Number of valid pairs, 0 to {@link #MAX_PAIRS}. */
    public final int count;
    private final int emotion0;
    private final float strength0;
    private final int emotion1;
    private final float strength1;

    private MoodTag(int count, int emotion0, float strength0, int emotion1, float strength1) {
        this.count = count;
        this.emotion0 = emotion0;
        this.strength0 = strength0;
        this.emotion1 = emotion1;
        this.strength1 = strength1;
    }

    public boolean isEmpty() {
        return count == 0;
    }

    /** Emotion index of pair {@code i} (0 until {@link #count}). */
    public int emotion(int i) {
        return i == 0 ? emotion0 : emotion1;
    }

    /** Strength of pair {@code i}, in (0, 1]. */
    public float strength(int i) {
        return i == 0 ? strength0 : strength1;
    }

    /**
     * Reads a whole tag, brackets included. No valid pair, a missing {@code ]]} or a missing
     * {@code [[mood:} gives {@link #NONE}. Case and spaces are free; a strength is a decimal
     * ({@code 0.6}, {@code .6}) read as 1 when above 1; zero, a percentage, a word or an unknown
     * emotion skips the pair; pairs after the second valid one are ignored.
     */
    @NonNull
    public static MoodTag parse(@Nullable CharSequence tag) {
        if (tag == null) return NONE;
        String s = tag.toString().trim();
        if (s.length() < OPEN.length() + CLOSE.length()
            || !s.regionMatches(true, 0, OPEN, 0, OPEN.length())
            || !s.endsWith(CLOSE)) return NONE;
        String body = s.substring(OPEN.length(), s.length() - CLOSE.length());
        int count = 0;
        int e0 = 0;
        int e1 = 0;
        float s0 = 0f;
        float s1 = 0f;
        int from = 0;
        while (count < MAX_PAIRS && from <= body.length()) {
            int comma = body.indexOf(',', from);
            int to = comma < 0 ? body.length() : comma;
            String pair = body.substring(from, to).trim();
            from = to + 1;
            if (pair.isEmpty()) continue;
            // Some write "calm: 0.3" or "calm=0.3".
            pair = pair.replace(':', ' ').replace('=', ' ');
            int space = firstSpace(pair);
            String word = (space < 0 ? pair : pair.substring(0, space)).toLowerCase(Locale.ROOT);
            int emotion = indexOf(word);
            if (emotion < 0) continue;
            float strength = DEFAULT_STRENGTH;
            if (space >= 0) {
                String number = pair.substring(space).trim();
                if (!number.isEmpty()) {
                    strength = decimal(number);
                    if (Float.isNaN(strength)) continue;
                }
            }
            if (strength <= 0f) continue;
            if (strength > 1f) strength = 1f;
            if (count == 0) {
                e0 = emotion;
                s0 = strength;
            } else {
                e1 = emotion;
                s1 = strength;
            }
            count++;
        }
        return count == 0 ? NONE : new MoodTag(count, e0, s0, e1, s1);
    }

    private static int firstSpace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) return i;
        }
        return -1;
    }

    private static int indexOf(String word) {
        for (int i = 0; i < EMOTIONS.length; i++) {
            if (EMOTIONS[i].equals(word)) return i;
        }
        return -1;
    }

    /** {@code 12}, {@code 0.6}, {@code 1.} or {@code .6}; NaN for anything else. */
    private static float decimal(String s) {
        int digits = 0;
        boolean dot = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') digits++;
            else if (c == '.' && !dot) dot = true;
            else return Float.NaN;
        }
        if (digits == 0) return Float.NaN;
        try {
            return Float.parseFloat(s);
        } catch (NumberFormatException e) {
            return Float.NaN;
        }
    }
}
