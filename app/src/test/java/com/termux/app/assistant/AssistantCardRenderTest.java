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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The card of what an answer changed, as it is drawn; its pictures with -Preports.renders. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantCardRenderTest {

    private static SettingsCard.Item item(String id, String title, boolean on, boolean along) {
        SettingsCard.Item item = new SettingsCard.Item(id, title, String.valueOf(!on), String.valueOf(on), on ? "Off" : "On", on ? "On" : "Off", along);
        item.before = item.oldValue;
        item.written = item.newValue;
        return item;
    }

    private Activity activity;

    /** The chat after "Turn on glass refraction", with what that moved on its card. */
    private AssistantChatView chat(String mode, float fontScale) {
        return chat(mode, fontScale, "Turn on glass refraction", item("glass.refraction", "Glass refraction", true, false),
            item("battery.reduce_idle", "Reduce idle activity", false, true),
            // Held off before, and off now: kept for Undo, and nothing the user saw move.
            new SettingsCard.Item("glass.live_blur", "Live blur", "false", "false", "Off", "Off", true));
    }

    private AssistantChatView dots(String mode, float fontScale) {
        SettingsCard.Item dots = item("notifications.dots", "Notification dots", true, false);
        dots.missing = true;
        return chat(mode, fontScale, "Show dots on the apps", dots);
    }

    private boolean wentToAllow;

    private AssistantChatView chat(String mode, float fontScale, String asked, SettingsCard.Item... items) {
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
            @Override public void allowDots() { wentToAllow = true; }
        });
        chat.setBackgroundColor(palette.surface);
        activity.setContentView(chat);
        AssistantRows.Context context = new AssistantRows.Context();
        context.cards = Collections.singletonMap(2L, SettingsCard.restore(SettingsCard.Kind.CHANGES, SettingsCard.State.APPLIED,
            Arrays.asList(items), Collections.emptyList()));
        chat.adapter().submit(AssistantRows.build(Arrays.asList(
            new AssistantMessage(1, 1, AssistantMessage.ROLE_USER, asked, AssistantMessage.STATE_COMPLETE, null, 1),
            new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "It is on.", AssistantMessage.STATE_COMPLETE, null, 2)),
            -1, context));
        for (int i = 0; i < 4; i++) ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS);
        return chat;
    }

    @Test
    public void everySwitchThatMovedIsOnTheCard() {
        List<String> words = new ArrayList<>();
        words(chat("w411dp-h891dp-night-xxhdpi", 1f), words);
        assertEquals("[It is on., Glass refraction, Off, On, Reduce idle activity, On, Off, Applied, Undo]",
            words.subList(words.indexOf("It is on."), words.size()).toString());
    }

    @Test
    public void theLineUnderTheDotsGoesToAndroidsPage() {
        AssistantChatView chat = dots("w411dp-h891dp-night-xxhdpi", 1f);
        ArrayList<View> found = new ArrayList<>();
        chat.findViewsWithText(found, activity.getString(R.string.assistant_card_dots_access), View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, found.size());
        ((View) found.get(0).getParent()).performClick();
        assertTrue(wentToAllow);
    }

    private static void words(View view, List<String> out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView && ((TextView) view).length() > 0) out.add(((TextView) view).getText().toString());
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) words(((ViewGroup) view).getChildAt(i), out);
    }

    private void shoot(String mode, float fontScale, String name) {
        com.termux.app.testing.ReportRenders.assumeRequested();
        if (name.startsWith("dots")) dots(mode, fontScale);
        else if (name.startsWith("held")) {
            chat(mode, fontScale, "Save battery", item("battery.reduce_idle", "Reduce idle activity", true, false),
                item("glass.refraction", "Glass refraction", false, true), item("glass.live_blur", "Live blur", false, true));
        }
        else chat(mode, fontScale);
        RoborazziKt.captureRoboImage(activity.getWindow().getDecorView(), "build/reports/assistant-card/" + name + ".png", new RoborazziOptions());
    }

    @Test
    public void pictures() {
        shoot("w411dp-h891dp-night-xxhdpi", 1f, "along-dark");
        shoot("w411dp-h891dp-notnight-xxhdpi", 1f, "along-light");
        shoot("de-w360dp-h800dp-night-xxhdpi", 1.5f, "along-de-font150");
        shoot("ar-ldrtl-w411dp-h891dp-night-xxhdpi", 1f, "along-rtl");
        shoot("w411dp-h891dp-night-xxhdpi", 1f, "held-dark");
        shoot("w411dp-h891dp-notnight-xxhdpi", 1f, "held-light");
        shoot("w411dp-h891dp-night-xxhdpi", 1f, "dots-dark");
        shoot("w411dp-h891dp-notnight-xxhdpi", 1f, "dots-light");
        shoot("de-w360dp-h800dp-night-xxhdpi", 1.5f, "dots-de-font150");
    }
}
