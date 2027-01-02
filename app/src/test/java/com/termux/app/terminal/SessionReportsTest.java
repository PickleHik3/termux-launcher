package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.NotificationManager;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;
import android.service.notification.StatusBarNotification;

import androidx.annotation.NonNull;

import com.termux.app.TermuxService;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase;
import com.termux.terminal.KittyNotification;
import com.termux.terminal.TerminalSession;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A shell is heard for its whole life: by the activity that shows it, by the launcher when none
 * does, and by the phone's shade when nothing is open. Told through the shell, as a program does.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P)
public class SessionReportsTest {

    /** An activity that notes what it hears. */
    static final class Screen extends TermuxTerminalSessionClientBase implements ShellScreen {
        final List<TerminalSession> shows = new ArrayList<>();
        final List<String> heard = new ArrayList<>();
        final boolean launcher;
        boolean visible = true;

        Screen(boolean launcher, TerminalSession... shows) {
            this.launcher = launcher;
            this.shows.addAll(Arrays.asList(shows));
        }

        @Override public boolean isVisible() { return visible; }
        @Override public boolean showsShell(@NonNull TerminalSession session) { return shows.contains(session); }
        @Override public boolean takesLooseShells() { return launcher; }
        @Override public void onTitleChanged(@NonNull TerminalSession session) { heard.add("title"); }
        @Override public void onBell(@NonNull TerminalSession session) { heard.add("bell"); }
        @Override public String onReadTextFromClipboard(@NonNull TerminalSession session) { return "read here"; }
        @Override public void onKittyNotification(@NonNull TerminalSession session, @NonNull KittyNotification n) { heard.add("message"); }
        @Override public void onCommandFinished(@NonNull TerminalSession session, int exitCode) { heard.add("exit " + exitCode); }
    }

    private TermuxService service;
    private TerminalSession shell;
    private TerminalSession other;

    @Before
    public void setUp() {
        service = Robolectric.buildService(TermuxService.class).create().get();
        shell = shell();
        other = shell();
    }

    private TerminalSession shell() {
        TermuxSession made = service.createTermuxSession("/bin/sh", null, null, "/", true, "build");
        assertNotNull(made);
        return made.getTerminalSession();
    }

    /** The notifications of the shells, without the service's own. */
    private static int shade() {
        NotificationManager manager = FakeTerminalHost.testContext().getSystemService(NotificationManager.class);
        int found = 0;
        for (StatusBarNotification each : manager.getActiveNotifications())
            if (each.getId() != TermuxConstants.TERMUX_APP_NOTIFICATION_ID
                && (each.getNotification().flags & android.app.Notification.FLAG_GROUP_SUMMARY) == 0) found++;
        return found;
    }

    private static void message(TerminalSession from) {
        from.onKittyNotification(KittyNotification.plain("job", "Build done", "ok", KittyNotification.URGENCY_UNSET));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void eachActivityHearsTheShellItShows() {
        Screen first = new Screen(true, shell);
        Screen second = new Screen(true, other);
        service.attachScreen(first);
        service.attachScreen(second);

        shell.titleChanged(null, "make");

        assertEquals("the older activity is not deaf", Collections.singletonList("title"), first.heard);
        assertEquals(Collections.emptyList(), second.heard);

        other.titleChanged(null, "vim");
        assertEquals(1, first.heard.size());
        assertEquals(Collections.singletonList("title"), second.heard);
    }

    /** The Made for Termux notice hangs on it. */
    @Test
    public void aCommandsEndIsHeardWhereItsShellIsShown() {
        Screen first = new Screen(true, shell);
        Screen second = new Screen(true, other);
        service.attachScreen(first);
        service.attachScreen(second);

        shell.onCommandFinished(1);

        assertEquals(Collections.singletonList("exit 1"), first.heard);
        assertEquals(Collections.emptyList(), second.heard);
    }

    @Test
    public void aShellShownTwiceIsDrawnTwiceButRingsOnceInTheActivityInSight() {
        Screen first = new Screen(true, shell);
        Screen second = new Screen(true, shell);
        service.attachScreen(first);
        service.attachScreen(second);

        shell.titleChanged(null, "make");
        assertEquals(1, first.heard.size());
        assertEquals(1, second.heard.size());

        second.visible = false;
        shell.onBell();
        assertEquals(Arrays.asList("title", "bell"), first.heard);
        assertEquals(1, second.heard.size());
    }

    @Test
    public void aShellWithNoPlaceBelongsToTheLauncherOpenedLast() {
        Screen first = new Screen(true);
        Screen second = new Screen(true);
        Screen single = new Screen(false, other);
        service.attachScreen(first);
        service.attachScreen(second);
        service.attachScreen(single);

        shell.titleChanged(null, "make");
        assertEquals(Collections.emptyList(), first.heard);
        assertEquals(1, second.heard.size());
        assertEquals("one that shows a single shell takes no other", Collections.emptyList(), single.heard);

        service.detachScreen(second);
        shell.titleChanged(null, "make");
        assertEquals(1, first.heard.size());

        // Back on screen, as the launcher says on every start.
        service.attachScreen(second);
        service.attachScreen(first);
        shell.titleChanged(null, "make");
        assertEquals(2, first.heard.size());
        assertEquals(1, second.heard.size());
    }

    @Test
    public void aMessageReachesTheShadeWithNoActivityOpen() {
        Screen gone = new Screen(true, shell);
        service.attachScreen(gone);
        message(shell);
        assertEquals("the activity has its say while it is there", Collections.singletonList("message"), gone.heard);
        assertEquals(0, shade());

        service.detachScreen(gone);
        message(shell);
        assertEquals(1, gone.heard.size());
        assertEquals(1, shade());
    }

    @Test
    public void theMessageGoesWithItsShell() {
        message(shell);
        message(other);
        assertEquals(2, shade());

        new SessionReports(service, session -> { }).onSessionFinished(shell);
        assertEquals(1, shade());
    }

    @Test
    public void noProgramReadsTheClipboardWithNoActivityOpen() {
        assertNull(shell.onReadTextFromClipboard());
        Screen open = new Screen(true, shell);
        service.attachScreen(open);
        assertEquals("read here", shell.onReadTextFromClipboard());
    }

    @Test
    public void theServiceLetsGoOfAnActivityThatNeverSaidGoodbye() {
        Screen lost = new Screen(true, shell);
        service.attachScreen(lost);
        service.onUnbind(new Intent());
        shell.titleChanged(null, "make");
        assertEquals(Collections.emptyList(), lost.heard);
    }

    @Test
    public void theLauncherIsTheOneOpenedLast() throws Exception {
        SessionReports reports = new SessionReports(service, session -> { });
        assertNull(reports.launcher());
        FakeTerminalHost host = new FakeTerminalHost(FakeTerminalHost.testContext(), FakeTerminalHost.testProperties());
        TermuxTerminalSessionActivityClient launcher =
            new TermuxTerminalSessionActivityClient(FakeTerminalHost.testContext(), host);
        reports.attach(launcher);
        reports.attach(new Screen(false, shell));
        assertSame(launcher, reports.launcher());
    }
}
