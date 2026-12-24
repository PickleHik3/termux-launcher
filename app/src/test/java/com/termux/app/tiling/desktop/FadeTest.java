package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.AnimationSpeed;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** What comes and goes by a fade keeps to the chosen Animation speed. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class FadeTest {

    @Test public void withAnimationsOffItIsThereAtOnce() {
        Context context = RuntimeEnvironment.getApplication();
        AnimationSpeed.set(context, AnimationSpeed.OFF);
        int[] moved = {0};
        Fade fade = new Fade(context, () -> moved[0]++);
        fade.to(1f);
        assertEquals(1f, fade.now(), 0f);
        assertEquals("drawn once", 1, moved[0]);
    }

    @Test public void itFadesOtherwise() {
        Fade fade = new Fade(RuntimeEnvironment.getApplication(), () -> { });
        fade.to(1f);
        assertEquals(0f, fade.now(), 0f);
    }
}
