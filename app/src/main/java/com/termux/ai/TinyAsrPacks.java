package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The language packs TinyASR comes in ({@link TinyAsrPackTable}): one model to the user, 38 packs of 50
 * to 75 MB underneath, each hearing one to seven languages. This knows which pack hears a language, the
 * fewest to download for a choice of languages, and which packs a folder holds. The packs stand side by
 * side in the model's folder, every file named after its pack ({@code fr-de.decoder.tflite}).
 *
 * <p>Languages are named by BCP 47 tags here and everywhere outside the engine; the packs' own names for
 * them ({@code no-Bokmål}, {@code sr_latn}) are the engine's, and a {@link Voice} carries them to it.
 */
public final class TinyAsrPacks {
    /** The one catalogue id, whatever languages are on the phone. */
    public static final String MODEL_ID = "tinyasr";

    /** A pack's files, the encoder (the model file) first; {@link TinyAsrPackTable}'s order. */
    static final String[] FILES = {"encoder_int4.tflite", TinyAsrSttRuntime.DECODER_FILE, TinyAsrSttRuntime.JOINER_FILE,
        TinyAsrPack.CONFIG_FILE, TinyAsrPack.TOKENS_FILE};

    /**
     * Where a language is in several packs, the ones to prefer when as many are downloaded either way. English
     * is best in the Russian pack: 8.1 words in 100 wrong against 9.7 in the Spanish one (240 FLEURS clips, 12-31).
     */
    private static final List<String> PREFERRED = Arrays.asList("en-ru-uk", "en-es-it-pt", "bn", "fa");

    static final class Pack {
        @NonNull final String id;
        /** The pack's own names for its languages. */
        @NonNull final List<String> codes;
        @NonNull private final long[] sizes;
        @NonNull private final String[] hashes;

        Pack(@NonNull String row) {
            String[] parts = row.split("\\|");
            id = parts[0];
            codes = Collections.unmodifiableList(Arrays.asList(parts[1].split(" ")));
            sizes = new long[FILES.length];
            hashes = new String[FILES.length];
            for (int i = 0; i < FILES.length; i++) {
                String[] file = parts[2 + i].split(" ");
                sizes[i] = Long.parseLong(file[0]);
                hashes[i] = file[1];
            }
        }

        long bytes() {
            long total = 0L;
            for (long size : sizes) total += size;
            return total;
        }

        @VisibleForTesting
        long bytes(int file) {
            return sizes[file];
        }

        @NonNull
        String sha256(int file) {
            return hashes[file];
        }

        /** The file's path in the repository. */
        @NonNull
        String path(int file) {
            return id + "/" + FILES[file];
        }

        /** The file's name in the model's folder. */
        @NonNull
        String localName(int file) {
            return id + "." + FILES[file];
        }

        /** Whether every file is in {@code dir}, whole. */
        boolean isIn(@NonNull File dir) {
            for (int i = 0; i < FILES.length; i++) {
                if (new File(dir, localName(i)).length() != sizes[i]) return false;
            }
            return true;
        }
    }

    /** A language in the pack that hears it: what the engine is asked to listen with. */
    static final class Voice {
        @NonNull final String pack;
        @NonNull final String code;

        Voice(@NonNull String pack, @NonNull String code) {
            this.pack = pack;
            this.code = code;
        }

        /** {@code fr-de:de}; read back by {@link #parse}, which knows only the packs there are. */
        @NonNull
        @Override
        public String toString() {
            return pack + ":" + code;
        }

        @Nullable
        static Voice parse(@Nullable String value) {
            int colon = value == null ? -1 : value.indexOf(':');
            return colon <= 0 || !PACKS.containsKey(value.substring(0, colon)) ? null : new Voice(value.substring(0, colon), value.substring(colon + 1));
        }
    }

    private static final Map<String, Pack> PACKS = new LinkedHashMap<>();
    /** Each offered language's tag, with the pack's name for it by pack, the preferred pack first. */
    private static final Map<String, Map<String, String>> LANGUAGES = new LinkedHashMap<>();

    static {
        for (String row : TinyAsrPackTable.ROWS) {
            Pack pack = new Pack(row);
            PACKS.put(pack.id, pack);
        }
        List<String> order = new ArrayList<>(PREFERRED);
        for (String id : PACKS.keySet()) if (!order.contains(id)) order.add(id);
        for (String id : order) {
            for (String code : PACKS.get(id).codes) {
                String tag = tagOf(code);
                if (tag == null) continue;
                Map<String, String> heard = LANGUAGES.get(tag);
                if (heard == null) LANGUAGES.put(tag, heard = new LinkedHashMap<>());
                heard.put(id, code);
            }
        }
    }

    private TinyAsrPacks() {}

    /**
     * The tag for a pack's own name of a language; null for the names that are not offered: one country's
     * Arabic, and other ways of writing Hindi, Marathi, Japanese and Uzbek.
     */
    @Nullable
    static String tagOf(@NonNull String code) {
        switch (code) {
            case "no-Bokmål": return "nb";
            case "no-Nynorsk": return "nn";
            case "sr_latn": return "sr-Latn";
            case "ku-Kurmanji": return "ku";
            case "ku-Sorani": return "ckb";
            case "uz-Latn": return "uz";
            case "uz-Cyrl":
            case "zh-Hans":
            case "zh-Hant": return code;
            default: return code.indexOf('-') < 0 ? code : null;
        }
    }

    /** Every language offered, as tags. */
    @NonNull
    public static List<String> languages() {
        return new ArrayList<>(LANGUAGES.keySet());
    }

    @Nullable
    static Pack pack(@NonNull String id) {
        return PACKS.get(id);
    }

    /** The offered language {@code locale} speaks, or null when TinyASR does not hear it. */
    @Nullable
    public static String tagFor(@NonNull Locale locale) {
        String language = locale.getLanguage();
        String script = locale.getScript();
        switch (language) {
            case "iw": language = "he"; break;
            case "in": language = "id"; break;
            case "no": language = "nb"; break;
            case "kmr": language = "ku"; break;
            case "zh":
                boolean traditional = script.isEmpty()
                    ? Arrays.asList("TW", "HK", "MO").contains(locale.getCountry()) : "Hant".equals(script);
                return traditional ? "zh-Hant" : "zh-Hans";
            case "sr":
                if ("Latn".equals(script)) return "sr-Latn";
                break;
            case "uz":
                if ("Cyrl".equals(script)) return "uz-Cyrl";
                break;
            default: break;
        }
        return LANGUAGES.containsKey(language) ? language : null;
    }

    /** {@link #tagFor(Locale)} for a tag or a bare language code. */
    @Nullable
    public static String tagFor(@Nullable String tag) {
        if (tag == null || tag.trim().isEmpty()) return null;
        return tagFor(Locale.forLanguageTag(tag.trim().replace('_', '-')));
    }

    /**
     * The packs that hear all of {@code tags} with the fewest to download, those {@code here} costing
     * nothing; among those the fewest packs, then the preferred ones. Unknown tags are left out.
     */
    @NonNull
    static List<Pack> covering(@NonNull Collection<String> tags, @NonNull Set<String> here) {
        Set<Set<String>> found = new LinkedHashSet<>();
        found.add(Collections.emptySet());
        for (String tag : new LinkedHashSet<>(tags)) {
            Map<String, String> heard = LANGUAGES.get(tag);
            if (heard == null) continue;
            // One set of packs per way to hear the languages so far; only English, Bengali and Persian branch.
            Set<Set<String>> next = new LinkedHashSet<>();
            for (Set<String> packs : found) {
                for (String pack : heard.keySet()) {
                    Set<String> with = new LinkedHashSet<>(packs);
                    with.add(pack);
                    next.add(with);
                }
            }
            found = next;
        }
        Set<String> best = null;
        int bestCost = 0;
        for (Set<String> packs : found) {
            int cost = packs.size();
            for (String id : packs) if (!here.contains(id)) cost += 100;
            if (best == null || cost < bestCost) {
                best = packs;
                bestCost = cost;
            }
        }
        List<Pack> out = new ArrayList<>();
        for (String id : best) out.add(PACKS.get(id));
        return out;
    }

    /** What still has to be downloaded to hear {@code tags} with the packs {@code here}. */
    @NonNull
    static List<Pack> missing(@NonNull Collection<String> tags, @NonNull Set<String> here) {
        List<Pack> out = new ArrayList<>();
        for (Pack pack : covering(tags, here)) if (!here.contains(pack.id)) out.add(pack);
        return out;
    }

    static long bytes(@NonNull Collection<Pack> packs) {
        long total = 0L;
        for (Pack pack : packs) total += pack.bytes();
        return total;
    }

    /** The packs whole in {@code dir}, by id. */
    @NonNull
    static Set<String> installed(@NonNull File dir) {
        String[] names = dir.list();
        if (names == null) return Collections.emptySet();
        Set<String> listed = new LinkedHashSet<>(Arrays.asList(names));
        Set<String> out = new LinkedHashSet<>();
        for (Pack pack : PACKS.values()) {
            if (listed.contains(pack.localName(0)) && pack.isIn(dir)) out.add(pack.id);
        }
        return out;
    }

    /** The pack a file in the model's folder belongs to, or null. */
    @Nullable
    static Pack packOf(@NonNull String localName) {
        int dot = localName.indexOf('.');
        return dot <= 0 ? null : PACKS.get(localName.substring(0, dot));
    }

    /** The model file that stands for what is in {@code dir}: the first whole pack's encoder, or null. */
    @Nullable
    static File mainFile(@NonNull File dir) {
        for (String id : installed(dir)) return new File(dir, PACKS.get(id).localName(0));
        return null;
    }

    /** The voices that hear {@code tags} with the packs {@code here}, each language once; one no pack here hears is left out. */
    @NonNull
    static List<Voice> voices(@NonNull Collection<String> tags, @NonNull Set<String> here) {
        // A pack needed anyway hears what else it can, so that a phrase loads as few packs as possible.
        Set<String> needed = new LinkedHashSet<>();
        List<String> hearable = new ArrayList<>();
        for (String tag : new LinkedHashSet<>(tags)) {
            Map<String, String> heard = LANGUAGES.get(tag);
            if (heard != null && !Collections.disjoint(heard.keySet(), here)) hearable.add(tag);
        }
        for (Pack pack : covering(hearable, here)) needed.add(pack.id);
        List<Voice> out = new ArrayList<>();
        for (String tag : hearable) {
            Voice voice = null;
            for (Map.Entry<String, String> heard : LANGUAGES.get(tag).entrySet()) {
                if (!here.contains(heard.getKey())) continue;
                if (voice == null || !needed.contains(voice.pack) && needed.contains(heard.getKey())) {
                    voice = new Voice(heard.getKey(), heard.getValue());
                }
            }
            if (voice != null) out.add(voice);
        }
        return out;
    }

    /** The languages the packs {@code here} hear, as tags. */
    @NonNull
    static Set<String> heardBy(@NonNull Set<String> here) {
        Set<String> out = new LinkedHashSet<>();
        for (Map.Entry<String, Map<String, String>> language : LANGUAGES.entrySet()) {
            if (!Collections.disjoint(language.getValue().keySet(), here)) out.add(language.getKey());
        }
        return out;
    }
}
