package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import androidx.annotation.NonNull;

import com.github.takahirom.roborazzi.RoborazziKt;
import com.github.takahirom.roborazzi.RoborazziOptions;
import com.termux.R;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.tools.WriteTool;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** Pictures of the card for a skill as long as a card shows, and of its step afterwards (-Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantAskRenderTest {

    private static final String DIR = "build/reports/assistant-ask/";
    private static final String PORTRAIT = "w411dp-h891dp-%s-xxhdpi";
    private static final String LANDSCAPE = "w891dp-h411dp-land-%s-xxhdpi";

    private Activity activity;
    private AssistantChatView chat;

    /** What the card of a write of a new skill of 16 000 characters says. */
    private static String skill() throws Exception {
        StringBuilder text = new StringBuilder("---\nname: photo-renamer\ndescription: Renames photos by the day they were taken\n---\n");
        for (int i = 1; text.length() < 16_000; i++) {
            text.append("\n## Step ").append(i).append("\nRead the date from the picture with exiftool, then move it to a folder of "
                + "its year and month. Never write over a file that is there.\n");
        }
        text.setLength(16_000);
        File home = new File("/data/data/com.termux/files/home");
        ToolContext context = new ToolContext(1, 2, home, home, () -> false, piece -> { }, new HashSet<>());
        return new WriteTool().summary(new JSONObject().put("path", "~/.assistant/skills/photo-renamer/SKILL.md")
            .put("content", text.toString()), context);
    }

    /** Pictures are made only when reports are asked for; what needs none runs always. */
    private void shoot(String qualifiers, float fontScale, AssistantJob job, boolean running) {
        com.termux.app.testing.ReportRenders.assumeRequested();
        show(qualifiers, fontScale, job, running);
    }

    private void show(String qualifiers, float fontScale, AssistantJob job, boolean running) {
        RuntimeEnvironment.setQualifiers(qualifiers);
        RuntimeEnvironment.setFontScale(fontScale);
        org.robolectric.android.controller.ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        activity = controller.get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        controller.create().start().resume().visible();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(activity));
        chat = new AssistantChatView(activity, palette, new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void retry(long messageId) { }
        });
        chat.setBackgroundColor(palette.surface);
        activity.setContentView(chat);
        AssistantRows.Context context = new AssistantRows.Context();
        List<AssistantMessage> messages = Arrays.asList(
            new AssistantMessage(1, 1, AssistantMessage.ROLE_USER, "Make a skill that renames my photos",
                AssistantMessage.STATE_COMPLETE, null, 1),
            new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, running ? "I will write the skill." : "I will write the skill.\n\nDone.",
                running ? AssistantMessage.STATE_STREAMING : AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null, null,
                null, job.toJson()));
        if (running) {
            context.generatingId = 2;
            context.job = job;
        }
        chat.adapter().submit(AssistantRows.build(messages, -1, context));
        // As the page does: the field asks about the step, the thread does not.
        chat.composer().setGenerating(running);
        chat.composer().setQuestion(running && job.asks()
            ? new AssistantAskView.Question(2, job.steps.size(), job.last(), "Gemma") : null);
        settle();
    }

    private void settle() {
        for (int i = 0; i < 4; i++) ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    private void capture(String name) {
        RoborazziKt.captureRoboImage(activity.getWindow().getDecorView(), DIR + name + ".png", new RoborazziOptions());
    }

    private static AssistantJob asking() throws Exception {
        return AssistantJob.NONE.with(skill(), AssistantJob.State.ASKING, null, 0, false, AssistantJob.Kind.FILE, 23, false).lastAsks(AssistantJob.Yes.ONCE, null);
    }

    private void card(String qualifiers, float fontScale, String name) throws Exception {
        shoot(qualifiers, fontScale, asking(), true);
        capture(name);
    }

    @Test public void portrait() throws Exception {
        card(String.format(PORTRAIT, "notnight"), 1f, "card-portrait-light");
        card(String.format(PORTRAIT, "night"), 1f, "card-portrait-dark");
    }

    @Test public void onItsSide() throws Exception {
        card(String.format(LANDSCAPE, "night"), 1f, "card-landscape-dark");
    }

    @Test public void largeFont() throws Exception {
        card(String.format(PORTRAIT, "night"), 1.5f, "card-portrait-font150-dark");
        card(String.format(LANDSCAPE, "notnight"), 1.5f, "card-landscape-font150-light");
    }

    private static AssistantJob asks(String command, AssistantJob.Kind kind, com.termux.app.assistant.agent.Risk risk) {
        return AssistantJob.NONE.with(command, AssistantJob.State.ASKING, null, 0, false, kind, risk, -1, false);
    }

    private static final String CHANGE = "write ~/notes/summary.md\n- all 4 lines of the file as it is\n+ # Notes\n+ - work\n+ - home";

    /** What is asked most: one short command, a file's change, and what only looks. */
    @Test public void shortQuestions() {
        AssistantJob red = asks("rm -r ~/notes/home", AssistantJob.Kind.PROGRAM, com.termux.app.assistant.agent.Risk.DESTRUCTIVE);
        AssistantJob amber = asks(CHANGE, AssistantJob.Kind.FILE, com.termux.app.assistant.agent.Risk.OVERWRITE);
        AssistantJob plain = asks("curl -s https://example.org/list", AssistantJob.Kind.PROGRAM, null);
        String dark = String.format(PORTRAIT, "night"), light = String.format(PORTRAIT, "notnight");
        shoot(dark, 1f, red, true);
        capture("short-red-dark");
        show(light, 1f, red, true);
        capture("short-red-light");
        show(dark, 1f, amber, true);
        capture("short-amber-dark");
        show(light, 1f, amber, true);
        capture("short-amber-light");
        show(dark, 1f, plain, true);
        capture("short-plain-dark");
        show(dark, 1.5f, red, true);
        capture("short-red-font150");
        show(String.format(LANDSCAPE, "night"), 1f, amber, true);
        capture("short-amber-landscape");
    }

    /** What is asked about another app, over that app: the first time, and for what sends something. */
    @Test public void overAnotherApp() {
        com.termux.app.testing.ReportRenders.assumeRequested();
        String[] asked = {"Open Mail\nIn this chat it can then see, tap and type there without asking again.",
            "Tap \u201cSend\u201d\nThis may send something in Mail."};
        for (String theme : new String[] {"night", "notnight"}) {
            for (int i = 0; i < asked.length; i++) {
                RuntimeEnvironment.setQualifiers(String.format(PORTRAIT, theme));
                org.robolectric.android.controller.ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
                activity = controller.get();
                activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
                controller.create().start().resume().visible();
                AssistantPhoneView view = new AssistantPhoneView(activity, new AssistantPhoneViewTest.Quiet());
                AssistantJob job = asks(asked[i], AssistantJob.Kind.PHONE, com.termux.app.assistant.agent.Risk.ALWAYS).lastAsks(AssistantJob.Yes.ONCE, null);
                view.show(com.termux.app.assistant.phone.PhoneControl.State.WORKS, false, new AssistantAskView.Question(2, 1, job.last(), "Fake Agent"));
                android.widget.FrameLayout room = new android.widget.FrameLayout(activity);
                float d = activity.getResources().getDisplayMetrics().density;
                room.setPadding(Math.round(12 * d), Math.round(40 * d), Math.round(12 * d), 0);
                room.setBackgroundColor(0xFF5E7A6A);
                room.addView(view, new android.widget.FrameLayout.LayoutParams(Math.round(360 * d), ViewGroup.LayoutParams.WRAP_CONTENT));
                activity.setContentView(room);
                settle();
                capture("phone-" + i + "-" + theme);
            }
        }
    }

    /** Stop alone, with its line at three places; and what stands there once the user took the phone, and at a bad end. */
    @Test public void stopOverAnotherApp() {
        com.termux.app.testing.ReportRenders.assumeRequested();
        for (String theme : new String[] {"night", "notnight"}) {
            RuntimeEnvironment.setQualifiers(String.format(PORTRAIT, theme));
            org.robolectric.android.controller.ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
            activity = controller.get();
            activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            controller.create().start().resume().visible();
            android.widget.LinearLayout room = new android.widget.LinearLayout(activity);
            room.setOrientation(android.widget.LinearLayout.VERTICAL);
            float d = activity.getResources().getDisplayMetrics().density;
            room.setPadding(Math.round(24 * d), Math.round(60 * d), 0, 0);
            room.setBackgroundColor(0xFF5E7A6A);
            com.termux.app.assistant.phone.PhoneControl.State works = com.termux.app.assistant.phone.PhoneControl.State.WORKS;
            com.termux.app.assistant.phone.PhoneControl.State[] states = {works, works, works,
                com.termux.app.assistant.phone.PhoneControl.State.PAUSED, com.termux.app.assistant.phone.PhoneControl.State.DONE};
            float[] fills = {.1f, .5f, .9f, .5f, 1f};
            for (int i = 0; i < states.length; i++) {
                AssistantPhoneView view = new AssistantPhoneView(activity, new AssistantPhoneViewTest.Quiet());
                view.show(states[i], true, null);
                view.fill(fills[i]);
                android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = Math.round(16 * d);
                room.addView(view, lp);
            }
            activity.setContentView(room);
            settle();
            capture("stop-" + theme);
        }
    }

    /** The same question among the chats, over one that is finished. */
    @Test public void inTheInbox() {
        com.termux.app.testing.ReportRenders.assumeRequested();
        for (String theme : new String[] {"night", "notnight"}) {
            RuntimeEnvironment.setQualifiers(String.format(PORTRAIT, theme));
            org.robolectric.android.controller.ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
            activity = controller.get();
            activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            controller.create().start().resume().visible();
            AssistantUi.Palette palette = AssistantUi.Palette.read(new View(activity));
            AssistantChatsView chats = new AssistantChatsView(activity, palette, new AssistantChatsView.Listener() {
                @Override public void onBack() { }
                @Override public void onNewChat() { }
                @Override public void onOpen(long chatId) { }
                @Override public void onDelete(@NonNull List<Long> chatIds, @NonNull String title) { }
                @Override public void onHistory() { }
                @Override public void onQuery(@NonNull String query) { }
                @Override public void onSearchFocused(boolean focused) { }
                @Override public void onResized() { }
                @Override @NonNull public AssistantInboxRow.Actions inbox() {
                    return new AssistantInboxRow.Actions() {
                        @Override public void open(@NonNull AssistantInbox.Row row) { }
                        @Override public void answer(@NonNull AssistantAnswers.Asked asked, boolean run) { }
                        @Override public void remove(@NonNull AssistantInbox.Row row) { }
                        @Override public void putOff(@NonNull AssistantInbox.Row row, @NonNull AssistantInboxRow at) { }
                    };
                }
            });
            chats.setBackgroundColor(palette.surface);
            activity.setContentView(chats);
            ConversationFakes.Runner runner = new ConversationFakes.Runner();
            runner.answering(9, 90);
            runner.job = asks("rm -r ~/notes/home", AssistantJob.Kind.PROGRAM, com.termux.app.assistant.agent.Risk.DESTRUCTIVE);
            AssistantInbox inbox = new AssistantInbox(ConversationFakes.answers(runner), () -> 5L);
            inbox.panesChanged();
            List<AssistantInboxRow.Shown> waiting = new java.util.ArrayList<>();
            for (AssistantInbox.Row row : inbox.rows(Arrays.asList(new AssistantChatStore.End(8, AssistantMessage.STATE_COMPLETE, 4, 0)))) {
                waiting.add(new AssistantInboxRow.Shown(row, row.chatId == 9 ? "Tidy my notes" : "Rename my photos", null));
            }
            List<AssistantChat> items = new java.util.ArrayList<>();
            for (long id : new long[] {9, 8, 7}) items.add(new AssistantChat(id, "Chat " + id, id, id));
            chats.bind(new AssistantChatsView.Data(AssistantChatGroups.list(waiting, java.util.Collections.emptyMap(), java.util.Collections.emptyMap(), items, 0),
                java.util.Collections.emptyMap(), true, "", false), -1L);
            settle();
            capture("inbox-" + theme);
        }
    }

    /** The three answers in each language, on a narrow phone. */
    @Test public void shortQuestionsInEachLanguage() {
        AssistantJob amber = asks(CHANGE, AssistantJob.Kind.FILE, com.termux.app.assistant.agent.Risk.OVERWRITE);
        AssistantJob red = asks("rm -r ~/notes/home", AssistantJob.Kind.PROGRAM, com.termux.app.assistant.agent.Risk.DESTRUCTIVE);
        for (String language : new String[] {"en", "de", "fr", "es", "pt", "ru"}) {
            shoot(language + "-w360dp-h640dp-night-xxhdpi", 1f, red, true);
            capture("narrow-run-" + language);
            show(language + "-w360dp-h640dp-night-xxhdpi", 1f, amber, true);
            capture("narrow-change-" + language);
        }
    }

    /** The finger moved to the text's end: it scrolls, and the buttons stay. */
    @Test public void scrolled() throws Exception {
        shoot(String.format(PORTRAIT, "night"), 1.5f, asking(), true);
        ScrollView block = find(chat.composer().ask(), ScrollView.class);
        block.fullScroll(View.FOCUS_DOWN);
        block.scrollTo(0, block.getChildAt(0).getHeight());
        settle();
        capture("card-portrait-font150-dark-scrolled");
    }

    private static <T extends View> T find(View root, Class<T> type) {
        List<T> found = all(root, type);
        return found.get(0);
    }

    private static <T extends View> List<T> all(View root, Class<T> type) {
        List<T> out = new java.util.ArrayList<>();
        if (type.isInstance(root)) out.add(type.cast(root));
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) out.addAll(all(group.getChildAt(i), type));
        }
        return out;
    }

    /** The activity turns without being made again: the question fits the screen it is on then. */
    @Test public void aQuestionIsFittedAgainWhenThePhoneIsTurned() throws Exception {
        show(String.format(PORTRAIT, "notnight"), 1f, asking(), true);
        AssistantAskView card = chat.composer().ask();
        assertTrue(card.isShown());
        int upright = card.getPaddingBottom();
        for (int heightDp : new int[]{411, 891}) {
            android.content.res.Configuration turned = new android.content.res.Configuration(activity.getResources().getConfiguration());
            turned.screenHeightDp = heightDp;
            turned.screenWidthDp = heightDp == 411 ? 891 : 411;
            activity.getResources().updateConfiguration(turned, activity.getResources().getDisplayMetrics());
            card.dispatchConfigurationChanged(turned);
            if (heightDp == 411) assertTrue("no line to spare", card.getPaddingBottom() < upright);
            else assertEquals(upright, card.getPaddingBottom());
        }
    }
}
