package com.termux.app.window;

import android.app.Activity;
import android.app.Application;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AtOnceTest {
    private final View view = new View(RuntimeEnvironment.getApplication());
    private final List<String> done = new ArrayList<>();

    @Test
    public void whatWaitsForTheLayoutIsDoneInTheSameStep() {
        AtOnce.run(() -> {
            assertTrue(AtOnce.on());
            AtOnce.post(view, () -> {
                done.add("sized");
                AtOnce.post(view, () -> done.add("placed"));
            });
            assertTrue(done.isEmpty());
            assertTrue(AtOnce.afterLayout());
            assertEquals("what it asks for waits for the next layout", Arrays.asList("sized"), done);
            assertTrue(AtOnce.afterLayout());
            assertFalse(AtOnce.afterLayout());
            AtOnce.post(view, () -> done.add("left over"));
        });
        assertFalse(AtOnce.on());
        assertEquals("nothing is lost", Arrays.asList("sized", "placed", "left over"), done);
    }

    @Test
    public void elsewhereItIsPostedAsEver() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setContentView(view);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        AtOnce.post(view, () -> done.add("later"));
        assertFalse(AtOnce.afterLayout());
        assertTrue(done.isEmpty());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList("later"), done);
    }
}
