package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * A saved Home that cannot be read: Home stands empty, and its first save comes without anybody touching it. Until 1 January
 * 2027 that save was the end of what the user had; now the text is put aside first.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class RefusedHomeTest {
    private final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
    private SharedPreferences store;

    @Before public void setUp() {
        activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        store = activity.getSharedPreferences("launcher_widget_repository", Context.MODE_PRIVATE);
    }

    private static String item(int id, int page, int column) {
        return "{\"id\":" + id + ",\"provider\":\"" + WidgetTestFixtures.PROVIDER.flattenToString()
            + "\",\"profile\":0,\"state\":\"PROVIDER_MISSING\",\"page\":" + page + ",\"cell\":{\"left\":" + column
            + ",\"top\":0,\"right\":" + (column + 1) + ",\"bottom\":1}}";
    }

    private static String home(String pages, String... items) {
        return "{\"version\":4,\"revision\":3,\"grid\":{\"rows\":5,\"columns\":4}," + pages + ",\"records\":["
            + String.join(",", items) + "]}";
    }

    /** The launcher starts on {@code saved}: the store is read and Home is built over it. */
    private LauncherWidgetRepository starts(String saved) {
        if (saved != null) store.edit().putString("state", saved).commit();
        LauncherWidgetRepository repository = LauncherWidgetRepository.create(activity);
        WidgetPaneView pane = new WidgetPaneView(activity);
        activity.setContentView(pane);
        new WidgetPaneController(pane, new LauncherWidgetHostController(activity, repository,
            new WidgetTestFixtures.Platform(activity)), new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return true; }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
            });
        return repository;
    }

    private String kept() { return store.getString("refused_state", null); }

    @Test public void itIsPutAsideBeforeTheFirstSaveWritesOverIt() {
        String[] refused = {
            home("\"pages\":3", item(15, 2, 0), item(16, 2, 0)),
            home("\"pages\":1", item(15, 0, 0), item(16, 0, 0)),
            home("\"pageKey\":\"id\",\"pageIds\":[1]", item(15, 1, 0), item(16, 1, 0)),
            "{\"version\":2,\"grid\":{\"rows\":5,\"columns\":4},\"records\":[" + item(15, 0, 0) + "," + item(16, 0, 0) + "]}",
            "{ not a Home"};
        for (String saved : refused) {
            assertTrue(saved, starts(saved).records().isEmpty());
            assertEquals("the newest is kept", saved, kept());
        }
    }

    @Test public void anEmptyHomeAfterItTakesNothingFromWhatIsKept() {
        String saved = home("\"pages\":1", item(15, 0, 0), item(16, 0, 0));
        LauncherWidgetRepository repository = starts(saved);
        assertNotEquals("the empty Home is saved", saved, store.getString("state", null));
        assertTrue(repository.addPage() >= 0);
        starts(null);
        starts(null);
        assertEquals(saved, kept());
    }

    @Test public void aHomeThatCanBeReadIsNotKeptTwice() {
        assertEquals(2, starts(home("\"pages\":1", item(15, 0, 0), item(16, 0, 1))).records().size());
        assertFalse(store.contains("refused_state"));
    }

    /** A newer launcher's Home is never written over, so there is nothing to put aside. */
    @Test public void aNewerLaunchersHomeStaysWhereItIs() {
        String newer = "{\"version\":99,\"records\":[" + item(15, 0, 0) + "]}";
        assertFalse(starts(newer).addPage() >= 0);
        assertEquals(newer, store.getString("state", null));
        assertFalse(store.contains("refused_state"));
    }
}
