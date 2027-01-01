// Ported for Termux Launcher from TinyAsr.kt of github.com/john-rocky/LiteRT-Models (tinyasr), Apache License 2.0.
// See THIRD_PARTY_NOTICES.md.
package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A TinyASR language pack's {@code config.json} and {@code tokens.json}: the languages it hears, its
 * text pieces, and which pieces each language may write. The pieces are laid out as {@code shared}
 * ones, then a block of {@code lang_size} per language; a language writes the shared pieces, its own
 * block and (unless the pack says otherwise) the first language's, and never a letter that only
 * another language of the pack owns.
 */
final class TinyAsrPack {
    static final String CONFIG_FILE = "config.json";
    static final String TOKENS_FILE = "tokens.json";
    /** The piece that marks a change of language; it is never text. */
    static final int LANGUAGE_MARK = 12;
    private static final char WORD_START = '▁';

    @NonNull final String[] languages;
    /** How many pieces back the decoder looks. */
    final int context;
    @NonNull private final String[] pieces;
    private final int shared;
    private final int block;
    private final boolean firstBlockForAll;
    @NonNull private final JSONObject text;
    @NonNull private final int[][] allowed;

    TinyAsrPack(@NonNull JSONObject config, @NonNull JSONArray tokens) throws JSONException {
        JSONObject runtime = config.getJSONObject("runtime_config");
        text = config.getJSONObject("text_config");
        context = runtime.getInt("context");
        shared = runtime.getInt("shared");
        block = runtime.getInt("lang_size");
        firstBlockForAll = runtime.optInt("first_block_all", 1) != 0;
        languages = new String[runtime.getInt("n_langs")];
        for (int i = 0; i < languages.length; i++) languages[i] = text.getString("lang." + i);
        pieces = new String[tokens.length()];
        for (int i = 0; i < pieces.length; i++) pieces[i] = tokens.getString(i);
        allowed = new int[languages.length][];
    }

    /** The pack whose files' names begin with {@code prefix} in {@code dir}. */
    @NonNull
    static TinyAsrPack fromDirectory(@NonNull File dir, @NonNull String prefix) throws IOException, JSONException {
        return new TinyAsrPack(new JSONObject(read(new File(dir, prefix + CONFIG_FILE))),
            new JSONArray(read(new File(dir, prefix + TOKENS_FILE))));
    }

    @NonNull
    private static String read(@NonNull File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /**
     * The pack's language for a code such as {@code en}, {@code pt-BR} or {@code ar-EG}: the same code,
     * then the same language without its region; -1 when the pack does not hear it.
     */
    int languageIndex(@Nullable String code) {
        if (code == null || code.trim().isEmpty()) return -1;
        String wanted = code.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        for (int i = 0; i < languages.length; i++) {
            if (languages[i].toLowerCase(Locale.ROOT).equals(wanted)) return i;
        }
        String language = base(wanted);
        for (int i = 0; i < languages.length; i++) {
            if (base(languages[i].toLowerCase(Locale.ROOT)).equals(language)) return i;
        }
        return -1;
    }

    @NonNull
    private static String base(@NonNull String code) {
        int dash = code.indexOf('-');
        return dash < 0 ? code : code.substring(0, dash);
    }

    /** The pieces {@code language} may write, of the {@code rows} the joiner scores (some packs score no unused block). */
    @NonNull
    int[] allowed(int language, int rows) {
        int[] known = allowed[language];
        if (known != null) return known;
        Set<Integer> others = new HashSet<>();
        for (int k = 0; k < languages.length; k++) others.addAll(letters(k));
        others.removeAll(letters(language));
        int end = language == 0 || firstBlockForAll ? shared + block : shared;
        int[] out = new int[pieces.length];
        int used = 0;
        for (int id = 0; id < Math.min(rows, pieces.length); id++) {
            boolean own = language > 0 && id >= shared + language * block && id < shared + (language + 1) * block;
            if (id >= end && !own) continue;
            if (pieces[id].codePoints().anyMatch(others::contains)) continue;
            out[used++] = id;
        }
        return allowed[language] = Arrays.copyOf(out, used);
    }

    /** {@code words} spelled with the pieces {@code language} may write; null when there is nothing to lean towards. */
    @Nullable
    TinyAsrWords words(@NonNull List<String> words, int language, int rows) {
        return words.isEmpty() ? null : TinyAsrWords.of(words, pieces, allowed(language, rows));
    }

    @NonNull
    private Set<Integer> letters(int language) {
        Set<Integer> out = new HashSet<>();
        text.optString("lang." + language + ".own", "").codePoints().forEach(out::add);
        return out;
    }

    @NonNull
    String text(@NonNull List<Integer> found) {
        StringBuilder out = new StringBuilder();
        for (int piece : found) if (piece != LANGUAGE_MARK) out.append(pieces[piece]);
        return out.toString().replace(WORD_START, ' ').trim();
    }
}
