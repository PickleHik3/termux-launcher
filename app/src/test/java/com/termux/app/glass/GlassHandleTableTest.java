package com.termux.app.glass;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import com.termux.app.window.FramePipeline;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * What every glass is granted, read the way its owner reads it: through its place. Each seat
 * (and a tile the arrangement routes on the parity route) meets each policy event in a window of
 * its own; the cell is the kind granted, whether the Live picture comes (never on the parity
 * route, which draws the stored frame), and whether the place's redress was told when its kind
 * moved. The rules behind each answer are {@link GlassRegistry}'s; which seat a wearer sits at is
 * {@code TrmxGlassTest}'s.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class GlassHandleTableTest {

    /** One glass as its owner joins it: a seat, and for a tile the route it was given. */
    private enum Glass {
        CHROME(GlassSeat.CHROME, false),
        SHEETS(GlassSeat.SHEETS, false),
        FLOAT(GlassSeat.FLOAT, false),
        TILE(GlassSeat.TILE, false),
        PARITY_TILE(GlassSeat.TILE, true),
        WIDGET(GlassSeat.WIDGET, false);

        final GlassSeat seat;
        final boolean parity;

        Glass(GlassSeat seat, boolean parity) {
            this.seat = seat;
            this.parity = parity;
        }
    }

    /** What happens to the window after the glass was dressed Live. */
    private enum Event {
        /** Nothing: Live is on and there is room. */
        NONE,
        /**
         * Its owner never says what it wants (a slab on a page the pages have not declared yet):
         * no entry, and asking for its picture finds none.
         */
        NEVER_ASKED,
        /** The Live switch is turned off. */
        LIVE_OFF,
        /** A memory trim (or battery saver). */
        MEMORY_SHORT,
        /** Eight widgets hold every Live slot before it comes. */
        SLOTS_HELD,
        /** A sheet comes to rest over it. */
        COVERED,
        /** Its owner lets it go. */
        RELEASED
    }

    /** The cell: null kind for no entry. */
    private static GlassKind expected(Glass glass, Event event) {
        switch (event) {
            case NONE:
                return GlassKind.LIVE;
            case LIVE_OFF:
                return GlassKind.WALLPAPER;
            case MEMORY_SHORT:
                // A parity tile costs only the stored frame: nothing to give back.
                return glass.parity ? GlassKind.LIVE : GlassKind.WALLPAPER;
            case SLOTS_HELD:
                // The budget goes by priority, oldest first: a widget comes after eight widgets.
                return glass == Glass.WIDGET ? GlassKind.WALLPAPER : GlassKind.LIVE;
            case COVERED:
                // The sheets' own layer is never covered, nor is a parity tile moved.
                return glass == Glass.SHEETS || glass.parity ? GlassKind.LIVE : GlassKind.WALLPAPER;
            case NEVER_ASKED:
            case RELEASED:
            default:
                return null;
        }
    }

    @Test
    public void everyGlassIsGrantedWhatItsSeatAndThePolicyAllow() {
        List<String> wrong = new ArrayList<>();
        for (Glass glass : Glass.values()) {
            for (Event event : Event.values()) {
                String cell = cell(glass, event);
                if (cell != null) wrong.add(glass + " × " + event + ": " + cell);
            }
        }
        assertEquals("wrong cells: " + wrong, 0, wrong.size());
    }

    /** Runs one cell in a fresh window; null when it holds, else what was wrong. */
    private static String cell(Glass glass, Event event) {
        GlassService service = new GlassService(new FramePipeline());
        List<String> pictures = new ArrayList<>();
        service.setLiveSource(new GlassService.LiveSource() {
            @Override public Object attach(View surface, float radiusPx, int priority) {
                pictures.add("attach");
                return new Object();
            }
            @Override public void detach(View surface) {
                pictures.add("detach");
            }
        });
        service.setLiveOn(true);
        if (event == Event.SLOTS_HELD) {
            for (int i = 0; i < GlassRegistry.LIVE_SLOTS; i++) {
                service.join(view(), GlassSeat.WIDGET).want(GlassKind.LIVE, null);
            }
            frame();
        }
        List<GlassKind> told = new ArrayList<>();
        GlassHandle place = service.join(view(), glass.seat);
        if (glass.parity) {
            place.routing(new GlassRegistry.Routing(GlassRoute.PARITY, 0L, true));
        }
        if (event != Event.NEVER_ASKED) place.want(GlassKind.LIVE, told::add);
        frame();
        Object before = place.livePicture(20f, Object.class);
        GlassKind dressed = place.granted();

        switch (event) {
            case LIVE_OFF:
                service.setLiveOn(false);
                break;
            case MEMORY_SHORT:
                service.setMemoryShort(true);
                break;
            case COVERED:
                // A sheet at rest over the window; a surface off screen is hidden beneath it.
                GlassHandle sheet = service.join(view(), GlassSeat.SHEETS);
                sheet.want(GlassKind.LIVE, null);
                sheet.cover(new Rect(0, 0, 1080, 2400));
                break;
            case RELEASED:
                place.release();
                break;
            default:
                break;
        }
        frame();

        GlassKind want = expected(glass, event);
        GlassKind granted = place.granted();
        if (granted != want) return "granted " + granted + ", expected " + want;
        Object picture = place.livePicture(20f, Object.class);
        // A parity tile is Live on the stored frame: it never holds a recorder's picture.
        if ((picture != null) != (want == GlassKind.LIVE && !glass.parity)) {
            return "a Live picture " + (picture != null ? "held" : "missing") + " for " + want;
        }
        if (want != null && want != dressed && !told.contains(want)) {
            return "its redress was not told " + want + " (told " + told + ")";
        }
        if (before != null && want != GlassKind.LIVE && !pictures.contains("detach")) {
            return "the picture it held was not let go";
        }
        return null;
    }

    private static View view() {
        return new View(RuntimeEnvironment.getApplication());
    }

    private static void frame() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getMainLooper()).idle();
    }
}
