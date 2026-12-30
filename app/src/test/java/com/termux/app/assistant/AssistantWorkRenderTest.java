package com.termux.app.assistant;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.github.takahirom.roborazzi.RoborazziKt;
import com.github.takahirom.roborazzi.RoborazziOptions;
import com.termux.R;
import com.termux.app.assistant.agent.Risk;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

/** Pictures of what an answer did, as its card (-Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantWorkRenderTest {
    private static final String DARK = "w411dp-h891dp-night-xxhdpi", LIGHT = "w411dp-h891dp-notnight-xxhdpi";
    private static final String FIRST = "I'll look at what is there first.", MISSING = "Python is not installed. I'll add it.", CHECK = "Checking that it is in.",
        LAST = "The script is in `greet.py` and prints the date too. It greets \"you\" until you change the name in line 3.";

    private String said = "";
    private AssistantJob job = AssistantJob.NONE;

    private AssistantWorkRenderTest says(String words) {
        said += (said.isEmpty() ? "" : "\n\n") + words;
        return this;
    }

    private AssistantWorkRenderTest does(AssistantJob.Kind kind, Risk risk, String command) {
        job = job.with(command, AssistantJob.State.RUNNING, null, 0, false, kind, risk, said.length(), false);
        return this;
    }

    private AssistantWorkRenderTest ended(AssistantJob.State state, Integer code, String printed) {
        job = job.lastBecame(state, code, printed);
        return this;
    }

    private AssistantWorkRenderTest done() {
        return ended(AssistantJob.State.DONE, 0, "");
    }

    private void begin() {
        said = "";
        job = AssistantJob.NONE;
    }

    /** {@code taps}: the lines tapped, one after the other. */
    private void shoot(String mode, float fontScale, boolean live, String name, java.util.Map<Long, Conversation.Work> agents, String... taps) {
        com.termux.app.testing.ReportRenders.assumeRequested();
        RuntimeEnvironment.setQualifiers(mode);
        RuntimeEnvironment.setFontScale(fontScale);
        org.robolectric.android.controller.ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        controller.create().start().resume().visible();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(activity));
        AssistantRows.Context context = new AssistantRows.Context();
        context.opened = new HashMap<>();
        context.work = agents;
        context.terminalOpens = !live;
        if (live) {
            context.generatingId = 2;
            context.liveText = said;
            context.job = job;
        }
        List<AssistantMessage> messages = Arrays.asList(
            new AssistantMessage(1, 1, AssistantMessage.ROLE_USER, "Write a small Python script that greets someone and prints today's date", AssistantMessage.STATE_COMPLETE, null, 1),
            new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, said, live ? AssistantMessage.STATE_STREAMING : AssistantMessage.STATE_COMPLETE, null, 2,
                6800L, 500L, 51, job.steps.size() == 1 ? "" : "Look, then write.", 1400L, null, null, job.toJson()));
        AssistantChatView[] made = new AssistantChatView[1];
        AssistantChatView chat = made[0] = new AssistantChatView(activity, palette, new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void share(@NonNull View at, long messageId, @NonNull String text) { }
            @Override public void retry(long messageId) { }
            @Override public void unfold(@NonNull AssistantRows.Row row, boolean unfold) {
                context.opened.put(row.key, unfold);
                made[0].adapter().submit(AssistantRows.build(messages, -1, context));
            }
        });
        chat.setBackgroundColor(palette.surface);
        activity.setContentView(chat);
        chat.showEmpty(false);
        chat.adapter().submit(AssistantRows.build(messages, -1, context));
        settle();
        for (String tap : taps) {
            press(chat, tap);
            settle();
        }
        RoborazziKt.captureRoboImage(activity.getWindow().getDecorView(), "build/reports/assistant-work/" + name + ".png", new RoborazziOptions());
    }

    private static void settle() {
        for (int i = 0; i < 4; i++) ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    private static void press(View root, String words) {
        java.util.ArrayDeque<View> all = new java.util.ArrayDeque<>();
        all.add(root);
        while (!all.isEmpty()) {
            View view = all.poll();
            if (view.getVisibility() != View.VISIBLE) continue;
            if (view instanceof TextView && ((TextView) view).getText().toString().startsWith(words)) {
                while (!view.hasOnClickListeners()) view = (View) view.getParent();
                view.performClick();
                return;
            }
            for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) all.add(((ViewGroup) view).getChildAt(i));
        }
        throw new AssertionError("no " + words);
    }

    private void greets() {
        begin();
        says(FIRST).does(AssistantJob.Kind.LOOK, Risk.READ, "ls").done();
        does(AssistantJob.Kind.FILE, Risk.CHANGE, "write greet.py\n+ import datetime\n+ \n+ name = \"you\"\n+ \n+ print(f\"Hello, {name}!\")").done();
        job = job.lastCounts(5, 0);
        does(AssistantJob.Kind.PROGRAM, Risk.CHANGE, "pyton greet.py").ended(AssistantJob.State.DONE, 127, "pyton: not found");
        says(MISSING).does(AssistantJob.Kind.PROGRAM, Risk.CHANGE, "pkg install -y python");
    }

    private void finishes() {
        ended(AssistantJob.State.DONE, 0, "Setting up python (3.13.1) ...");
        says(CHECK).does(AssistantJob.Kind.FILE, Risk.CHANGE, "edit greet.py\n- print(f\"Hello, {name}!\")\n+ today = datetime.date.today()\n"
            + "+ print(f\"Hello, {name}! It is {today}, and this line is longer than the card\")").done();
        job = job.lastCounts(2, 1).earlier(job.steps.size() - 1, new AssistantJob.Earlier("/a/greet.py", "7", "", false));
        does(AssistantJob.Kind.PROGRAM, Risk.READ, "ls -la greet.py; wc -l greet.py; cat greet.py | head -n 40; stat greet.py").ended(AssistantJob.State.DONE, 0, "5 greet.py");
        says(LAST);
    }

    @Test public void atWork() {
        for (String mode : new String[] {DARK, LIGHT}) {
            greets();
            ended(AssistantJob.State.RUNNING, null, "Reading package lists...\nUnpacking python (3.13.1) ...");
            shoot(mode, 1f, true, "work-" + (mode.equals(DARK) ? "dark" : "light"), new HashMap<>());
        }
        shoot(DARK, 1.5f, true, "work-font150", new HashMap<>());
    }

    @Test public void done_() {
        for (String mode : new String[] {DARK, LIGHT}) {
            String of = mode.equals(DARK) ? "dark" : "light";
            greets();
            finishes();
            shoot(mode, 1f, false, "done-" + of, new HashMap<>());
            shoot(mode, 1f, false, "open-" + of, new HashMap<>(), "Wrote greet.py", "edit greet.py", "Thought");
        }
        shoot(DARK, 1.5f, false, "open-font150", new HashMap<>(), "Wrote greet.py", "edit greet.py");
        shoot("de-rDE-w411dp-h891dp-night-xxhdpi", 1f, false, "open-de", new HashMap<>(), "greet.py geschrieben");
    }

    @Test public void whatTouchesAndLoses() {
        for (String mode : new String[] {DARK, LIGHT}) {
            String of = mode.equals(DARK) ? "dark" : "light";
            begin();
            says("I tidy up.").does(AssistantJob.Kind.LOOK, Risk.READ, "ls ~/notes").done();
            does(AssistantJob.Kind.FILE, Risk.OVERWRITE, "edit ~/.bashrc\n- alias ll='ls'\n+ alias ll='ls -la'").done();
            job = job.lastCounts(1, 1);
            does(AssistantJob.Kind.PROGRAM, Risk.DESTRUCTIVE, "rm -r ~/notes/old").done();
            does(AssistantJob.Kind.PROGRAM, Risk.DESTRUCTIVE, "rm -r ~/notes").ended(AssistantJob.State.REFUSED, null, "");
            says("The old notes are gone.");
            shoot(mode, 1f, false, "lose-" + of, new HashMap<>());
            shoot(mode, 1f, false, "lose-open-" + of, new HashMap<>(), "Changed .bashrc");
        }
    }

    @Test public void agentsAndSingleSteps() {
        begin();
        says("Two of them look at it.");
        for (int i = 0; i < 3; i++) {
            job = job.with(new String[] {"Codex · tests\nRun the tests and say what fails", "Claude Code · docs\nBring the guide up to date", "Codex · links\nCheck each link"}[i],
                AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.AGENT, Risk.CHANGE, said.length(), false).about(i, 7 + i).lastBecame(AssistantJob.State.DONE, 0, "");
        }
        java.util.Map<Long, Conversation.Work> agents = new HashMap<>();
        agents.put(7L, Conversation.Work.WORKS);
        agents.put(8L, Conversation.Work.ASKS);
        shoot(DARK, 1f, true, "agents-dark", agents);
        shoot(LIGHT, 1f, true, "agents-light", agents);
        begin();
        does(AssistantJob.Kind.PROGRAM, Risk.DESTRUCTIVE, "rm -r ~/notes/old").done().says("Gone.");
        shoot(DARK, 1f, false, "single-lose-dark", new HashMap<>());
        begin();
        does(AssistantJob.Kind.PROGRAM, Risk.READ, "df -h").ended(AssistantJob.State.DONE, 0, "Filesystem Size Used\n/data 200G 80G").says("There is room.");
        shoot(DARK, 1f, false, "single-dark", new HashMap<>(), "df -h");
    }
}
