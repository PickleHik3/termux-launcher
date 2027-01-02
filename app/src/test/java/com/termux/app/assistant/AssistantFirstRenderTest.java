package com.termux.app.assistant;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.github.takahirom.roborazzi.RoborazziKt;
import com.github.takahirom.roborazzi.RoborazziOptions;
import com.termux.R;
import com.termux.ai.TaiRemotePresets;
import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.page.PageDock;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Pictures of the first start of the Assistant, step by step (-Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantFirstRenderTest {
    private static final String DARK = "w411dp-h891dp-night-xxhdpi", LIGHT = "w411dp-h891dp-notnight-xxhdpi", NARROW = "w360dp-h640dp-night-xxhdpi",
        SIDE = "w891dp-h411dp-land-night-xxhdpi", RTL = "ar-ldrtl-w411dp-h891dp-night-xxhdpi", GERMAN = "de-w360dp-h740dp-night-xxhdpi";

    private interface Step {
        void on(AssistantChatView chat, AssistantUi.Palette palette);
    }

    private Activity activity;

    private final AssistantFirstCard.Host host = new AssistantFirstCard.Host() {
        @Override public void onAgent(@NonNull CodingAgent agent, boolean here) { }
        @Override public void onPhone() { }
        @Override public void onNotNow() { }
        @Override public void onPasteKey(@NonNull TaiRemotePresets.Preset service) { }
        @Override public void onKeyPage(@NonNull TaiRemotePresets.Preset service) { }
    };

    private void shoot(String mode, float fontScale, String name, Step step) {
        com.termux.app.testing.ReportRenders.assumeRequested();
        RuntimeEnvironment.setQualifiers(mode);
        RuntimeEnvironment.setFontScale(fontScale);
        org.robolectric.android.controller.ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        activity = controller.get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        controller.create().start().resume().visible();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(activity));
        AssistantChatView chat = new AssistantChatView(activity, palette, new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void retry(long messageId) { }
        });
        chat.setBackgroundColor(palette.surface);
        activity.setContentView(chat);
        com.termux.app.window.FramePipeline frames = new com.termux.app.window.FramePipeline();
        frames.attach(chat.getRootView());
        chat.setFrames(frames);
        chat.showEmpty(true);
        chat.composer().setShares(true, Collections.emptyList());
        step.on(chat, palette);
        for (int i = 0; i < 4; i++) ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS);
        RoborazziKt.captureRoboImage(activity.getWindow().getDecorView(), "build/reports/assistant-first/" + name + ".png", new RoborazziOptions());
    }

    private Step who(List<CodingAgent> here, List<CodingAgent> store) {
        return (chat, palette) -> {
            AssistantFirstCard card = new AssistantFirstCard(activity, palette, host);
            card.setOffer(new AssistantFirstCard.Offer(here, store, activity.getString(R.string.assistant_first_phone_size, "Gemma E2B", "2.4 GB"), false));
            chat.composer().setFirst(card);
            chat.setAsksWho(true);
        };
    }

    private Step key(String wrong) {
        return (chat, palette) -> {
            who(Collections.emptyList(), Collections.emptyList()).on(chat, palette);
            ArrayList<View> api = new ArrayList<>();
            chat.findViewsWithText(api, activity.getString(R.string.assistant_first_api), View.FIND_VIEWS_WITH_TEXT);
            View row = api.get(0);
            while (!row.hasOnClickListeners()) row = (View) row.getParent();
            row.performClick();
            if (!wrong.isEmpty()) card(chat).setKey(false, wrong);
        };
    }

    private static AssistantFirstCard card(ViewGroup in) {
        for (int i = 0; i < in.getChildCount(); i++) {
            View each = in.getChildAt(i);
            if (each instanceof AssistantFirstCard) return (AssistantFirstCard) each;
            AssistantFirstCard its = each instanceof ViewGroup ? card((ViewGroup) each) : null;
            if (its != null) return its;
        }
        return null;
    }

    private Step tries(boolean jobs) {
        return (chat, palette) -> {
            chat.composer().setModel(jobs ? "Claude Code" : "Gemma", "", PageDock.Model.READY, 62);
            chat.setTries(new AssistantTryCard(activity, palette, jobs, words -> { }));
            chat.setAsksWho(false);
        };
    }

    private Step says(AssistantNoticeView.Content notice, boolean asks) {
        return (chat, palette) -> {
            chat.composer().setModel("Codex", "", PageDock.Model.BUSY, 0);
            chat.composer().setNotice(notice);
            chat.setAsksWho(asks);
        };
    }

    private static final List<CodingAgent> THREE = Arrays.asList(CodingAgent.CLAUDE, CodingAgent.CODEX, CodingAgent.OPENCODE), NONE = Collections.emptyList();

    @Test public void whoAnswers() {
        shoot(DARK, 1f, "who-dark", who(NONE, THREE));
        shoot(LIGHT, 1f, "who-light", who(NONE, THREE));
        shoot(DARK, 1.3f, "who-font130", who(Collections.singletonList(CodingAgent.CLAUDE), THREE.subList(1, 3)));
        shoot(NARROW, 1.3f, "who-narrow", who(NONE, THREE));
        shoot(SIDE, 1f, "who-side", who(NONE, THREE));
        shoot(RTL, 1f, "who-rtl", who(NONE, THREE));
        shoot(GERMAN, 1f, "who-german", who(NONE, THREE));
    }

    @Test public void theKey() {
        shoot(DARK, 1f, "key-dark", key(""));
        shoot(LIGHT, 1f, "key-wrong-light", key("Groq did not accept this key. Copy it again and paste it here."));
        shoot(NARROW, 1.3f, "key-narrow", key("Copy your API key first"));
    }

    @Test public void whatToTry() {
        shoot(DARK, 1f, "try-dark", tries(true));
        shoot(LIGHT, 1f, "try-light", tries(false));
        shoot(NARROW, 1.3f, "try-narrow", tries(true));
        shoot(SIDE, 1f, "try-side", tries(true));
        shoot(RTL, 1f, "try-rtl", tries(true));
        shoot(GERMAN, 1.3f, "try-german", tries(true));
    }

    @Test public void whatIsSaidOverTheField() {
        AssistantNoticeView.Content installs = new AssistantNoticeView.Content("Installing Codex", "430 MB", 62, false, null, null, "Stop", () -> { }, false);
        shoot(DARK, 1f, "installs-dark", says(installs, true));
        shoot(LIGHT, 1.3f, "installs-light", says(installs, true));
        shoot(DARK, 1f, "failed-dark", says(new AssistantNoticeView.Content("Codex was not installed.", "", -1, true, null, null, "Try again", () -> { }, false).closes(() -> { }), true));
        AssistantNoticeView.Content terminal = new AssistantNoticeView.Content("Sign in to Claude Code in a terminal", "It starts there and asks you itself. Then come back here.", -1, false,
            "Cancel", () -> { }, "Open terminal", () -> { }, true);
        shoot(DARK, 1f, "claude-dark", says(terminal, true));
        shoot(LIGHT, 1.3f, "claude-light", says(terminal, true));
        shoot(DARK, 1f, "dock-dark", says(new AssistantNoticeView.Content("Put the Assistant on your Dock?", "It then opens over any screen.", -1, false,
            "Not now", () -> { }, "Add", () -> { }, false), false));
    }
}
