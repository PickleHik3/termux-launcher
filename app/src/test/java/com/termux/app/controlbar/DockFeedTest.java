package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.PinnedLook;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Both views of the Dock read one feed: a view that attaches after the feed changed is handed
 * every value, so a value written once at start-up is not lost to a top spot that comes later, and
 * a new value cannot reach one view only.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockFeedTest {

    private final ControlBarView.Listener listener = new ControlBarView.Listener() {
        @Override public void onMark(int index) { }
        @Override public void onTool(@NonNull ControlBarTool tool) { }
        @Override public void onPinnedApp(int index) { }
    };

    private static DockFeed feed() {
        return new DockFeed(() -> new DockFeed.Inks(0xFF112233, 0xFF112233, 0xFF445566),
            () -> new DockFeed.Tints(0x33000000, 0x33000000),
            () -> true, () -> java.util.EnumSet.of(ControlBarTool.SEARCH), () -> DockModes.NONE);
    }

    /** Every slot the class declares is one the feed hands on: none is a field kept off the list. */
    @Test public void everySlotTheFeedDeclaresIsOnItsList() throws Exception {
        DockFeed feed = feed();
        int declared = 0;
        for (Field field : DockFeed.class.getDeclaredFields()) {
            if (!DockFeed.Slot.class.isAssignableFrom(field.getType())) continue;
            declared++;
            field.setAccessible(true);
            assertTrue(field.getName() + " is on the list", feed.slots().contains(field.get(feed)));
        }
        assertEquals(declared, feed.slots().size());
    }

    /**
     * The parity test: with a value written to every slot, a view attached afterwards takes every
     * one of them. A slot added without a value here fails this on purpose.
     */
    @Test public void aViewAttachedLateTakesEverySlotAsItStands() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        DockFeed feed = feed();
        ControlBarView dock = new ControlBarView(activity, listener);
        feed.add(dock);
        writeEverySlot(feed);

        ControlBarView top = ControlBarView.topSpot(activity, listener);
        feed.attach(top);
        for (DockFeed.Slot<?> slot : feed.slots()) {
            assertEquals("the late view took " + nameOf(feed, slot), 1, slot.attached);
        }
        assertNotNull("the top spot has the rows written before it came", top.buttonRows());
    }

    /** A value written while the top spot stands reaches it with no second call. */
    @Test public void aValueWrittenAfterAttachReachesBothViews() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        DockFeed feed = feed();
        ControlBarView dock = new ControlBarView(activity, listener);
        ControlBarView top = ControlBarView.topSpot(activity, listener);
        feed.add(dock);
        feed.attach(top);
        feed.topShown.set(true);
        assertEquals(android.view.View.VISIBLE, top.getVisibility());
        feed.topShown.set(false);
        assertNotEquals(android.view.View.VISIBLE, top.getVisibility());
        assertFalse("the Dock has no top-spot state", dock.getVisibility() == android.view.View.GONE);
    }

    /** The Dock stands on a Linux window's colour and the row at the top does not: neither wears the other's. */
    @Test public void theTopRowWearsItsOwnTintThroughACrossingToo() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        DockFeed feed = feed();
        ControlBarView dock = new ControlBarView(activity, listener);
        ControlBarView top = ControlBarView.topSpot(activity, listener);
        feed.add(dock);
        feed.attach(top);
        feed.inks.set(new DockFeed.Inks(0xFF101010, 0xFFF0F0F0, 0xFF445566));
        feed.tint.set(new DockFeed.Tints(0x22FFFFFF, 0x33000000));
        assertEquals(0x22FFFFFF, dock.tint());
        assertEquals(0x33000000, top.tint());

        feed.showTint(0x11000000);
        assertEquals(0x11000000, dock.tint());
        assertEquals("kept to the landing", 0x33000000, top.tint());

        feed.inks.set(new DockFeed.Inks(0xFFF0F0F0, 0xFFF0F0F0, 0xFF445566));
        feed.showTint(0x12000000);
        assertEquals("one ink: they cross together", 0x12000000, top.tint());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void writeEverySlot(@NonNull DockFeed feed) {
        Map<DockFeed.Slot<?>, Object> values = new IdentityHashMap<>();
        values.put(feed.readingDetails, new ReadingDetails());
        values.put(feed.dockWeather, DockWeather.NONE);
        values.put(feed.dockModel, new DockModel("Fable 5.2", "High", com.termux.app.page.PageDock.Model.READY, 62));
        values.put(feed.chatsWait, 2);
        values.put(feed.assistant, new DockAssistant(DockAssistant.State.ASKS, false));
        values.put(feed.topPinnedLook, PinnedLook.of(false, false));
        values.put(feed.topButtonRows, DockButtonRows.of(null, ControlBarPlacement.Place.HOME));
        values.put(feed.inks, new DockFeed.Inks(0xFF000000, 0xFFFFFFFF, 0xFF00FF00));
        values.put(feed.tint, new DockFeed.Tints(0x22000000, 0x33000000));
        values.put(feed.clockFace, "face");
        values.put(feed.navigationLook, "line");
        values.put(feed.appIconLook, new DockFeed.AppIconLook(1.1f, 8));
        values.put(feed.paneIcons, (ControlBarView.PaneIcons) paneId -> null);
        values.put(feed.rows, ControlBarRows.of(ControlBarFront.home(2, 0)));
        values.put(feed.notes, DockNotes.EMPTY);
        values.put(feed.glyphs, new ReadingGlyphs());
        values.put(feed.fahrenheit, true);
        values.put(feed.art, new DockFeed.Art(null, null));
        values.put(feed.keyTarget, true);
        values.put(feed.litTools, java.util.EnumSet.of(ControlBarTool.SEARCH));
        values.put(feed.modes, DockModes.NONE);
        values.put(feed.hints, false);
        values.put(feed.names, true);
        values.put(feed.overviewTap, true);
        values.put(feed.quickReplyEnabled, true);
        values.put(feed.swipeNavigates, true);
        values.put(feed.swipeFollows, false);
        values.put(feed.modifierLooks, new DockButtonLook.State[] {null, null, null, null});
        values.put(feed.dotPackages, Collections.singleton("pkg"));
        values.put(feed.reading, new DockFeed.Reading(true, true, true));
        values.put(feed.topShown, true);
        values.put(feed.displayOpen, true);
        for (DockFeed.Slot<?> slot : feed.slots()) {
            assertTrue("a value for " + nameOf(feed, slot) + " in this test", values.containsKey(slot));
            ((DockFeed.Slot) slot).set(values.get(slot));
        }
    }

    @NonNull
    private static String nameOf(@NonNull DockFeed feed, @NonNull DockFeed.Slot<?> slot) {
        try {
            for (Field field : DockFeed.class.getDeclaredFields()) {
                field.setAccessible(true);
                if (field.get(feed) == slot) return field.getName();
            }
        } catch (IllegalAccessException e) {
            return "?";
        }
        return "?";
    }
}
