package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.termux.R;
import com.termux.app.chrome.wallpaper.SetupWallpaper;
import com.termux.app.chrome.wallpaper.TrmxWallpapers;
import com.termux.app.install.PackageEstimate;
import com.termux.app.install.PackageEstimates;
import com.termux.app.look.TrmxLooks;
import com.termux.app.wall.UseAs;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;

/** The Review step says what the flow's end will do, and nothing it will not. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ReviewSectionTest {

    private Context context;
    private SetupState state;
    private TerminalState terminal = TerminalState.READY;

    @Before
    public void setUp() {
        context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            R.style.Theme_TermuxApp_DayNight_NoActionBar);
        state = new SetupState(context, false);
        state.setActions((SetupState.Actions) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {SetupState.Actions.class}, (proxy, method, arguments) ->
                method.getName().equals("terminal") ? terminal
                    : method.getName().equals("wallpaperRefused") ? (Object) true : null));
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
    public void withoutExtrasNothingInstalls() {
        says(true, R.string.first_launch_review_installs_none);
        says(false, R.string.first_launch_review_under_way);
        says(false, R.string.flow_extras_tools);
        says(true, R.string.flow_extras_none);
        says(true, R.string.first_setup_shell_stock_title);
    }

    /** The Trmx setup is nearly all of a first download, and it was the one row without a size. */
    @Test
    public void theTrmxSetupSaysItsSize() {
        PackageEstimates.Source real = PackageEstimates.source;
        PackageEstimates.source = (app, packages) -> new PackageEstimate(PackageEstimate.State.SIZED,
            20_000_000L, 100_000_000L);
        PackageEstimates.get().forget();
        try {
            state.picks().trmxShell = true;
            long until = System.currentTimeMillis() + 5_000;
            while (!review().contains("19 MB") && System.currentTimeMillis() < until) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                Thread.yield();
            }
            String said = review();
            assertTrue(said, said.contains("19 MB"));
        } finally {
            PackageEstimates.source = real;
            PackageEstimates.get().forget();
        }
    }

    @Test
    public void goingBackToChangeAChoiceUpdatesTheSummary() {
        state.picks().trmxShell = true;
        state.picks().fastfetch = true;
        says(true, R.string.first_launch_review_shell_installs);
        says(true, R.string.first_setup_fastfetch_title);
        says(false, R.string.first_launch_review_installs_none);

        state.picks().trmxShell = false;
        state.picks().fastfetch = false;
        says(false, R.string.first_launch_review_shell_installs);
        says(true, R.string.first_launch_review_installs_none);
    }

    @Test
    public void whatThePicksStillNeedIsNamedUntilTheyNeedItNoMore() {
        state.picks().assistant = true;
        state.picks().assistantLocal = false;
        state.picks().voiceDictate = true;
        says(true, R.string.first_launch_review_key);
        says(true, R.string.first_launch_perm_microphone);
        says(true, R.string.first_launch_perm_home_app);
        // Notification dots were not asked about, so they are not brought up here either.
        says(false, R.string.first_launch_perm_notification_access);

        state.picks().assistantKey = "k";
        state.picks().voiceDictate = false;
        state.setUseAs(UseAs.TERMINAL);
        says(false, R.string.first_launch_review_key);
        says(false, R.string.first_launch_perm_microphone);
        says(false, R.string.first_launch_perm_home_app);
    }

    /** Setup used to end with the old launcher still on the Home button: nobody scrolled to the row. */
    @Test
    public void theHomeAppIsOfferedBeforeTheChoices() {
        String home = context.getString(R.string.first_launch_perm_home_app);
        String words = review();
        assertTrue(words, words.contains(home)
            && words.indexOf(home) < words.indexOf(context.getString(R.string.first_launch_review_choices)));
        assertEquals("once", words.indexOf(home), words.lastIndexOf(home));
        state.setUseAs(UseAs.TERMINAL);
        says(false, R.string.first_launch_perm_home_app);
    }

    @Test
    public void theButtonSaysWhereItLeadsAndWaitsOnlyWhereThereIsNothingToOpen() {
        button(UseAs.HOME, TerminalState.PREPARING, R.string.flow_review_open_home, true);
        button(UseAs.TERMINAL_HOME, TerminalState.PREPARING, R.string.flow_review_open_home, true);
        button(UseAs.TERMINAL_HOME, TerminalState.FAILED, R.string.flow_review_open_home, true);
        button(UseAs.TERMINAL_HOME, TerminalState.READY, R.string.flow_review_open_terminal, true);
        button(UseAs.TERMINAL, TerminalState.READY, R.string.flow_review_open_terminal, true);
        button(UseAs.TERMINAL, TerminalState.PREPARING, R.string.flow_terminal_preparing, false);
        button(UseAs.TERMINAL, TerminalState.FAILED, R.string.flow_try_again, true);
        button(UseAs.TERMINAL, TerminalState.UNSUPPORTED, R.string.flow_review_open_anyway, true);
    }

    private void button(UseAs useAs, TerminalState now, int words, boolean enabled) {
        state.setUseAs(useAs);
        terminal = now;
        ReviewSection review = new ReviewSection();
        String when = useAs + " " + now;
        assertEquals(when, context.getString(words), review.primary(context, state));
        assertEquals(when, enabled, review.primaryEnabled(state));
        boolean opens = words == R.string.flow_review_open_home || words == R.string.flow_review_open_terminal
            || words == R.string.flow_review_open_anyway;
        assertEquals(when, opens, review.onContinue(state));
        assertEquals("nobody is held on the last page: " + when, !opens, review.secondary(context, state) != null);
    }

    @Test
    public void aTerminalThatIsNotThereIsNeverCalledReady() {
        terminal = TerminalState.READY;
        says(true, R.string.flow_review_title);
        terminal = TerminalState.PREPARING;
        says(false, R.string.flow_review_title);
        says(true, R.string.flow_review_preparing_home);
        terminal = TerminalState.FAILED;
        says(false, R.string.flow_review_title);
        says(true, R.string.flow_review_failed_home);
        says(true, R.string.flow_details);
    }

    @Test
    public void theWallpaperIsNamedAndOnlyThePhonesAsksForAccess() {
        SetupWallpaper.setNowForTest(new SetupWallpaper.Now(null, false, false, null));
        try {
            state.picks().lookId = TrmxLooks.FROSTED;
            state.picks().wallpaperOffered = true;
            state.picks().wallpaper = TrmxWallpapers.RIDGE;
            says(true, R.string.trmx_wallpaper_ridge);
            says(false, R.string.first_launch_look_wallpaper);
            state.picks().wallpaper = SetupWallpaper.PHONE;
            says(true, R.string.flow_wallpaper_phone);
            says(true, R.string.first_launch_look_wallpaper);
            says(false, R.string.trmx_wallpaper_ridge);
        } finally {
            SetupWallpaper.setNowForTest(null);
        }
    }
}
