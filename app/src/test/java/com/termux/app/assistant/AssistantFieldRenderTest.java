package com.termux.app.assistant;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.github.takahirom.roborazzi.RoborazziKt;
import com.github.takahirom.roborazzi.RoborazziOptions;
import com.termux.R;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.face.BotDirector;
import com.termux.app.page.PageDock;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Pictures of the field with the face in it, of what stands over it, and of how answers end (-Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantFieldRenderTest {
    private static final String DARK = "w411dp-h891dp-night-xxhdpi", LIGHT = "w411dp-h891dp-notnight-xxhdpi", NARROW = "w360dp-h640dp-night-xxhdpi",
        SIDE = "w891dp-h411dp-land-night-xxhdpi", RTL = "ar-ldrtl-w411dp-h891dp-night-xxhdpi";
    private static final String PLAN = "2/4 Run it\n\u2713\tWrite greet.py\n\u25cf\tRun it, and see that the date it prints is the one of today\n\u25cb\tAdd the name\n\u25cb\tTidy up";

    private interface Dress {
        void on(AssistantComposer composer);
    }

    private Activity activity;
    private AssistantChatView chat;

    private static AssistantMessage said(long id, String text, String state, String thinking) {
        return new AssistantMessage(id, 1, AssistantMessage.ROLE_ASSISTANT, text, state, null, id, 6800L, 400L, 90, thinking, thinking == null ? null : 1600L);
    }

    private static AssistantMessage user(long id, String text) {
        return new AssistantMessage(id, 1, AssistantMessage.ROLE_USER, text, AssistantMessage.STATE_COMPLETE, null, id);
    }

    private static final List<AssistantMessage> ENDS = Arrays.asList(
        user(1, "Is Python there?"), said(2, "Yes.", AssistantMessage.STATE_COMPLETE, null),
        user(3, "Write a script that greets someone"),
        said(4, "The script is in `greet.py` and prints the date too. It greets \u201cyou\u201d until you change the name in line 3.", AssistantMessage.STATE_COMPLETE, null),
        user(5, "How do I run it?"), said(6, "Like this:\n\n```sh\npython greet.py\n```", AssistantMessage.STATE_COMPLETE, null),
        user(7, "And then"), said(8, "Two things:\n\n- the name\n- the date", AssistantMessage.STATE_STOPPED, null),
        user(9, "Go on"), said(10, "", AssistantMessage.STATE_STOPPED, "Let me see"),
        user(11, "Again"), said(12, "The words of this one go on for exactly so long that its last line is full to the end", AssistantMessage.STATE_COMPLETE, null));

    private void shoot(String mode, float fontScale, String name, List<AssistantMessage> messages, Dress dress) {
        com.termux.app.testing.ReportRenders.assumeRequested();
        RuntimeEnvironment.setQualifiers(mode);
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
        com.termux.app.window.FramePipeline frames = new com.termux.app.window.FramePipeline();
        frames.attach(chat.getRootView());
        chat.setFrames(frames);
        AssistantRows.Context context = new AssistantRows.Context();
        context.thoughts = chat.openThoughts();
        chat.submit(AssistantRows.build(messages, -1, context));
        chat.showEmpty(false);
        AssistantComposer composer = chat.composer();
        composer.setModel("Fable 5.2", "", PageDock.Model.READY, 62);
        composer.setShares(true, Collections.emptyList());
        BotDirector bot = new BotDirector(new com.termux.app.assistant.face.FakeClock(), new java.util.Random(1),
            new com.termux.app.assistant.mood.MoodEngine(com.termux.app.assistant.mood.MoodEngine.PAGE_HALF_LIFE_SCALE));
        bot.setReducedMotion(true);
        chat.bindBot(bot);
        bot.setActive(true);
        dress.on(composer);
        if (name.startsWith("work")) bot.setWorking(true);
        if (name.startsWith("error")) bot.setLook(BotDirector.Bearing.CONCERN);
        for (int i = 0; i < 4; i++) ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS);
        RoborazziKt.captureRoboImage(activity.getWindow().getDecorView(), "build/reports/assistant-field/" + name + ".png", new RoborazziOptions());
    }

    private static AssistantComposer.Work work(String plan) {
        return new AssistantComposer.Work(plan == null ? "" : "2 of 4", plan == null ? "Thinking" : "Run it, and see that the date is right", plan, false,
            System.currentTimeMillis() - 14_000L);
    }

    @Test public void howAnswersEnd() {
        shoot(DARK, 1f, "ends-dark", ENDS, c -> { });
        shoot(LIGHT, 1f, "ends-light", ENDS, c -> { });
        shoot(DARK, 1.3f, "ends-font130", ENDS, c -> { });
        shoot(RTL, 1f, "ends-rtl", ENDS, c -> { });
    }

    @Test public void whatAnAnswerIsAt() {
        List<AssistantMessage> some = ENDS.subList(0, 4);
        Dress works = c -> {
            c.setGenerating(true);
            c.setWork(work(PLAN));
        };
        shoot(DARK, 1f, "work-dark", some, works);
        shoot(LIGHT, 1f, "work-light", some, works);
        shoot(NARROW, 1.3f, "work-narrow", some, works);
        shoot(DARK, 1f, "work-thinks", some, c -> {
            c.setGenerating(true);
            c.setWork(work(null));
        });
        Dress open = c -> {
            works.on(c);
            c.face().performClick();
        };
        shoot(DARK, 1f, "work-open-dark", some, open);
        shoot(LIGHT, 1.3f, "work-open-light", some, open);
        shoot(SIDE, 1f, "work-open-side", some, open);
    }

    @Test public void aloneInTheDock() {
        List<AssistantMessage> some = ENDS.subList(0, 4);
        shoot(DARK, 1f, "alone-dark", some, c -> c.setAlone(true));
        shoot(NARROW, 1.3f, "alone-narrow", some, c -> c.setAlone(true));
        shoot(LIGHT, 1f, "alone-typed", some, c -> {
            c.setAlone(true);
            c.setText("Now make it greet Noura");
        });
    }

    @Test public void whatFailedAndWhatIsAsked() throws Exception {
        List<AssistantMessage> some = ENDS.subList(0, 4);
        AssistantNoticeView.Content failed = new AssistantNoticeView.Content("Can\u2019t reach the server", "The phone is online, and the server does not answer.", -1, true,
            null, null, "Try again", () -> { }, false).closes(() -> { });
        shoot(DARK, 1f, "error-dark", some, c -> c.setNotice(failed));
        shoot(LIGHT, 1.3f, "error-light", some, c -> c.setNotice(failed));
        java.io.File in = java.nio.file.Files.createTempDirectory("removal").toFile();
        java.nio.file.Files.write(new java.io.File(in, "notes").toPath(), new byte[84]);
        com.termux.app.assistant.agent.tools.Removal takes = com.termux.app.assistant.agent.tools.Removal.of("rm -r review-test/notes", path -> in);
        for (String mode : new String[] {DARK, LIGHT}) {
            AssistantJob asks = AssistantJob.NONE.with("rm -r ~/review-test", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM,
                Risk.DESTRUCTIVE, -1, false).lastAsks(false, takes);
            shoot(mode, 1f, "delete-" + (mode.equals(DARK) ? "dark" : "light"), some, c -> {
                c.setGenerating(true);
                c.setWork(new AssistantComposer.Work("", "Waits for you", null, false, 0L));
                c.setQuestion(new AssistantAskView.Question(4, 1, asks.last(), "Gemma"));
            });
        }
    }
}
