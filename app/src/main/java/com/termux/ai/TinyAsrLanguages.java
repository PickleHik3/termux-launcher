package com.termux.ai;

import android.content.Context;
import android.os.LocaleList;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.inappkeyboard.voice.VoiceLanguage;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The languages the user dictates in with TinyASR: what they ticked ({@link TaiSettings#getTinyAsrLanguages}),
 * and before they have ticked any, the one the Language setting names or else the phone's own. Every
 * download of the model asks here what to fetch, so the Model centre, the first dictation, setup and
 * {@code launcherctl} all fetch the same. App process only: the runtime is told the voices with each request.
 */
public final class TinyAsrLanguages {
    private TinyAsrLanguages() {}

    /** Whether TinyASR is the model to offer on this phone; if not, Whisper is. */
    public static boolean suitsPhone(@NonNull Context context) {
        return suits(voiceSetting(context), phoneLanguages(context));
    }

    /**
     * TinyASR hears the language {@code setting} names, or with Auto the phone's first one. A first one it
     * lacks goes to Whisper where Whisper knows it, whatever else is on the phone's list.
     */
    static boolean suits(@Nullable String setting, @NonNull List<Locale> phone) {
        if (assumed(setting, phone).isEmpty()) return false;
        return isNamed(setting) || TinyAsrPacks.tagFor(phone.get(0)) != null || !VoiceLanguage.isKnown(phone.get(0).getLanguage());
    }

    /** The languages ticked, or until then the assumed ones, as {@link TinyAsrPacks} tags. */
    @NonNull
    public static List<String> chosen(@NonNull Context context) {
        List<String> ticked = known(new TaiSettings(context).getTinyAsrLanguages());
        return ticked.isEmpty() ? assumed(context) : ticked;
    }

    public static void choose(@NonNull Context context, @NonNull Collection<String> tags) {
        new TaiSettings(context).setTinyAsrLanguages(known(tags));
    }

    @NonNull
    static List<String> assumed(@NonNull Context context) {
        return assumed(voiceSetting(context), phoneLanguages(context));
    }

    @Nullable
    private static String voiceSetting(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context.getApplicationContext(), false);
        return prefs == null ? null : prefs.getInAppKeyboardVoiceLanguage();
    }

    @NonNull
    private static List<Locale> phoneLanguages(@NonNull Context context) {
        List<Locale> phone = new ArrayList<>();
        LocaleList locales = context.getResources().getConfiguration().getLocales();
        for (int i = 0; i < locales.size(); i++) phone.add(locales.get(i));
        return phone;
    }

    /** Whether the Language setting names a language; Auto does not. */
    private static boolean isNamed(@Nullable String setting) {
        return setting != null && !setting.isEmpty() && !"auto".equals(setting);
    }

    /** The language {@code setting} names (Auto names none), else every language of the phone's list TinyASR hears. */
    @NonNull
    static List<String> assumed(@Nullable String setting, @NonNull List<Locale> phone) {
        if (isNamed(setting)) {
            String named = TinyAsrPacks.tagFor(setting);
            return named == null ? Collections.<String>emptyList() : Collections.singletonList(named);
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (Locale locale : phone) {
            String tag = TinyAsrPacks.tagFor(locale);
            if (tag != null) out.add(tag);
        }
        return new ArrayList<>(out);
    }

    @NonNull
    private static List<String> known(@NonNull Collection<String> tags) {
        LinkedHashSet<String> out = new LinkedHashSet<>(tags);
        out.retainAll(new LinkedHashSet<>(TinyAsrPacks.languages()));
        return new ArrayList<>(out);
    }

    @NonNull
    static File directory(@NonNull Context context) {
        return new File(new TaiModelStore(context).getModelsDirectory(), TinyAsrPacks.MODEL_ID);
    }

    /** The packs on the phone, by id. */
    @NonNull
    static Set<String> installed(@NonNull Context context) {
        return TinyAsrPacks.installed(directory(context));
    }

    /** Bytes a download would fetch to hear {@code tags}; 0 when they are all heard already. */
    public static long downloadBytes(@NonNull Context context, @NonNull Collection<String> tags) {
        return TinyAsrPacks.bytes(TinyAsrPacks.missing(tags, installed(context)));
    }

    /**
     * What to download for the chosen languages: the packs still missing, as one catalogue entry, or the
     * chosen languages' whole set when none is missing (a download asked for again checks the files).
     */
    @NonNull
    static TaiModelCatalog.CatalogEntry entry(@NonNull Context context) {
        List<String> tags = chosen(context);
        List<TinyAsrPacks.Pack> packs = TinyAsrPacks.missing(tags, installed(context));
        if (packs.isEmpty()) packs = TinyAsrPacks.covering(tags, installed(context));
        return packs.isEmpty() ? TaiModelCatalog.get(TinyAsrPacks.MODEL_ID) : TaiModelCatalog.tinyAsrEntry(packs);
    }

    /**
     * What a dictation listens for: {@code language} alone when it is given and on the phone, else every
     * chosen language on the phone, else whatever is there.
     */
    @NonNull
    static List<TinyAsrPacks.Voice> voices(@NonNull Context context, @Nullable String language) {
        Set<String> here = installed(context);
        List<String> tags = chosen(context);
        String named = TinyAsrPacks.tagFor(language);
        if (named != null) {
            // "Chinese" or "Norwegian" is whichever way of writing it was picked.
            List<String> same = new ArrayList<>();
            for (String tag : tags) if (languageOf(tag).equals(languageOf(named))) same.add(tag);
            List<TinyAsrPacks.Voice> one = TinyAsrPacks.voices(same.isEmpty() ? Collections.singletonList(named) : same, here);
            if (!one.isEmpty()) return one;
        }
        List<TinyAsrPacks.Voice> chosen = TinyAsrPacks.voices(tags, here);
        return chosen.isEmpty() ? TinyAsrPacks.voices(TinyAsrPacks.heardBy(here), here) : chosen;
    }

    /** The language of a tag without its script; the two ways of writing Norwegian are one. */
    @NonNull
    private static String languageOf(@NonNull String tag) {
        String language = tag.indexOf('-') < 0 ? tag : tag.substring(0, tag.indexOf('-'));
        return "nn".equals(language) ? "nb" : language;
    }

    /** Of {@code tags}, those the packs on the phone hear. */
    @NonNull
    static List<String> heard(@NonNull Context context, @NonNull Collection<String> tags) {
        List<String> out = known(tags);
        out.retainAll(TinyAsrPacks.heardBy(installed(context)));
        return out;
    }

    /** A change of languages did not finish: the ticks go back to {@code before}, as far as the phone hears them. */
    static void undo(@NonNull Context context, @NonNull Collection<String> before) {
        List<String> back = heard(context, before);
        if (back.isEmpty()) back = heard(context, chosen(context));
        if (back.isEmpty()) back = heard(context, TinyAsrPacks.languages());
        if (!back.isEmpty()) choose(context, back);
        deleteUnneeded(context);
    }

    /** The packs {@code download} was to bring. */
    @NonNull
    static Set<String> packsOf(@NonNull JSONObject download) {
        Set<String> out = new LinkedHashSet<>();
        TinyAsrPacks.Pack main = TinyAsrPacks.packOf(new File(download.optString("path", "")).getName());
        if (main != null) out.add(main.id);
        JSONArray beside = download.optJSONArray("sidecars");
        for (TaiModelCatalog.CatalogEntry.Sidecar file : TaiModelDownloader.sidecarsFromJson(beside == null ? null : beside.toString())) {
            TinyAsrPacks.Pack pack = TinyAsrPacks.packOf(file.localName);
            if (pack != null) out.add(pack.id);
        }
        return out;
    }

    /**
     * Deletes the packs no chosen language needs, and the stray files of packs that are not whole. When
     * the file the model is registered by goes with them, it is registered by one that stays.
     */
    public static void deleteUnneeded(@NonNull Context context) {
        File dir = directory(context);
        Set<String> here = TinyAsrPacks.installed(dir);
        Set<String> needed = new LinkedHashSet<>();
        for (TinyAsrPacks.Pack pack : TinyAsrPacks.covering(chosen(context), here)) if (here.contains(pack.id)) needed.add(pack.id);
        if (needed.isEmpty()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        boolean changed = false;
        for (File file : files) {
            TinyAsrPacks.Pack pack = TinyAsrPacks.packOf(file.getName());
            if (pack != null && !needed.contains(pack.id)) changed |= file.delete();
        }
        if (!changed) return;
        TaiModelStore store = new TaiModelStore(context);
        TaiModelSpec found = store.onDiskModelSpec(TinyAsrPacks.MODEL_ID);
        if (found == null) return;
        try {
            store.upsertUserModel(found);
            store.removeDownload(TinyAsrPacks.MODEL_ID);
        } catch (JSONException ignored) {
        }
    }
}
