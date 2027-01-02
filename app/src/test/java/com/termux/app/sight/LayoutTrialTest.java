package com.termux.app.sight;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.place.layout.LayoutKind;
import com.termux.app.place.layout.LayoutStore;
import com.termux.app.place.layout.Layouts;
import com.termux.app.settings.LayoutCommand;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

/** What {@code launcherctl layout picture} draws with, and that none of it is put on. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class LayoutTrialTest {
    private final Application app = ApplicationProvider.getApplicationContext();
    private final DockLayoutStore dock = DockLayoutStore.shared(app);
    private final LayoutStore pages = LayoutStore.shared(app);

    private LayoutTrial of(String place, String... files) throws LayoutTrial.Unfit {
        return LayoutTrial.of(app, SightPlace.of(place), new JSONArray(Arrays.asList(files)));
    }

    private void refused(String why, String... files) {
        String said = assertThrows(LayoutTrial.Unfit.class, () -> of("home", files)).getMessage();
        assertTrue(said, said.contains(why));
    }

    private static <T> T elsewhere(java.util.function.Supplier<T> ask) throws InterruptedException {
        AtomicReference<T> got = new AtomicReference<>();
        Thread other = new Thread(() -> got.set(ask.get()));
        other.start();
        other.join();
        return got.get();
    }

    @Test
    public void itIsDrawnWithItAndStaysAsItWas() throws Exception {
        DockLayouts rows = dock.current();
        Layouts layouts = pages.current();
        JSONObject home = new JSONObject(LayoutCommand.get(pages, "home"));
        home.put("search_field", !home.optBoolean("search_field"));
        LayoutTrial picture = of("home", "# mine\nbar.home.row.1 = search\n", home.toString());
        assertEquals("read, and not put on", rows, dock.current());
        picture.on();
        assertNotEquals(rows.of(DockLayoutKind.HOME), dock.current().of(DockLayoutKind.HOME));
        assertEquals("the others as they are", rows.of(DockLayoutKind.TERMINAL), dock.current().of(DockLayoutKind.TERMINAL));
        assertNotEquals(layouts.kind(LayoutKind.HOME), pages.current().kind(LayoutKind.HOME));
        assertEquals("who asks meanwhile from elsewhere", rows, elsewhere(dock::current));
        assertEquals(layouts, elsewhere(pages::current));
        assertFalse(dock.stored());
        picture.off();
        assertEquals(rows, dock.current());
        assertEquals(layouts, pages.current());
        assertFalse("nothing is stored", dock.stored());
    }

    /** As {@code layout get} prints it, and without saying whose it is: then it is the place's own. */
    @Test
    public void aDocumentIsTakenAsItIsPrinted() throws Exception {
        for (String place : new String[] {"home:2", "workspace"}) {
            LayoutKind kind = place.startsWith("home") ? LayoutKind.HOME : LayoutKind.TERMINAL;
            JSONObject document = new JSONObject(LayoutCommand.get(pages, kind.key));
            document.put("search_field", !document.optBoolean("search_field"));
            for (String text : new String[] {document.toString(), new JSONObject().put("ok", true).put("kind", kind.key).put("layout", document).toString()}) {
                LayoutTrial picture = of(place, text);
                picture.on();
                assertEquals(text, document.getBoolean("search_field"), new JSONObject(LayoutCommand.get(pages, kind.key)).optBoolean("search_field"));
                picture.off();
            }
        }
    }

    /** Another grid moves Home's widgets to fit, and they stay moved. */
    @Test
    public void anotherGridIsRefused() throws Exception {
        LayoutStore.shared(app).update(LayoutKind.HOME, home -> home.with(com.termux.app.place.PlaceOrientation.PORTRAIT, "widget_columns", 5));
        JSONObject home = new JSONObject(LayoutCommand.get(pages, "home"));
        of("home", home.toString());
        for (String way : new String[] {"portrait", "landscape"}) {
            JSONObject other = new JSONObject(home.toString());
            if (!other.has(way)) other.put(way, new JSONObject());
            other.getJSONObject(way).put("widget_columns", 3);
            refused("widget_columns", other.toString());
        }
        refused("widget_columns", "{\"version\":1}");
        LayoutTrial picture = of("home", home.put("search_field", !home.optBoolean("search_field")).toString());
        assertFalse(pages.isTriedOn());
        picture.on();
        assertTrue("so Home's widgets are left alone", pages.isTriedOn());
        picture.off();
        assertFalse(pages.isTriedOn());
    }

    /** The whole of {@code config export} with one line changed is the easiest to write. */
    @Test
    public void otherLinesMaySayWhatIsSetAlready() throws Exception {
        of("home", "theme.mode = system\nbar.home.row.1 = search").off();
        refused("theme.mode can't be drawn", "theme.mode = dark\nbar.home.row.1 = search");
    }

    @Test
    public void whatCannotBeDrawnIsSaid() throws Exception {
        refused("nothing in the file", "");
        refused("nothing in the file");
        refused("line 1: bar.home.row.1", "bar.home.row.1 = launchpad");
        refused("Not installed: org.example.gone", "bar.home.row.1 = app:org.example.gone");
        refused("search_field", "{\"version\":1,\"search_field\":\"yes\"}");
        refused("Not a layout document", "{");
    }
}
