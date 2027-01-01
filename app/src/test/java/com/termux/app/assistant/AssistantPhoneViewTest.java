package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.assistant.phone.PhoneControl;
import com.termux.app.theme.TermuxThemeManager;
import com.termux.shared.theme.NightMode;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** What stands over the apps while the Assistant uses the phone: every word of it is read, however it changes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantPhoneViewTest {
    private static final PhoneControl.State[] ORDER = {PhoneControl.State.WORKS, PhoneControl.State.PAUSED, PhoneControl.State.WORKS,
        PhoneControl.State.DONE};

    @Test
    public void everyStateIsReadInFull() {
        for (String language : new String[] {"en", "de", "fr", "es", "pt", "ru"}) {
            for (float scale : new float[] {1f, 1.5f, 2f}) {
                RuntimeEnvironment.setQualifiers(language + "-w360dp-h800dp-xhdpi");
                RuntimeEnvironment.setFontScale(scale);
                Activity activity = Robolectric.setupActivity(Activity.class);
                AssistantPhoneView view = new AssistantPhoneView(new ContextThemeWrapper(activity, R.style.Theme_TermuxActivity_DayNight_NoActionBar),
                    new Quiet());
                int most = AssistantUi.dp((Context) activity, 344);
                for (PhoneControl.State state : ORDER) {
                    view.show(state, true, null);
                    view.measure(View.MeasureSpec.makeMeasureSpec(most, View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED);
                    view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
                    whole(view, language + " " + scale + " " + state);
                    if (state == PhoneControl.State.WORKS) {
                        assertEquals("round", view.getWidth(), view.getHeight());
                        assertTrue("a finger meets it", view.getWidth() >= AssistantUi.dp((Context) activity, 48));
                    }
                }
            }
        }
    }

    /** The line round Stop: by the checklist where there is one, a part of what is left with each step where not, and never back. */
    @Test public void theLineRoundStopFillsWithEachStep() {
        assertEquals(.1f, AssistantPhone.done("1/5 Open the photos\n[ ] Rename them", 1), .001f);
        assertEquals(.7f, AssistantPhone.done("4/5 Rename them", 20), .001f);
        assertEquals("nothing done yet", 0f, AssistantPhone.done(null, 0), 0f);
        float last = 0f;
        for (int steps = 1; steps < 60; steps++) {
            float now = AssistantPhone.done(null, steps);
            assertTrue("it goes on, and is never full before the end", now > last && now < 1f);
            last = now;
        }
        assertEquals("a list that does not count is none", AssistantPhone.done(null, 2), AssistantPhone.done("x/y Go", 2), 0f);
        Activity activity = Robolectric.setupActivity(Activity.class);
        AssistantPhoneView view = new AssistantPhoneView(new ContextThemeWrapper(activity, R.style.Theme_TermuxActivity_DayNight_NoActionBar), new Quiet());
        view.fill(.6f);
        view.fill(.2f);
        assertEquals(.6f, view.filled(), 0f);
    }

    /** The phone in day or night, the launcher's Theme on each of its choices: the card is the launcher's. */
    @Test
    public void itWearsTheLaunchersThemeOverAnyPhone() {
        NightMode before = NightMode.getAppNightMode();
        try {
            for (String phone : new String[] {"notnight", "night"}) for (NightMode theme : NightMode.values()) {
                RuntimeEnvironment.setQualifiers("w360dp-h800dp-port-" + phone + "-xhdpi");
                NightMode.setAppNightMode(theme.getName());
                Context app = RuntimeEnvironment.getApplication(), card = TermuxThemeManager.launcherTheme(app);
                boolean night = theme == NightMode.SYSTEM ? phone.equals("night") : theme.forcesNight();
                String where = "Theme " + theme + " on a phone in " + phone;
                assertEquals(where, night, NightMode.isNight(card));
                int surface = MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurface, 0xFF808080);
                assertEquals(where + ", its surface", night, ColorUtils.calculateLuminance(surface) < .18);
                assertEquals(where + ", true black", theme == NightMode.BLACK && night, surface == 0xFF000000);
            }
        } finally {
            NightMode.setAppNightMode(before.getName());
        }
    }

    private static void whole(@NonNull ViewGroup in, @NonNull String where) {
        for (int i = 0; i < in.getChildCount(); i++) {
            View child = in.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            assertTrue(where + ": within", child.getLeft() >= 0 && child.getRight() <= in.getWidth());
            if (child instanceof ViewGroup) whole((ViewGroup) child, where);
            else if (child instanceof TextView) {
                TextView text = (TextView) child;
                assertEquals(where + ": " + text.getText(), 0, text.getLayout().getEllipsisCount(text.getLayout().getLineCount() - 1));
            }
        }
    }

    static final class Quiet implements AssistantPhoneView.Actions {
        @Override public void stop() { }
        @Override public void goOn() { }
        @Override public void openChat() { }
        @Override public void touchedElsewhere(boolean finger) { }
        @Override public void redress() { }
        @Override public void answer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) { }
        @Override public void choose(long messageId, int step, @NonNull String choice) { }
    }
}
