package com.termux.app.assistant.act;

import android.content.Context;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tells what a press does by what is written on it. No list of words is whole, so the model's own word counts as well:
 * whichever of the two says more is what the user is asked about.
 */
public final class Acts {
    /** A label this long is no button's; it is a message or a headline with such a word in it. */
    private static final int BUTTON_MOST = 48;
    private static final Pattern NAMED = Pattern.compile("(?:^| )(send|post|publish|submit|reply|call|dial|buy|pay|purchase|order|checkout|subscribe|"
        + "delete|remove|erase|discard|install|uninstall|allow|accept)(?: |$)");

    public final ActWords words;

    public Acts(@NonNull ActWords words) {
        this.words = words;
    }

    /** With the words the app brings. */
    @NonNull
    public static Acts of(@NonNull Context app) {
        try {
            return new Acts(new ActWords(new InputStreamReader(app.getAssets().open("assistant/act-words.txt"), StandardCharsets.UTF_8)));
        } catch (IOException e) {
            // Without them nothing would be asked about.
            throw new IllegalStateException(e);
        }
    }

    /** What something labelled {@code label} does, or else what its {@code id} in the program says; NONE when neither tells. */
    @NonNull
    public Effect named(@NonNull String label, @NonNull String id) {
        for (ActWords.Kind kind : new ActWords.Kind[] {ActWords.Kind.BUY, ActWords.Kind.DELETE, ActWords.Kind.CALL, ActWords.Kind.SEND, ActWords.Kind.SET}) {
            if (words.in(kind, label)) return effect(kind);
        }
        Matcher name = NAMED.matcher(spaced(id));
        if (!name.find()) return Effect.NONE;
        String verb = name.group(1);
        for (ActWords.Kind kind : ActWords.Kind.values()) if (words.in(kind, verb)) return effect(kind);
        return Effect.NONE;
    }

    /** What a dialog is about whose button says only Yes. */
    @NonNull
    public Effect about(@NonNull String all) {
        for (ActWords.Kind kind : new ActWords.Kind[] {ActWords.Kind.BUY, ActWords.Kind.DELETE, ActWords.Kind.CALL, ActWords.Kind.SEND}) {
            if (words.in(kind, all)) return effect(kind);
        }
        return Effect.NONE;
    }

    /** What the model says a step does: {@code does} in one word, and {@code what} it takes the thing for. */
    @NonNull
    public Effect said(@NonNull String does, @NonNull String what) {
        for (Object[] each : new Object[][] {{"send", Effect.SENDS}, {"call", Effect.CALLS}, {"buy", Effect.BUYS}, {"delete", Effect.DELETES}, {"set", Effect.SETS}}) {
            // Some write "sends".
            if (does.trim().toLowerCase(Locale.ROOT).startsWith((String) each[0])) return (Effect) each[1];
        }
        return named(shortened(what), "");
    }

    /** Whether a field called that is one whose Enter only looks something up. */
    public boolean looksUp(@NonNull String says, @NonNull String id) {
        return words.in(ActWords.Kind.SEARCH, says + " " + spaced(id));
    }

    /** What is typed, in one line with its breaks marked: a step's line shows no more than the first of what it says. */
    @NonNull
    public static String inOneLine(@NonNull String typed) {
        return typed.trim().replaceAll("\\s*\\n\\s*", " ↵ ");
    }

    /** {@code label}, or "" for one too long to be a button's. */
    @NonNull
    public static String shortened(@NonNull String label) {
        return label.length() <= BUTTON_MOST ? label : "";
    }

    /** {@code sendMessageButton} and {@code send_message_btn} as words. */
    @NonNull
    private static String spaced(@NonNull String id) {
        return id.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replaceAll("[^A-Za-z0-9]+", " ").toLowerCase(Locale.ROOT).trim();
    }

    @NonNull
    private static Effect effect(@NonNull ActWords.Kind kind) {
        switch (kind) {
            case SEND: return Effect.SENDS;
            case CALL: return Effect.CALLS;
            case BUY: return Effect.BUYS;
            case DELETE: return Effect.DELETES;
            case SET: return Effect.SETS;
            default: return Effect.NONE;
        }
    }
}
