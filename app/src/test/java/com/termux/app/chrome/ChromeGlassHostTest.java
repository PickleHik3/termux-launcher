package com.termux.app.chrome;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxGlass;
import com.termux.app.look.TrmxSurface;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

/**
 * Which chrome glass is a hole in a Workspace's Wallpaper tint, as the ground strip is told it
 * (the glossary's Base chrome): in the Floating style the Dock and a docked keyboard are, as the
 * windows are; raised glass and the Docked style's chrome never are.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ChromeGlassHostTest {

    private FakeChromeSurfaces mSurfaces;
    private ChromeGlassHost mHost;
    private Context mContext;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
        mSurfaces = new FakeChromeSurfaces(mContext);
        mSurfaces.preferences = TermuxAppSharedPreferences.build(mContext, false);
        mSurfaces.trmxLooks = new StoredTrmxLookStore(new MemoryLookStore());
        mHost = new ChromeGlassHost(new ChromeRenderer(mSurfaces, null));
    }

    @Test
    public void floatingBaseChromeIsAHoleInTheWorkspaceTint() {
        mSurfaces.dockedForm = false;
        assertEquals(Boolean.TRUE, dressed(TrmxSurface.CONTROL_BAR, TrmxGlass.Stand.BESIDE, false));
        assertEquals(Boolean.TRUE, dressed(TrmxSurface.KEYBOARD, TrmxGlass.Stand.BESIDE, false));
    }

    @Test
    public void raisedOrFlooredGlassIsNeverAHole() {
        mSurfaces.dockedForm = false;
        // A floating keyboard and the sheets stand over the windows; edit mode's own glass is floored.
        assertEquals(Boolean.FALSE, dressed(TrmxSurface.KEYBOARD, TrmxGlass.Stand.OVER, false));
        assertEquals(Boolean.FALSE, dressed(TrmxSurface.SHEETS, TrmxGlass.Stand.OVER, false));
        assertEquals(Boolean.FALSE, dressed(TrmxSurface.CONTROL_BAR, TrmxGlass.Stand.BESIDE, true));
    }

    @Test
    public void dockedChromeKeepsTheTint() {
        mSurfaces.dockedForm = true;
        assertEquals(Boolean.FALSE, dressed(TrmxSurface.CONTROL_BAR, TrmxGlass.Stand.BESIDE, false));
        assertEquals(Boolean.FALSE, dressed(TrmxSurface.KEYBOARD, TrmxGlass.Stand.BESIDE, false));
    }

    /** What the ground strip is told for a card of {@code surface} standing {@code stand}. */
    private Boolean dressed(TrmxSurface surface, TrmxGlass.Stand stand, boolean editor) {
        View anchor = new View(mContext);
        mHost.glass(surface, stand, 24f, anchor, false, editor);
        return mSurfaces.chromeCards.get(anchor);
    }
}
