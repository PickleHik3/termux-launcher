package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.editmode.EditModeDoor;
import com.termux.app.things.ThingIds;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Where the notice of a finished make leads: edit mode's Depth card. */
@RunWith(RobolectricTestRunner.class)
public class LayeredPhotoNoticeTest {

    @Test public void editModeCompletionReopensDepthCard() {
        Context app = ApplicationProvider.getApplicationContext();
        Intent intent = LayeredPhotoNotice.intentFor(app, "edit-made");
        assertEquals("com.termux.app.TermuxActivity", intent.getComponent().getClassName());
        assertEquals(ThingIds.DEPTH, intent.getStringExtra(EditModeDoor.EXTRA_CARD));
        // It carries the make, so edit mode comes back with it finished, not made again.
        assertEquals("edit-made", intent.getStringExtra(DepthEffects.EXTRA_MAKE));
    }
}
