package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.termux.R;
import com.termux.app.setup.progress.SetupProgress;
import com.termux.app.wall.UseAs;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;

/** The Review step says what the flow's end will do, and nothing it will not. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ReviewSectionTest {

    private Context context;
    private SetupState state;

    @Before
    public void setUp() {
        context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            R.style.Theme_TermuxApp_DayNight_NoActionBar);
        state = new SetupState(context, false);
        state.setActions((SetupState.Actions) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {SetupState.Actions.class}, (proxy, method, arguments) -> null));
        state.setUseAs(UseAs.HOME);
        state.picks().seeded = true;
        state.picks().shellSeeded = true;
    }

    private String review() {
        StringBuilder words = new StringBuilder();
        read(new ReviewSection().createView(context, state), words);
        return words.toString();
    }

    private static void read(View view, StringBuilder words) {
        if (view instanceof TextView && view.getVisibility() == View.VISIBLE)
            words.append(((TextView) view).getText()).append('\n');
        if (view instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
                read(((ViewGroup) view).getChildAt(i), words);
    }

    private void says(boolean said, int text) {
        assertEquals(context.getString(text), said, review().contains(context.getString(text)));
    }

    @Test
    public void withoutExtrasNothingInstallsAndTheresNoProgressToFollow() {
        says(true, R.string.first_launch_review_installs_none);
        says(false, R.string.first_launch_review_follow);
        says(false, R.string.first_launch_review_under_way);
        assertTrue(review().contains("New terminals open in Bash."));
    }

    @Test
    public void goingBackToChangeAChoiceUpdatesTheSummary() {
        state.picks().trmxShell = true;
        state.picks().fastfetch = true;
        says(true, R.string.first_launch_review_shell_installs);
        says(true, R.string.first_setup_fastfetch_title);
        says(true, R.string.first_launch_review_follow);

        state.picks().trmxShell = false;
        says(false, R.string.first_launch_review_shell_installs);
        state.picks().skipped = true;
        says(false, R.string.first_setup_fastfetch_title);
        says(true, R.string.first_launch_review_installs_none);
    }

    @Test
    public void whatThePicksStillNeedIsNamedUntilTheyNeedItNoMore() {
        state.picks().assistant = true;
        state.picks().assistantLocal = false;
        state.picks().voiceDictate = true;
        says(true, R.string.first_launch_review_key);
        says(true, R.string.first_launch_review_microphone);
        says(true, R.string.first_launch_perm_notification_access);

        state.picks().assistantKey = "k";
        state.picks().voiceDictate = false;
        state.setUseAs(UseAs.TERMINAL);
        says(false, R.string.first_launch_review_key);
        says(false, R.string.first_launch_review_microphone);
        says(false, R.string.first_launch_perm_notification_access);
        assertFalse(review().contains(context.getString(R.string.first_launch_review_apps)));
    }

    @Test
    public void aFailedTerminalNeedsAttentionAndIsToldOfWhenItIsMended() {
        SetupProgress progress = SetupProgress.get(context);
        boolean[] failed = {true};
        int[] told = {0};
        Runnable watcher = () -> told[0]++;
        progress.setTerminalFailed(() -> failed[0]);
        try {
            says(true, R.string.first_launch_review_attention);
            says(true, R.string.bootstrap_error_title);
            says(false, R.string.first_launch_review_terminal_preparing);

            progress.watch(watcher);
            progress.dismiss(progress.shown());
            told[0] = 0;
            failed[0] = false;
            progress.check();
            assertEquals("Home shows nothing either way, the Review step does", 1, told[0]);
        } finally {
            progress.unwatch(watcher);
            progress.setTerminalFailed(() -> false);
        }
        says(false, R.string.bootstrap_error_title);
    }
}
