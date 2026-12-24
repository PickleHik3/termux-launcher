package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.shared.termux.TermuxConstants;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

/** The guard across restarts: a new {@link GraphicsGuard} on the same files is the launcher starting again. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class GraphicsGuardTest {

    private static final String PHONE = "acme/one/one:14/AB/1:user/release-keys";
    private static final int GONE = 999_999_99;

    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private Context context;
    private X11GpuProfileStore store;
    private int boot = 7;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit().clear().commit();
        store = new X11GpuProfileStore(context);
    }

    private File tryNote() {
        return new File(temp.getRoot(), "trying");
    }

    /** The launcher starts, on a phone that started {@link #boot} times. */
    private GraphicsGuard start() {
        return new GraphicsGuard(context, tryNote(), new File(temp.getRoot(), "in-use"), () -> boot, PHONE);
    }

    private void noteFromTheTest(String profile, int atBoot) throws Exception {
        Files.write(tryNote().toPath(), (profile + "\t" + atBoot + "\t" + GONE + "\t" + PHONE + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static X11GpuProbe.Result phone(boolean driversInstalled) {
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.eglVendor = "mali";
        in.glRenderer = "Mali-G78";
        in.mesaDri = true;
        in.virglServer = driversInstalled;
        in.angle = driversInstalled;
        return X11GpuProbe.evaluate(in);
    }

    private static String automatic(GraphicsGuard guard) {
        return guard.evidence(phone(true)).automatic(phone(true)).profile.id;
    }

    @Test public void aForcedRestartWithADriverAtWorkBlocksItAndGoesBackToAutomatic() {
        store.setPick("virgl");
        GraphicsGuard.Use use = start().begin(X11GpuProbe.Profile.VIRGL);
        // The app's own command ends at once and leaves the app running, as Code-OSS does.
        use.ended();
        boot++;

        GraphicsGuard after = start();
        assertTrue(after.froze().containsKey("virgl"));
        assertFalse(after.froze().get("virgl").testing);
        assertEquals(X11GpuProfileStore.AUTO, store.pick());
        assertEquals("software", X11LinuxAppRunner.installedEnv(phone(true), "virgl", false, after.evidence(phone(true))).profile.id);
        boot++;
        assertTrue("it stays blocked", start().froze().containsKey("virgl"));

        start().allow("virgl");
        assertTrue("until the user chooses it again", start().froze().isEmpty());
    }

    @Test public void aProperShutdownOrOnlyTheLaunchersProcessGoingBlocksNothing() {
        GraphicsGuard guard = start();
        guard.begin(X11GpuProbe.Profile.VIRGL);
        guard.shuttingDown();
        boot++;
        assertTrue(start().froze().isEmpty());

        start().begin(X11GpuProbe.Profile.VIRGL);
        GraphicsGuard sameBoot = start();
        assertTrue(sameBoot.froze().isEmpty());
        boot++;
        assertTrue("its apps may have been open still", start().froze().containsKey("virgl"));
    }

    @Test public void aFreezeInTheTestLeavesTheDriverInUse() throws Exception {
        store.saveResults(X11GpuProfileStore.Results.parse("software\tok\t15\tx\nvirgl-angle\tok\t90\tx\nvirgl\tok\t80\tx\n", 5L));
        start().evidence(phone(false));
        store.saveResults(store.results().at(System.currentTimeMillis()));
        assertEquals("virgl-angle", automatic(start()));
        noteFromTheTest("virgl", boot);
        boot++;

        GraphicsGuard after = start();
        assertTrue(after.froze().get("virgl").testing);
        assertEquals("virgl-angle", automatic(after));
        assertFalse(tryNote().exists());

        setUp();
        assertEquals("one it drew with before there was a test", "virgl-angle", automatic(start()));
        noteFromTheTest("virgl", boot);
        boot++;
        assertEquals("virgl-angle", automatic(start()));
        noteFromTheTest("virgl-angle", boot);
        boot++;
        assertEquals("until it freezes the phone itself", "software", automatic(start()));
    }

    @Test public void aTestEndedPartWayChangesNothingAndIsNoResult() throws Exception {
        assertEquals("virgl-angle", automatic(start()));
        noteFromTheTest("virgl-angle", boot);
        GraphicsGuard guard = start();
        assertTrue(guard.froze().isEmpty());
        assertEquals("virgl-angle", automatic(guard));
        assertFalse(guard.evidence(phone(true)).tested());
    }

    @Test public void anUpdateKeepsTheDriverInUseAndANewPhoneStartsOnSoftware() {
        assertEquals("virgl-angle", automatic(start()));
        assertEquals("virgl-angle", automatic(start()));

        setUp();
        start().evidence(phone(false));
        assertEquals("a driver installed later is not used untested", "software", automatic(start()));
    }

    /** The better-ranked driver is installed too, but this phone never drew with it. */
    @Test public void aHandPickedDriverThatFrozeThePhoneIsFollowedBySoftware() {
        store.setPick("virgl");
        start().evidence(phone(true));
        start().begin(X11GpuProbe.Profile.VIRGL);
        boot++;
        assertEquals("software", automatic(start()));

        setUp();
        store.setPick("software");
        start().evidence(phone(true));
        store.setPick(X11GpuProfileStore.AUTO);
        assertEquals("it drew in software", "software", automatic(start()));

        setUp();
        store.setPick("virgl");
        start().evidence(phone(false));
        store.setPick(X11GpuProfileStore.AUTO);
        assertEquals("the pick was not installed, so it drew in software then too", "software", automatic(start()));
    }

    @Test public void anotherPhonesTestSaysNothingHere() {
        start().evidence(phone(false));
        String rows = "software\tok\t15\tx\nvirgl-angle\tok\t90\tx\n";
        long later = System.currentTimeMillis() + 1000L;
        store.saveResults(X11GpuProfileStore.Results.parse(rows + "phone\tacme/two/two:14/AB/1:user/release-keys\t120\t1\n", later));
        assertNull(start().evidence(phone(true)).results);
        store.saveResults(X11GpuProfileStore.Results.parse(rows + "phone\tacme/one/one:15/CD/2:user/release-keys\t120\t1\n", later));
        assertEquals("an Android update keeps them", "virgl-angle", automatic(start()));
    }

    @Test public void softwareIsNeverNoted() {
        assertNull(start().begin(X11GpuProbe.Profile.SOFTWARE));
        assertEquals(Collections.emptyList(), java.util.Arrays.asList(temp.getRoot().list()));
    }

    @Test public void aTestDroppedFromTheLineDidNotFinish() {
        assertEquals(GraphicsBenchmarkOnHome.End.GOING, GraphicsBenchmarkOnHome.end(true, false, false));
        assertEquals(GraphicsBenchmarkOnHome.End.FINISHED, GraphicsBenchmarkOnHome.end(false, true, true));
        assertEquals(GraphicsBenchmarkOnHome.End.NOT_FINISHED, GraphicsBenchmarkOnHome.end(false, true, false));
        assertEquals("the install ahead of it was the last job", GraphicsBenchmarkOnHome.End.NOT_FINISHED,
            GraphicsBenchmarkOnHome.end(false, false, true));
    }
}
