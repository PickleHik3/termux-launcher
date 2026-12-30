package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.TwoStatePreference;
import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.assistant.AssistantChatStore;
import com.termux.app.assistant.AssistantEngine;
import com.termux.app.fragments.settings.SettingsValuePreference;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** AI › Assistant › Memory, Skills, Projects, Extensions and Storage. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantKeepsPagesTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    private PreferenceFragmentCompat open(Class<? extends Fragment> page, int title) throws Exception {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class,
            SettingsActivity.createFragmentIntent(context, page, title)).create().start().resume().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        return (PreferenceFragmentCompat) activity.getSupportFragmentManager().findFragmentById(R.id.settings);
    }

    /** What the pages show is read off the main thread. */
    private static void until(BooleanSupplier there) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000L;
        while (!there.getAsBoolean() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20L);
            ShadowLooper.idleMainLooper();
        }
        assertTrue(there.getAsBoolean());
    }

    @NonNull
    private static List<ListPreference> choices(PreferenceGroup in) {
        List<ListPreference> out = new ArrayList<>();
        for (int i = 0; i < in.getPreferenceCount(); i++) {
            Preference each = in.getPreference(i);
            if (each instanceof ListPreference) out.add((ListPreference) each);
            else if (each instanceof PreferenceGroup) out.addAll(choices((PreferenceGroup) each));
        }
        return out;
    }

    @Test
    public void anAnswerAboutAFolderIsChangedAndForgotten() throws Exception {
        AssistantChatStore store = AssistantChatStore.getInstance(context);
        store.setProjectTrust("/p/a", true);
        store.setProjectTrust("/p/b", false);
        PreferenceFragmentCompat page = open(AssistantProjectsFragment.class, R.string.assistant_projects_title);
        until(() -> choices(page.getPreferenceScreen()).size() == 2);
        ListPreference first = choices(page.getPreferenceScreen()).get(0);
        assertEquals("/p/a", first.getTitle());
        assertEquals(context.getString(R.string.assistant_project_use), first.getEntry());
        assertTrue(first.callChangeListener("UNTRUSTED"));
        until(() -> Boolean.FALSE.equals(store.projectTrust("/p/a")));
        // To be asked again, its row goes: nothing was said of it any more.
        assertTrue(first.callChangeListener("ASKS"));
        until(() -> choices(page.getPreferenceScreen()).size() == 1);
        assertNull(store.projectTrust("/p/a"));
        assertEquals("/p/b", choices(page.getPreferenceScreen()).get(0).getTitle());
        store.setProjectTrust("/p/b", null);
    }

    @Test
    public void memoryIsSwitchedOffThere() throws Exception {
        PreferenceFragmentCompat page = open(AssistantMemoryFragment.class, R.string.assistant_memory_title);
        until(() -> page.findPreference(AssistantMemoryFragment.KEY_ON) != null);
        assertNotNull(page.findPreference(AssistantMemoryFragment.KEY_ADD));
        TwoStatePreference on = page.findPreference(AssistantMemoryFragment.KEY_ON);
        assertTrue(on.isChecked());
        assertTrue(on.callChangeListener(false));
        until(() -> !AssistantEngine.getInstance(context).memoryOn());
        until(() -> !((TwoStatePreference) page.findPreference(AssistantMemoryFragment.KEY_ON)).isChecked());
        AssistantEngine.getInstance(context).setMemoryOn(true);
    }

    /** With nothing to run them, extensions offer the set-up, and no package to add. */
    @Test
    public void extensionsWithoutNodeOfferToSetItUp() throws Exception {
        PreferenceFragmentCompat page = open(AssistantExtensionsFragment.class, R.string.assistant_extensions_title);
        until(() -> page.findPreference(AssistantExtensionsFragment.KEY_SETUP) != null);
        assertNull(page.findPreference(AssistantExtensionsFragment.KEY_ADD));
    }

    @Test
    public void storageShowsWhatIsKeptAndAnUpdatedPhoneKeepsItAll() throws Exception {
        AssistantChatStore store = AssistantChatStore.getInstance(context);
        long chat = store.createChat(1);
        store.appendMessage(chat, "user", "Fix the test", "complete", 2);
        AssistantEngine.getInstance(context).setKeepDays(0);
        PreferenceFragmentCompat page = open(AssistantStorageFragment.class, R.string.assistant_storage_title);
        until(() -> page.findPreference(AssistantStorageFragment.KEY_DELETE_CHATS).isEnabled());
        assertEquals("12 B", ((SettingsValuePreference) page.findPreference("assistant_storage_chats")).getValue());
        assertFalse(page.findPreference("assistant_storage_files").isEnabled());
        ListPreference keep = page.findPreference(AssistantStorageFragment.KEY_KEEP);
        assertEquals(context.getString(R.string.assistant_storage_keep_all), keep.getEntry());
        assertTrue(keep.callChangeListener("7"));
        until(() -> store.keepDays() == 7);
        store.deleteChat(chat);
        store.setKeepDays(30);
    }

    @Test
    public void aSkillsLongDescriptionIsCutBetweenWords() {
        assertEquals("Short. And plain.", AssistantSkillsFragment.line(" Short.\n And  plain. "));
        String cut = AssistantSkillsFragment.line(new String(new char[60]).replace("\0", "word "));
        assertTrue(cut, cut.endsWith("word…") && cut.length() <= 121);
        assertFalse(cut.contains("  "));
    }
}
