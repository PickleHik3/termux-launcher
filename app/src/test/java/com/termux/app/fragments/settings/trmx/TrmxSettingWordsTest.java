package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Every setting's row reads in the app's language, and in English says what its declaration says. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TrmxSettingWordsTest {

    private final Context context = RuntimeEnvironment.getApplication();

    @Test
    public void everyRowHasItsDeclarationsWordsAsATranslatedText() {
        SettingsRegistry registry = TrmxSettings.registry(context);
        Configuration german = new Configuration(context.getResources().getConfiguration());
        german.setLocale(Locale.GERMAN);
        Context inGerman = context.createConfigurationContext(german);
        List<String> wrong = new ArrayList<>();
        for (String id : TrmxSettingsTree.settingIds()) {
            SettingDeclaration declaration = registry.declaration(id);
            if (declaration == null) continue;
            if (!declaration.title.equals(TrmxSettingWords.name(context, declaration))) {
                wrong.add(id + " name: " + TrmxSettingWords.name(context, declaration));
            }
            if (!declaration.summary.equals(TrmxSettingWords.line(context, declaration))) {
                wrong.add(id + " line: " + TrmxSettingWords.line(context, declaration));
            }
            // A line is a sentence: no language leaves one as the English has it.
            if (declaration.summary.equals(TrmxSettingWords.line(inGerman, declaration))) {
                wrong.add(id + " has no words in TrmxSettingWords");
            }
        }
        assertEquals(Collections.emptyList(), wrong);
    }
}
