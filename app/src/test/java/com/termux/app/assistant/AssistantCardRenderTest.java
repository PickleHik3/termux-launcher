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
    /** The answer whose Put everything back was tapped. */
    private long undone;
    /** What stands before the question, a card of its own; null for nothing. */
    private SettingsCard.State earlier;

    private static SettingsCard.Item value(String id, String title, String old, String now) {
        SettingsCard.Item item = new SettingsCard.Item(id, title, old, now, old, now);
        item.before = old;
        item.written = now;
        return item;
    }

    private static SettingsCard.Item part(String id, String title) {
        return new SettingsCard.Item(id, title, "", "", "", "");
    }

    /** An answer that made the launcher over, after one that changed a single thing. */
    private AssistantChatView makeover(String mode, float fontScale, SettingsCard.State before, int settings) {
        earlier = before;
        SettingsCard.Item[] all = {value("theme.mode", "Theme", "System", "Dark"), value("look.margin", "Margin", "8", "12"),
            value("windows.corners", "Corners", "16", "24"), item("windows.rim", "Rim", false, false), value("keyboard.key_corners", "Key corners", "6", "12"),
            value("bar.app_gap", "Space between apps", "4", "8"), item("rail", "Rail", false, false)};
        List<SettingsCard.Item> items = new ArrayList<>(Arrays.asList(all).subList(0, settings));
        items.add(part("dock/all", "The Dock's buttons"));
        items.add(part("wallpaper/home", "The wallpaper"));
        items.add(part("file/.termux/colors.properties", "~/.termux/colors.properties"));
        AssistantChatView chat = chat(mode, fontScale, "Make it all darker and calmer", items.toArray(new SettingsCard.Item[0]));
        earlier = null;
        return chat;
    }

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
            @Override public void undoChat(long messageId) { undone = messageId; }
        });
        chat.setBackgroundColor(palette.surface);
        activity.setContentView(chat);
        AssistantRows.Context context = new AssistantRows.Context();
        List<AssistantMessage> messages = new ArrayList<>();
        SettingsCard card = SettingsCard.restore(SettingsCard.Kind.CHANGES, SettingsCard.State.APPLIED, Arrays.asList(items), Collections.emptyList());
        context.cards = new java.util.HashMap<>();
        if (earlier != null) {
            messages.add(new AssistantMessage(8, 1, AssistantMessage.ROLE_USER, "Smaller gaps, please", AssistantMessage.STATE_COMPLETE, null, 1));
            messages.add(new AssistantMessage(9, 1, AssistantMessage.ROLE_ASSISTANT, "The gaps are smaller now.", AssistantMessage.STATE_COMPLETE, null, 1));
            context.cards.put(9L, SettingsCard.recorded(earlier, Collections.singletonList(value("windows.gap", "Gap between windows", "12", "4")),
                Collections.emptyList(), earlier == SettingsCard.State.UNDONE ? Arrays.asList("windows.gap", "dock/all") : Collections.emptyList(),
                earlier == SettingsCard.State.UNDONE ? Collections.singletonList("wallpaper/lock") : Collections.emptyList()));
            card = SettingsCard.recorded(SettingsCard.State.APPLIED, Arrays.asList(items), Collections.emptyList());
        }
        context.cards.put(2L, card);
        messages.add(new AssistantMessage(1, 1, AssistantMessage.ROLE_USER, asked, AssistantMessage.STATE_COMPLETE, null, 1));
        messages.add(new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, earlier == null ? "It is on." : "All of it is darker now.", AssistantMessage.STATE_COMPLETE, null, 2));
        chat.adapter().submit(AssistantRows.build(messages, -1, context));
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

    private View saying(View in, int text) {
        ArrayList<View> found = new ArrayList<>();
        in.findViewsWithText(found, activity.getString(text), View.FIND_VIEWS_WITH_TEXT);
        found.removeIf(each -> each.getVisibility() != View.VISIBLE);
        return found.isEmpty() ? null : found.get(0);
    }

    @Test
    public void aLongListOpensAtATap() {
        AssistantChatView chat = makeover("w411dp-h891dp-night-xxhdpi", 1f, SettingsCard.State.APPLIED, 7);
        List<String> words = new ArrayList<>();
        words(chat, words);
        String more = activity.getString(R.string.assistant_card_more, 2), file = "~/.termux/colors.properties";
        assertTrue(words.toString(), words.contains(more) && !words.contains(file));
        ArrayList<View> found = new ArrayList<>();
        chat.findViewsWithText(found, more, View.FIND_VIEWS_WITH_TEXT);
        found.get(0).performClick();
        words.clear();
        words(chat, words);
        assertTrue(words.toString(), !words.contains(more) && words.contains(file) && words.contains(activity.getString(R.string.assistant_card_part_dock)));
    }

    @Test
    public void everythingGoesBackFromTheNewestCard_whereAnEarlierOneStandsToo() {
        AssistantChatView chat = makeover("w411dp-h891dp-night-xxhdpi", 1f, SettingsCard.State.APPLIED, 2);
        saying(chat, R.string.assistant_card_undo_chat).performClick();
        assertEquals(2L, undone);
        chat = makeover("w411dp-h891dp-night-xxhdpi", 1f, SettingsCard.State.UNDONE, 2);
        assertEquals("one change has its own Undo", null, saying(chat, R.string.assistant_card_undo_chat));
        List<String> words = new ArrayList<>();
        words(chat, words);
        String dock = activity.getString(R.string.assistant_card_part_dock);
        String not = activity.getString(R.string.launcher_state_not_back, activity.getString(R.string.assistant_card_part_lock));
        assertTrue(words.toString(), words.stream().anyMatch(each -> each.startsWith(activity.getString(R.string.assistant_card_left, "")) && each.endsWith(", " + dock + "\n" + not)));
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
        else if (name.startsWith("many")) makeover(mode, fontScale, SettingsCard.State.APPLIED, 7);
        else if (name.startsWith("few")) makeover(mode, fontScale, SettingsCard.State.UNDONE, 0);
        else chat(mode, fontScale);
        RoborazziKt.captureRoboImage(activity.getWindow().getDecorView(), "build/reports/assistant-card/" + name + ".png", new RoborazziOptions());
    }

    @Test
    public void pictures() {
        for (String name : new String[] {"many", "few"}) {
            shoot("w411dp-h891dp-night-xxhdpi", 1f, name + "-dark");
            shoot("w411dp-h891dp-notnight-xxhdpi", 1f, name + "-light");
            shoot("de-w360dp-h800dp-night-xxhdpi", 1.3f, name + "-de-font130");
        }
        shoot("ar-ldrtl-w411dp-h891dp-night-xxhdpi", 1f, "many-rtl");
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
