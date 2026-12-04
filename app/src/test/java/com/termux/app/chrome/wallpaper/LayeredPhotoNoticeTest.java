package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.TermuxActivity;
import com.termux.app.editmode.EditModeDoor;
import com.termux.app.things.ThingIds;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Where the notice of a finished make leads: edit mode's Depth card for one started there. */
@RunWith(RobolectricTestRunner.class)
public class LayeredPhotoNoticeTest {

    @Test public void editModeCompletionReopensDepthCard() {
        Context app = ApplicationProvider.getApplicationContext();
        LayeredPhotoNotice.editModeMake("edit-made");
        Intent intent = LayeredPhotoNotice.intentFor(app, "edit-made");
        assertEquals(TermuxActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals(ThingIds.DEPTH, intent.getStringExtra(EditModeDoor.EXTRA_CARD));
        // It carries the make, so edit mode comes back with it finished, not made again.
        assertEquals("edit-made", intent.getStringExtra(DepthEffects.EXTRA_MAKE));
    }

    @Test public void aMakeFromTheMakingScreenStillOpensIt() {
        Context app = ApplicationProvider.getApplicationContext();
        Intent intent = LayeredPhotoNotice.intentFor(app, "screen-made");
        assertEquals(LayeredPhotoActivity.class.getName(), intent.getComponent().getClassName());
        assertNull(intent.getStringExtra(DepthEffects.EXTRA_MAKE));
    }
}
