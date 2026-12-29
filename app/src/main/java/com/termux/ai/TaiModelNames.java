package com.termux.ai;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What an online model is called on screen: "Fable 5.2" for {@code claude-fable-5.2}. Made from the
 * id alone, since most services give nothing else, so one model has one name wherever it is served.
 * What the id says of the way there (a provider, a region, a release date) is left out; two models of
 * a list that would then be called the same keep it ({@link #of(List)}). Pure.
 */
public final class TaiModelNames {
    private TaiModelNames() {
    }

    /** {@code us.anthropic.}, {@code global.openai.}, {@code moonshotai.}: where a cloud gets the model. */
    private static final Pattern PLACE = Pattern.compile("^(?:(?:us-gov|us|eu|apac|global|in|jp|au|ca)\\.)?[a-z][a-z0-9-]*[a-z]\\.(?=[a-z])",
        Pattern.CASE_INSENSITIVE);
    /** {@code .gguf}, {@code .Q4_K_M.gguf}: a server of the user's own may name a model by its file. */
    private static final Pattern FILE = Pattern.compile("(?:[-.](?:i?q\\d\\w*|b?f(?:16|32)))?\\.(?:gguf|ggml|safetensors|onnx|bin|task|litertlm)$");
    /** A day: {@code -20251001}, {@code @20251001}, {@code -2024-08-06}; and a cloud's own {@code -v1:0}. */
    private static final Pattern RELEASE = Pattern.compile("[-@](?:20\\d{6}|20\\d\\d-\\d\\d-\\d\\d)(?=$|[-:@])|-v1$|-v\\d+:\\d+$");
    /** {@code 4-5} and {@code 4p1}, where a version could not carry its point. */
    private static final Pattern SPLIT_VERSION = Pattern.compile("(?<=[-a-z])(\\d{1,2})(?:p|-)(\\d)(?=$|-)");
    private static final Pattern OLD_CLAUDE = Pattern.compile("^(\\d(?:\\.\\d)?)-(opus|sonnet|haiku)(?=$|-)");
    /** A size, a mixture's active size or a context: {@code 30b}, {@code a3b}, {@code 256k}, {@code e2b}. */
    private static final Pattern SIZE = Pattern.compile("[ae]?\\d+(?:\\.\\d+)?[bkmte]");
    private static final Pattern LETTER_VERSION = Pattern.compile("[a-z]\\d+(?:\\.\\d+)*");

    private static final Map<String, String> WORDS = new HashMap<>();

    static {
        for (String[] word : new String[][]{{"deepseek", "DeepSeek"}, {"minimax", "MiniMax"}, {"mimo", "MiMo"},
            {"openai", "OpenAI"}, {"chatgpt", "ChatGPT"}, {"it", "IT"}}) WORDS.put(word[0], word[1]);
        for (String word : new String[]{"gpt", "glm", "oss", "vl", "ai", "tts", "lfm", "moe", "hd", "ocr", "us"}) {
            WORDS.put(word, word.toUpperCase(Locale.ROOT));
        }
    }

    /** The name of {@code id}; the id itself when nothing of it would be left. */
    @NonNull
    public static String of(@NonNull String id) {
        String rest = RELEASE.matcher(served(id)).replaceAll("");
        // What a router says of the way it is served: ":free", ":latest".
        String way = "";
        int colon = rest.indexOf(':');
        if (colon > 0) {
            way = rest.substring(colon + 1);
            rest = rest.substring(0, colon);
        }
        if (rest.endsWith("-latest") && rest.indexOf('-') < rest.length() - 7) rest = rest.substring(0, rest.length() - 7);
        if ("latest".equals(way)) way = "";
        // The makers name an o3 in small letters.
        if (rest.matches("o\\d(-.*)?")) return rest;
        rest = SPLIT_VERSION.matcher(rest).replaceAll("$1.$2");
        if (rest.startsWith("claude-")) rest = OLD_CLAUDE.matcher(rest.substring(7)).replaceFirst("$2-$1");
        StringBuilder name = new StringBuilder();
        String before = "";
        for (String word : (way.isEmpty() ? rest : rest + "-" + way).split("[-_ ]+")) {
            if (word.isEmpty()) continue;
            // GPT-5.6, GLM-5.2: written so by their makers.
            boolean joined = (before.equals("gpt") || before.equals("glm")) && (Character.isDigit(word.charAt(0)) || word.equals("oss"));
            if (name.length() > 0) name.append(joined ? '-' : ' ');
            name.append(word(word));
            before = word;
        }
        return name.length() == 0 ? id : name.toString();
    }

    /** The names of a service's list, in its order: no two the same, unless the ids are. */
    @NonNull
    public static List<String> of(@NonNull List<String> ids) {
        List<String> names = new ArrayList<>();
        for (String id : ids) names.add(of(id));
        List<String> told = new ArrayList<>(names);
        for (int i = 0; i < names.size(); i++) {
            if (Collections.frequency(names, names.get(i)) > 1) told.set(i, ids.get(i));
        }
        return told;
    }

    /** The id without who serves it. */
    @NonNull
    private static String served(@NonNull String id) {
        String rest = id.trim().toLowerCase(Locale.ROOT);
        rest = FILE.matcher(rest.substring(rest.lastIndexOf('/') + 1)).replaceFirst("");
        Matcher place = PLACE.matcher(rest);
        return place.find() ? rest.substring(place.end()) : rest;
    }

    @NonNull
    private static String word(@NonNull String word) {
        String known = WORDS.get(word);
        if (known != null) return known;
        if (SIZE.matcher(word).matches() || LETTER_VERSION.matcher(word).matches()) return word.toUpperCase(Locale.ROOT);
        return Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }
}
