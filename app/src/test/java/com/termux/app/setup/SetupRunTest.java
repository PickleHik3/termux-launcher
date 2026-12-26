package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.privileged.PrivilegedBackendManager;
import com.termux.privileged.PrivilegedChoice;
import com.termux.privileged.PrivilegedPolicyStore;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/** A run of the flow by someone who has finished it before, driven by its own buttons. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SetupRunTest {

    private TermuxAppSharedPreferences mPrefs;
    private boolean mPickerOpen;
    /** What the flow last asked of Android's navigation buttons: dark, light, or null for the launcher's own. */
    private int mGroundOverScreen;
    /** What the flow waits to hear once the launcher stands where it opens. */
    @Nullable private Runnable mLanded;
    @androidx.annotation.NonNull private TerminalState mTerminal = TerminalState.READY;
    /** Whether the first Home was asked for with its terminal; null while it was not asked for. */
    @Nullable private Boolean mHomeWithTerminal;

    @Before
    public void finishedBefore() {
        mPrefs = TermuxAppSharedPreferences.build(RuntimeEnvironment.getApplication());
        assertNotNull(mPrefs);
        mPrefs.setSetupWizardVersion(SetupWizardGate.CURRENT);
    }

    @After
    public void tearDown() {
        FlowResume.clear();
    }

    /** Dark mode, a font size or new wallpaper colours start a new activity under the flow. */
    @Test
    public void aRepeatRunCarriesOnInANewActivity() {
        Activity before = activity();
        SetupWizardController run = controller(before);
        run.open(true);
        pause();
        press(before, R.string.first_launch_showcase_continue);
        assertTrue(shows(before, "2 / 5"));
        run.release();

        Activity after = activity();
        assertTrue(controller(after).resumeRun());
        assertTrue("on the step it was on", shows(after, "2 / 5"));
    }

    @Test
    public void nothingIsResumedWithoutARun() {
        Activity activity = activity();
        SetupWizardController controller = controller(activity);
        assertFalse(controller.resumeRun());
        assertFalse(controller.isOpen());
    }

    /** Home after making Trmx the home app starts a second activity, and the run ends there. */
    @Test
    public void aRepeatRunFinishedInAnotherActivityClosesHere() {
        SetupWizardController first = controller(activity());
        first.open(true);
        Activity second = activity();
        SetupWizardController other = controller(second);
        assertTrue(other.resumeRun());
        first.onActivityResumed();
        assertTrue("still under way", first.isOpen());

        for (int label : new int[] {R.string.first_launch_showcase_continue, R.string.setup_continue,
                R.string.setup_continue, R.string.setup_continue}) {
            pause();
            press(second, label);
        }
        pause();
        press(second, shows(second, second.getString(R.string.flow_review_open_home))
            ? R.string.flow_review_open_home : R.string.flow_review_open_terminal);
        assertFalse(other.isOpen());
        first.onActivityResumed();
        assertFalse(first.isOpen());
    }

    /** Connect has nothing to connect to yet, so it leads to the app. */
    @Test
    public void connectingWithoutShizukuOpensItsDownloadPage() throws Exception {
        Intent opened = connectShizuku();
        assertNotNull("nothing happened", opened);
        assertEquals("https://shizuku.rikka.app/download/", opened.getDataString());
    }

    @Test
    public void connectingWithShizukuInstalledStaysHere() throws Exception {
        PackageInfo shizuku = new PackageInfo();
        shizuku.packageName = "moe.shizuku.privileged.api";
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(shizuku);
        assertNull(connectShizuku());
    }

    /** Continue on the Shizuku card: what it opened once the launcher had looked for a backend. */
    @Nullable
    private Intent connectShizuku() throws Exception {
        // Shizuku only: the search for root would run the build machine's own su.
        PrivilegedPolicyStore.setChoice(RuntimeEnvironment.getApplication(), PrivilegedChoice.SHIZUKU);
        Activity activity = dressed(Robolectric.buildActivity(Activity.class).setup().get());
        SetupWizardController run = controller(activity);
        run.open(true);
        run.onContinue(SetupCards.SHIZUKU);
        PrivilegedBackendManager.getInstance().initializeIfNeeded(activity).get(10, TimeUnit.SECONDS);
        for (int i = 0; i < 20; i++) {
            ShadowLooper.idleMainLooper();
            Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
            if (opened != null) return opened;
            Thread.sleep(50);
        }
        return null;
    }

    /** Opened by mistake, or only to look: Back on the first step ends the run, its picks with it. */
    @Test
    public void backOnTheFirstStepLeavesARepeatRun() {
        SetupWizardController run = controller(activity());
        run.open(true);
        pause();
        run.onContinue();
        run.handleBack();
        assertTrue("the first step again", run.isOpen());
        run.handleBack();
        assertFalse(run.isOpen());
        assertFalse("nothing left to carry on", controller(activity()).resumeRun());
    }

    /** Swiped away. The other activity of the same run, left behind earlier, does not end it. */
    @Test
    public void swipingAwayARepeatRunGivesItUp() {
        SetupWizardController first = controller(activity());
        first.open(true);
        SetupWizardController second = controller(activity());
        assertTrue(second.resumeRun());
        first.onActivityFinished();
        assertTrue("carried on in the second", FlowResume.pending());
        second.onActivityFinished();
        assertFalse(controller(activity()).resumeRun());
    }

    @Test
    public void swipingAwayAFirstLaunchKeepsIt() {
        mPrefs.setSetupWizardVersion(0);
        SetupWizardController run = controller(activity());
        run.open(false);
        run.onActivityFinished();
        assertTrue(controller(activity()).resumeRun());
    }

    @Test
    public void backOnTheFirstStepKeepsAFirstLaunch() {
        mPrefs.setSetupWizardVersion(0);
        SetupWizardController run = controller(activity());
        run.open(false);
        run.handleBack();
        assertTrue(run.isOpen());
    }

    /** The picker takes a moment to build and rise: the page stands until it covers it. */
    @Test
    public void thePageStaysUnderTheWallpaperPicker() {
        Activity activity = activity();
        SetupWizardController run = controller(activity);
        run.open(true);
        for (int label : new int[] {R.string.first_launch_showcase_continue, R.string.setup_continue,
                R.string.setup_continue, R.string.setup_continue}) {
            pause();
            press(activity, label);
        }
        pause();
        View row = find(activity.findViewById(R.id.window_layers_root),
            activity.getString(R.string.first_launch_look_picture));
        while (!row.isClickable()) row = (View) row.getParent();
        row.performClick();
        pause();
        String photo = activity.getString(R.string.flow_wallpaper_photo);
        ((View) find(activity.findViewById(R.id.window_layers_root), photo).getParent()).performClick();
        assertTrue("the picker has the screen", run.isSuspended());
        assertTrue(shows(activity, photo));
        run.resumeFromPicker();
        assertTrue(run.isActive());
        assertTrue(shows(activity, photo));
    }

    /** Setting the wallpaper changes the colours, which can start a new activity under the picker. */
    @Test
    public void aRunRebuiltUnderThePickerShowsItsPageUnlessThePickerComesBack() {
        controller(activity()).open(true);
        FlowResume.picking(true);

        mPickerOpen = true;
        SetupWizardController waits = controller(activity());
        waits.resumePage();
        assertFalse("the picker is the first frame", waits.isOpen());

        mPickerOpen = false;
        SetupWizardController run = controller(activity());
        run.resumePage();
        assertTrue("Done was pressed: the page is the first frame", run.isActive());
    }

    @Test
    public void aDoubleTapAnswersOnePage() {
        Activity activity = activity();
        controller(activity).open(true);
        pause();
        press(activity, R.string.first_launch_showcase_continue);
        press(activity, R.string.setup_continue);
        assertTrue("the second tap is not for the page it brought up", shows(activity, "2 / 5"));
        pause();
        press(activity, R.string.setup_continue);
        assertTrue(shows(activity, "3 / 5"));
    }

    /** Home flashed by for a second on the way to the terminal. */
    @Test
    public void theLastPageStaysUntilTheLauncherHasLanded() {
        Activity activity = activity();
        SetupWizardController run = lastPage(activity);
        run.onContinue();
        assertFalse(run.isOpen());
        assertTrue("over the launcher on its way", shows(activity, "5 / 5"));
        assertNotNull(mLanded);
        mLanded.run();
        assertFalse(shows(activity, "5 / 5"));
    }

    @Test
    public void theLastPageGoesEvenIfTheLauncherNeverSaysItLanded() {
        Activity activity = activity();
        lastPage(activity).onContinue();
        ShadowLooper.idleMainLooper(3, TimeUnit.SECONDS);
        assertFalse(shows(activity, "5 / 5"));
    }

    /** Someone quick is done before the terminal is: Home would have stayed without the one it promised. */
    @Test
    public void aTerminalStillBeingSetUpHasItsWindowOnTheFirstHome() {
        mPrefs.setSetupWizardVersion(0);
        mTerminal = TerminalState.PREPARING;
        lastPage(activity(), false).onContinue();
        assertEquals(Boolean.TRUE, mHomeWithTerminal);
    }

    private SetupWizardController lastPage(Activity activity) {
        return lastPage(activity, true);
    }

    private SetupWizardController lastPage(Activity activity, boolean updater) {
        SetupWizardController run = controller(activity);
        run.open(updater);
        for (int i = 0; i < 4; i++) run.onContinue();
        assertTrue(shows(activity, "5 / 5"));
        return run;
    }

    /** White icons and buttons on the pages' light ground could not be told from it. */
    @Test
    @Config(qualifiers = "notnight")
    public void androidsIconsReadOnTheLightPagesAndGoBackAfter() {
        SetupWizardController run = controller(activity());
        run.open(true);
        assertTrue(androidx.core.graphics.ColorUtils.calculateLuminance(mGroundOverScreen) > 0.5);
        run.handleBack();
        assertEquals(0, mGroundOverScreen);
    }

    @Test
    @Config(qualifiers = "night")
    public void androidsIconsReadOnTheDarkPages() {
        controller(activity()).open(true);
        assertTrue(mGroundOverScreen != 0
            && androidx.core.graphics.ColorUtils.calculateLuminance(mGroundOverScreen) < 0.5);
    }

    // ---- the window ---------------------------------------------------------------------------

    private static Activity activity() {
        return dressed(Robolectric.buildActivity(Activity.class).get());
    }

    private static Activity dressed(Activity activity) {
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FrameLayout root = new FrameLayout(activity);
        root.setId(R.id.window_layers_root);
        FrameLayout terminal = new FrameLayout(activity);
        terminal.setId(R.id.terminal_root_container);
        root.addView(terminal);
        activity.setContentView(root);
        return activity;
    }

    private SetupWizardController controller(Activity activity) {
        SetupWizardController.TerminalSetup terminal = new SetupWizardController.TerminalSetup() {
            @Override public TerminalState state() { return mTerminal; }
            @Override public void retry() { }
            @Override public void explain() { }
        };
        SetupWizardController.WallpaperScreen wallpaper = new SetupWizardController.WallpaperScreen() {
            @Override public boolean refused() {
                return false;
            }
            @Override public void changed(boolean set) { }
            @Override public void takeColours() { }
        };
        SetupWizardController.Landing landing = new SetupWizardController.Landing() {
            @Override public void land(boolean home, @NonNull Runnable landed) {
                mLanded = landed;
            }
            @Override public boolean canPractise() {
                return false;
            }
            @Override public void practise() { }
        };
        return new SetupWizardController((SetupWizardController.Host) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {SetupWizardController.Host.class},
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "context":
                    case "activity": return activity;
                    case "findView": return activity.findViewById((Integer) args[0]);
                    case "terminalSetup": return terminal;
                    case "wallpaper": return wallpaper;
                    case "preferences": return mPrefs;
                    case "isWallpaperPickerOpen": return mPickerOpen;
                    case "startHome":
                        mHomeWithTerminal = (Boolean) args[0];
                        return null;
                    case "landing": return landing;
                    case "groundOverScreen":
                        mGroundOverScreen = (Integer) args[0];
                        return null;
                    default: return method.getReturnType() == boolean.class ? false : null;
                }
            }));
    }

    /** Long enough that the next tap is a new one. */
    private static void pause() {
        SystemClock.sleep(Duration.ofSeconds(1).toMillis());
    }

    private static void press(Activity activity, int label) {
        View button = find(activity.findViewById(R.id.window_layers_root), activity.getString(label));
        assertNotNull(activity.getString(label), button);
        button.performClick();
    }

    private static boolean shows(Activity activity, String text) {
        return find(activity.findViewById(R.id.window_layers_root), text) != null;
    }

    private static View find(View view, String text) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View found = find(((ViewGroup) view).getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }
}
