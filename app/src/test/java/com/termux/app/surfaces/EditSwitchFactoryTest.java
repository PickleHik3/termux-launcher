package com.termux.app.surfaces;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Build;
import android.view.ContextThemeWrapper;

import androidx.test.core.app.ApplicationProvider;

import com.google.android.material.materialswitch.MaterialSwitch;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Edit mode's Material 3 switch: it builds on any context and wears the surface's colours. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class EditSwitchFactoryTest {

    private static final int INK = 0xFF202020;
    private static final int ACCENT = 0xFF3366CC;

    /** A context with only the platform's theme: a bare MaterialSwitch would throw there. */
    @Test
    public void aSwitchBuildsOnAContextWithoutTheMaterialTheme() {
        Context bare = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            android.R.style.Theme_DeviceDefault);
        assertNotNull(EditSurfaceLook.newSwitch(bare));
        assertNotNull(EditSurfaceLook.newSwitch(bare, INK, ACCENT));
    }

    /** On, the track is the accent and the thumb reads on it; off, the track is the faint ink. */
    @Test
    public void onIsTheAccentTrackAndOffTheFaintInk() {
        Context bare = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            android.R.style.Theme_DeviceDefault);
        MaterialSwitch toggle = EditSurfaceLook.newSwitch(bare, INK, ACCENT);
        int[] on = {android.R.attr.state_enabled, android.R.attr.state_checked};
        int[] off = {android.R.attr.state_enabled};
        ColorStateList track = toggle.getTrackTintList();
        assertNotNull(track);
        assertEquals(ACCENT, track.getColorForState(on, 0));
        assertEquals(EditSurfaceLook.withAlpha(INK, EditSurfaceLook.TRACK_ALPHA), track.getColorForState(off, 0));
        assertEquals(EditSurfaceLook.onAccent(ACCENT), toggle.getThumbTintList().getColorForState(on, 0));
    }
}
