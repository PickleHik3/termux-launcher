package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import com.termux.app.chrome.wallpaper.SetupWallpaper;
import com.termux.app.chrome.wallpaper.TrmxWallpapers;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** What the flow's wallpaper starts on, which tile it stands on and what a tile makes of the draft. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class FlowWallpaperTest {

    private static final SetupWallpaper.Now NOTHING = new SetupWallpaper.Now(null, false, false, null);
    private static final SetupWallpaper.Now PHOTO = new SetupWallpaper.Now(null, true, false, null);
    private static final SetupWallpaper.Now ON_PHONE = new SetupWallpaper.Now(null, true, true, null);
    private static final SetupWallpaper.Now DUSK =
        new SetupWallpaper.Now(TrmxWallpapers.DUSK, true, false, null);

    @Test
    public void onlySomeoneWithNoWallpaperOfTheirOwnStartsOnRidge() {
        assertEquals(TrmxWallpapers.RIDGE, SetupWallpaper.startingPick(NOTHING));
        assertNull(SetupWallpaper.startingPick(PHOTO));
        assertNull(SetupWallpaper.startingPick(DUSK));
    }

    @Test
    public void anUntouchedDraftStandsOnWhatHomeWears() {
        FlowPicks picks = new FlowPicks();
        assertNull(FlowWallpaper.shown(picks, null));
        assertEquals(SetupWallpaper.PHONE, FlowWallpaper.shown(picks, NOTHING));
        assertEquals(FlowWallpaper.OWN, FlowWallpaper.shown(picks, PHOTO));
        assertEquals(TrmxWallpapers.DUSK, FlowWallpaper.shown(picks, DUSK));
    }

    @Test
    public void pickingWhatIsThereAlreadySetsNothing() {
        assertNull(FlowWallpaper.pick(FlowWallpaper.OWN, PHOTO));
        assertNull(FlowWallpaper.pick(TrmxWallpapers.DUSK, DUSK));
        assertNull(FlowWallpaper.pick(SetupWallpaper.PHONE, NOTHING));
        assertEquals(TrmxWallpapers.RIDGE, FlowWallpaper.pick(TrmxWallpapers.RIDGE, PHOTO));
        assertEquals(SetupWallpaper.PHONE, FlowWallpaper.pick(SetupWallpaper.PHONE, PHOTO));
    }

    @Test
    public void thePhonesWallpaperIsOfferedOnlyWhenItIsAnotherPicture() {
        assertTrue(FlowWallpaper.tiles(PHOTO).contains(SetupWallpaper.PHONE));
        assertFalse(FlowWallpaper.tiles(ON_PHONE).contains(SetupWallpaper.PHONE));
    }
}
