package com.termux.ai;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Which packs a choice of languages needs, and what the languages are called. */
public class TinyAsrPacksTest {
    private static final Set<String> NOTHING = Collections.emptySet();

    private static List<String> covering(Collection<String> tags, String... here) {
        return TinyAsrPacks.covering(tags, new HashSet<>(Arrays.asList(here))).stream().map(pack -> pack.id).collect(Collectors.toList());
    }

    private static List<String> voices(Collection<String> tags, String... here) {
        return TinyAsrPacks.voices(tags, new HashSet<>(Arrays.asList(here))).stream().map(Object::toString).collect(Collectors.toList());
    }

    @Test
    public void everyLanguageHasAPackAndIsFoundByItsOwnTag() {
        for (String tag : TinyAsrPacks.languages()) {
            assertEquals(tag, 1, covering(Collections.singletonList(tag)).size());
            assertEquals(tag, tag, TinyAsrPacks.tagFor(tag));
        }
    }

    @Test
    public void englishComesInThePackThatHearsItBestUnlessAnotherIsNeededAnyway() {
        assertEquals(Arrays.asList("en-ru-uk"), covering(Arrays.asList("en")));
        assertEquals(Arrays.asList("en-es-it-pt"), covering(Arrays.asList("en", "es")));
        assertEquals(Arrays.asList("en-es-it-pt"), covering(Arrays.asList("es", "en", "pt")));
        assertEquals(Arrays.asList("en-ru-uk", "fr-de"), covering(Arrays.asList("en", "de")));
        // One already on the phone costs nothing.
        assertEquals(Arrays.asList("en-es-it-pt"), covering(Arrays.asList("en"), "en-es-it-pt"));
    }

    @Test
    public void onlyWhatIsNotHereIsMissing() {
        assertEquals(Arrays.asList("ja"), TinyAsrPacks.missing(Arrays.asList("en", "ja"), Collections.singleton("en-ru-uk"))
            .stream().map(pack -> pack.id).collect(Collectors.toList()));
        assertTrue(TinyAsrPacks.missing(Arrays.asList("ru"), Collections.singleton("en-ru-uk")).isEmpty());
        assertTrue(TinyAsrPacks.covering(Arrays.asList("tlh"), NOTHING).isEmpty());
    }

    @Test
    public void aPhraseListensOnceForEachLanguageInAsFewPacksAsItCan() {
        assertEquals(Arrays.asList("en-es-it-pt:en", "en-es-it-pt:es"), voices(Arrays.asList("en", "es"), "en-ru-uk", "en-es-it-pt"));
        assertEquals(Arrays.asList("en-ru-uk:en"), voices(Arrays.asList("en", "ja"), "en-ru-uk"));
        assertEquals("the pack's own name for it", Arrays.asList("nl-sv-no-da-is-af:no-Bokmål"),
            voices(Arrays.asList("nb"), "nl-sv-no-da-is-af"));
    }

    @Test
    public void aPhonesLocaleNamesOneLanguage() {
        assertEquals("en", TinyAsrPacks.tagFor(Locale.US));
        assertEquals("ar", TinyAsrPacks.tagFor(new Locale.Builder().setLanguage("ar").setRegion("KW").build()));
        assertEquals("he", TinyAsrPacks.tagFor("iw"));
        assertEquals("nb", TinyAsrPacks.tagFor("no"));
        assertEquals("zh-Hant", TinyAsrPacks.tagFor(Locale.TAIWAN));
        assertEquals("zh-Hans", TinyAsrPacks.tagFor(Locale.SIMPLIFIED_CHINESE));
        assertEquals("sr", TinyAsrPacks.tagFor("sr_RS"));
        assertEquals("sr-Latn", TinyAsrPacks.tagFor("sr-Latn-RS"));
        assertNull(TinyAsrPacks.tagFor("sw"));
        assertNull(TinyAsrPacks.tagFor(""));
    }

    @Test
    public void aVoiceIsReadBackOnlyForAPackThereIs() {
        TinyAsrPacks.Voice voice = TinyAsrPacks.Voice.parse("fr-de:de");
        assertEquals("fr-de", voice.pack);
        assertEquals("de", voice.code);
        assertNull(TinyAsrPacks.Voice.parse("../../secret:de"));
        assertNull(TinyAsrPacks.Voice.parse("fr-de"));
        assertNull(TinyAsrPacks.Voice.parse(null));
    }

    @Test
    public void beforeAnyTickTheLanguagesAreTheSettingsOrThePhones() {
        List<Locale> phone = Arrays.asList(Locale.US, Locale.forLanguageTag("ar-KW"), Locale.forLanguageTag("sw"), Locale.UK);
        assertEquals(Arrays.asList("en", "ar"), TinyAsrLanguages.assumed("auto", phone));
        assertEquals(Arrays.asList("en", "ar"), TinyAsrLanguages.assumed(null, phone));
        assertEquals(Arrays.asList("de"), TinyAsrLanguages.assumed("de", phone));
        assertTrue("the setting names a language it does not hear", TinyAsrLanguages.assumed("sw", phone).isEmpty());
    }

    @Test
    public void thePhonesFirstLanguageDecidesWhetherItIsOffered() {
        List<Locale> catalan = Arrays.asList(Locale.forLanguageTag("ca"), Locale.UK);
        assertTrue(TinyAsrLanguages.suits("auto", Arrays.asList(Locale.UK, Locale.forLanguageTag("ca"))));
        assertFalse("Whisper knows Catalan", TinyAsrLanguages.suits("auto", catalan));
        assertTrue("the setting names English", TinyAsrLanguages.suits("en", catalan));
        assertTrue("neither knows Zulu", TinyAsrLanguages.suits(null, Arrays.asList(Locale.forLanguageTag("zu"), Locale.UK)));
        assertFalse(TinyAsrLanguages.suits(null, Arrays.asList(Locale.forLanguageTag("zu"))));
    }
}
