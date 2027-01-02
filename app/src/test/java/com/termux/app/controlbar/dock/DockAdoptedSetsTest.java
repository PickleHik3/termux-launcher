package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.page.UseAs;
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

    /** {@code bar.show_*} from a settings file or the shell reaches a Dock that already stands. */
    @Test
    public void aReadingSwitchedOffLeavesTheStandingDockAtOnce() {
        DockLayoutStore store = new DockLayoutStore(
            new DockLayoutStore.PrefsStorage(mContext.getSharedPreferences("dock_test", Context.MODE_PRIVATE)),
            installWith(DockLayoutDefaults.FIRST_SETS), Runnable::run);
        assertEquals(true, holds(store, DockBlock.MEMORY));
        prefs().edit().putBoolean(TERMUX_APP.KEY_TRMX_BAR_SHOW_RAM, false).commit();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals(false, holds(store, DockBlock.MEMORY));
        assertEquals("the others stay", true, holds(store, DockBlock.CPU));
    }

    private static boolean holds(DockLayoutStore store, DockBlock reading) {
        for (DockRow row : store.current().of(DockLayoutKind.TERMINAL).rows())
            for (DockItem item : row.itemsOf(0)) if (item.block() == reading) return true;
        return false;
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
