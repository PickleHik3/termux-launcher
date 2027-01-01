package com.termux.app.fragments.settings.termux;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.text.Collator;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.function.Function;

import static org.junit.Assert.assertEquals;

/** The languages sheet's list: the ticked ones at the top, each by its name in the phone's language. */
@RunWith(RobolectricTestRunner.class)
public class TaiSpeechLanguagesSheetTest {

    @Test
    public void tickedLanguagesComeFirstThenAllByName() {
        Function<String, String> name = TaiSpeechLanguagesSheet.nameIn(Locale.ENGLISH);
        assertEquals(Arrays.asList("en", "ur", "sq", "ar", "de"), TaiSpeechLanguagesSheet.order(
            Arrays.asList("de", "ur", "ar", "en", "sq"), new HashSet<>(Arrays.asList("ur", "en")), name, Collator.getInstance(Locale.ENGLISH)));
    }

    @Test
    public void namesAreInThePhonesLanguage() {
        assertEquals("German", TaiSpeechLanguagesSheet.nameIn(Locale.ENGLISH).apply("de"));
        assertEquals("Deutsch", TaiSpeechLanguagesSheet.nameIn(Locale.GERMAN).apply("de"));
        // The list has each once.
        java.util.List<String> all = com.termux.ai.TinyAsrPacks.languages();
        java.util.Set<String> names = new HashSet<>();
        for (String tag : all) names.add(TaiSpeechLanguagesSheet.nameIn(Locale.ENGLISH).apply(tag));
        assertEquals(all.size(), names.size());
    }
}
