package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.ActivityManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViewsService;
import android.widget.TextView;

import com.termux.R;
import com.termux.app.TermuxService;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.shadows.ShadowActivityManager;
import org.robolectric.shadows.ShadowAppTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Whose a shell is while it stands in a separate terminal, and what the widget lists. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P)
public class SeparateTerminalTest {

    private Context context;
    private TermuxService service;
    private final SeparateTerminals terminals = SeparateTerminals.shared();
    private final List<TerminalSession> shells = new ArrayList<>();

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        service = Robolectric.buildService(TermuxService.class).create().get();
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
            new ComponentName(context, TermuxService.class), service.onBind(new Intent()));
    }

    @After
    public void tearDown() {
        for (TerminalSession shell : shells) {
            terminals.forget(shell.mHandle);
            service.killTermuxSession(shell);
        }
        tasks();
    }

    private TerminalSession shell(String name) {
        TermuxSession made = service.createTermuxSession("/bin/sh", null, null, "/", true, name);
        assertNotNull(made);
        shells.add(made.getTerminalSession());
        return made.getTerminalSession();
    }

    private boolean runs(TerminalSession shell) {
        return service.getTerminalSessionForHandle(shell.mHandle) == shell;
    }

    /** The app's tasks, by id, as Android lists them. */
    private void tasks(int... ids) {
        List<ActivityManager.AppTask> tasks = new ArrayList<>();
        for (int id : ids) {
            ActivityManager.AppTask task = ShadowAppTask.newInstance();
            ActivityManager.RecentTaskInfo info = new ActivityManager.RecentTaskInfo();
            info.id = id;
            info.persistentId = id;
            ((ShadowAppTask) Shadow.extract(task)).setTaskInfo(info);
            tasks.add(task);
        }
        ShadowActivityManager manager = Shadows.shadowOf(context.getSystemService(ActivityManager.class));
        manager.setAppTasks(tasks);
    }

    /** Not laid out: a terminal view with a size starts its shell, which takes a device. */
    private ActivityController<SeparateTerminalActivity> open(TerminalSession shell) {
        ActivityController<SeparateTerminalActivity> opened = Robolectric.buildActivity(SeparateTerminalActivity.class,
            SeparateTerminalActivity.intent(context, shell.mHandle)).create();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return opened;
    }

    @Test
    public void itShowsTheShellItWasAskedForAndHoldsIt() {
        TerminalSession shell = shell("build");
        SeparateTerminalActivity opened = open(shell).get();

        assertTrue(terminals.holds(shell.mHandle));
        assertFalse(opened.isFinishing());
        assertEquals("its card says which it is", "build", opened.getTitle().toString());
    }

    @Test
    public void aShellThatIsGoneClosesTheTerminalThatAskedForIt() {
        TerminalSession shell = shell("build");
        service.killTermuxSession(shell);

        assertTrue(open(shell).get().isFinishing());
        assertFalse(terminals.holds(shell.mHandle));
    }

    @Test
    public void rebuiltBeforeItHadItsShellItStillAsksForThatOne() {
        TerminalSession shell = shell("build");
        ActivityController<SeparateTerminalActivity> first = Robolectric.buildActivity(SeparateTerminalActivity.class,
            SeparateTerminalActivity.intent(context, shell.mHandle)).create();
        Bundle state = new Bundle();
        first.saveInstanceState(state).destroy();
        service.killTermuxSession(shell);

        SeparateTerminalActivity rebuilt = Robolectric.buildActivity(SeparateTerminalActivity.class,
            SeparateTerminalActivity.intent(context, shell.mHandle)).create(state).get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue("it says that shell has closed, and opens no other", rebuilt.isFinishing());
    }

    @Test
    public void rebuiltBeforeItHadAShellItKeepsTheEmptyServiceRunning() {
        ActivityController<SeparateTerminalActivity> first = Robolectric.buildActivity(SeparateTerminalActivity.class,
            SeparateTerminalActivity.intent(context, null)).create();
        ReflectionHelpers.setField(Activity.class, first.get(), "mChangingConfigurations", true);
        first.destroy();
        service.onUnbind(new Intent());

        assertFalse("the one that comes back would lose it, and close", Shadows.shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void oneShellStandsInOneSeparateTerminal() {
        TerminalSession shell = shell("build");
        SeparateTerminalActivity first = open(shell).get();
        terminals.hold(shell.mHandle, 41);
        tasks(41);

        assertTrue("the one that is open comes to the front instead", open(shell).get().isFinishing());
        assertFalse(first.isFinishing());
        assertTrue("and keeps its shell", terminals.holds(shell.mHandle));
        assertTrue(runs(shell));
    }

    @Test
    public void aShellFromAPaneOutlivesItsSeparateTerminal() {
        TerminalSession shell = shell("build");
        ActivityController<SeparateTerminalActivity> opened = open(shell);

        opened.get().finish();
        opened.destroy();

        assertFalse("it is the launcher's again", terminals.holds(shell.mHandle));
        assertTrue("and still at work", runs(shell));
    }

    @Test
    public void aTerminalAndroidPutAwayKeepsItsShellWhileItsCardIsThere() {
        TerminalSession kept = shell("kept");
        TerminalSession gone = shell("gone");
        for (TerminalSession shell : Arrays.asList(kept, gone)) {
            terminals.hold(shell.mHandle, shell == kept ? 7 : 8);
            terminals.cameFromPane(shell.mHandle, null);
        }
        tasks(7);

        terminals.closeThoseGone(service);

        assertTrue(terminals.holds(kept.mHandle));
        assertFalse(terminals.holds(gone.mHandle));
        assertTrue(runs(gone));
    }

    @Test
    public void aNameIsTheUsersThenTheProgramsAndAFolderIsWrittenAsAShellDoes() {
        TerminalSession shell = shell("  build ");
        assertEquals("build", SeparateTerminalScreen.nameOf(shell));
        shell.mSessionName = null;
        assertEquals("", SeparateTerminalScreen.nameOf(shell));

        String home = TermuxConstants.TERMUX_HOME_DIR_PATH;
        assertEquals("~", SeparateTerminalScreen.written(null));
        assertEquals("~", SeparateTerminalScreen.written(home));
        assertEquals("~/notes", SeparateTerminalScreen.written(home + "/notes"));
        assertEquals("a folder that only starts like home", home + "2", SeparateTerminalScreen.written(home + "2"));
        assertEquals("/sdcard", SeparateTerminalScreen.written("/sdcard"));
    }

    @Test
    public void thePanesNameGoesWithTheShellAndEndsWithItsSeparateTerminal() {
        TerminalSession shell = shell("session");
        terminals.hold(shell.mHandle, 7);
        terminals.cameFromPane(shell.mHandle, "build");

        ActivityController<SeparateTerminalActivity> opened = open(shell);

        assertEquals("build", opened.get().getTitle().toString());
        assertEquals("build", SeparateTerminalScreen.nameOf(shell));
        terminals.forget(shell.mHandle);
        assertEquals("session", SeparateTerminalScreen.nameOf(shell));
    }

    @Test
    public void theWidgetListsTheTerminalsAUserKnows() throws Exception {
        TerminalSession build = shell("build");
        TerminalSession notes = shell("notes");
        shell(TerminalPaneController.SCRATCHPAD_SESSION_NAME);
        int widget = Shadows.shadowOf(AppWidgetManager.getInstance(context))
            .createWidget(OpenTerminalsWidget.class, R.layout.widget_open_terminals);
        RemoteViewsService.RemoteViewsFactory rows = Robolectric.buildService(OpenTerminalsWidget.Rows.class).create().get()
            .onGetViewFactory(new Intent());
        OpenTerminalsWidget.changed(service);

        assertEquals(Arrays.asList("build", "notes"), names(rows, 2));

        service.killTermuxSession(build);
        OpenTerminalsWidget.changed(service);
        assertEquals("one that closed leaves it", Collections.singletonList("notes"), names(rows, 1));

        notes.mSessionName = "ideas";
        OpenTerminalsWidget.changed(service);
        awaitName(rows, "ideas");
        assertTrue(widget > 0);
    }

    /** The names in the list once it has {@code count} rows; read off the main thread, so waited for. */
    private List<String> names(RemoteViewsService.RemoteViewsFactory rows, int count) throws Exception {
        long until = System.currentTimeMillis() + 5_000L;
        do {
            settle(rows);
        } while (rows.getCount() != count && System.currentTimeMillis() < until);
        List<String> names = new ArrayList<>();
        for (int i = 0; i < rows.getCount(); i++) names.add(name(rows, i));
        return names;
    }

    private void awaitName(RemoteViewsService.RemoteViewsFactory rows, String name) throws Exception {
        long until = System.currentTimeMillis() + 5_000L;
        do {
            settle(rows);
        } while (!name.equals(name(rows, 0)) && System.currentTimeMillis() < until);
        assertEquals(name, name(rows, 0));
    }

    private static void settle(RemoteViewsService.RemoteViewsFactory rows) throws Exception {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        Thread.sleep(20L);
        rows.onDataSetChanged();
    }

    private String name(RemoteViewsService.RemoteViewsFactory rows, int position) {
        View row = rows.getViewAt(position).apply(context, new FrameLayout(context));
        return ((TextView) row.findViewById(R.id.open_terminals_name)).getText().toString();
    }
}
