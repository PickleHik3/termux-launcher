package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;

import com.termux.R;
import com.termux.app.TermuxService;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeItem;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** A command made for Termux that fails in a separate terminal is offered again there, as in the launcher. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P)
public class SeparateTerminalNoticeTest {

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private final File shipped = MadeForTermuxNotice.sAsTermux;
    private Context context;
    private TermuxService service;
    private TerminalSession shell;
    private ActivityController<SeparateTerminalActivity> window;

    @Before
    public void setUp() throws Exception {
        MadeForTermuxNotice.sAsTermux = folder.newFile("as-termux");
        context = RuntimeEnvironment.getApplication();
        service = Robolectric.buildService(TermuxService.class).create().get();
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
            new ComponentName(context, TermuxService.class), service.onBind(new Intent()));
        TermuxSession made = service.createTermuxSession("/bin/sh", null, null, "/", true, "build");
        assertNotNull(made);
        shell = made.getTerminalSession();
        window = Robolectric.buildActivity(SeparateTerminalActivity.class,
            SeparateTerminalActivity.intent(context, shell.mHandle)).create().start().resume();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        // A view with a size would start the shell, which takes a device.
        ReflectionHelpers.setField(shell, "mEmulator", new TerminalEmulator(shell, false, 60, 20, 10, 20, 2000, null));
    }

    @After
    public void tearDown() {
        MadeForTermuxNotice.sAsTermux = shipped;
        SeparateTerminals.shared().forget(shell.mHandle);
        service.killTermuxSession(shell);
    }

    /** A prompt, a command that ends with {@code exit}, and the next prompt. */
    private void runs(String output, int exit) {
        byte[] said = ("\033]133;A\007$ \033]133;B\007cat notes\r\n\033]133;C\007" + output + "\r\n\033]133;D;" + exit
            + "\007\033]133;A\007$ ").getBytes(StandardCharsets.UTF_8);
        shell.getEmulator().append(said, said.length);
    }

    private AppNoticeItem notice() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS);
        return AppNotice.hostFor(window.get()).activeItem();
    }

    @Test
    public void aCommandMadeForTermuxThatFailsIsOfferedAgain() {
        runs("cat: /data/data/com.termux/files/home/notes: Permission denied", 1);

        AppNoticeItem notice = notice();
        assertNotNull("no notice came", notice);
        assertEquals(context.getString(R.string.made_for_termux_title), notice.title.toString());
    }

    @Test
    public void nothingIsSaidOfAnotherFailureOrOnceTheTerminalIsOutOfSight() {
        runs("cat: notes: No such file or directory", 1);
        assertNull(notice());

        runs("cat: /data/data/com.termux/files/home/notes: Permission denied", 1);
        window.pause().stop();
        assertNull(notice());
    }

    /** The notice would go to the launcher, or be a toast, and its tap would write to a shell that is gone. */
    @Test
    public void nothingIsSaidOnceTheWindowIsClosing() {
        runs("cat: /data/data/com.termux/files/home/notes: Permission denied", 1);
        window.get().finish();

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS);
        assertNull("a toast came", ShadowToast.getLatestToast());
    }
}
