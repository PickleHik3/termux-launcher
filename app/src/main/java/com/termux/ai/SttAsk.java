package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** What one transcription is asked besides its sound; an engine takes what it understands. */
public final class SttAsk {
    /** The languages TinyASR listens for, as {@link TinyAsrPacks.Voice}s; the app process fills them in. */
    public static final String REQUEST_VOICES = "_voices";
    /** The voice of the phrase before, which this one is a little likelier to be in. */
    public static final String REQUEST_AFTER = "_after";
    /** The user's own words. */
    static final String REQUEST_WORDS = "_words";
    /** In TinyASR's answer: the voice it heard. */
    public static final String RESPONSE_VOICE = "voice";

    /** The language to hear, or null for the engine to find it or go by {@link #languageHint}. */
    @Nullable final String language;
    @Nullable final String languageHint;
    /** The vocabulary line Whisper goes on from. */
    @Nullable final String prompt;
    @NonNull final List<TinyAsrPacks.Voice> voices = new ArrayList<>();
    @NonNull final List<String> words = new ArrayList<>();
    @Nullable final TinyAsrPacks.Voice after;

    SttAsk(@Nullable String language, @Nullable String languageHint, @Nullable String prompt) {
        this(language, languageHint, prompt, null);
    }

    private SttAsk(@Nullable String language, @Nullable String languageHint, @Nullable String prompt,
                   @Nullable TinyAsrPacks.Voice after) {
        this.language = language;
        this.languageHint = languageHint;
        this.prompt = prompt;
        this.after = after;
    }

    @NonNull
    static SttAsk of(@NonNull JSONObject request, @Nullable String language, @Nullable String languageHint,
                     @Nullable String prompt) {
        SttAsk ask = new SttAsk(language, languageHint, prompt, TinyAsrPacks.Voice.parse(request.optString(REQUEST_AFTER, null)));
        for (String voice : strings(request.optJSONArray(REQUEST_VOICES))) {
            TinyAsrPacks.Voice parsed = TinyAsrPacks.Voice.parse(voice);
            if (parsed != null) ask.voices.add(parsed);
        }
        ask.words.addAll(strings(request.optJSONArray(REQUEST_WORDS)));
        return ask;
    }

    @NonNull
    private static List<String> strings(@Nullable JSONArray array) {
        List<String> out = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) out.add(array.optString(i, ""));
        return out;
    }
}
