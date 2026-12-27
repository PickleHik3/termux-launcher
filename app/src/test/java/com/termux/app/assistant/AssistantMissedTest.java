package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.launcher.widget.builtin.NotificationsWidgetData;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Which questions sum up the notifications, what a model is given of them, and what is made of its answer. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantMissedTest {

    private final List<NotificationsWidgetData.Item> shade = new ArrayList<>();

    private void came(String app, String who, String text, boolean person) {
        long time = 1_000_000L - shade.size() * 1_000L;
        shade.add(new NotificationsWidgetData.Item("k" + shade.size(), "p." + app, app, who, text, time, null, 0, person));
    }

    private AssistantMissed.Picked pick() {
        return AssistantMissed.pick(shade, "p.Launcher");
    }

    /** Summarise sends the question in the app's language, as if the user had typed it. */
    @Test
    public void theOffersQuestionIsKnownInEveryLanguage() {
        for (String language : new String[]{"en", "de", "es", "fr", "pt", "ru"}) {
            RuntimeEnvironment.setQualifiers(language);
            String asks = ApplicationProvider.getApplicationContext().getString(R.string.assistant_missed_question);
            assertTrue(asks, AssistantMissed.asks(asks));
        }
    }

    /** A small model copies the example's language, and its word for "nothing" must be read as that. */
    @Test
    public void theModelsExampleIsInTheUsersLanguage() {
        String english = new AssistantMissedPrompt(Locale.ENGLISH).system();
        String example = english.substring(english.indexOf("Example:"));
        for (String language : new String[]{"de", "es", "fr", "pt", "ru", "ar"}) {
            String system = new AssistantMissedPrompt(new Locale(language)).system();
            assertFalse(language, system.contains(example));
            shade.clear();
            String nothing = system.substring(system.indexOf("write \"") + 7);
            assertEquals(nothing, "", read(nothing.substring(0, nothing.indexOf('"')), true).now);
        }
    }

    @Test
    public void onlyAskingForThemSumsThemUp() {
        for (String asks : new String[]{"what did i miss", "Hey, what have I missed today?", "did I miss anything?",
            "summarize my notifications please", "Any new notifications?", "Was hab ich verpasst", "ماذا فاتني؟", "Что я пропустила?"}) {
            assertTrue(asks, AssistantMissed.asks(asks));
        }
        for (String not : new String[]{"how do I turn notifications off", "what did I miss in step 3", "notifications",
            "what is a notification summary", "read my notifications aloud from now on", "why do I miss notifications"}) {
            assertFalse(not, AssistantMissed.asks(not));
        }
    }

    @Test
    public void peopleComeFirstAndTheAppsPastTheLimitAreNamed() {
        came("News", "", "Rain", false);
        came("Launcher", "", "Backup done", false);
        for (int i = 0; i < AssistantMissed.MAX_APPS; i++) came("Shop" + i, "", "Sale", false);
        came("Messages", "Sara", "Does 8 pm work?", true);
        AssistantMissed.Picked picked = pick();
        assertEquals("Messages", picked.apps.get(0).name);
        assertEquals("News", picked.apps.get(1).name);
        assertEquals(AssistantMissed.MAX_APPS, picked.apps.size());
        assertEquals(Arrays.asList("Shop6", "Shop7"), picked.others);
        assertEquals("The launcher's own is not counted", AssistantMissed.MAX_APPS + 2, picked.count);
    }

    @Test
    public void aLoginCodeReachesNeitherTheModelNorTheCard() {
        came("Bank", "Bank", "Ihr Code lautet 482913", false);
        AssistantMissed.Picked picked = pick();
        String all = AssistantMissed.body(picked, 1000)
            + new AssistantMissed(AssistantMissed.Kind.SUMMARY, picked.apps, picked.others, 0L).toJson();
        assertFalse(all, all.contains("482913"));
    }

    @Test
    public void manyLongMessagesAreCutToTheModelsRoom() {
        for (int i = 0; i < 60; i++) came("Chat" + i % 6, "Person " + i, "words and more words ".repeat(20) + i, true);
        String body = AssistantMissed.body(pick(), 500);
        assertTrue(body.length() + "", ContextFitter.estimateTokens(body) <= 500);
        assertEquals("Every app has its line", 6, body.split("\n").length);
    }

    private AssistantMissed.Read read(String answer, boolean whole) {
        came("Messages", "Sara", "Does 8 pm work?", true);
        came("Mail", "Shop", "Invoice", false);
        return AssistantMissed.read(answer, pick().apps, whole);
    }

    @Test
    public void aSmallModelsAnswerIsReadHoweverItIsLaidOut() {
        for (String answer : new String[]{
            "Now: Sara waits for an answer\n1: Sara asks about 8 pm\n2: An invoice came",
            "**Now:** Sara waits for an answer\n\n1. Messages: Sara asks about 8 pm\n2 (Mail): An invoice came\n9: Made up",
            "Sara waits for an answer\n- 1) Sara asks about 8 pm\n- 2) Mail\nAn invoice came",
            "Jetzt: Sara waits for an answer\n1 (Messages) Sara asks about 8 pm\n2: Mail: An invoice came"}) {
            shade.clear();
            AssistantMissed.Read read = read(answer, true);
            assertEquals(answer, "Sara waits for an answer", read.now);
            assertEquals(answer, "Sara asks about 8 pm", read.lines[0]);
            assertEquals(answer, "An invoice came", read.lines[1]);
        }
        for (String nothing : new String[]{"Now: nothing", "Now: Nothing.", "Сейчас: ничего", "الآن: لا شيء"}) {
            assertEquals(nothing, "", read(nothing, true).now);
        }
    }

    @Test
    public void whileItIsWrittenOnlyWholeLinesStandOnTheCard() {
        AssistantMissed.Read read = read("Now: no", false);
        assertEquals("no", read.now);
        assertNull("It may become \"Nothing from Sara\"", read("Now: nothing", false).now);
        read = read("Now: Sara waits\n1: Sara asks\n2: An inv", false);
        assertEquals("Sara asks", read.lines[0]);
        assertNull(read.lines[1]);
        AssistantMissed all = new AssistantMissed(AssistantMissed.Kind.SUMMARY, pick().apps, new ArrayList<>(), 0L);
        assertEquals(1, all.with(read, false).apps.size());
        assertEquals("An app the model left out says its newest", "Shop: Invoice", all.with(read, true).apps.get(1).says());
    }

    @Test
    public void aStoredSummaryComesBackAndASettingsCardIsNone() {
        came("Messages", "Sara", "Does 8 pm work?", true);
        AssistantMissed.Picked picked = pick();
        AssistantMissed back = AssistantMissed.fromJson(new AssistantMissed(AssistantMissed.Kind.SUMMARY, picked.apps,
            Arrays.asList("Reddit"), 42L).toJson());
        assertEquals("Messages: Sara: Does 8 pm work?", back.told("Hi").split("\n")[1]);
        assertEquals(Arrays.asList("Reddit"), back.others);
        assertEquals(42L, back.after);
        assertNull(AssistantMissed.fromJson("{\"kind\":\"CHANGES\"}"));
    }
}
