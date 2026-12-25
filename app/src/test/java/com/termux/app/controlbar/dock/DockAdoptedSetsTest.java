package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.wall.UseAs;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;

/** Which of the shipped Docks an install wears: the ones it adopted, whatever ships since. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockAdoptedSetsTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    private android.content.SharedPreferences prefs() {
        return mContext.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE);
    }

    private DockShippedLayouts.Source installWith(int sets) {
        prefs().edit().clear().putInt(TERMUX_APP.KEY_TRMX_DOCK_SETS, sets)
            .putString(TERMUX_APP.KEY_USE_AS, "home").commit();
        return DockShippedLayouts.device(mContext);
    }

    @Test
    public void anUpdateLeavesADockNeverEditedAsItWas() {
        DockShippedLayouts.Source source = installWith(DockLayoutDefaults.FIRST_SETS);
        assertEquals("nothing is replaced again", false, source.newSetsDue());
        assertEquals(DockShippedLayouts.derive(UseAs.HOME, null, false, false).of(DockLayoutKind.TERMINAL),
            source.layouts().of(DockLayoutKind.TERMINAL));
    }

    /** An early build that never adopted any keeps the look it has, so its Docks are that look's. */
    @Test
    public void anInstallWithAnOlderLookTakesTheFirstSets() {
        DockShippedLayouts.Source source = installWith(0);
        assertEquals(true, source.newSetsDue());
        source.newSetsAdopted();
        assertEquals(false, source.newSetsDue());
        assertEquals(DockShippedLayouts.derive(UseAs.HOME, null, false, false).of(DockLayoutKind.TERMINAL),
            source.layouts().of(DockLayoutKind.TERMINAL));
    }

    @Test
    public void aNewInstallTakesTheNewestSets() {
        DockShippedLayouts.Source source = installWith(0);
        prefs().edit().clear().commit();
        TermuxAppSharedPreferences.build(mContext, false).migrateLookGrid(Collections.<Integer>emptyList(), true);
        source.newSetsAdopted();
        assertEquals(DockLayoutDefaults.TILED_SETS, DockShippedLayouts.adoptedSets(mContext));
        assertNotEquals(DockShippedLayouts.derive(UseAs.HOME, null, false, false).of(DockLayoutKind.TERMINAL),
            source.layouts().of(DockLayoutKind.TERMINAL));
    }
}
